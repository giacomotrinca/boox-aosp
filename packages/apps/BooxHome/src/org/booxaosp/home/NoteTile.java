package org.booxaosp.home;

import android.content.Intent;
import android.service.quicksettings.TileService;

/** A new note, ready to write in. */
public class NoteTile extends TileService {
    @Override
    public void onClick() {
        startActivityAndCollapse(new Intent("com.onyx.intent.action.QUICK_NOTE").setPackage("com.onyx.android.note")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
