package org.booxaosp.home;

import android.content.ContentProviderClient;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import android.os.StrictMode;
import android.util.Log;

import java.io.File;
import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Books in the folders of the user and those opened elsewhere: last read first, then by file date. */
final class Books {
    private static final String[] DIRS = {"Books", "Documents", "Download"};
    private static final String TYPES = " epub pdf mobi azw azw3 djvu fb2 cbz cbr txt docx rtf ";
    private static final int DEPTH = 4;
    private static final int LIMIT = 1000;
    /** NeoReader keeps every book it opens here, with the time and the page. */
    private static final Uri READER = Uri.parse("content://com.onyx.content.database.ContentProvider/Metadata");
    private static final String PAGE = "page:";

    /**
     * Asks NeoReader what was read last. Not for the UI thread: it may have to start the app.
     * @return whether the last book, or the page it is open at, has changed.
     */
    static synchronized boolean sync(Context c) {
        SharedPreferences p = opened(c);
        String before = last(c);
        // "Unstable": if the reader crashes meanwhile, the home screen does not go down with it
        try (ContentProviderClient reader = c.getContentResolver().acquireUnstableContentProviderClient(READER)) {
            if (reader == null) return false; // not installed
            try (Cursor q = reader.query(READER, new String[] {"nativeAbsolutePath", "lastAccess", "progress"},
                    "lastAccess > 0", null, "lastAccess DESC LIMIT 50")) {
                if (q == null) return false;
                SharedPreferences.Editor e = p.edit();
                while (q.moveToNext()) {
                    String path = q.getString(0);
                    if (path == null) continue;
                    if (q.getLong(1) > p.getLong(path, 0)) e.putLong(path, q.getLong(1));
                    e.putString(PAGE + path, q.getString(2));
                }
                e.commit();
            }
        } catch (Exception e) {
            Log.w("BooxHome", "Reader not read", e);
            return false;
        }
        return !before.equals(last(c));
    }

    private static String last(Context c) {
        List<File> recent = recent(c, 1);
        return recent.isEmpty() ? "" : recent.get(0) + " " + opened(c).getString(PAGE + recent.get(0), "");
    }

    /** Where the reader is, and how many pages there are ({4, 28}); {0, 0} if it was never opened. */
    static int[] place(Context c, File f) {
        String[] p = String.valueOf(opened(c).getString(PAGE + f.getPath(), "")).split("/");
        try {
            return new int[] {Integer.parseInt(p[0]), Math.max(0, Integer.parseInt(p[1]))};
        } catch (RuntimeException e) {
            return new int[] {0, 0};
        }
    }

    /** From 0 to 1. */
    static float read(Context c, File f) {
        int[] at = place(c, f);
        return at[1] == 0 ? 0 : Math.min(1, at[0] / (float) at[1]);
    }

    /** "4 of 28", a percentage for books without fixed pages, or nothing. */
    static String page(Context c, File f) {
        int[] at = place(c, f);
        if (at[1] <= 1) return "";
        return at[1] == 10000 ? Math.round(at[0] / 100f) + "%" : c.getString(R.string.page_of, at[0], at[1]);
    }

    static List<File> all(Context c) {
        List<File> out = files(c);
        sort(c, out, 0);
        return out;
    }

    private static List<File> files(Context c) {
        List<File> out = new ArrayList<>();
        for (String d : DIRS) scan(new File(Environment.getExternalStorageDirectory(), d), 0, out);
        SharedPreferences p = opened(c);
        for (String k : p.getAll().keySet()) { // opened from other folders
            File f = new File(k);
            if (k.startsWith("/") && k.lastIndexOf('.') > 0 && f.isFile() && !out.contains(f)) out.add(f);
        }
        return out;
    }

    /** 0: last read first; 1: by title; 2: last arrived first. */
    private static void sort(Context c, List<File> out, int order) {
        SharedPreferences p = opened(c);
        out.sort((a, b) -> {
            int byOpened = Long.compare(p.getLong(b.getPath(), 0), p.getLong(a.getPath(), 0));
            return byOpened != 0 ? byOpened : Long.compare(b.lastModified(), a.lastModified());
        });
        Collator words = Collator.getInstance();
        if (order == 1) out.sort((a, b) -> words.compare(title(a), title(b)));
        if (order == 2) out.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
    }

    /** All the books, or only those that came from Telegram. */
    static List<File> all(Context c, boolean chat, int order) {
        List<File> out = chat ? Chat.books(c) : files(c);
        sort(c, out, order);
        return out;
    }

    /** When it was opened last, or 0. */
    static long opened(Context c, File f) {
        return opened(c).getLong(f.getPath(), 0);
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

    /** What opens the book in the reader, which wants its real path (file://). */
    static Intent open(Context c, File f) {
        StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        markOpened(c, f);
        return new Intent(Intent.ACTION_VIEW, Uri.fromFile(f)).setClassName("com.onyx.kreader", "com.onyx.kreader.ui.ReaderHomeActivity");
    }

    private static void markOpened(Context c, File f) {
        opened(c).edit().putLong(f.getPath(), System.currentTimeMillis()).apply();
    }

    /** Removes the file from the tablet. Notes and page kept by the reader are not touched. */
    static boolean delete(Context c, File f) {
        if (!f.delete() && f.exists()) return false;
        Chat.deleted(c, f);
        MediaScannerConnection.scanFile(c, new String[] {f.getPath()}, null, null); // forgets it
        opened(c).edit().remove(f.getPath()).remove(PAGE + f.getPath()).apply();
        return true;
    }

    /** Gives the file another name, in the same folder. @return what is wrong with it, or null. */
    static String rename(Context c, File f, String name) {
        File to = new File(f.getParentFile(), name.replace('/', '-') + f.getName().substring(f.getName().lastIndexOf('.')));
        if (name.isEmpty()) return c.getString(R.string.no_name);
        if (to.exists()) return c.getString(R.string.name_taken);
        if (!f.renameTo(to)) return c.getString(R.string.cannot_rename);
        Chat.renamed(c, f, to);
        SharedPreferences p = opened(c);
        SharedPreferences.Editor e = p.edit();
        if (p.contains(f.getPath())) e.putLong(to.getPath(), p.getLong(f.getPath(), 0));
        if (p.contains(PAGE + f.getPath())) e.putString(PAGE + to.getPath(), p.getString(PAGE + f.getPath(), ""));
        e.remove(f.getPath()).remove(PAGE + f.getPath()).apply();
        MediaScannerConnection.scanFile(c, new String[] {f.getPath(), to.getPath()}, null, null);
        return null;
    }

    static String title(File f) {
        String name = f.getName().substring(0, f.getName().lastIndexOf('.')).replace('_', ' ');
        return name.matches("[0-9 ]+") ? type(f) : name; // files from chats are named with a number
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
