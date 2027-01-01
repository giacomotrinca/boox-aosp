#!/usr/bin/env python3
"""Draws the charts of the README from the runs in results/: speed.svg and start.svg, in assets/readme.
The bars of Onsager are spins that cool, from noise to order: only their end is a number. Needs numpy and fontTools.
usage: charts.py"""
import glob, math, os, re, statistics, sys
import numpy as np
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

here = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(here, '../assets/readme')
FONT = os.path.join(here, '../android17/device/onyx/maxlumi2/fonts/GoogleSansFlex.ttf')
RESULTS = os.environ.get('RESULTS', os.path.join(here, 'results'))
W, CELL = 1200, 3
rng = np.random.default_rng(1944)
fonts = {}


def text(x, y, s, size, weight=500, anchor='start', fill='#000'):
    if weight not in fonts:
        f = TTFont(FONT)
        f = instancer.instantiateVariableFont(f, {a.axisTag: weight if a.axisTag == 'wght' else a.defaultValue for a in f['fvar'].axes})
        fonts[weight] = f, f.getGlyphSet(), f.getBestCmap()
    f, glyphs, cmap = fonts[weight]
    k, names, d = size / f['head'].unitsPerEm, [cmap[ord(c)] for c in s], []
    x -= {'start': 0, 'middle': .5, 'end': 1}[anchor] * sum(glyphs[n].width for n in names) * k
    for n in names:
        pen = SVGPathPen(glyphs, ntos=lambda v: f'{v:.1f}'.rstrip('0').rstrip('.'))
        glyphs[n].draw(TransformPen(pen, (k, 0, 0, -k, x, y)))
        d.append(pen.getCommands())
        x += glyphs[n].width * k
    return f'<path fill="{fill}" d="{"".join(d)}"/>'


def spins(x, y, w, h):
    """A bar of Ising spins: hot where it begins, one black domain where it ends."""
    nx, ny = max(2, round(w / CELL)), round(h / CELL)
    t = np.clip(np.linspace(0, 1.25, nx), 0, 1)[None, :]      # from the beginning to the end
    s = np.where(rng.random((ny, nx)) < .5 + .5 * t, 1, -1)
    odd = np.indices((ny, nx)).sum(0) % 2
    for _ in range(60):
        for side in (0, 1):
            q = np.pad(s, 1, mode='reflect')
            near = q[:-2, 1:-1] + q[2:, 1:-1] + q[1:-1, :-2] + q[1:-1, 2:]
            up = rng.random(s.shape) < 1 / (1 + np.exp(-2 * (near + .02 + 2.2 * t ** 2) / (2.9 - 1.1 * t)))
            s = np.where(odd == side, np.where(up, 1, -1), s)
    s[:, -3:] = 1
    d, cw, ch = [], w / nx, h / ny
    for j in range(ny):
        edge = np.flatnonzero(np.diff(np.concatenate(([0], s[j] > 0, [0]))))
        for a, b in zip(edge[::2], edge[1::2]):
            d.append(f'M{x + a * cw:.1f} {y + j * ch:.1f}h{(b - a) * cw:.1f}v{ch + .15:.1f}h-{(b - a) * cw:.1f}z')
    return f'<path d="{"".join(d)}"/><path d="M{x:.1f} {y}h{w:.1f}v{h}h-{w:.1f}z" fill="none" stroke="#000" stroke-width="2"/>'


def plain(x, y, w, h):
    return f'<path d="M{x:.1f} {y}h{w:.1f}v{h}h-{w:.1f}z" fill="#fff" stroke="#000" stroke-width="2"/>'


def line(x0, y0, x1, y1, ink='#000', w=2):
    return f'<path d="M{x0:.1f} {y0}L{x1:.1f} {y1}" stroke="{ink}" stroke-width="{w}"/>'


def svg(name, h, title, desc, body):
    with open(os.path.join(OUT, name), 'w') as f:
        f.write(f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{h}" viewBox="0 0 {W} {h}" role="img" aria-labelledby="t d">\n'
                f'<title id="t">{title}</title>\n<desc id="d">{desc}</desc>\n<rect width="{W}" height="{h}" fill="#fff"/>\n' + '\n'.join(body) + '\n</svg>\n')
    print(f'{name}: {desc}')


def load(kernel):
    """(test, core) -> one number for all the runs: for Onyx its best run, whose kernel often leaves the fast cores parked;
    for Onsager the median one."""
    runs, files = {}, sorted(glob.glob(f'{RESULTS}/{kernel}-[0-9]*.txt'))
    for f in files:
        s = open(f).read()
        if not re.search(r'^END\s*$', s, re.M):
            sys.exit(f'{f}: the run is not complete')
        for m in re.finditer(r'^R (\S+) (\d+) (\S+) ([\d.]+) ', s, re.M):
            runs.setdefault((m[1], int(m[2]), m[3]), []).append(float(m[4]))
    best = lambda unit: max if unit[0] == 'M' else min
    return {k[:2]: best(k[2])(v) if kernel == 'onyx' else statistics.median(v) for k, v in runs.items()}, len(files)


def human(v, unit):
    if unit == 'MB/s':
        return f'{v / 1e3:.1f} GB/s'
    v *= {'ns': 1, 'us': 1e3}[unit]
    return f'{v:.0f} ns' if v < 1e3 else f'{v / 1e3:.3g} μs' if v < 1e6 else f'{v / 1e6:.2f} ms'


# test, unit, words. All the tests of kbench on the fast core, none left out but the repeated ones named in README.md
TESTS = [('wake_idle', 'us', 'Waking up, tablet at rest'), ('wake_busy_fifo', 'us', 'Waking up for the pen, all cores busy'),
         ('wake_busy', 'us', 'Waking up, all cores busy'), ('fault_as_system', 'ns', 'New memory, 4 KB'),
         ('pipe_same_core', 'ns', 'Message and answer, one core'), ('pipe_two_cores', 'ns', 'Message and answer, two cores'),
         ('fork_as_system', 'ns', 'New process, 16 MB'), ('read_4k_cached', 'ns', 'Reading 4 KB of a file'),
         ('memory_latency', 'ns', 'Reaching the memory'), ('memory_copy', 'MB/s', 'Copying memory'), ('syscall', 'ns', 'Calling the kernel')]


def speed():
    (onyx, n1), (ours, n2) = load('onyx'), load('onsager')
    a, b = onyx['clock', 4], ours['clock', 4]
    if abs(a - b) / a > .03:
        sys.exit(f'the cores do not run at the same speed: {a:.0f} and {b:.0f} MHz')
    rows = []
    for t, unit, words in TESTS:
        a, b = onyx[t, 4], ours[t, 4]
        rows.append(((b / a if unit == 'MB/s' else a / b), words, human(a, unit), human(b, unit)))
    rows.sort(reverse=True)
    x0, x1, top, step, high = 460, 840, 196, 58, 34
    low = min(0.5, min(r[0] for r in rows)); most = max(2.2, max(r[0] for r in rows) * 1.04)
    at = lambda v: x0 + (x1 - x0) * (math.log(v) - math.log(low)) / (math.log(most) - math.log(low))
    bottom = top + step * len(rows) - 12
    body = [text(40, 70, 'Times as fast as the kernel of Onyx', 42, 750),
            text(40, 110, 'Same tablet, same speed of the cores, same Android 17, same program', 24, 450)]
    body += [text(1040, top - 30, 'Onyx', 21, 450, 'end'), text(1160, top - 30, 'Onsager', 21, 700, 'end')]
    for v in (.25, .5, 1, 2, 4, 8, 16):
        if low <= v <= most:
            body += [line(at(v), top - 18, at(v), bottom, '#000' if v == 1 else '#c4c4c4', 3 if v == 1 else 2),
                     text(at(v), top - 30, {.25: '¼', .5: '½'}.get(v, f'{v:g}') + '×', 24, 700 if v == 1 else 450, 'middle')]
    for i, (r, words, a, b) in enumerate(rows):
        y = top + i * step
        body.append(text(40, y + 26, words, 23, 550))
        if r >= 1.03:
            body.append(spins(at(1), y, at(r) - at(1), high))
        elif r <= .97:
            body.append(plain(at(r), y, at(1) - at(r), high))
        else:
            body.append(f'<path d="M{at(1) - 9:.1f} {y + high / 2}l9 -9l9 9l-9 9z"/>')
        body.append(text(max(at(r), at(1)) + 14, y + 26, f'{r:.1f}×' if r < 9.95 else f'{r:.0f}×', 26, 750))
        body += [text(1040, y + 26, a, 21, 450, 'end'), text(1160, y + 26, b, 21, 700, 'end')]
    body += [line(40, bottom + 20, 1160, bottom + 20, '#c4c4c4'), spins(40, bottom + 42, 60, 24), text(112, bottom + 62, 'Onsager is faster', 20),
             plain(292, bottom + 42, 60, 24), text(364, bottom + 62, 'Onyx is faster', 20),
             text(1160, bottom + 62, f'Fast core. Onyx: its best of {n1} runs; Onsager: the median of {n2}', 20, 450, 'end')]
    svg('speed.svg', bottom + 92, 'Times as fast as the kernel of Onyx',
        '; '.join(f'{w}: {r:.2f} times, {a} with Onyx, {b} with Onsager' for r, w, a, b in rows), body)
    print(f'runs: {n1} with Onyx, {n2} with Onsager')


def start():
    """start.txt: a line for each number, 'onyx|onsager start|disk|memory value', in seconds and bytes."""
    got = {}
    for l in open(f'{RESULTS}/start.txt'):
        if l.strip() and l[0] != '#':
            k, t, v = l.split()[:3]
            got.setdefault((k, t), []).append(float(v))
    v = {k: statistics.median(x) for k, x in got.items()}
    body = [text(40, 70, 'Smaller, and up sooner', 42, 750)]
    blocks = [('start', 'To the first program', lambda s: f'{s:.1f} s'), ('disk', 'On the disk', lambda s: f'{s / 1e6:.0f} MB'), ('memory', 'In memory', lambda s: f'{s / 1e6:.0f} MB')]
    for i, (t, words, say) in enumerate(blocks):
        a, b, x, w = v['onyx', t], v['onsager', t], 40 + i * 386, 348
        body += [text(x, 132, words, 24, 550), text(x - 3, 212, f'{a / b:.1f}×', 72, 800), text(x + 176, 212, 'sooner' if t == 'start' else 'smaller', 26, 450),
                 plain(x, 240, w, 36), text(x + w - 12, 266, say(a), 23, 650, 'end'), text(x + 12, 266, 'Onyx 4.19', 21, 450),
                 spins(x, 290, w * b / a, 36), text(x + w * b / a + 12, 316, say(b), 23, 650)]
        if i:
            body.append(line(x - 19, 110, x - 19, 326, '#c4c4c4'))
    body += [spins(40, 352, 60, 24), text(112, 372, 'Onsager 7.4', 20), text(1160, 372, 'Onsager still lacks the drivers of Wi-Fi, Bluetooth, sound and front light', 20, 450, 'end')]
    svg('start.svg', 402, 'Start and size of the two kernels', '; '.join(f"{w}: {say(v['onyx', t])} with Onyx, {say(v['onsager', t])} with Onsager" for t, w, say in blocks), body)


if __name__ == '__main__':
    speed()
    start()
