"""Draws hero.png as the lock screen draws itself: walls of a 2D Ising model near its critical point, lines at equal
distance from them, and a corner left white for the words. Needs numpy, scipy, Pillow.  python hero.py"""
import math, os
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from scipy import ndimage as N

W, H, CELL, GAP, THICK = 2400, 1000, 8, 22, 2.6
here = os.path.dirname(os.path.abspath(__file__))
FONT = os.path.join(here, '../../packages/apps/BooxUi/res/font/sofia_xcond.ttf')
rng = np.random.default_rng(1925)  # Ising's thesis, published
T = 2 / math.log(1 + math.sqrt(2)) * 1.012


def spins(w, h, clusters):
    """Swendsen-Wang: bonds between equal neighbours, then every cluster takes a side."""
    s = rng.integers(0, 2, (h, w)).astype(bool)
    p = 1 - math.exp(-2 / T)
    for _ in range(clusters):
        big = np.zeros((2 * h - 1, 2 * w - 1), bool)  # sites and, between them, bonds
        big[::2, ::2] = True
        big[::2, 1::2] = (s[:, 1:] == s[:, :-1]) & (rng.random((h, w - 1)) < p)
        big[1::2, ::2] = (s[1:] == s[:-1]) & (rng.random((h - 1, w)) < p)
        label, n = N.label(big)
        s = rng.integers(0, 2, n + 1).astype(bool)[label[::2, ::2]]
    return s


def font(px, weight):
    f = ImageFont.truetype(FONT, px)
    f.set_variation_by_axes([weight])
    return f


def draw(s, right, bottom):
    qh, qw = H // 2, W // 2
    z = N.zoom(s.astype(float), (qh / s.shape[0], qw / s.shape[1]), order=1)
    y, x = np.mgrid[0:qh, 0:qw].astype(float)
    a, b = x - right / 2, y - bottom / 2
    out = np.where((a < 0) & (b < 0), np.maximum(a, b), np.hypot(np.maximum(a, 0), np.maximum(b, 0)))
    shore = out - 140 * (N.gaussian_filter(z, 22) - 0.35)
    white = N.gaussian_filter(((N.gaussian_filter(z, 7) > .5) | (shore < 0)).astype(float), 5) > .5
    for side in (True, False):
        label, n = N.label(white == side)
        size = np.bincount(label.ravel())
        white[(size[label] < 1250) & (label > 0)] = not side
    v = np.where(white, N.distance_transform_edt(white), -N.distance_transform_edt(~white))
    v = N.zoom(N.gaussian_filter(v, 2), 2, order=1)
    d = np.abs(v) * 2
    t = np.where(v > 0, THICK * np.clip(N.zoom(shore, 2, order=1) / 25 + 1.24, 0, 1), THICK)
    line = 1 - (1 - np.clip(np.abs((d + GAP / 2) % GAP - GAP / 2) - t / 2 + .5, 0, 1)) * np.clip(t, 0, 1)
    return Image.fromarray((np.where(v > 0, line, np.where(d < GAP / 2, 0, 1 - line)) * 255).astype('uint8'))


if __name__ == '__main__':
    im = draw(spins(W // CELL, H // CELL, 120), 1600, 660)
    d = ImageDraw.Draw(im)
    d.text((96, 400), 'Boox AOSP', font=font(380, 800), fill=0, anchor='ls')
    d.text((100, 510), 'Android 17, rebuilt for e-ink', font=font(92, 600), fill=0, anchor='ls')
    im.quantize(16).save(os.path.join(here, 'hero.png'), optimize=True)
