package org.booxaosp.web;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Bookmarks, the last pages and the open tabs. */
final class Store {
    static final String BOOKMARKS = "bookmarks";
    static final String LAST = "last";
    static final String TABS = "tabs";
    private static final int MOST = 300; // of the last pages

    static final class Place {
        final String url;
        final String title;

        Place(String url, String title) {
            this.url = url;
            this.title = title == null || title.isEmpty() ? url : title;
        }
    }

    final SharedPreferences prefs;

    Store(Context c) {
        prefs = c.getSharedPreferences("web", Context.MODE_PRIVATE);
    }

    List<Place> read(String list) {
        List<Place> all = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString(list, "[]"));
            for (int i = 0; i + 1 < a.length(); i += 2) all.add(new Place(a.getString(i), a.getString(i + 1)));
        } catch (JSONException e) {
            prefs.edit().remove(list).apply();
        }
        return all;
    }

    void write(String list, List<Place> all) {
        JSONArray a = new JSONArray();
        for (Place p : all) a.put(p.url).put(p.title);
        prefs.edit().putString(list, a.toString()).apply();
    }

    boolean has(String list, String url) {
        for (Place p : read(list)) if (p.url.equals(url)) return true;
        return false;
    }

    void remove(String list, String url) {
        List<Place> all = read(list);
        all.removeIf(p -> p.url.equals(url));
        write(list, all);
    }

    /** At the top, once. */
    void add(String list, String url, String title) {
        List<Place> all = read(list);
        all.removeIf(p -> p.url.equals(url));
        all.add(0, new Place(url, title));
        write(list, all.size() > MOST ? all.subList(0, MOST) : all);
    }
}
