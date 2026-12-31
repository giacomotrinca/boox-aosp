package org.booxaosp.home;

import android.content.Intent;

/** A new notebook, ready to write in. */
public class NoteTile extends AppTile {
    @Override
    Intent target() {
        return Last.newNote();
    }
}
