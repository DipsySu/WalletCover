package io.github.dipsysu.walletcover;

import java.util.ArrayList;
import java.util.List;

/**
 * The statements that force covers in the wallet database, as data, so that
 * tests can run them on a plain SQLite file. No Android types here.
 *
 * A cover is forced by card name. The server value it replaces is kept for each
 * card in lsp_card_origin, since cards of one name can have different pictures,
 * and written back when the cover is removed. lsp_card_cover.original is the
 * value by name that version 1.0.0 kept. It is no longer written, only used for a
 * card with no record of its own.
 */
final class CoverSql {
    static final class Step {
        final String sql;
        final Object[] args;
        Step(String sql, Object... args) { this.sql = sql; this.args = args; }
    }

    static final String[] NFC_COLUMNS = {"_id", "DISPLAY_NAME", "CARD_IMG"};
    static final String[] ENTRANCE_COLUMNS = {"CARD_NAME", "CARD_THUMB_URL", "LOCAL_IMG_PATH", "LOCAL_IMG_SEL_PATH"};

    // A file URI is never the server's own value. The KernelSU module wrote those too.
    private static final String SERVER = " IS NOT NULL AND %s NOT LIKE 'file://%%'";
    private static final String WANTED = "WHEN EXISTS (SELECT 1 FROM lsp_card_cover c "
            + "WHERE c.display_name = NEW.DISPLAY_NAME AND c.keep = 1 AND c.uri IS NOT NEW.CARD_IMG) BEGIN "
            + "INSERT OR REPLACE INTO lsp_card_origin(card_id, display_name, original) "
            + "SELECT NEW._id, NEW.DISPLAY_NAME, NEW.CARD_IMG WHERE NEW.CARD_IMG"
            + String.format(SERVER, "NEW.CARD_IMG") + "; "
            + "UPDATE NFC_CARD SET CARD_IMG = "
            + "(SELECT uri FROM lsp_card_cover WHERE display_name = NEW.DISPLAY_NAME) WHERE _id = NEW._id; END";

    private CoverSql() { }

    /**
     * @param covers   the whole set, each {card name, file URI}. A card left out is restored.
     * @param entrance whether ENTRANCE_CARD exists with the expected columns
     */
    static List<Step> plan(List<String[]> covers, boolean entrance) {
        List<Step> steps = new ArrayList<>();
        // The KernelSU module's triggers would fight over the same column. They are
        // left alone until a first cover is chosen here, so enabling this module changes nothing.
        if (!covers.isEmpty()) {
            for (String old : new String[]{"local_cover_upd", "local_cover_ins"})
                steps.add(new Step("DROP TRIGGER IF EXISTS " + old));
            steps.add(new Step("DROP TABLE IF EXISTS local_card_cover"));
        }

        steps.add(new Step("CREATE TABLE IF NOT EXISTS lsp_card_cover (display_name TEXT PRIMARY KEY, "
                + "uri TEXT NOT NULL, original TEXT, keep INTEGER NOT NULL DEFAULT 1)"));
        steps.add(new Step("CREATE TABLE IF NOT EXISTS lsp_card_origin (card_id INTEGER PRIMARY KEY, "
                + "display_name TEXT NOT NULL, original TEXT NOT NULL)"));
        // The first version's triggers knew nothing of the table above.
        steps.add(new Step("DROP TRIGGER IF EXISTS lsp_cover_upd_v1"));
        steps.add(new Step("DROP TRIGGER IF EXISTS lsp_cover_ins_v1"));
        steps.add(new Step("UPDATE lsp_card_cover SET keep = 0"));
        for (String[] c : covers) {
            steps.add(new Step("INSERT INTO lsp_card_origin(card_id, display_name, original) "
                    + "SELECT _id, DISPLAY_NAME, CARD_IMG FROM NFC_CARD WHERE DISPLAY_NAME = ?1 AND CARD_IMG"
                    + String.format(SERVER, "CARD_IMG") + " ON CONFLICT(card_id) DO UPDATE SET "
                    + "display_name = excluded.display_name, original = excluded.original", c[0]));
            steps.add(new Step("INSERT INTO lsp_card_cover(display_name, uri, keep) VALUES(?1, ?2, 1) "
                    + "ON CONFLICT(display_name) DO UPDATE SET uri = excluded.uri, keep = 1", c[0], c[1]));
            steps.add(new Step("UPDATE NFC_CARD SET CARD_IMG = ?2 WHERE DISPLAY_NAME = ?1 AND CARD_IMG IS NOT ?2",
                    c[0], c[1]));
        }
        // A removed row has keep = 0, so the trigger lets the restore through.
        String original = "COALESCE((SELECT o.original FROM lsp_card_origin o WHERE o.card_id = NFC_CARD._id), "
                + "(SELECT c.original FROM lsp_card_cover c WHERE c.display_name = NFC_CARD.DISPLAY_NAME))";
        steps.add(new Step("UPDATE NFC_CARD SET CARD_IMG = " + original + " WHERE DISPLAY_NAME IN "
                + "(SELECT display_name FROM lsp_card_cover WHERE keep = 0) AND " + original + " IS NOT NULL"));
        steps.add(new Step("DELETE FROM lsp_card_cover WHERE keep = 0"));
        // Also drops the record of a card that has left the wallet.
        steps.add(new Step("DELETE FROM lsp_card_origin WHERE card_id NOT IN (SELECT _id FROM NFC_CARD) "
                + "OR display_name NOT IN (SELECT display_name FROM lsp_card_cover)"));
        if (covers.isEmpty()) {
            steps.add(new Step("DROP TRIGGER IF EXISTS lsp_cover_upd_v2"));
            steps.add(new Step("DROP TRIGGER IF EXISTS lsp_cover_ins_v2"));
            steps.add(new Step("DROP TABLE lsp_card_origin"));
            steps.add(new Step("DROP TABLE lsp_card_cover"));
        } else {
            steps.add(new Step("CREATE TRIGGER IF NOT EXISTS lsp_cover_upd_v2 AFTER UPDATE OF CARD_IMG ON NFC_CARD "
                    + "FOR EACH ROW " + WANTED));
            steps.add(new Step("CREATE TRIGGER IF NOT EXISTS lsp_cover_ins_v2 AFTER INSERT ON NFC_CARD "
                    + "FOR EACH ROW " + WANTED));
        }
        if (entrance) entrance(steps, covers);
        return steps;
    }

    /** The entrance list has no trigger. It is written again each time the wallet opens its database. */
    private static void entrance(List<Step> steps, List<String[]> covers) {
        steps.add(new Step("CREATE TABLE IF NOT EXISTS lsp_entrance_cover (card_name TEXT PRIMARY KEY, "
                + "thumb TEXT, img TEXT, sel TEXT, keep INTEGER NOT NULL DEFAULT 1)"));
        steps.add(new Step("UPDATE lsp_entrance_cover SET keep = 0"));
        for (String[] c : covers) {
            // Only a row the wallet last wrote itself is remembered as the original.
            steps.add(new Step("INSERT INTO lsp_entrance_cover(card_name, thumb, img, sel, keep) "
                    + "SELECT CARD_NAME, CARD_THUMB_URL, LOCAL_IMG_PATH, LOCAL_IMG_SEL_PATH, 1 FROM ENTRANCE_CARD "
                    + "WHERE CARD_NAME = ?1 AND (CARD_THUMB_URL IS NULL OR CARD_THUMB_URL NOT LIKE 'file://%') LIMIT 1 "
                    + "ON CONFLICT(card_name) DO UPDATE SET thumb = excluded.thumb, img = excluded.img, "
                    + "sel = excluded.sel", c[0]));
            steps.add(new Step("UPDATE lsp_entrance_cover SET keep = 1 WHERE card_name = ?1", c[0]));
            steps.add(new Step("UPDATE ENTRANCE_CARD SET CARD_THUMB_URL = ?2, LOCAL_IMG_PATH = ?2, "
                    + "LOCAL_IMG_SEL_PATH = ?2 WHERE CARD_NAME = ?1", c[0], c[1]));
        }
        steps.add(new Step("UPDATE ENTRANCE_CARD SET "
                + "CARD_THUMB_URL = (SELECT e.thumb FROM lsp_entrance_cover e WHERE e.card_name = ENTRANCE_CARD.CARD_NAME), "
                + "LOCAL_IMG_PATH = (SELECT e.img FROM lsp_entrance_cover e WHERE e.card_name = ENTRANCE_CARD.CARD_NAME), "
                + "LOCAL_IMG_SEL_PATH = (SELECT e.sel FROM lsp_entrance_cover e WHERE e.card_name = ENTRANCE_CARD.CARD_NAME) "
                + "WHERE CARD_NAME IN (SELECT card_name FROM lsp_entrance_cover WHERE keep = 0)"));
        steps.add(new Step("DELETE FROM lsp_entrance_cover WHERE keep = 0"));
        if (covers.isEmpty()) steps.add(new Step("DROP TABLE lsp_entrance_cover"));
    }
}
