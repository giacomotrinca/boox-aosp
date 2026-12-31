package org.booxaosp.voice;

import android.os.Environment;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A recording and what is said in it. The text is also in a plain file, written while one speaks. */
final class Take {
    static final File ROOM = new File(Environment.getExternalStorageDirectory(), "Voce");
    private static final File DATA = new File(ROOM, ".data");

    /** A piece of sound and its words. */
    static final class Bit {
        int from, to; // milliseconds
        String text;
        boolean starts; // a new paragraph: there was a pause
        boolean draft; // written by the fast model, to be written again
        boolean mine; // corrected by hand
    }

    /** What one reads as a unit. */
    static final class Para {
        int from, to;
        String text;
        boolean marked;
        final List<Bit> bits = new ArrayList<>();
    }

    String id;
    String title;
    String language = "it"; // "it", "en" or "auto"
    long date;
    int length; // milliseconds
    int written; // milliseconds: what comes later has still to be written
    boolean done; // all written, sound packed
    volatile boolean deleted;
    final List<Bit> bits = new ArrayList<>();
    final List<Integer> marks = new ArrayList<>();
    final StringBuilder levels = new StringBuilder(); // one digit a second
    private String mWritten; // name of the text file

    File wav() {
        return new File(DATA, id + ".wav");
    }

    File packed() {
        return new File(DATA, id + ".m4a");
    }

    File sound() {
        return packed().exists() ? packed() : wav();
    }

    File text() {
        return new File(ROOM, mWritten + ".txt");
    }

    static Take fresh(String title, String language) {
        DATA.mkdirs();
        Take t = new Take();
        t.date = System.currentTimeMillis();
        t.id = Long.toString(t.date, 36);
        t.title = title;
        t.language = language;
        return t;
    }

    static List<Take> all() {
        List<Take> out = new ArrayList<>();
        File[] files = DATA.listFiles((d, n) -> n.endsWith(".json"));
        if (files != null) for (File f : files) {
            try {
                out.add(read(f));
            } catch (IOException | JSONException | RuntimeException e) {
                Log.w("BooxVoice", "Not read: " + f, e);
            }
        }
        orphans(out);
        out.sort((a, b) -> Long.compare(b.date, a.date));
        return out;
    }

    /** Sound whose page was lost or is unreadable: it has a name of its own, and will be written again. */
    private static void orphans(List<Take> known) {
        Set<String> ids = new HashSet<>();
        for (Take t : known) ids.add(t.id);
        String[] names = DATA.list();
        if (names != null) for (String n : names) {
            if (!n.endsWith(".wav") && !n.endsWith(".m4a")) continue;
            Take t = new Take();
            t.id = n.substring(0, n.length() - 4);
            if (!ids.add(t.id) || Scribe.working(t.id)) continue;
            t.date = new File(DATA, n).lastModified();
            t.title = new SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ROOT).format(new Date(t.date));
            File bad = new File(DATA, t.id + ".json");
            if (bad.exists() && !bad.renameTo(new File(DATA, t.id + ".json.damaged"))) continue;
            t.save();
            known.add(t);
        }
    }

    private static Take read(File f) throws IOException, JSONException {
        JSONObject o = new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        Take t = new Take();
        t.id = f.getName().substring(0, f.getName().length() - 5);
        t.title = o.getString("title");
        t.mWritten = o.optString("file", t.title);
        t.language = o.optString("language", "it");
        t.date = o.getLong("date");
        t.length = o.optInt("length");
        t.written = o.optInt("written");
        t.done = o.optBoolean("done");
        t.levels.append(o.optString("levels"));
        JSONArray marks = o.getJSONArray("marks");
        for (int i = 0; i < marks.length(); i++) t.marks.add(marks.getInt(i));
        JSONArray bits = o.getJSONArray("bits");
        for (int i = 0; i < bits.length(); i++) {
            JSONObject b = bits.getJSONObject(i);
            Bit x = new Bit();
            x.from = b.getInt("from");
            x.to = b.getInt("to");
            x.text = b.getString("text");
            x.starts = b.optBoolean("starts");
            x.draft = b.optBoolean("draft");
            x.mine = b.optBoolean("mine");
            t.bits.add(x);
        }
        return t;
    }

    /** Never leaves half a file: a new one takes the place of the old one. */
    private static void put(File f, String s) throws IOException {
        File next = new File(f.getPath() + ".new");
        try (FileOutputStream out = new FileOutputStream(next)) {
            out.write(s.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!next.renameTo(f)) throw new IOException("Not written: " + f);
    }

    synchronized void save() {
        if (deleted) return;
        try {
            JSONObject o = new JSONObject();
            if (mWritten == null) mWritten = free(title);
            o.put("title", title).put("file", mWritten).put("language", language).put("date", date)
                    .put("length", length).put("written", written).put("done", done).put("levels", levels.toString()).put("marks", new JSONArray(marks));
            JSONArray a = new JSONArray();
            for (Bit b : bits) {
                a.put(new JSONObject().put("from", b.from).put("to", b.to).put("text", b.text)
                        .put("starts", b.starts).put("draft", b.draft).put("mine", b.mine));
            }
            o.put("bits", a);
            put(new File(DATA, id + ".json"), o.toString());
            put(text(), plain());
        } catch (IOException | JSONException e) {
            Log.e("BooxVoice", "Not saved", e);
        }
    }

    private static String free(String title) {
        String name = title.replaceAll("[/\\\\:*?\"<>|]", "-");
        for (int i = 1; ; i++) {
            String s = i == 1 ? name : name + " " + i;
            if (!new File(ROOM, s + ".txt").exists()) return s;
        }
    }

    synchronized void rename(String name) {
        File old = text();
        String next = free(name);
        if (old.exists() && !old.renameTo(new File(ROOM, next + ".txt"))) return;
        title = name;
        mWritten = next;
        save();
    }

    synchronized void delete() {
        deleted = true;
        for (File f : new File[] {text(), wav(), packed(), new File(DATA, id + ".json")}) f.delete();
    }

    /** In its place: pieces may be written in any order. */
    synchronized void add(Bit b) {
        int i = bits.size();
        while (i > 0 && bits.get(i - 1).from > b.from) i--;
        bits.add(i, b);
    }

    /** Whether the user has already written this piece by hand. */
    synchronized boolean corrected(int from, int to) {
        for (Bit b : bits) if (b.mine && Math.min(to, b.to) - Math.max(from, b.from) > (to - from) / 2) return true;
        return false;
    }

    /** All will be written again, but what was corrected by hand. */
    synchronized void again(String language) {
        this.language = language;
        bits.removeIf(b -> !b.mine);
        written = 0;
        done = false;
        save();
    }

    synchronized List<Para> paragraphs() {
        List<Para> out = new ArrayList<>();
        Para p = null;
        for (Bit b : bits) {
            if (b.text.isEmpty()) continue;
            if (p == null || b.starts || b.from - p.from > 60_000) {
                p = new Para();
                p.from = b.from;
                p.text = "";
                out.add(p);
            }
            p.text += (p.text.isEmpty() ? "" : " ") + b.text;
            p.to = b.to;
            p.bits.add(b);
        }
        for (int m : marks) {
            Para at = null;
            for (Para x : out) if (x.from <= m) at = x;
            if (at == null && !out.isEmpty()) at = out.get(0);
            if (at != null) at.marked = true;
        }
        return out;
    }

    /** The words of a paragraph, corrected by hand: they will not be written again. */
    synchronized void correct(Para p, String text) {
        int i = bits.indexOf(p.bits.get(0));
        if (i < 0) return;
        Bit b = new Bit();
        b.from = p.from;
        b.to = p.to;
        b.text = text;
        b.starts = true;
        b.mine = true;
        bits.removeAll(p.bits);
        bits.add(i, b);
        save();
    }

    String plain() {
        StringBuilder s = new StringBuilder(title).append("\n\n");
        for (Para p : paragraphs()) {
            s.append('[').append(clock(p.from)).append(p.marked ? " *] " : "] ").append(p.text).append("\n\n");
        }
        return s.toString();
    }

    static String clock(int ms) {
        int s = ms / 1000;
        return s < 3600 ? String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }
}
