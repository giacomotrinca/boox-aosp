package org.booxaosp.home;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Environment;
import android.text.format.DateUtils;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

/** What was written, read or leafed through last. */
final class Last {
    /** Onyx Notes leaves here a picture of every notebook, named after it. */
    private static final String NOTES = ".noteCache/thumbnail";
    /** Our Mihon writes here what it has open (ReaderActivity.onPause). */
    private static final String MANGA = "Android/data/" + HomeActivity.MANGA + "/files/last.json";

    Bitmap picture;
    String name;
    String detail = "";
    File book;
    Intent open;

    static Last note(Context c) {
        File[] all = new File(Environment.getExternalStorageDirectory(), NOTES).listFiles(
                f -> f.isFile() && f.getName().endsWith(".png"));
        if (all == null || all.length == 0) return null;
        File last = all[0];
        for (File f : all) if (f.lastModified() > last.lastModified()) last = f;
        Last l = new Last();
        l.picture = BitmapFactory.decodeFile(last.getPath());
        l.name = c.getString(R.string.last_note);
        l.detail = DateUtils.getRelativeDateTimeString(c, last.lastModified(), DateUtils.DAY_IN_MILLIS,
                DateUtils.WEEK_IN_MILLIS, 0).toString();
        // Our Notes opens it from its library, which is then what one goes back to
        String id = last.getName().substring(0, last.getName().length() - ".png".length());
        l.open = HomeActivity.notes().putExtra("org.booxaosp.note", id)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return l;
    }

    static Last book(Context c) {
        List<File> recent = Books.recent(c, 1);
        if (recent.isEmpty()) return null;
        Last l = new Last();
        l.book = recent.get(0);
        l.picture = Covers.get(c, l.book);
        l.name = Books.title(l.book);
        l.detail = Books.page(c, l.book);
        return l;
    }

    static Last manga(Context c) {
        File f = new File(Environment.getExternalStorageDirectory(), MANGA);
        if (!f.exists()) return null;
        try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(f.toPath())));
            Last l = new Last();
            l.name = o.getString("title");
            l.detail = o.getString("chapter");
            l.picture = BitmapFactory.decodeFile(new File(f.getParentFile(), "last.cover").getPath());
            l.open = new Intent().setClassName(HomeActivity.MANGA, "eu.kanade.tachiyomi.ui.reader.ReaderActivity")
                    .putExtra("manga", o.getLong("manga")).putExtra("chapter", o.getLong("id"))
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            return l;
        } catch (IOException | JSONException e) {
            Log.w("BooxHome", "Last manga not read", e);
            return null;
        }
    }
}
