#!/usr/bin/env python3
"""Draws bootanimation.zip: the Gasometer goes up one ring at a time, then the sun comes in.
Few still frames, each one a single update of the panel. Needs rsvg-convert and ImageMagick."""
import os
import subprocess
import sys
import tempfile
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "../../../../assets/readme"))
from make import gasometer, pine, text  # noqa: E402

W, H, GROUND, RINGS = 1650, 2200, 1810, 8


def frame(shown, sun):
    lines, y, gap = [], GROUND, 7.0
    while y > GROUND * 0.80:
        lines.append(f"M0 {y:.1f}H{W}")
        y -= gap
        gap *= 1.13
    cx, scale, sx, sy, r = 1000, 1330 / 87, 850, 1000, 176
    body = [f'<rect width="{W}" height="{H}" fill="#fff"/>',
            f'<path d="{"".join(lines)}" stroke="#000" stroke-width="2"/>']
    if sun:
        body += [f'<clipPath id="sun"><circle cx="{sx}" cy="{sy}" r="{r}"/></clipPath>',
                 f'<circle cx="{sx}" cy="{sy}" r="{r + 18}" fill="#fff"/><circle cx="{sx}" cy="{sy}" r="{r}"/>']
    if shown:
        body.append(gasometer(cx, GROUND, 31.5, 89, scale, "#000", 1.9, shown))
    if sun:
        body += ['<g clip-path="url(#sun)">', gasometer(cx, GROUND, 31.5, 89, scale, "#fff", 1.9), "</g>"]
    body += [pine(170, GROUND, 330), pine(385, GROUND, 235),
             f'<rect y="{GROUND}" width="{W}" height="{H - GROUND}"/>',
             text(96, GROUND + 262, "Boox AOSP", 250, 800, "#fff", spacing=-0.012)]
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}">{"".join(body)}</svg>'


with tempfile.TemporaryDirectory() as tmp, \
        zipfile.ZipFile(f"{HERE}/bootanimation.zip", "w", zipfile.ZIP_STORED) as z:
    # A ring every two seconds. The last frame is still: it stays until Android is ready.
    def add(name, data):
        z.writestr(zipfile.ZipInfo(name, (2009, 1, 1, 0, 0, 0)), data)

    frames = [(n, False) for n in range(RINGS + 1)] + [(RINGS, True)]
    add("desc.txt", f"{W} {H} 1\n" + "".join(
        f"p {0 if sun else 1} {0 if sun else 1} part{i} #FFFFFF\n" for i, (_, sun) in enumerate(frames)))
    for i, (shown, sun) in enumerate(frames):
        png = f"{tmp}/{i:03}.png"
        svg = subprocess.run(["rsvg-convert", "-f", "png"], input=frame(shown, sun).encode(),
                             capture_output=True, check=True).stdout
        subprocess.run(["magick", "-", "-colorspace", "Gray", "-colors", "16", "-strip",
                        "-define", "png:exclude-chunks=date,time", f"PNG8:{png}"], input=svg, check=True)
        with open(png, "rb") as f:
            add(f"part{i}/000.png", f.read())
