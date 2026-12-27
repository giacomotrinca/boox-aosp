package org.booxaosp.home;

import android.content.Intent;
import android.service.quicksettings.TileService;

/** The app that writes down what is said. */
public class VoiceTile extends TileService {
    @Override
    public void onClick() {
        startActivityAndCollapse(new Intent(Intent.ACTION_MAIN).setClassName("org.booxaosp.voice", "org.booxaosp.voice.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
