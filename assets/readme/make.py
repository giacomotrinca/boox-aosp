#!/usr/bin/env python3
"""Draws frame-path.svg. Text is turned into outlines, so it looks the same everywhere. See hero.py for the cover."""
import math
import os

from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

HERE = os.path.dirname(os.path.abspath(__file__))
FONTS = os.path.join(HERE, "../../packages/apps/BooxUi/res/font")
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


def svg(name, w, h, title, desc, body):
    with open(f"{HERE}/{name}", "w") as f:
        f.write(f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}" '
                f'role="img" aria-labelledby="t d">\n<title id="t">{title}</title>\n<desc id="d">{desc}</desc>\n'
                f'<rect width="{w}" height="{h}" fill="#fff"/>\n{body}\n'
                f'<rect x="2" y="2" width="{w-4}" height="{h-4}" fill="none" stroke="#000" stroke-width="4"/>\n</svg>\n')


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
    frame_path()
