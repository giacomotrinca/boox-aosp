package org.booxaosp.home;

import android.content.ContentProviderClient;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.os.StrictMode;
import android.text.format.DateUtils;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What was written, read or leafed through last. */
final class Last {
    /** Our app of notebooks, books and comics tells what was open, and gives the covers. */
    static final String CARTA = "org.booxaosp.carta";
    private static final Uri RECENT = Uri.parse("content://" + CARTA + ".recent");

    Bitmap picture;
    /** Of a chapter: the title of the comic. */
    String series;
    String name;
    String detail = "";
    Intent open;
    /** How much was read, from 0 to 1, or less than 0 if it makes no sense. */
    float read = -1;
    private long time;

    /** The last ones, the most recent first. Not for the UI thread: it may have to start the app. */
    static List<Last> all(Context c, int max) {
        List<Last> out = new ArrayList<>();
        // "Unstable": if the app crashes meanwhile, the home screen does not go down with it
        try (ContentProviderClient carta = c.getContentResolver().acquireUnstableContentProviderClient(RECENT);
                Cursor q = carta == null ? null : carta.query(RECENT.buildUpon().appendQueryParameter("limit", "" + max).build(), null, null, null, null)) {
            while (q != null && q.moveToNext()) out.add(document(c, carta, q));
        } catch (RemoteException | RuntimeException e) {
            Log.w("BooxHome", "Recent documents not read", e);
        }
        out.sort((a, b) -> Long.compare(b.time, a.time));
        return out.subList(0, Math.min(max, out.size()));
    }

    private static Last document(Context c, ContentProviderClient carta, Cursor q) {
        Last l = new Last();
        String path = q.getString(0);
        l.name = q.getString(1);
        int series = q.getColumnIndex("series");
        if (series >= 0) l.series = q.getString(series);
        int page = q.getInt(3);
        int count = q.getInt(4);
        l.time = q.getLong(5);
        if ("notebook".equals(q.getString(2))) {
            l.detail = c.getResources().getQuantityString(R.plurals.pages, count, count) + ", " + DateUtils.getRelativeTimeSpanString(
                    l.time, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString().toLowerCase(Locale.getDefault());
        } else {
            l.detail = c.getString(R.string.page_at, page + 1, count);
            l.read = count < 2 ? 0 : page / (float) (count - 1);
        }
        l.open = open(new File(path));
        try (ParcelFileDescriptor f = carta.openFile(RECENT.buildUpon().path("cover").appendQueryParameter("path", path).build(), "r")) {
            if (f != null) l.picture = BitmapFactory.decodeFileDescriptor(f.getFileDescriptor());
        } catch (IOException | RemoteException e) {
            Log.w("BooxHome", "No cover", e);
        }
        return l;
    }

    /** Opens a document in our app, which wants its real path (file://). */
    static Intent open(File f) {
        StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        return new Intent(Intent.ACTION_VIEW, Uri.fromFile(f)).setClassName(CARTA, CARTA + ".MainActivity");
    }

    static Intent library() {
        return new Intent(CARTA + ".action.LIBRARY").setClassName(CARTA, CARTA + ".MainActivity");
    }

    static Intent newNote() {
        return new Intent(CARTA + ".action.NEW").setClassName(CARTA, CARTA + ".MainActivity");
    }
}
