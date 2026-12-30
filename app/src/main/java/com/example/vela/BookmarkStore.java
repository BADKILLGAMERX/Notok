package com.example.vela;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class BookmarkStore {
    private final SharedPreferences preferences;

    BookmarkStore(Context context) {
        preferences = context.getSharedPreferences("vale_bookmarks", Context.MODE_PRIVATE);
    }

    List<Bookmark> all() {
        ArrayList<Bookmark> result = new ArrayList<>();
        String encoded = preferences.getString("items", "[]");
        try {
            JSONArray items = new JSONArray(encoded);
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                String url = item.optString("url", "");
                String title = item.optString("title", "");
                if (url.startsWith("https://") && !title.trim().isEmpty()) {
                    result.add(new Bookmark(title, url));
                }
            }
        } catch (JSONException exception) {
            throw new IllegalStateException("Could not read VALE bookmarks", exception);
        }
        return result;
    }

    void add(String title, String url) {
        List<Bookmark> items = all();
        for (Bookmark item : items) {
            if (item.url.equals(url)) return;
        }
        items.add(new Bookmark(title, url));
        save(items);
    }

    void remove(String url) {
        List<Bookmark> items = all();
        items.removeIf(item -> item.url.equals(url));
        save(items);
    }

    private void save(List<Bookmark> bookmarks) {
        JSONArray items = new JSONArray();
        for (Bookmark bookmark : bookmarks) {
            JSONObject item = new JSONObject();
            try {
                item.put("title", bookmark.title);
                item.put("url", bookmark.url);
            } catch (JSONException exception) {
                throw new IllegalStateException("Could not save VALE bookmark", exception);
            }
            items.put(item);
        }
        if (!preferences.edit().putString("items", items.toString()).commit()) {
            throw new IllegalStateException("Could not save VALE bookmarks");
        }
    }

    static final class Bookmark {
        final String title;
        final String url;

        Bookmark(String title, String url) {
            this.title = title;
            this.url = url;
        }
    }
}
