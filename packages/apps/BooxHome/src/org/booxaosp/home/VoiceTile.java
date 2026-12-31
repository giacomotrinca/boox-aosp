package org.booxaosp.home;

import android.content.Intent;

/** The app that writes down what is said. */
public class VoiceTile extends AppTile {
    @Override
    Intent target() {
        return new Intent(Intent.ACTION_MAIN).setClassName("org.booxaosp.voice", "org.booxaosp.voice.MainActivity");
    }
}
