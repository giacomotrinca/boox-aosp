package org.booxaosp.home;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class RotateTile extends TileService {
    @Override
    public void onStartListening() {
        getQsTile().setState(Tile.STATE_INACTIVE);
        getQsTile().updateTile();
    }

    @Override
    public void onClick() {
        Light.rotate(this);
    }
}
