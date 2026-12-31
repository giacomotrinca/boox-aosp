package org.booxaosp.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

/**
 * What the lock screen can show: the sky of the home page, or a drawing of the whole page made from another model of
 * physics, in the 16 grays of the panel. They are computed on the PC (tools/drawings), upright, 1650 by 2200.
 */
final class Drawings {
    static final String SKY = "sky"; // the one of the home page, which goes on by itself
    static final String TURN = "turn"; // another one each time it goes to sleep

    /** Name kept in the settings, picture, title, what it is. */
    enum Drawing {
        BRANCHES("branches", R.drawable.lock_branches, R.string.lock_branches, R.string.lock_branches_about),
        ISLANDS("islands", R.drawable.lock_islands, R.string.lock_islands, R.string.lock_islands_about),
        SIXTEEN("sixteen", R.drawable.lock_sixteen, R.string.lock_sixteen, R.string.lock_sixteen_about),
        SILK("silk", R.drawable.lock_silk, R.string.lock_silk, R.string.lock_silk_about),
        BLOCKS("blocks", R.drawable.lock_blocks, R.string.lock_blocks, R.string.lock_blocks_about),
        RINGS("rings", R.drawable.lock_rings, R.string.lock_rings, R.string.lock_rings_about),
        SWALLOWS("swallows", R.drawable.lock_swallows, R.string.lock_swallows, R.string.lock_swallows_about),
        BUTTERFLY("butterfly", R.drawable.lock_butterfly, R.string.lock_butterfly, R.string.lock_butterfly_about),
        VEIL("veil", R.drawable.lock_veil, R.string.lock_veil, R.string.lock_veil_about),
        FROST("frost", R.drawable.lock_frost, R.string.lock_frost, R.string.lock_frost_about),
        SPIRALS("spirals", R.drawable.lock_spirals, R.string.lock_spirals, R.string.lock_spirals_about),
        ROSETTE("rosette", R.drawable.lock_rosette, R.string.lock_rosette, R.string.lock_rosette_about),
        WAVES("waves", R.drawable.lock_waves, R.string.lock_waves, R.string.lock_waves_about),
        CORAL("coral", R.drawable.lock_coral, R.string.lock_coral, R.string.lock_coral_about);

        final String key;
        final int picture;
        final int title;
        final int about;

        Drawing(String key, int picture, int title, int about) {
            this.key = key;
            this.picture = picture;
            this.title = title;
            this.about = about;
        }
    }

    private static Drawing sShown;
    private static Bitmap sPicture;

    private static SharedPreferences kept(Context c) {
        return c.getSharedPreferences("lock", Context.MODE_PRIVATE);
    }

    static String chosen(Context c) {
        return kept(c).getString("drawing", SKY);
    }

    static void choose(Context c, String key) {
        kept(c).edit().putString("drawing", key).apply();
    }

    /** Before going to sleep: reads the picture to show, or none if it is the sky. */
    static synchronized void prepare(Context c) {
        String key = chosen(c);
        Drawing now = null;
        if (TURN.equals(key)) { // the sky is one of them
            int next = (kept(c).getInt("turn", -1) + 1) % (Drawing.values().length + 1);
            kept(c).edit().putInt("turn", next).apply();
            if (next < Drawing.values().length) now = Drawing.values()[next];
        } else {
            for (Drawing d : Drawing.values()) if (d.key.equals(key)) now = d;
        }
        if (now == sShown) return;
        sPicture = now == null ? null : read(c, now, 1);
        sShown = sPicture == null ? null : now;
    }

    /** The picture of the whole page, or null for the sky. */
    static synchronized Bitmap shown() {
        return sPicture;
    }

    static Bitmap read(Context c, Drawing d, int smaller) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        o.inScaled = false;
        o.inSampleSize = smaller;
        return BitmapFactory.decodeResource(c.getResources(), d.picture, o);
    }

    private Drawings() {}
}
