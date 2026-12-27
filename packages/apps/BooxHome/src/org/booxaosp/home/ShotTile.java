package org.booxaosp.home;

import android.app.Instrumentation;
import android.content.Intent;
import android.service.quicksettings.TileService;
import android.view.KeyEvent;

/** A picture of the screen without the shade: the key for it, as on a keyboard. */
public class ShotTile extends TileService {
    private static final long CLOSED_MS = 900; // the shade is gone from the panel

    @Override
    public void onClick() {
        sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));
        new Thread(() -> {
            try {
                Thread.sleep(CLOSED_MS);
            } catch (InterruptedException e) {
                return;
            }
            new Instrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_SYSRQ);
        }).start();
    }
}
