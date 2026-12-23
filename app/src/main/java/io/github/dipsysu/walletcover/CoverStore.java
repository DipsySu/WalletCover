package io.github.dipsysu.walletcover;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.util.Size;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** The module's own copy of the chosen covers: PNG files plus a small index. Module process only. */
final class CoverStore {
    static final class Cover {
        final long id, stamp;
        final String name;
        Cover(long id, String name, long stamp) { this.id = id; this.name = name; this.stamp = stamp; }
    }

    static final int MAX_NAME = 100;
    private static final String FILE = "covers-v1";
    private static final int MAX_SIDE = 1600;

    private CoverStore() { }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static File file(Context context, long id) {
        return new File(new File(context.getFilesDir(), "covers"), id + ".png");
    }

    static synchronized List<Cover> list(Context context) {
        List<Cover> covers = new ArrayList<>();
        try {
            JSONArray index = new JSONArray(prefs(context).getString("index", "[]"));
            for (int i = 0; i < index.length(); i++) {
                JSONObject o = index.getJSONObject(i);
                Cover c = new Cover(o.getLong("id"), o.getString("name"), o.getLong("stamp"));
                if (file(context, c.id).isFile()) covers.add(c);
            }
        } catch (JSONException ignored) { /* an unreadable index is an empty one */ }
        return covers;
    }

    private static boolean save(Context context, List<Cover> covers) {
        JSONArray index = new JSONArray();
        try {
            for (Cover c : covers)
                index.put(new JSONObject().put("id", c.id).put("name", c.name).put("stamp", c.stamp));
        } catch (JSONException e) { throw new IllegalStateException(e); }
        SharedPreferences settings = prefs(context);
        String previous = settings.getString("index", "[]");
        if (!settings.edit().putString("index", index.toString()).commit()) {
            // A failed commit still changes the in-memory preference. Keep the old list visible.
            settings.edit().putString("index", previous).apply();
            return false;
        }
        context.getContentResolver().notifyChange(Contract.URI, null, 0);
        return true;
    }

    /** Decodes, shrinks a large picture and stores it as the cover for this card name, replacing any earlier one. */
    static void put(Context context, String name, Uri picture) throws IOException {
        Bitmap bitmap = ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(context.getContentResolver(), picture), (decoder, info, source) -> {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    Size size = info.getSize();
                    int side = Math.max(size.getWidth(), size.getHeight());
                    if (side > MAX_SIDE) {
                        decoder.setTargetSize(Math.max(1, size.getWidth() * MAX_SIDE / side),
                                Math.max(1, size.getHeight() * MAX_SIDE / side));
                    }
                });
        synchronized (CoverStore.class) {
            List<Cover> covers = list(context);
            long id = prefs(context).getLong("next", 1);
            for (Cover c : covers) if (c.name.equals(name)) id = c.id;
            File target = file(context, id);
            File dir = target.getParentFile();
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cover directory");
            File part = new File(target.getPath() + ".part");
            try (OutputStream out = new FileOutputStream(part)) {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("encode");
            } catch (IOException e) {
                part.delete();
                throw e;
            } finally { bitmap.recycle(); }
            if (!part.renameTo(target)) { part.delete(); throw new IOException("rename"); }
            final long kept = id;
            covers.removeIf(c -> c.id == kept);
            covers.add(new Cover(id, name, System.currentTimeMillis()));
            prefs(context).edit().putLong("next", Math.max(prefs(context).getLong("next", 1), id + 1)).commit();
            if (!save(context, covers)) throw new IOException("cover index");
        }
    }

    static synchronized void remove(Context context, long id) {
        List<Cover> covers = list(context);
        covers.removeIf(c -> c.id == id);
        if (save(context, covers)) file(context, id).delete();
    }

    /** Publish one empty list, keeping the wallet's card names, read time and next id intact. */
    static synchronized boolean restoreDefaults(Context context, List<Cover> confirmed) {
        List<Cover> current = list(context);
        // An import may have finished while the confirmation dialog was open.
        if (current.size() != confirmed.size()) return false;
        for (int i = 0; i < current.size(); i++) {
            Cover a = current.get(i), b = confirmed.get(i);
            if (a.id != b.id || a.stamp != b.stamp) return false;
        }
        if (!save(context, List.of())) return false;
        for (Cover cover : current) file(context, cover.id).delete();
        return true;
    }

    /** Card names the wallet last reported, and when it last read the covers. */
    static synchronized List<String> cards(Context context) {
        List<String> names = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs(context).getString("cards", "[]"));
            for (int i = 0; i < array.length(); i++) names.add(array.getString(i));
        } catch (JSONException ignored) { }
        return names;
    }

    static synchronized void cards(Context context, List<String> names) {
        JSONArray array = new JSONArray();
        for (String name : names) {
            if (name != null && !name.isEmpty() && name.length() <= MAX_NAME && array.length() < 200) array.put(name);
        }
        prefs(context).edit().putString("cards", array.toString()).apply();
    }

    static long lastRead(Context context) { return prefs(context).getLong("read", 0); }

    static void markRead(Context context) {
        prefs(context).edit().putLong("read", System.currentTimeMillis()).apply();
    }
}
