package org.booxaosp.home;

import android.content.Context;
import android.provider.Settings;
import android.view.Surface;

/**
 * Front light: 0..32 for level and warmth. The app only writes the settings; system_server
 * (EinkFrontLight) brings them to the hardware.
 */
final class Light {
    static final int MAX = 32;
    static final String WARMTH = "eink_warmth"; // 0 = cold, 32 = warm
    private static final int MIN_SETTING = 10; // config_screenBrightnessSettingMinimum

    static int level(Context c) {
        int v = Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 102);
        return clamp(Math.round((v - MIN_SETTING) * MAX / (float) (255 - MIN_SETTING)));
    }

    static void setLevel(Context c, int level) {
        Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS,
                MIN_SETTING + Math.round(clamp(level) * (255 - MIN_SETTING) / (float) MAX));
    }

    static int warmth(Context c) {
        return clamp(Settings.Global.getInt(c.getContentResolver(), WARMTH, MAX / 2));
    }

    static void setWarmth(Context c, int warmth) {
        Settings.Global.putInt(c.getContentResolver(), WARMTH, clamp(warmth));
    }

    /** The tablet has no motion sensor: one rotates it by hand.
     *  On its side the key under the screen is on the right, as the cover wants. */
    static void rotate(Context c) {
        int now = Settings.System.getInt(c.getContentResolver(), Settings.System.USER_ROTATION, 0);
        Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
        Settings.System.putInt(c.getContentResolver(), Settings.System.USER_ROTATION,
                now == Surface.ROTATION_0 ? Surface.ROTATION_90 : Surface.ROTATION_0);
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(MAX, v));
    }

    private Light() {}
}
