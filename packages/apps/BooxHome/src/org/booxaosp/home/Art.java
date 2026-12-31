package org.booxaosp.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.Settings;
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
 * The picture of the system: the spins of an Ising model at the critical point, behind the clock of the home page and of
 * the lock screen, and on the panel asleep. It is made ahead, while the tablet is awake, at most
 * once an hour. The spins go on from where they were; after a restart, from the last frame of the boot animation, so
 * that the animation becomes the page.
 */
final class Art {
    private static final long FRESH_MS = 60 * 60 * 1000;
    private static final String SKY = "sky";
    private static final String SKY_WIDE = "sky-wide";
    private static final int CELL = 3; // pixels of a spin of the sky
    private static final int EXPOSURE = 6; // sweeps seen together
    private static final int WHITE = 140; // black spins are darker than this, the washes around them are not
    private static final String BOOT_FRAME = "/product/media/bootanimation-last.png"; // drawn as sky() does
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
        for (String name : new String[] {SKY, SKY_WIDE}) if (!file(c, name, ".png").exists()) return true;
        return false;
    }

    /** Its top left corner is that of the screen. */
    static synchronized Bitmap sky(Context c, boolean wide) {
        if (!wide && restarted(c)) {
            Bitmap first = bootSky(c);
            if (first != null) {
                WORK.execute(() -> keepBootSky(c.getApplicationContext(), first));
                sWide = false;
                return sSky = first;
            }
        }
        if (sSky == null || sWide != wide) sSky = read(c, wide ? SKY_WIDE : SKY);
        sWide = wide;
        return sSky;
    }

    private static int boots(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    /** Whether the sky is still the one of before the restart. */
    private static boolean restarted(Context c) {
        return c.getSharedPreferences("art", Context.MODE_PRIVATE).getInt("boot", -1) != boots(c);
    }

    /** The part of the last frame of the boot animation that is the sky, or null if the image has none for this panel. */
    private static Bitmap bootSky(Context c) {
        DisplayMetrics m = new DisplayMetrics();
        c.getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(m);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        o.inScaled = false;
        Bitmap frame = BitmapFactory.decodeFile(BOOT_FRAME, o);
        int h = Math.round(HomeActivity.SKY_DP * m.density);
        if (frame == null || frame.getWidth() != Math.min(m.widthPixels, m.heightPixels) || frame.getHeight() < h) return null;
        return Bitmap.createBitmap(frame, 0, 0, frame.getWidth(), h);
    }

    /** From here on the sky moves from that frame. The spins are read back from the middle of their dots. */
    private static void keepBootSky(Context c, Bitmap sky) {
        int sw = (sky.getWidth() + CELL - 1) / CELL;
        int sh = (sky.getHeight() + CELL - 1) / CELL;
        byte[] spins = new byte[sw * sh];
        int[] line = new int[sky.getWidth()];
        for (int y = 0; y < sh; y++) {
            sky.getPixels(line, 0, line.length, 0, Math.min(sky.getHeight() - 1, y * CELL + CELL / 2), line.length, 1);
            for (int x = 0; x < sw; x++) {
                spins[y * sw + x] = (byte) ((line[Math.min(line.length - 1, x * CELL + CELL / 2)] & 0xff) < WHITE ? 0 : 1);
            }
        }
        try {
            write(c, SKY, sky);
            Files.write(file(c, SKY, ".spins").toPath(), spins);
            c.getSharedPreferences("art", Context.MODE_PRIVATE).edit().putInt("boot", boots(c)).apply();
        } catch (IOException e) {
            Log.w("Art", "The sky of the boot is not kept", e);
        }
    }

    private static void make(Context c) throws IOException {
        long age = System.currentTimeMillis() - file(c, SKY_WIDE, ".png").lastModified(); // the last one made
        if (!missing(c) && age >= 0 && age < FRESH_MS) return;
        for (String old : new String[] {"walls", "clock", "clock-wide", "relief", "relief-wide"}) {
            file(c, old, ".png").delete();
            file(c, old, ".spins").delete();
        }
        DisplayMetrics m = new DisplayMetrics();
        c.getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(m);
        int w = Math.min(m.widthPixels, m.heightPixels);

        // Behind the clock: across the page when the tablet is upright, down its left side otherwise
        long kept = System.currentTimeMillis() - file(c, SKY, ".png").lastModified();
        if (kept < 0 || kept >= FRESH_MS) sky(c, SKY, w, Math.round(HomeActivity.SKY_DP * m.density), m.density / CELL, false);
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
        sky.sweeps(Ising.CRITICAL, 150 - EXPOSURE, field);
        float[] seen = new float[sky.s.length];
        for (int n = 0; n < EXPOSURE; n++) {
            sky.sweeps(Ising.CRITICAL, 1, field);
            for (int i = 0; i < seen.length; i++) seen[i] += sky.s[i] / (float) EXPOSURE;
        }
        save(c, name, sky.washes(seen, w, h, CELL), w, h);
        Files.write(file(c, name, ".spins").toPath(), sky.s);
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

    private static void save(Context c, String name, byte[] picture, int w, int h) throws IOException {
        int[] line = new int[w];
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) line[x] = 0xff000000 | Relief.gray(((picture[y * w + x] & 0xff) * 15 + 127) / 255) * 0x010101;
            b.setPixels(line, 0, w, 0, y, w, 1);
        }
        write(c, name, b);
        b.recycle();
    }

    private static void write(Context c, String name, Bitmap b) throws IOException {
        File next = file(c, name, ".new"); // never half a picture, whatever happens meanwhile
        try (FileOutputStream out = new FileOutputStream(next)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        if (!next.renameTo(file(c, name, ".png"))) throw new IOException("Cannot write " + name);
    }

    private Art() {}
}
