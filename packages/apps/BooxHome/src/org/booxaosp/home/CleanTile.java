package org.booxaosp.home;

import android.content.Intent;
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
        startActivityAndCollapse(new Intent(this, CleanActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
