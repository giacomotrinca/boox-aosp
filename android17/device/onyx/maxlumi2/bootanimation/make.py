#!/usr/bin/env python3
"""Draws bootanimation.zip: the Ising model cooled from noise until it becomes the sky of the home page.

part0  cooling. As long as a normal start (NORMAL seconds). The frames are not taken at equal times: from one to the
       next the domains grow by the same ratio, so that no moment is faster than another.
part1  breathing, back and forth, for as long as Android needs. At equilibrium the film run backwards is as good as
       forwards, so the turn does not show.
part2  the page clears: black stays only where the home page draws its own sky.

If Android is ready early the player hurries through what is left of part0 (see BootAnimation.cpp), it does not cut it.
Black is wash upon wash of ink: around the spins, their mean over a few sweeps and over wider and wider areas. Only the
last frame has all the grays of the panel, the others the four that it draws fast.
The last frame is written apart too, last.png: it stays on the panel until the home page is there (FallbackHome in
Settings), and the sky of the home page begins from it (Art in BooxHome). For this the spins are as large as there,
and are drawn in the same way, dot for dot.

Needs numpy and Pillow. usage: make.py [folder] [frames per second]"""
import io, os, sys, zipfile
from concurrent.futures import ThreadPoolExecutor
import numpy as np
from PIL import Image

OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.dirname(os.path.abspath(__file__))
FPS = int(sys.argv[2]) if len(sys.argv) > 2 else 3  # DU4 takes 0.28 s, see docs/epdc.md
NORMAL = 9.4  # seconds from the first frame to Android ready, measured
W, H, CELL, DP = 1650, 2200, 3, 212 / 160
EXPOSURE = 6  # sweeps seen together
WASHES = 3, 7, 14, 24  # how far the ink spreads, in spins
w, h = (W + CELL - 1) // CELL, (H + CELL - 1) // CELL
CRITICAL = 2 / np.log(1 + 2 ** .5)
rng = np.random.default_rng(int(os.environ.get("SEED", 8)))
odd = np.indices((h, w)).sum(0) % 2


def sweep(s, t, field=0.):
    odds = np.array([1 / (1 + np.exp(-2 * (n + field) / t)) * np.ones((h, w)) for n in (-4, -2, 0, 2, 4)], np.float32)
    for side in (0, 1):
        q = np.pad(s, 1, mode="reflect")
        near = q[:-2, 1:-1] + q[2:, 1:-1] + q[1:-1, :-2] + q[1:-1, 2:]
        up = rng.random(s.shape, dtype=np.float32) < np.take_along_axis(odds, ((near + 4) // 2)[None], 0)[0]
        s = np.where(odd == side, np.where(up, 1, -1), s).astype(np.int8)
    return s


def size(s):
    """How large the domains are, in spins: where the correlation falls to 1/e."""
    f = np.abs(np.fft.fft2(s - s.mean())) ** 2
    c = np.fft.ifft2(f).real
    r = (c[0, :w // 2] + c[:w // 2, 0]) / 2 / c[0, 0]
    i = int(np.argmax(r < 1 / np.e))
    return i - 1 + (r[i - 1] - 1 / np.e) / (r[i - 1] - r[i])


def home_sky():
    """Where the home page keeps white (clock, bar, shore) and where it is black: Ising.clearing() of BooxHome."""
    dp = DP / CELL
    sh, right, bottom, bar, shore = (round(v * dp) for v in (660, 760, 540, 45, 130))
    x = np.arange(w)
    edge = sum(np.sin(k * 5.1 * x / w + 2.4 * k * k) / k for k in range(1, 8))
    edge = shore * np.maximum(.25, 1.1 + .75 * edge)
    y = np.arange(h)[:, None]
    white = np.maximum(np.exp(-((x / right) ** 2 + (y / bottom) ** 2) ** 3), np.exp(-(y / bar) ** 6.))
    sea = 1.4 - (sh - y) / edge
    white = np.maximum(white, np.where(sea > 0, np.minimum(1, 2 * sea * sea), 0))
    return (121 * white - 1) / 40


def box(z, r):
    """Mean over 2r+1 points along the last side, the edge goes on as it is."""
    c = np.cumsum(np.pad(z, ((0, 0), (r + 1, r)), mode="edge"), 1, dtype=np.float64)
    return ((c[:, 2 * r + 1:] - c[:, :-2 * r - 1]) / (2 * r + 1)).astype(np.float32)


def along(n, size):
    u = np.clip((np.arange(n) + .5) / CELL - .5, 0, size - 1.001)
    return u.astype(int), (u - u.astype(int)).astype(np.float32)


def stretch(z):
    (i, u), (j, v) = along(W, w), along(H, h)
    z = z[:, i] * (1 - u) + z[:, i + 1] * u
    return z[j] * (1 - v)[:, None] + z[j + 1] * v[:, None]


def blur(z, r):
    for _ in range(3):
        z = box(box(z, r).T, r).T
    return z


def picture(end, grays=4):
    """The film at that sweep, as Ising.washes() and Art.save() of BooxHome. Moving, only the grays that the fast
    waveform of the panel can draw (see docs/epdc.md)."""
    spins = np.clip((blur(stretch(film[end].astype(np.float32)), 2) - .5) * 9 + .5, 0, 1)
    z = np.mean(film[max(0, end - EXPOSURE + 1):end + 1], 0, dtype=np.float32)
    deep = stretch(sum(blur(z, r) for r in WASHES) / len(WASHES))
    # 1 is white: the paper darkens towards the walls, the black fades towards them
    light = spins * (.6 + .4 * np.clip((deep - .45) / .5, 0, 1) ** 1.3) + (1 - spins) * np.clip(deep - .03, 0, .55)
    level = np.floor(light * 15 + .5)
    if grays == 4:
        level = np.floor(level / 5 + .5) * 5
    im = Image.fromarray(np.uint8(level), "P")
    im.putpalette([v for k in range(16) for v in [0 if k == 0 else 255 if k == 15 else k * 16 + 4] * 3])
    out = io.BytesIO()
    im.save(out, "PNG", optimize=True, bits=4)
    return out.getvalue()


sky = home_sky()
hair = np.where(sky < 0, -.035, .01).astype(np.float32)  # black by a hair where it will stay

# Cooling: every sweep is kept, then the frames are chosen by the size of the domains
SWEEPS, COLD = 1500, 2.05
s = rng.choice([-1, 1], size=(h, w)).astype(np.int8)
film, sizes = [s > 0], [size(s)]
for n in range(1, SWEEPS + 1):
    s = sweep(s, COLD + 3 * np.exp(-n / 3), hair)
    film.append(s > 0)
    sizes.append(size(s) if n < 80 or n % 6 == 0 else sizes[-1])  # it takes longer than a sweep
grown = np.maximum.accumulate(np.convolve(np.pad(np.log(sizes), 2, mode="edge"), np.ones(5) / 5, "valid"))
frames = round(NORMAL * FPS)
want = np.linspace(grown[0], grown[-1], frames)
pick = [0]
for v in want[1:]:
    pick.append(max(pick[-1] + 1, int(np.searchsorted(grown, v))))
pick = [min(p, SWEEPS) for p in pick]
part0 = pick

breath = []
for i in range(5):
    for _ in range(3):
        s = sweep(s, COLD, hair)
        film.append(s > 0)
    breath.append(len(film) - 1)
part1 = breath + breath[-2:0:-1]

# The field of the home page comes in little by little: what is left of black outside its sky evaporates by itself
s = np.where(film[breath[0]], 1, -1).astype(np.int8)
last = round(2 * FPS)
part2 = []
for i in range(1, last + 1):
    a = i / last
    for _ in range(3):
        s = sweep(s, COLD + (CRITICAL - COLD) * a, np.where(sky < 0, hair, sky * a ** 1.5))
        film.append(s > 0)
    part2.append(len(film) - 1)

if __name__ == "__main__":
    with ThreadPoolExecutor(5) as pool, zipfile.ZipFile(f"{OUT}/bootanimation.zip", "w", zipfile.ZIP_STORED) as z:
        def add(name, data):
            z.writestr(zipfile.ZipInfo(name, (2009, 1, 1, 0, 0, 0)), data)
        add("desc.txt", f"{W} {H} {FPS}\np 1 0 part0 #FFFFFF\np 0 0 part1 #FFFFFF\nc 1 0 part2 #FFFFFF\n")
        for k, part in enumerate((part0, part1, part2)):
            for i, data in enumerate(pool.map(picture, part)):
                add(f"part{k}/{i:03}.png", picture(part[i], 16) if part is part2 and i == last - 1 else data)
        data = picture(part2[-1], 16)
        with open(f"{OUT}/last.png", "wb") as f:
            f.write(data)
    print("sweeps of the frames:", pick)
    print("size of the domains:", [round(float(sizes[p]), 1) for p in pick])
    print("changed from one frame to the next, %:", [round(100 * float((film[a] != film[b]).mean()), 1) for a, b in zip(part0, part0[1:])],
          "|", [round(100 * float((film[a] != film[b]).mean()), 1) for a, b in zip(part1, part1[1:])], "|",
          [round(100 * float((film[a] != film[b]).mean()), 1) for a, b in zip(part2, part2[1:])])
    print(len(part0), len(part1), len(part2), "frames,", round(os.path.getsize(f"{OUT}/bootanimation.zip") / 1e6, 1), "MB")
