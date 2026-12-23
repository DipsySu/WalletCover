package io.github.dipsysu.walletcover;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.ArrayList;

/** Not exported. Only the wallet, through a read grant, can list the covers and open their files. */
public final class CoverProvider extends ContentProvider {
    static boolean grant(Context context) {
        try {
            // grantUriPermission may silently do nothing for a missing package.
            context.getPackageManager().getApplicationInfo(Contract.TARGET, PackageManager.ApplicationInfoFlags.of(0));
            context.grantUriPermission(Contract.TARGET, Contract.URI, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
            return true;
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) { return false; }
    }

    /**
     * True once the wallet has read the covers and kept the grant. Until then a
     * force stop of either app silently drops it, so the page must say so.
     */
    static boolean linked(Context context) {
        try {
            for (UriPermission p : context.getContentResolver().getOutgoingPersistedUriPermissions())
                if (Contract.URI.equals(p.getUri()) && p.isReadPermission()) return true;
        } catch (RuntimeException ignored) { /* treat as not linked */ }
        return false;
    }

    private void checkCaller() {
        if (!Contract.TARGET.equals(getCallingPackage())) throw new SecurityException();
    }

    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        checkCaller();
        if (!Contract.URI.equals(uri)) throw new SecurityException();
        MatrixCursor rows = new MatrixCursor(Contract.COLUMNS);
        for (CoverStore.Cover c : CoverStore.list(getContext())) rows.addRow(new Object[]{c.id, c.name, c.stamp});
        CoverStore.markRead(getContext());
        return rows;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        checkCaller();
        if (!"r".equals(mode) || uri.getPathSegments().size() != 2
                || !"covers".equals(uri.getPathSegments().get(0))) throw new SecurityException();
        long id;
        try { id = Long.parseLong(uri.getLastPathSegment()); }
        catch (NumberFormatException e) { throw new FileNotFoundException(); }
        File file = CoverStore.file(getContext(), id);
        if (id < 1 || !file.isFile()) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    /** The wallet reports its card names here. Nothing else is accepted from it. */
    @Override public Bundle call(String method, String arg, Bundle extras) {
        checkCaller();
        if (!Contract.CALL_CARDS.equals(method) || extras == null) throw new UnsupportedOperationException();
        ArrayList<String> names = extras.getStringArrayList(Contract.EXTRA_NAMES);
        if (names != null) CoverStore.cards(getContext(), names);
        return null;
    }

    @Override public String getType(Uri uri) { return Contract.URI.equals(uri) ? null : "image/png"; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] args) { throw new UnsupportedOperationException(); }
}
