"""Draws hero.png with the spins of the boot animation (android17/device/onyx/maxlumi2/bootanimation/make.py): an Ising
model that cools, where a field asks for the words, for the logo of Android 17 and for a black sky. The islands are what
was still evaporating. Needs numpy and Pillow.  python hero.py"""
import math, os
import numpy as np
from PIL import Image, ImageDraw, ImageFont

W, H, CELL = 2400, 1000, 3
w, h = W // CELL, math.ceil(H / CELL)
here = os.path.dirname(os.path.abspath(__file__))
device = os.path.join(here, '../../android17/device/onyx/maxlumi2')
rng = np.random.default_rng(1944)  # Onsager's solution, published
odd = np.indices((h, w)).sum(0) % 2
COLD, SWEEPS, EXPOSURE, WASHES = 2.05, 105, 6, (3, 7, 14, 24)


def sweep(s, t, field):
    for side in (0, 1):
        q = np.pad(s, 1, mode='reflect')
        near = q[:-2, 1:-1] + q[2:, 1:-1] + q[1:-1, :-2] + q[1:-1, 2:]
        up = rng.random(s.shape) < 1 / (1 + np.exp(-2 * (near + field) / t))
        s = np.where(odd == side, np.where(up, 1, -1), s).astype(np.int8)
    return s


def box(z, r):
    c = np.cumsum(np.pad(z, ((0, 0), (r + 1, r)), mode='edge'), 1, dtype=float)
    return (c[:, 2 * r + 1:] - c[:, :-2 * r - 1]) / (2 * r + 1)


def blur(z, r):
    for _ in range(3):
        z = box(box(z, r).T, r).T
    return z


def large(z):
    return np.asarray(Image.fromarray(z.astype(np.float32)).resize((W, H), Image.BILINEAR), float)


def write(page, at, text, size, weight):
    f = ImageFont.truetype(device + '/fonts/GoogleSansFlex.ttf', size)
    f.set_variation_by_axes([weight if a['name'] == b'Weight' else a['default'] for a in f.get_variation_axes()])
    ImageDraw.Draw(page).text(at, text, 255, f, anchor='ls')


def spins_of(page):
    return np.asarray(page.resize((w, h), Image.BOX)) > 127


title, line, logo = (Image.new('L', (W, H)) for _ in range(3))
write(title, (110, 500), 'Boox AOSP', 272, 800)
write(line, (122, 690), 'Onsager kernel 7.4', 132, 680)
SIDE = 400
logo.paste(Image.open(device + '/bootanimation/android17.png').convert('L').resize((SIDE, SIDE), Image.LANCZOS), (1870, 250))
title, line, logo = map(spins_of, (title, line, logo))

y, x = np.mgrid[0:h, 0:w] / h
wave = sum(np.sin(k * 3.1 * y + 1.7 * k * k) / k for k in range(1, 7))
sky = x > 1.72 + .08 * wave + .35 * np.maximum(0, y - .62)
words = title | line
paper = np.clip(blur(words.astype(float), 12) * 4, 0, 1)
close = np.clip(blur(line.astype(float), 3) * 6, 0, 1)
field = np.where(sky, -.05, .03 + .3 * paper + 2 * close)
field = np.where(title, -.5, np.where(line, -3, field))
field = np.where(logo, 3, np.where(sky & (np.clip(blur(logo.astype(float), 3) * 6, 0, 1) > .2), -2, field))

s = rng.choice([-1, 1], size=(h, w)).astype(np.int8)
film = []
for n in range(SWEEPS):
    s = sweep(s, COLD + 3 * math.exp(-n / 3), field)
    film = film[1 - EXPOSURE:] + [s > 0]

spins = np.clip((blur(large(film[-1]), 2) - .5) * 9 + .5, 0, 1)
deep = large(sum(blur(np.mean(film, 0), r) for r in WASHES) / len(WASHES))
black = deep - large(blur(.45 * title + line, 1))
white = deep + large(close) + large(blur(logo.astype(float), 1))
light = spins * (.6 + .4 * np.clip((white - .45) / .5, 0, 1) ** 1.3) + (1 - spins) * np.clip(black - .03, 0, .55)
im = Image.fromarray(np.uint8(np.floor(light * 15 + .5) * 17))
im.quantize(16).save(os.path.join(here, 'hero.png'), optimize=True)
