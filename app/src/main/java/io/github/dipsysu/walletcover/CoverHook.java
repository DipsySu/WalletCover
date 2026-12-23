package io.github.dipsysu.walletcover;

import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Watches the wallet open its own database. Deliberately independent of the
 * wallet's private classes: the only hook is on the framework's SQLite entry.
 */
public final class CoverHook implements IXposedHookLoadPackage {
    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam app) {
        if (!Contract.TARGET.equals(app.packageName)) return;
        try {
            // Every way to open a database, SQLiteOpenHelper included, ends in one of these overloads.
            XposedBridge.hookAllMethods(SQLiteDatabase.class, "openDatabase", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam call) {
                    if (call.hasThrowable() || !(call.getResult() instanceof SQLiteDatabase)) return;
                    try { CoverSync.opened((SQLiteDatabase) call.getResult()); }
                    catch (Throwable e) { warn("opened", e); }
                }
            });
            Log.i(Contract.TAG, Contract.VERSION + " database hook registered in " + app.processName);
        } catch (Throwable e) { warn("hook", e); }
    }

    static void warn(String where, Throwable e) {
        // No card names, paths or host exception messages in logs.
        Log.w(Contract.TAG, where + ": " + e.getClass().getSimpleName());
    }
}
