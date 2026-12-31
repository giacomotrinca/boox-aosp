package org.booxaosp.home;

import android.content.Intent;

import java.io.File;
import java.util.List;

/** Back to the last book read, or to the library if there is none. */
public class BookTile extends AppTile {
    @Override
    Intent target() {
        List<File> last = Books.recent(this, 1);
        return last.isEmpty() ? Last.library() : Books.open(last.get(0));
    }
}
