package org.booxaosp.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Books in the folders of the user, last opened from the home screen first, then by file date. */
final class Books {
    private static final String[] DIRS = {"Books", "Documents", "Download"};
    private static final String TYPES = " epub pdf mobi azw azw3 djvu fb2 cbz cbr txt docx rtf ";
    private static final int DEPTH = 4;
    private static final int LIMIT = 1000;

    static List<File> all(Context c) {
        List<File> out = new ArrayList<>();
        for (String d : DIRS) scan(new File(Environment.getExternalStorageDirectory(), d), 0, out);
        SharedPreferences p = opened(c);
        out.sort((a, b) -> {
            int byOpened = Long.compare(p.getLong(b.getPath(), 0), p.getLong(a.getPath(), 0));
            return byOpened != 0 ? byOpened : Long.compare(b.lastModified(), a.lastModified());
        });
        return out;
    }

    static List<File> recent(Context c, int max) {
        SharedPreferences p = opened(c);
        List<File> out = new ArrayList<>();
        for (File f : all(c)) {
            if (out.size() == max || p.getLong(f.getPath(), 0) == 0) break;
            out.add(f);
        }
        return out;
    }

    static void markOpened(Context c, File f) {
        opened(c).edit().putLong(f.getPath(), System.currentTimeMillis()).apply();
    }

    static String title(File f) {
        return f.getName().substring(0, f.getName().lastIndexOf('.')).replace('_', ' ');
    }

    static String type(File f) {
        return f.getName().substring(f.getName().lastIndexOf('.') + 1).toUpperCase(Locale.ROOT);
    }

    private static SharedPreferences opened(Context c) {
        return c.getSharedPreferences("books", Context.MODE_PRIVATE);
    }

    private static void scan(File dir, int depth, List<File> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (out.size() >= LIMIT) return;
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth < DEPTH && !n.endsWith(".sdr")) scan(f, depth + 1, out);
            } else if (n.lastIndexOf('.') > 0
                    && TYPES.contains(" " + n.substring(n.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) + " ")) {
                out.add(f);
            }
        }
    }

    private Books() {}
}
