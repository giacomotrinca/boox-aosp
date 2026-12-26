package org.booxaosp.home;

import android.content.Intent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class LightTile extends TileService {
    @Override
    public void onStartListening() {
        getQsTile().setState(Tile.STATE_ACTIVE);
        getQsTile().updateTile();
    }

    @Override
    public void onClick() {
        startActivityAndCollapse(new Intent(this, LightActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
