package org.booxaosp.home;

import java.util.Arrays;
import java.util.Random;

/**
 * An energy landscape seen from above, and the walk of a simulated annealing that ends in one of its valleys.
 *
 * Each step of height is one of the grays of the panel, the deeper the darker, so nothing is made of dots. The lines
 * between them are lit from the top left, as in the maps of Tanaka: black where the ground turns away from the light,
 * white where it faces it. Plain Java, no Android: the picture comes out as one byte per pixel, 0 = black.
 */
final class Relief {
    private static final int HIGH = 15;
    private static final int LOW = 2;

    final int w;
    final int h;
    private final int gw;
    private final int gh;
    /** The height at every other pixel: 1 is the plateau, 0 the lowest point. */
    private final float[] z;
    private final Random random;
    /** The steps of the walk, x and y in pixels. */
    float[] walk = new float[0];

    /**
     * @param right how far the plateau reaches from the top left corner, where the time is written; same for bottom
     */
    Relief(int w, int h, int right, int bottom, long seed) {
        this.w = w;
        this.h = h;
        gw = w / 2 + 2;
        gh = h / 2 + 2;
        random = new Random(seed);
        z = new float[gw * gh];
        ground(right, bottom);
        anneal();
    }

    private void ground(int right, int bottom) {
        float[][] slopes = new float[5][];
        for (int o = 0; o < slopes.length; o++) {
            slopes[o] = new float[64 * 64 * 2];
            for (int i = 0; i < slopes[o].length; i += 2) {
                double a = random.nextDouble() * 2 * Math.PI;
                slopes[o][i] = (float) Math.cos(a);
                slopes[o][i + 1] = (float) Math.sin(a);
            }
        }
        float least = Float.MAX_VALUE;
        for (int y = 0, i = 0; y < gh; y++) {
            for (int x = 0; x < gw; x++, i++) {
                float px = x * 2f;
                float py = y * 2f;
                // The large shapes bend the small ones: without this the hills are all round
                float bend = noise(slopes[4], px / 610 + 7, py / 610 + 3);
                float n = noise(slopes[0], px / 760 + bend * .55f, py / 760 - bend * .4f)
                        + .52f * noise(slopes[1], px / 370 + bend * .7f, py / 370 + bend * .5f)
                        + .2f * noise(slopes[2], px / 178 + bend, py / 178)
                        + .055f * noise(slopes[3], px / 84, py / 84 + bend);
                float a = px / right;
                float b = py / bottom;
                float r = (float) Math.sqrt(a * a * a * a + b * b * b * b);
                float open = smooth((r - .82f) / 1.5f);
                float v = Math.min(0, (n * 1.25f - .3f) * open + (1 - open) * .25f);
                z[i] = v;
                least = Math.min(least, v);
            }
        }
        for (int i = 0; i < z.length; i++) z[i] = 1 - z[i] / least;
    }

    /**
     * A ball that rolls with friction in a noise that cools down (Langevin): it leaves the first valleys, not the last.
     * Of some tries, the one that goes far and ends deep.
     */
    private void anneal() {
        float best = -1;
        for (int k = 0; k < 160; k++) {
            float x = 40 + random.nextInt(gw - 80);
            float y = 40 + random.nextInt(gh - 80);
            float from = z[(int) y * gw + (int) x];
            if (from > .97f || from < .5f) continue;
            float[] p = roll(x, y);
            float ex = p[p.length - 2] / 2;
            float ey = p[p.length - 1] / 2;
            float far = (float) Math.hypot(ex - x, ey - y) / gw;
            float score = Math.min(far, .9f) + 1.6f * (1 - z[(int) ey * gw + (int) ex]) - p.length / 6000f;
            if (score > best) {
                best = score;
                walk = p;
            }
        }
    }

    private float[] roll(float x, float y) {
        float[] p = new float[3000];
        int n = 0;
        float vx = 0;
        float vy = 0;
        double heat = .5;
        for (int k = 0; k < p.length / 2; k++, heat *= .9965) {
            p[n++] = x * 2;
            p[n++] = y * 2;
            int i = (int) y * gw + (int) x;
            vx = (float) (vx * .965f - (z[i + 3] - z[i - 3]) * 3.4f + random.nextGaussian() * heat);
            vy = (float) (vy * .965f - (z[i + 3 * gw] - z[i - 3 * gw]) * 3.4f + random.nextGaussian() * heat);
            if (k > 300 && heat < .1 && Math.hypot(vx, vy) < .12) break;
            if (x + vx < 30 || x + vx > gw - 32) vx = -vx * .5f;
            if (y + vy < 30 || y + vy > gh - 32) vy = -vy * .5f;
            x += vx;
            y += vy;
        }
        return Arrays.copyOf(p, n);
    }

    private static float smooth(float t) {
        t = t < 0 ? 0 : t > 1 ? 1 : t;
        return t * t * (3 - 2 * t);
    }

    /** Gradient noise, about -0.7 to 0.7. */
    private static float noise(float[] slopes, float x, float y) {
        int i = (int) Math.floor(x);
        int j = (int) Math.floor(y);
        float u = x - i;
        float v = y - j;
        float a = dot(slopes, i, j, u, v);
        float b = dot(slopes, i + 1, j, u - 1, v);
        float c = dot(slopes, i, j + 1, u, v - 1);
        float d = dot(slopes, i + 1, j + 1, u - 1, v - 1);
        float su = u * u * u * (u * (u * 6 - 15) + 10);
        float sv = v * v * v * (v * (v * 6 - 15) + 10);
        return (a + (b - a) * su) * (1 - sv) + (c + (d - c) * su) * sv;
    }

    private static float dot(float[] slopes, int i, int j, float u, float v) {
        int k = ((j & 63) * 64 + (i & 63)) * 2;
        return slopes[k] * u + slopes[k + 1] * v;
    }

    /** The value that the panel shows whole as one of its sixteen grays. */
    static int gray(int level) {
        return level <= 0 ? 0 : level >= 15 ? 255 : level * 16 + 4;
    }

    byte[] draw() {
        byte[] out = new byte[w * h];
        int steps = HIGH - LOW;
        for (int y = 0; y < h; y++) {
            int j = y / 2;
            float v = (y & 1) * .5f;
            for (int x = 0; x < w; x++) {
                int i = j * gw + x / 2;
                float u = (x & 1) * .5f;
                float a = z[i];
                float b = z[i + 1];
                float c = z[i + gw];
                float d = z[i + gw + 1];
                float at = ((a + (b - a) * u) * (1 - v) + (c + (d - c) * u) * v) * steps;
                float gx = ((b - a) * (1 - v) + (d - c) * v) * steps / 2;
                float gy = ((c - a) * (1 - u) + (d - b) * u) * steps / 2;
                float g = (float) Math.sqrt(gx * gx + gy * gy);
                float level = LOW + (float) Math.floor(Math.min(at, steps - .001f));
                if (at >= steps - .02f) level = HIGH;
                float tone = level;
                if (g > 1e-5f && at < steps - .02f) {
                    float near = Math.round(at);
                    // Towards the light when the ground goes down to the top left
                    float light = (gx * .6f + gy * .8f) / g;
                    float thick = light > 0 ? .5f + 3.1f * light : .9f + 4.6f * -light;
                    float cover = thick / 2 + .5f - Math.abs(at - near) / g;
                    if (near > 0 && near < steps && cover > 0) tone = level + ((light > 0 ? 15 : 0) - level) * Math.min(1, cover);
                }
                out[y * w + x] = (byte) gray(Math.round(tone));
            }
        }
        for (int i = 0; i + 3 < walk.length; i += 2) segment(out, walk[i], walk[i + 1], walk[i + 2], walk[i + 3], 4.2f, 15);
        for (int i = 0; i + 3 < walk.length; i += 2) segment(out, walk[i], walk[i + 1], walk[i + 2], walk[i + 3], 1.7f, 0);
        float x = walk[walk.length - 2];
        float y = walk[walk.length - 1];
        segment(out, x, y, x, y, 19, 15);
        segment(out, x, y, x, y, 13, 0);
        return out;
    }

    /** A line with round ends. A point, if the ends are the same. */
    private void segment(byte[] out, float ax, float ay, float bx, float by, float r, int level) {
        float dx = bx - ax;
        float dy = by - ay;
        float l = dx * dx + dy * dy;
        for (int y = Math.max(0, (int) (Math.min(ay, by) - r)); y <= Math.min(h - 1, (int) (Math.max(ay, by) + r + 1)); y++) {
            for (int x = Math.max(0, (int) (Math.min(ax, bx) - r)); x <= Math.min(w - 1, (int) (Math.max(ax, bx) + r + 1)); x++) {
                float t = l == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / l));
                float cover = r + .5f - (float) Math.hypot(x - ax - t * dx, y - ay - t * dy);
                if (cover <= 0) continue;
                int i = y * w + x;
                float old = (out[i] & 255) / 17f;
                out[i] = (byte) gray(Math.round(old + (level - old) * Math.min(1, cover)));
            }
        }
    }
}
