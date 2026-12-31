package org.booxaosp.home;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import android.os.PowerManager;
import android.util.Log;

/**
 * Wi-Fi and Bluetooth sleep with the tablet when it is locked with the key, not when it goes off by itself: left on,
 * what passes on the network wakes the processor every 15 seconds, all night. What was on comes back when somebody wakes the tablet up; what was off stays off.
 */
final class Radio {
    private static final String WIFI = "wifi_back";
    private static final String BLUETOOTH = "bluetooth_back";

    /** Whether the screen is going off because of the key. */
    static boolean byKey(Context c) {
        try { // hidden method: 4 is the power key, 6 the sleep key
            int why = (int) PowerManager.class.getMethod("getLastSleepReason").invoke(c.getSystemService(PowerManager.class));
            return why == 4 || why == 6;
        } catch (ReflectiveOperationException e) {
            Log.w("BooxHome", e);
            return false;
        }
    }

    static void sleep(Context c) {
        int w = wifi(c).getWifiState();
        if (w == WifiManager.WIFI_STATE_ENABLED || w == WifiManager.WIFI_STATE_ENABLING) {
            off(c, WIFI, () -> wifi(c).setWifiEnabled(false));
        }
        BluetoothAdapter b = BluetoothAdapter.getDefaultAdapter();
        int s = b == null ? BluetoothAdapter.STATE_OFF : b.getState();
        if (s == BluetoothAdapter.STATE_ON || s == BluetoothAdapter.STATE_TURNING_ON) off(c, BLUETOOTH, b::disable);
    }

    static void wake(Context c) {
        if (!c.getSystemService(PowerManager.class).isInteractive()) return;
        on(c, WIFI, () -> wifi(c).setWifiEnabled(true));
        BluetoothAdapter b = BluetoothAdapter.getDefaultAdapter();
        if (b != null) on(c, BLUETOOTH, b::enable);
    }

    private interface Switch {
        boolean turn();
    }

    private static void off(Context c, String key, Switch s) {
        prefs(c).edit().putBoolean(key, true).commit(); // written first: the battery may end while asleep
        if (!done(key, s)) prefs(c).edit().remove(key).apply();
    }

    private static void on(Context c, String key, Switch s) {
        if (prefs(c).getBoolean(key, false) && done(key, s)) prefs(c).edit().remove(key).apply();
    }

    /** Sleep and waking never stop because of a radio. */
    private static boolean done(String key, Switch s) {
        try {
            if (s.turn()) return true;
        } catch (RuntimeException e) {
            Log.w("BooxHome", key, e);
        }
        Log.w("BooxHome", key + ": not switched");
        return false;
    }

    private static WifiManager wifi(Context c) {
        return c.getSystemService(WifiManager.class);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("radio", Context.MODE_PRIVATE);
    }
}
