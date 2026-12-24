package io.github.dipsysu.walletcover;

import android.app.AndroidAppHelper;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Runs in the wallet. Copies the chosen covers in and writes them to the wallet database, off the main thread. */
final class CoverSync {
    private static final String PREFIX = "lspcover-";
    private static final int MAX_RETRIES = 6, UNREAD_RETRIES = 20;
    private static final ScheduledExecutorService IO = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "WalletCover");
        t.setDaemon(true);
        return t;
    });
    private static volatile SQLiteDatabase database;
    // Touched on the IO thread only.
    private static boolean watching, persisted;
    private static int retries, unread;

    private CoverSync() { }

    static void opened(SQLiteDatabase db) {
        if (db == database || db.isReadOnly()) return;
        File file = new File(db.getPath());
        File parent = file.getParentFile();
        if (!"wallet".equals(file.getName()) || parent == null || !"databases".equals(parent.getName())) return;
        database = db;
        // Let the wallet finish creating or upgrading its tables first.
        IO.schedule(() -> { retries = 0; unread = 0; run(); }, 300, TimeUnit.MILLISECONDS);
    }

    private static void run() {
        try { apply(); }
        catch (Throwable e) { CoverHook.warn("apply", e); }
    }

    private static void retry() {
        if (retries++ < MAX_RETRIES) IO.schedule(CoverSync::run, 2, TimeUnit.SECONDS);
    }

    private static void apply() throws IOException {
        SQLiteDatabase db = database;
        if (db == null || !db.isOpen()) return;
        Context app = AndroidAppHelper.currentApplication();
        if (app == null) { retry(); return; }
        ContentResolver resolver = app.getContentResolver();
        if (!watching) {
            try {
                resolver.registerContentObserver(Contract.URI, true, new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override public void onChange(boolean selfChange) { IO.execute(CoverSync::run); }
                });
                watching = true;
            } catch (RuntimeException ignored) { /* still read on each database open */ }
        }

        // id, name, stamp. Null means the module could not be read: leave the database as it is.
        List<String[]> rows = fetch(resolver);
        if (rows == null) {
            // The grant arrives when the settings page is opened, which may be after the wallet started.
            if (unread++ < UNREAD_RETRIES) IO.schedule(CoverSync::run, 15, TimeUnit.SECONDS);
            return;
        }
        unread = 0;

        File dir = new File(app.getFilesDir(), "cardcovers");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cover directory");
        List<String[]> covers = new ArrayList<>();
        Set<String> wanted = new HashSet<>();
        boolean missed = false;
        for (String[] row : rows) {
            // A new stamp gives a new file name, which also gets past image caches.
            File target = new File(dir, PREFIX + row[0] + "-" + row[2] + ".png");
            if (!target.isFile()) {
                try { copy(resolver, row[0], target); }
                catch (IOException e) {
                    // One unreadable picture must not hold back the others. Keep this card as it is:
                    // on its earlier picture, or untouched when it never had one.
                    CoverHook.warn("copy", e);
                    missed = true;
                    target = earlier(dir, row[0]);
                    if (target == null) continue;
                }
            }
            wanted.add(target.getName());
            covers.add(new String[]{row[1], Uri.fromFile(target).toString()});
        }

        if (!hasColumns(db, "NFC_CARD", CoverSql.NFC_COLUMNS)) { retry(); return; }
        boolean entrance = hasColumns(db, "ENTRANCE_CARD", CoverSql.ENTRANCE_COLUMNS);
        db.beginTransaction();
        try {
            for (CoverSql.Step step : CoverSql.plan(covers, entrance)) db.execSQL(step.sql, step.args);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        Log.i(Contract.TAG, "applied " + covers.size() + " cover(s)");

        // A removed card with no known original still shows its last picture. Keep that file.
        String used = "SELECT CARD_IMG FROM NFC_CARD WHERE CARD_IMG LIKE 'file://%'" + (entrance
                ? " UNION SELECT CARD_THUMB_URL FROM ENTRANCE_CARD WHERE CARD_THUMB_URL LIKE 'file://%'" : "");
        try (Cursor c = db.rawQuery(used, null)) {
            while (c.moveToNext()) wanted.add(c.getString(0).substring(c.getString(0).lastIndexOf('/') + 1));
        }
        File[] old = dir.listFiles((d, name) -> name.startsWith(PREFIX) && !wanted.contains(name));
        if (old != null) for (File f : old) f.delete();
        report(resolver, db, entrance);
        if (missed) retry();
    }

    /** The newest picture already copied for this cover id, or null. */
    private static File earlier(File dir, String id) {
        File[] files = dir.listFiles((d, name) -> name.startsWith(PREFIX + id + "-") && name.endsWith(".png"));
        File newest = null;
        if (files != null) for (File f : files) if (newest == null || f.lastModified() > newest.lastModified()) newest = f;
        return newest;
    }

    private static List<String[]> fetch(ContentResolver resolver) {
        try (Cursor c = resolver.query(Contract.URI, null, null, null, null)) {
            if (c == null || c.getColumnCount() != Contract.COLUMNS.length) return null;
            if (!persisted) {
                try {
                    resolver.takePersistableUriPermission(Contract.URI, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    persisted = true;
                } catch (RuntimeException ignored) { /* the current grant is enough */ }
            }
            List<String[]> rows = new ArrayList<>();
            while (c.moveToNext()) {
                String name = c.getString(1);
                if (name == null || name.isEmpty()) continue;
                rows.add(new String[]{Long.toString(c.getLong(0)), name, Long.toString(c.getLong(2))});
            }
            return rows;
        } catch (RuntimeException e) {
            // Before the first visit to the settings page, or after the grant was dropped.
            return null;
        }
    }

    private static void copy(ContentResolver resolver, String id, File target) throws IOException {
        File part = new File(target.getPath() + "." + Process.myPid() + ".part");
        try (InputStream in = resolver.openInputStream(Uri.withAppendedPath(Contract.URI, id));
             OutputStream out = new FileOutputStream(part)) {
            if (in == null) throw new IOException("no cover stream");
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        } catch (IOException | RuntimeException e) {
            part.delete();
            throw new IOException("cover copy", e);
        }
        if (!part.renameTo(target)) { part.delete(); throw new IOException("cover rename"); }
    }

    private static boolean hasColumns(SQLiteDatabase db, String table, String[] columns) {
        Set<String> found = new HashSet<>();
        try (Cursor c = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
            while (c.moveToNext()) found.add(c.getString(1).toUpperCase(Locale.ROOT));
        }
        for (String column : columns) if (!found.contains(column.toUpperCase(Locale.ROOT))) return false;
        return true;
    }

    /** Card names go to the module's settings page so that they need not be typed. They stay on the phone. */
    private static void report(ContentResolver resolver, SQLiteDatabase db, boolean entrance) {
        try {
            ArrayList<String> names = new ArrayList<>();
            String sql = "SELECT DISPLAY_NAME FROM NFC_CARD"
                    + (entrance ? " UNION SELECT CARD_NAME FROM ENTRANCE_CARD" : "") + " LIMIT 200";
            try (Cursor c = db.rawQuery(sql, null)) {
                while (c.moveToNext()) {
                    String name = c.getString(0);
                    if (name != null && !name.isEmpty()) names.add(name);
                }
            }
            Bundle extras = new Bundle();
            extras.putStringArrayList(Contract.EXTRA_NAMES, names);
            resolver.call(Contract.URI, Contract.CALL_CARDS, null, extras);
        } catch (RuntimeException e) { CoverHook.warn("report", e); }
    }
}
