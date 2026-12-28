#!/usr/bin/env python3
"""Draws bootanimation.zip: the Ising model cooled all at once, from noise to order. One run, seen at longer and
longer intervals: the domains grow as the square root of time. Few still frames, each one a single update of the
panel; the last three, where white wins, are kept for when Android is ready. Needs numpy and Pillow."""
import io
import os
import zipfile

import numpy as np
from PIL import Image, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
W, H, CELL, T = 1650, 2200, 4, 1.3  # the critical temperature is 2.27
STILL = 27
rng = np.random.default_rng(21)
spins = rng.choice([-1, 1], size=(H // CELL, W // CELL + 1)).astype(np.float32)
odd = np.indices(spins.shape).sum(0) % 2


def sweeps(s, n, field):
    for _ in range(n):
        for side in (0, 1):
            q = np.pad(s, 1, mode="reflect")
            near = q[:-2, 1:-1] + q[2:, 1:-1] + q[1:-1, :-2] + q[1:-1, 2:]
            up = rng.random(s.shape, dtype=np.float32) < 1 / (1 + np.exp(-2 * (near + field) / T))
            s = np.where(odd == side, np.where(up, 1, -1), s).astype(np.float32)
    return s


def picture(s):
    size = (s.shape[1] * CELL, s.shape[0] * CELL)
    im = Image.fromarray(np.uint8((s > 0) * 255)).resize(size, Image.BICUBIC).crop((0, 0, W, H))
    im = im.filter(ImageFilter.GaussianBlur(1.8)).point(lambda v: max(0, min(255, (v - 128) * 6 + 128)))
    out = io.BytesIO()
    im.quantize(16).save(out, "PNG", optimize=True)
    return out.getvalue()


with zipfile.ZipFile(f"{HERE}/bootanimation.zip", "w", zipfile.ZIP_STORED) as z:
    def add(name, data):
        z.writestr(zipfile.ZipInfo(name, (2009, 1, 1, 0, 0, 0)), data)

    # Two seconds each; the last still one waits. "c" = shown to the end even if Android is ready.
    add("desc.txt", f"{W} {H} 1\n" + "".join(f"p {int(i < STILL - 1)} {int(i < STILL - 1)} part{i:02} #FFFFFF\n"
                                             for i in range(STILL)) + f"c 1 0 part{STILL} #FFFFFF\n")
    times = [0, 1] + [round(1.36 ** k) for k in range(2, STILL)]
    done = 0
    for i, t in enumerate(times):
        t = min(t, done + 60)  # late, the domains hardly move: no need to wait for them
        spins = sweeps(spins, t - done, 0)
        done = t
        add(f"part{i:02}/000.png", picture(spins))
    for i, n in enumerate((12, 16, 40)):
        spins = sweeps(spins, n, 0.5)
        add(f"part{STILL}/{i:03}.png", picture(spins))
