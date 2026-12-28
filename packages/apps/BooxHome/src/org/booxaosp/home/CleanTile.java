package org.booxaosp.home;

import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Clears the ghosting, whatever app is in front. */
public class CleanTile extends TileService {
    @Override
    public void onStartListening() {
        getQsTile().setState(Tile.STATE_INACTIVE);
        getQsTile().updateTile();
    }

    @Override
    public void onClick() {
        // The shade goes away first, or it is what gets refreshed.
        sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));
        new Handler(Looper.getMainLooper()).postDelayed(() -> Refresh.now(getApplicationContext()), 400);
    }
}
