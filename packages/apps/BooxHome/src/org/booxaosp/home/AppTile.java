package org.booxaosp.home;

import android.content.Intent;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/** A tile that opens another of our applications, which may have been removed. */
abstract class AppTile extends TileService {
    abstract Intent target();

    @Override
    public void onClick() {
        Intent i = target().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (i.resolveActivity(getPackageManager()) != null) startActivityAndCollapse(i);
        else Toast.makeText(this, R.string.app_missing, Toast.LENGTH_LONG).show();
    }
}
