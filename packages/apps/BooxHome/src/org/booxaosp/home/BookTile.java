package org.booxaosp.home;

import android.content.Intent;
import android.service.quicksettings.TileService;

import java.io.File;
import java.util.List;

/** Back to the last book read, or to the library if there is none. */
public class BookTile extends TileService {
    @Override
    public void onClick() {
        List<File> last = Books.recent(this, 1);
        Intent i = last.isEmpty() ? new Intent(this, HomeActivity.class) : Books.open(this, last.get(0));
        startActivityAndCollapse(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
