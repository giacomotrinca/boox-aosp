package org.booxaosp.home;

import java.util.Random;

/**
 * The Ising model on a square lattice: spins that are up or down, like the dots of an e-ink panel.
 * Plain Java, no Android: the pictures come out as one byte per pixel, 0 = black, -1 = white.
 */
final class Ising {
    static final double CRITICAL = 2 / Math.log(1 + Math.sqrt(2));
    final int w;
    final int h;
    final byte[] s; // 0 or 1
    private final Random mRandom;

    Ising(int w, int h, long seed) {
        this(w, h, new byte[w * h], seed);
        for (int i = 0; i < s.length; i++) s[i] = (byte) (mRandom.nextInt() >>> 31);
    }

    Ising(int w, int h, byte[] spins, long seed) {
        this.w = w;
        this.h = h;
        s = spins;
        mRandom = new Random(seed);
    }

    /** Swendsen-Wang: whole clusters turn at once, so that a few steps reach equilibrium. */
    void clusters(double t, int steps) {
        int bond = (int) ((1 - Math.exp(-2 / t)) * (1 << 30));
        int[] up = new int[s.length];
        byte[] turn = new byte[s.length];
        for (int n = 0; n < steps && !Thread.interrupted(); n++) {
            for (int i = 0; i < up.length; i++) up[i] = i;
            for (int y = 0, i = 0; y < h; y++) {
                for (int x = 0; x < w; x++, i++) {
                    if (x + 1 < w && s[i] == s[i + 1] && mRandom.nextInt() >>> 2 < bond) join(up, i, i + 1);
                    if (y + 1 < h && s[i] == s[i + w] && mRandom.nextInt() >>> 2 < bond) join(up, i, i + w);
                }
            }
            for (int i = 0; i < turn.length; i++) turn[i] = (byte) (mRandom.nextInt() >>> 31);
            for (int i = 0; i < up.length; i++) s[i] = turn[root(up, i)];
        }
    }

    /**
     * Heat bath, one spin at a time: the system goes on from where it was. The field, if any, is in
     * steps of 1/40, up to 3; positive = towards white.
     */
    void sweeps(double t, int n, byte[] field) {
        final int most = 120;
        final int wide = 2 * most + 1;
        int[] odds = new int[5 * wide];
        for (int up = 0; up <= 4; up++) {
            for (int f = -most; f <= most; f++) {
                odds[up * wide + f + most] = (int) ((1 << 30) / (1 + Math.exp(-2 * (2 * up - 4 + f / 40.0) / t)));
            }
        }
        for (int k = 0; k < n && !Thread.interrupted(); k++) {
            for (int odd = 0; odd < 2; odd++) {
                for (int y = 0; y < h; y++) {
                    for (int x = (y + odd) & 1, i = y * w + x; x < w; x += 2, i += 2) {
                        // The edges are mirrors: no side is special
                        int up = s[x > 0 ? i - 1 : i + 1] + s[x + 1 < w ? i + 1 : i - 1]
                                + s[y > 0 ? i - w : i + w] + s[y + 1 < h ? i + w : i - w];
                        int f = (field == null ? 0 : field[i]) + most;
                        s[i] = (byte) (mRandom.nextInt() >>> 2 < odds[up * wide + f] ? 1 : 0);
                    }
                }
            }
        }
    }

    private static int root(int[] up, int i) {
        while (up[i] != i) i = up[i] = up[up[i]];
        return i;
    }

    private static void join(int[] up, int a, int b) {
        a = root(up, a);
        b = root(up, b);
        if (a < b) up[b] = a;
        else up[a] = b;
    }

    /** The spins themselves, with the walls rounded; the lattice is stretched over the picture. */
    byte[] spins(int pw, int ph, float cell, int blur) {
        float[] z = stretch(s, w, h, pw, ph, cell);
        blur(z, pw, ph, blur);
        byte[] out = new byte[pw * ph];
        for (int i = 0; i < out.length; i++) out[i] = level((z[i] - 0.5f) * 9 + 0.5f);
        return out;
    }

    /**
     * Lines at equal distance from the walls: white ones in the black, black ones in the white.
     * @param right how far, in pixels, a corner is left to the white for something to be written in it: there the
     *     lines get thinner and thinner, then end. Its shore follows the domains it meets. 0: no such corner
     * @param across the corner is the one that comes to the top left when the picture is turned clockwise
     */
    byte[] walls(int pw, int ph, float gap, float thick, int right, int bottom, boolean across) {
        int qw = (pw + 1) / 2; // the walls are smooth: half the size is enough to find the distances
        int qh = (ph + 1) / 2;
        float[] z = stretch(s, w, h, qw, qh, Math.max(qw / (float) w, qh / (float) h));
        float[] shore = right > 0 ? shore(z, qw, qh, right / 2, bottom / 2, across) : null;
        blur(z, qw, qh, 7);
        boolean[] in = new boolean[z.length];
        for (int i = 0; i < in.length; i++) in[i] = z[i] > 0.5f || shore != null && shore[i] < 0;
        if (shore != null) { // no sharp corners where the two whites meet
            for (int i = 0; i < in.length; i++) z[i] = in[i] ? 1 : 0;
            blur(z, qw, qh, 5);
            for (int i = 0; i < in.length; i++) in[i] = z[i] > 0.5f;
        }
        fill(in, qw, qh, 1250);
        float[] d = distance(in, qw, qh);
        float[] e = distance(not(in), qw, qh);
        for (int i = 0; i < d.length; i++) d[i] = in[i] ? d[i] : -e[i];
        blur(d, qw, qh, 2);
        byte[] out = new byte[pw * ph];
        for (int y = 0; y < ph; y++) {
            float fy = Math.min(y / 2f, qh - 1.001f);
            int j = (int) fy;
            fy -= j;
            for (int x = 0; x < pw; x++) {
                float fx = Math.min(x / 2f, qw - 1.001f);
                int i = j * qw + (int) fx;
                fx -= (int) fx;
                float v = (d[i] * (1 - fx) + d[i + 1] * fx) * (1 - fy) + (d[i + qw] * (1 - fx) + d[i + qw + 1] * fx) * fy;
                float a = Math.abs(v) * 2;
                float t = shore == null || v < 0 ? thick : thick * level01(shore[i] / 25 + 1.24f);
                float line = 1 - (1 - level01(Math.abs((a + gap / 2) % gap - gap / 2) - t / 2 + 0.5f)) * Math.min(t, 1);
                out[y * pw + x] = level(v > 0 ? line : a < gap / 2 ? 0 : 1 - line);
            }
        }
        return out;
    }

    /** Distance from the edge of the corner to be left white, less than 0 inside; it gives way to the black by up to 50. */
    private static float[] shore(float[] z, int w, int h, int right, int bottom, boolean across) {
        float[] d = z.clone();
        blur(d, w, h, 22);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float a = (across ? h - 1 - y : x) - right;
                float b = (across ? x : y) - bottom;
                float out = a < 0 && b < 0 ? Math.max(a, b) : (float) Math.hypot(Math.max(a, 0), Math.max(b, 0));
                d[y * w + x] = out - 140 * (d[y * w + x] - 0.35f);
            }
        }
        return d;
    }

    private static float level01(float v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    private static byte level(float v) {
        return (byte) Math.round(level01(v) * 255);
    }

    private static boolean[] not(boolean[] a) {
        boolean[] b = new boolean[a.length];
        for (int i = 0; i < a.length; i++) b[i] = !a[i];
        return b;
    }

    private static float[] stretch(byte[] s, int w, int h, int pw, int ph, float cell) {
        float[] z = new float[pw * ph];
        for (int y = 0; y < ph; y++) {
            float v = Math.max(0, Math.min(h - 1.001f, (y + 0.5f) / cell - 0.5f));
            int j = (int) v;
            v -= j;
            for (int x = 0; x < pw; x++) {
                float u = Math.max(0, Math.min(w - 1.001f, (x + 0.5f) / cell - 0.5f));
                int i = j * w + (int) u;
                u -= (int) u;
                z[y * pw + x] = (s[i] * (1 - u) + s[i + 1] * u) * (1 - v) + (s[i + w] * (1 - u) + s[i + w + 1] * u) * v;
            }
        }
        return z;
    }

    /** Three passes of a box, which is nearly a Gaussian. */
    private static void blur(float[] z, int w, int h, int r) {
        float[] line = new float[Math.max(w, h)];
        for (int pass = 0; pass < 3; pass++) {
            for (int y = 0; y < h; y++) box(z, y * w, 1, w, r, line);
            for (int x = 0; x < w; x++) box(z, x, w, h, r, line);
        }
    }

    private static void box(float[] z, int from, int step, int n, int r, float[] line) {
        for (int i = 0; i < n; i++) line[i] = z[from + i * step];
        float sum = 0;
        for (int i = -r; i <= r; i++) sum += line[Math.max(0, Math.min(n - 1, i))];
        for (int i = 0; i < n; i++) {
            z[from + i * step] = sum / (2 * r + 1);
            sum += line[Math.min(n - 1, i + r + 1)] - line[Math.max(0, i - r)];
        }
    }

    /** Islands smaller than this take the colour around them. */
    private static void fill(boolean[] in, int w, int h, int least) {
        int[] up = new int[in.length];
        for (int i = 0; i < up.length; i++) up[i] = i;
        for (int y = 0, i = 0; y < h; y++) {
            for (int x = 0; x < w; x++, i++) {
                if (x + 1 < w && in[i] == in[i + 1]) join(up, i, i + 1);
                if (y + 1 < h && in[i] == in[i + w]) join(up, i, i + w);
            }
        }
        int[] size = new int[in.length];
        for (int i = 0; i < up.length; i++) size[root(up, i)]++;
        for (int i = 0; i < up.length; i++) if (size[root(up, i)] < least) in[i] = !in[i];
    }

    /** Exact distance from the nearest point that is not in (Felzenszwalb and Huttenlocher). */
    private static float[] distance(boolean[] in, int w, int h) {
        float far = 1e9f;
        float[] d = new float[in.length];
        for (int i = 0; i < d.length; i++) d[i] = in[i] ? far : 0;
        int n = Math.max(w, h);
        float[] f = new float[n];
        int[] v = new int[n];
        float[] z = new float[n + 1];
        for (int x = 0; x < w; x++) parabolas(d, x, w, h, f, v, z);
        for (int y = 0; y < h; y++) parabolas(d, y * w, 1, w, f, v, z);
        for (int i = 0; i < d.length; i++) d[i] = (float) Math.sqrt(Math.min(d[i], (float) n * n));
        return d;
    }

    private static void parabolas(float[] d, int from, int step, int n, float[] f, int[] v, float[] z) {
        for (int i = 0; i < n; i++) f[i] = d[from + i * step];
        int k = 0;
        v[0] = 0;
        z[0] = Float.NEGATIVE_INFINITY;
        z[1] = Float.POSITIVE_INFINITY;
        for (int q = 1; q < n; q++) {
            float at = cross(f, v[k], q);
            while (at <= z[k]) at = cross(f, v[--k], q);
            v[++k] = q;
            z[k] = at;
            z[k + 1] = Float.POSITIVE_INFINITY;
        }
        k = 0;
        for (int q = 0; q < n; q++) {
            while (z[k + 1] < q) k++;
            d[from + q * step] = (q - v[k]) * (q - v[k]) + f[v[k]];
        }
    }

    private static float cross(float[] f, int a, int q) {
        return (f[q] - f[a] + (float) (q * q - a * a)) / (2f * (q - a));
    }

    /**
     * The field that keeps the page white where it is written: in the top left corner, as far as right and bottom;
     * along the status bar; and towards the edges that go on in the page, so that the black ends there in a shore of
     * its own and not in a straight cut. Elsewhere it is black by a hair.
     * @param shore how far, on average, the last rows (or columns, if across) stay white
     * @param time moves the shore slowly, one turn of its longest wave every 2 pi
     */
    static byte[] clearing(int w, int h, int right, int bottom, int bar, int shore, boolean across,
            double time) {
        byte[] f = new byte[w * h];
        // As the waves of a surface at rest: the longer, the higher
        double[] edge = new double[across ? h : w];
        for (int i = 0; i < edge.length; i++) {
            for (int k = 1; k <= 7; k++) edge[i] += Math.sin(k * 5.1 * i / edge.length + time * (k % 2 == 0 ? -k : k) + 2.4 * k * k) / k;
            edge[i] = shore * Math.max(.25, 1.1 + .75 * edge[i]);
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float a = x / (float) right;
                float b = y / (float) bottom;
                double white = Math.max(Math.exp(-Math.pow(a * a + b * b, 3)), Math.exp(-Math.pow(y / (double) bar, 6)));
                double sea = 1.4 - (across ? (w - x) / edge[y] : (h - y) / edge[x]);
                if (sea > 0) white = Math.max(white, Math.min(1, 2 * sea * sea));
                f[y * w + x] = (byte) Math.round(121 * white - 1);
            }
        }
        return f;
    }
}
