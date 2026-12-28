package org.booxaosp.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The pictures of the Ising model: the walls between its domains for the lock screen, its spins at the critical
 * point behind the clock of the home. They are made ahead, while the tablet is awake, and each goes on from the one before.
 */
final class Art {
    private static final String WALLS = "walls";
    private static final String CLOCK = "clock"; // the same walls, with room for the time
    private static final String CLOCK_WIDE = "clock-wide";
    private static final String SKY = "sky";
    private static final String SKY_WIDE = "sky-wide";
    private static final int CELL = 3; // pixels of a spin of the sky
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        r.run();
    }, "Art"));
    private static Bitmap sSky;
    private static boolean sWide;

    /** Makes the next pictures, after a while: whoever has just picked up the tablet comes first. */
    static void next(Context c, long delay) {
        Context app = c.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(() -> WORK.execute(() -> {
            try {
                make(app);
            } catch (IOException | RuntimeException e) {
                Log.w("Art", "No new picture", e);
            }
        }), delay);
    }

    static boolean missing(Context c) {
        return !file(c, WALLS, ".png").exists() || !file(c, SKY, ".png").exists()
                || !file(c, SKY_WIDE, ".png").exists() || !file(c, CLOCK, ".png").exists()
                || !file(c, CLOCK_WIDE, ".png").exists();
    }

    /** As tall as the tablet held upright, or null if it has not been made yet. */
    static Bitmap walls(Context c) {
        return read(c, WALLS);
    }

    /** The same picture, with the corner where the time goes left white; to be turned like the other one if wide. */
    static Bitmap clock(Context c, boolean wide) {
        return read(c, wide ? CLOCK_WIDE : CLOCK);
    }

    /** Its top left corner is that of the screen. */
    static synchronized Bitmap sky(Context c, boolean wide) {
        if (sSky == null || sWide != wide) sSky = read(c, wide ? SKY_WIDE : SKY);
        sWide = wide;
        return sSky;
    }

    private static void make(Context c) throws IOException {
        DisplayMetrics m = new DisplayMetrics();
        c.getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(m);
        int w = Math.min(m.widthPixels, m.heightPixels);
        int h = Math.max(m.widthPixels, m.heightPixels);

        int lw = w / 8;
        int lh = h / 8;
        double warm = Ising.CRITICAL * 1.012; // domains of all sizes, but smaller than the page
        Ising walls = load(c, WALLS, lw, lh);
        if (walls == null) {
            walls = new Ising(lw, lh, System.nanoTime());
            walls.clusters(warm, 150);
        } else {
            walls.sweeps(warm, 150, null);
        }
        int right = Math.round(LockScreen.CLOCK_RIGHT_DP * m.density);
        int bottom = Math.round(LockScreen.CLOCK_BOTTOM_DP * m.density);
        byte[] asleep = walls.walls(w, h, 22, 2.2f, 0, 0, false);
        byte[] awake = walls.walls(w, h, 22, 2.2f, right, bottom, false);
        byte[] wide = walls.walls(w, h, 22, 2.2f, right, bottom, true);
        save(c, WALLS, walls, asleep, w, h); // one after the other: they are one picture
        save(c, CLOCK, walls, awake, w, h);
        save(c, CLOCK_WIDE, walls, wide, w, h);

        // Behind the clock: across the page when the tablet is upright, down its left side otherwise
        sky(c, SKY, w, Math.round(HomeActivity.SKY_DP * m.density), m.density / CELL, false);
        sky(c, SKY_WIDE, Math.round(HomeActivity.SKY_WIDE_DP * m.density), w, m.density / CELL, true);
        synchronized (Art.class) {
            sSky = null;
        }
    }

    private static void sky(Context c, String name, int w, int h, float dp, boolean wide) throws IOException {
        int sw = (w + CELL - 1) / CELL;
        int sh = (h + CELL - 1) / CELL;
        byte[] field = Ising.clearing(sw, sh, Math.round(760 * dp), Math.round(540 * dp), Math.round(45 * dp),
                Math.round(130 * dp), wide, System.currentTimeMillis() / 4e7);
        Ising sky = load(c, name, sw, sh);
        if (sky == null) {
            sky = new Ising(sw, sh, System.nanoTime());
            sky.clusters(Ising.CRITICAL, 60);
        }
        sky.sweeps(Ising.CRITICAL, 150, field);
        save(c, name, sky, sky.spins(w, h, CELL, 2), w, h);
    }

    private static File file(Context c, String name, String type) {
        return new File(c.getFilesDir(), name + type);
    }

    private static Bitmap read(Context c, String name) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        o.inScaled = false;
        return BitmapFactory.decodeFile(file(c, name, ".png").getPath(), o);
    }

    private static Ising load(Context c, String name, int w, int h) throws IOException {
        File f = file(c, name, ".spins");
        return f.length() == (long) w * h ? new Ising(w, h, Files.readAllBytes(f.toPath()), System.nanoTime()) : null;
    }

    private static void save(Context c, String name, Ising model, byte[] picture, int w, int h) throws IOException {
        int[] line = new int[w];
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) line[x] = 0xff000000 | (picture[y * w + x] & 0xff) * 0x010101;
            b.setPixels(line, 0, w, 0, y, w, 1);
        }
        File next = file(c, name, ".new"); // never half a picture, whatever happens meanwhile
        try (FileOutputStream out = new FileOutputStream(next)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        b.recycle();
        if (!next.renameTo(file(c, name, ".png"))) throw new IOException("Cannot write " + name);
        Files.write(file(c, name, ".spins").toPath(), model.s);
    }

    private Art() {}
}
