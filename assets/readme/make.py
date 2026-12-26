#!/usr/bin/env python3
"""Draws hero.svg and frame-path.svg. The Gasometer has the geometry of SkyView.java; text is turned
into outlines (Sofia Sans Extra Condensed, OFL), because GitHub does not load fonts in SVG images."""
import math
import os

from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

HERE = os.path.dirname(os.path.abspath(__file__))
FONTS = os.path.join(HERE, "../../packages/apps/BooxHome/res/font")
_fonts = {}


def font(name, weight):
    if (name, weight) not in _fonts:
        f = instancer.instantiateVariableFont(TTFont(f"{FONTS}/{name}.ttf"), {"wght": weight})
        _fonts[name, weight] = f, f.getGlyphSet(), f.getBestCmap()
    return _fonts[name, weight]


def text(x, y, s, size, weight=800, fill="#000", anchor="start", name="sofia_xcond", spacing=0.0):
    f, glyphs, cmap = font(name, weight)
    k = size / f["head"].unitsPerEm
    names = [cmap[ord(c)] for c in s]
    width = sum(glyphs[n].width * k + spacing * size for n in names)
    x -= {"start": 0, "middle": width / 2, "end": width}[anchor]
    d = []
    for n in names:
        pen = SVGPathPen(glyphs, ntos=lambda v: f"{v:.1f}".rstrip("0").rstrip("."))
        glyphs[n].draw(TransformPen(pen, (k, 0, 0, -k, x, y)))
        d.append(pen.getCommands())
        x += glyphs[n].width * k + spacing * size
    return f'<path fill="{fill}" d="{"".join(d)}"/>'


def gasometer(cx, ground, radius, height, scale, color, unit, shown=99):
    columns, distance, width = 24, 230.0, 0.030
    tiers = max(3, round(height / 11))
    focal = scale * (distance - 31.5)
    groups = {}

    def seg(a, ha, b, hb, stroke):
        za, zb = distance + radius * math.sin(a), distance + radius * math.sin(b)
        groups.setdefault(stroke, []).append(
            f"M{cx + focal * radius * math.cos(a) / za:.1f} {ground - focal * (ha - 2) / za:.1f}"
            f"L{cx + focal * radius * math.cos(b) / zb:.1f} {ground - focal * (hb - 2) / zb:.1f}")

    out = []
    for near in (False, True):
        groups.clear()
        heavy, light = (2.6, 1.2) if near else (1.0, 0.6)
        for i in range(columns):
            a, b = 2 * math.pi * (i + 0.5) / columns, 2 * math.pi * (i + 1.5) / columns
            if (math.sin((a + b) / 2) < 0) != near:
                continue
            for t in range(min(tiers, shown)):
                lo, hi = height * t / tiers, height * (t + 1) / tiers
                mid = (lo + hi) / 2
                seg(a, hi, b, hi, heavy)
                seg(a, lo, b, hi, light)
                seg(a, hi, b, lo, light)
                seg(a - width, lo, a - width, hi, heavy)
                seg(a + width, lo, a + width, hi, heavy)
                if near:
                    seg(a - width, lo, a + width, mid, light)
                    seg(a + width, mid, a - width, hi, light)
        for stroke, d in groups.items():
            out.append(f'<path stroke="{color}" stroke-width="{stroke * unit:.2f}" fill="none" d="{"".join(d)}"/>')
    return "\n".join(out)


def pine(x, ground, h):
    top, half = ground - h, h * 0.46
    p = [f"M{x - h*.022:.1f} {ground}Q{x + h*.02:.1f} {ground - h*.35:.1f} {x - h*.012:.1f} {ground - h*.6:.1f}"
         f"L{x - half*.62:.1f} {top + h*.2:.1f}L{x - half*.5:.1f} {top + h*.19:.1f}L{x + h*.004:.1f} {ground - h*.66:.1f}"
         f"L{x + half*.46:.1f} {top + h*.18:.1f}L{x + half*.6:.1f} {top + h*.2:.1f}L{x + h*.03:.1f} {ground - h*.57:.1f}"
         f"Q{x + h*.05:.1f} {ground - h*.3:.1f} {x + h*.03:.1f} {ground}Z"]
    s = f'<path d="{p[0]}"/>'
    for ox, oy, rx, ry in ((-.62, .15, .40, .075), (-.22, .085, .46, .095), (.26, .075, .44, .085),
                           (.66, .145, .36, .070), (0, .16, .72, .055)):
        s += (f'<ellipse cx="{x + ox*half:.1f}" cy="{top + oy*h:.1f}" rx="{rx*half:.1f}" ry="{ry*h:.1f}"/>')
    return s


def svg(name, w, h, title, desc, body):
    with open(f"{HERE}/{name}", "w") as f:
        f.write(f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}" '
                f'role="img" aria-labelledby="t d">\n<title id="t">{title}</title>\n<desc id="d">{desc}</desc>\n'
                f'<rect width="{w}" height="{h}" fill="#fff"/>\n{body}\n'
                f'<rect x="2" y="2" width="{w-4}" height="{h-4}" fill="none" stroke="#000" stroke-width="4"/>\n</svg>\n')


def hero():
    w, h, ground = 1200, 560, 486
    lines, y, gap = [], ground, 4.0
    while y > ground * 0.80:
        lines.append(f"M0 {y:.1f}H{w}")
        y -= gap
        gap *= 1.13
    cx, scale, sx, sy, r = 930, 418 / 87, 884, 232, 62
    body = [f'<path d="{"".join(lines)}" stroke="#000" stroke-width="1"/>',
            f'<clipPath id="sun"><circle cx="{sx}" cy="{sy}" r="{r}"/></clipPath>',
            f'<circle cx="{sx}" cy="{sy}" r="{r + 8}" fill="#fff"/><circle cx="{sx}" cy="{sy}" r="{r}"/>',
            gasometer(cx, ground, 31.5, 89, scale, "#000", 0.9),
            gasometer(1176, ground, 21, 40, scale, "#000", 0.9),
            '<g clip-path="url(#sun)">', gasometer(cx, ground, 31.5, 89, scale, "#fff", 0.9), "</g>",
            pine(566, ground, 116), pine(664, ground, 84),
            f'<rect y="{ground}" width="{w}" height="{h - ground}"/>',
            text(54, 208, "Boox AOSP", 212, 800, spacing=-0.012),
            text(58, 284, "Android 11, rebuilt for e-ink", 62, 700),
            text(58, 340, "on the Onyx Boox Max Lumi 2", 62, 700),
            text(58, ground + 47, "Boots once from a temporary image. The stock system stays put.", 36, 600, "#fff"),
            text(w - 58, ground + 47, "android-11.0.0_r48", 36, 600, "#fff", "end")]
    svg("hero.svg", w, h, "Boox AOSP: Android 11, rebuilt for e-ink",
        "The Gasometer of Ostiense in Rome, from the home screen of the project, with the sun behind its lattice.",
        "\n".join(body))


def frame_path():
    w, h, bw, bh = 1200, 520, 192, 138
    xs = [48 + i * 228 for i in range(5)]
    top, low = 92, 318

    def box(x, y, head, sub, dark=False, width=bw):
        a, b = ("#fff", "#000") if dark else ("#000", "#fff")
        return (f'<rect x="{x}" y="{y}" width="{width}" height="{bh}" fill="{b}" stroke="#000" stroke-width="3"/>'
                + text(x + 18, y + 62, head, 35 if len(head) > 9 else 46, 800, a)
                + "".join(text(x + 18, y + 94 + 26 * i, s, 25, 500, a, name="sofia_xcond", spacing=0.012)
                          for i, s in enumerate(sub)))

    def arrow(d, tip, turn=0):
        return (f'<path d="{d}" fill="none" stroke="#000" stroke-width="3"/>'
                f'<path transform="translate({tip[0]} {tip[1]}) rotate({turn})" d="M0 0L-15 -8V8Z"/>')

    b = [text(48, 62, "Any app", 34, 700), text(48, 288, "The pen", 34, 700)]
    b += [box(xs[0], top, "Frame", ["The app draws, as on", "any Android"]),
          box(xs[1], top, "Damage", ["Only the rectangles", "that changed"]),
          box(xs[2], top, "SurfaceFlinger", ["Composes on the GPU,", "never in hardware"], True),
          box(xs[3], top, "0x802", ["Areas and waveform,", "to the vendor side"]),
          box(xs[4], top, "Panel", ["Still pixels stay still"]),
          box(xs[0], low, "event3", ["Raw digitizer points,", "27060 × 20295"]),
          box(xs[1], low, "PenInk", ["Strokes, while the pen", "is still moving"]),
          box(xs[2], low, "BooxInk", ["A clear layer above", "the page"])]
    for y in (top, low):
        for i in range(4 if y == top else 2):
            b.append(arrow(f"M{xs[i] + bw} {y + bh/2}H{xs[i+1] - 12}", (xs[i+1] - 3, y + bh / 2)))
    b.append(arrow(f"M{xs[2] + bw/2} {low}V{top + bh + 12}", (xs[2] + bw / 2, top + bh + 3), -90))
    b += [text(xs[3], low + 40, "AUTO", 60, 800), text(xs[3] + 118, low + 40, "for pages: even greys", 32, 500),
          text(xs[3], low + 108, "DU", 60, 800), text(xs[3] + 118, low + 108, "for ink: black, at once", 32, 500)]
    svg("frame-path.svg", w, h, "How a frame reaches the panel",
        "App frames become damage rectangles, SurfaceFlinger composes them on the GPU and sends command 0x802 to the "
        "vendor composer. Pen points become strokes in a transparent layer, sent with the fast DU waveform.",
        "\n".join(b))


if __name__ == "__main__":
    hero()
    frame_path()
