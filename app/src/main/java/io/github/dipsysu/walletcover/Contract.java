package io.github.dipsysu.walletcover;

import android.net.Uri;

/** Names shared by the module app and the code that runs inside the wallet. */
final class Contract {
    static final String TAG = "WalletCover";
    /** Shown in the log. build.sh checks it against the manifest. */
    static final String VERSION = "1.0.0";
    static final String TARGET = "com.finshell.wallet";
    // In the hooked process getPackageName() would return the wallet's ID.
    static final String AUTHORITY = "io.github.dipsysu.walletcover.covers";
    /** Query: one row per chosen cover. Append an id to open its PNG. */
    static final Uri URI = Uri.parse("content://" + AUTHORITY + "/covers");
    static final String[] COLUMNS = {"id", "name", "stamp"};
    static final String CALL_CARDS = "cards", EXTRA_NAMES = "names";

    private Contract() { }
}
