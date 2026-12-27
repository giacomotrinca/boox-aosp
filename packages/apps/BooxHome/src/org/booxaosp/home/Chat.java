package org.booxaosp.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import android.os.FileObserver;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What Telegram has downloaded. It keeps its files in a place closed to the other apps, the reader included. So a PDF is
 * read and written on in a copy of ours, and when the copy changes the file of Telegram is brought up to date. A copy
 * also survives Telegram emptying its folder. Nothing is overwritten that changed on both sides: they stay as two books.
 */
final class Chat {
    private static final String[] APPS = {"org.telegram.messenger", "org.telegram.messenger.web", "org.telegram.messenger.beta"};
    private static final String[] DIRS = {"Telegram Files", "Telegram Documents"};
    private static final String TAG = "BooxHome";
    private static FileObserver sCopies; // in use as long as somebody holds it

    /** The files of these types (" pdf djvu "), one for each name. Telegram gives the final name when the download is over. */
    static List<File> files(String types) {
        List<File> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String app : APPS) for (String dir : DIRS) {
            File[] files = new File(Environment.getExternalStorageDirectory(), "Android/data/" + app + "/files/Telegram/" + dir).listFiles();
            if (files == null) continue;
            for (File f : files) if (is(f.getName(), types) && f.isFile() && f.length() > 0 && seen.add(f.getName())) out.add(f);
        }
        return out;
    }

    static boolean is(String name, String types) {
        return !name.startsWith(".") && name.lastIndexOf('.') > 0
                && types.contains(" " + name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) + " ");
    }

    private static File dir() {
        return new File(Environment.getExternalStorageDirectory(), "Books/Telegram");
    }

    /** The PDFs: our copy of those that have one, the file of Telegram for the others. */
    static synchronized List<File> books(Context c) {
        Set<String> copied = new HashSet<>();
        for (Pair p : pairs(c).values()) if (p.copy.isFile()) copied.add(p.from.getPath());
        List<File> out = new ArrayList<>();
        for (File f : files(" pdf ")) if (!copied.contains(f.getPath())) out.add(f);
        File[] copies = dir().listFiles();
        if (copies != null) for (File f : copies) if (is(f.getName(), " pdf ") && f.isFile()) out.add(f);
        return out;
    }

    /** Whether the file is Telegram's, and needs a copy before anything is done to it. */
    static boolean theirs(File f) {
        return f.getPath().startsWith(new File(Environment.getExternalStorageDirectory(), "Android/data").getPath() + "/");
    }

    /** Our copy of the file, made now. Not for the UI thread. */
    static synchronized File copy(Context c, File from) throws IOException {
        for (Pair p : pairs(c).values()) if (p.from.equals(from) && p.copy.isFile()) return p.copy;
        Files.createDirectories(dir().toPath());
        String name = from.getName();
        int dot = name.lastIndexOf('.');
        File to = new File(dir(), name);
        for (int i = 2; to.exists(); i++) to = new File(dir(), name.substring(0, dot) + " (" + i + ")" + name.substring(dot));
        Pair p = new Pair(to, from, stamp(from), "");
        replace(from, to);
        p.ours = stamp(to);
        if (!p.theirs.equals(stamp(from))) throw new IOException("Changed while it was copied: " + from);
        p.save(c);
        return to;
    }

    /** Brings to Telegram what changed in our copies. Not for the UI thread. @return whether to look again soon */
    static synchronized boolean sync(Context c) {
        boolean again = false;
        for (Pair p : pairs(c).values()) {
            if (!p.copy.isFile() || !p.from.isFile()) continue;
            String theirs = stamp(p.from);
            if (!theirs.equals(p.theirs)) {
                if (size(theirs).equals(size(p.theirs))) p.theirs = theirs; // downloaded again
                else p.forget(c); // another file by now: two books
                if (!pairs(c).containsKey(p.copy.getName())) continue;
                p.save(c);
            }
            String ours = stamp(p.copy);
            if (ours.equals(p.ours)) continue;
            if (System.currentTimeMillis() - p.copy.lastModified() < 2000) { // the reader may still be writing
                again = true;
                continue;
            }
            try {
                replace(p.copy, p.from);
                if (!ours.equals(stamp(p.copy))) again = true;
                p.ours = ours;
                p.theirs = stamp(p.from);
                p.save(c);
            } catch (IOException e) {
                Log.w(TAG, "Not brought to Telegram", e);
            }
        }
        return again;
    }

    /** From now on, each change to a copy goes to Telegram, whatever is on the screen. */
    static void watch(Context context) {
        if (sCopies != null) return;
        Context c = context.getApplicationContext();
        dir().mkdirs();
        HandlerThread t = new HandlerThread("chat");
        t.start();
        Handler h = new Handler(t.getLooper());
        Runnable sync = new Runnable() {
            @Override
            public void run() {
                if (sync(c)) h.postDelayed(this, 3000);
            }
        };
        sCopies = new FileObserver(dir(), FileObserver.CLOSE_WRITE | FileObserver.MOVED_TO) {
            @Override
            public void onEvent(int event, String name) {
                h.removeCallbacks(sync);
                h.postDelayed(sync, 3000);
            }
        };
        sCopies.startWatching();
        h.post(sync);
    }

    static synchronized void renamed(Context c, File from, File to) {
        Pair p = pairs(c).get(from.getName());
        if (p == null || !p.copy.equals(from)) return;
        p.forget(c);
        new Pair(to, p.from, p.theirs, p.ours).save(c);
    }

    /** The copy was removed: the file of Telegram goes too, or the book would come back. In the chat it remains. */
    static synchronized void deleted(Context c, File copy) {
        Pair p = pairs(c).get(copy.getName());
        if (p == null || !p.copy.equals(copy)) return;
        if (stamp(p.from).equals(p.theirs)) p.from.delete();
        p.forget(c);
    }

    /** Whole or not at all: whoever reads the file meanwhile sees the old one. */
    private static void replace(File from, File to) throws IOException {
        File part = new File(to.getParentFile(), "." + to.getName() + ".part");
        try {
            Files.copy(from.toPath(), part.toPath(), StandardCopyOption.REPLACE_EXISTING);
            if (part.length() != from.length()) throw new IOException("Incomplete: " + to);
            Files.move(part.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            part.delete();
        }
    }

    /** Size and time: enough to tell that a file is no longer the same. */
    private static String stamp(File f) {
        return f.length() + "/" + f.lastModified();
    }

    private static String size(String stamp) {
        return stamp.substring(0, stamp.indexOf('/'));
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("chat", Context.MODE_PRIVATE);
    }

    private static Map<String, Pair> pairs(Context c) {
        Map<String, Pair> out = new HashMap<>();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            String[] v = String.valueOf(e.getValue()).split("\n");
            if (v.length == 3) out.put(e.getKey(), new Pair(new File(dir(), e.getKey()), new File(v[0]), v[1], v[2]));
        }
        return out;
    }

    /** A copy of ours, the file of Telegram it comes from, and how both were the last time they were the same. */
    private static final class Pair {
        final File copy;
        final File from;
        String theirs;
        String ours;

        Pair(File copy, File from, String theirs, String ours) {
            this.copy = copy;
            this.from = from;
            this.theirs = theirs;
            this.ours = ours;
        }

        void save(Context c) {
            prefs(c).edit().putString(copy.getName(), String.join("\n", Arrays.asList(from.getPath(), theirs, ours))).commit();
        }

        void forget(Context c) {
            prefs(c).edit().remove(copy.getName()).commit();
        }
    }

    private Chat() {}
}
