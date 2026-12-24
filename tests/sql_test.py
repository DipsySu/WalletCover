"""Runs the cover statements on a stand-in wallet database. Needs a JDK and Python 3."""
import sqlite3
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "app/src/main/java/io/github/dipsysu/walletcover/CoverSql.java"
A = "file:///data/user/0/com.finshell.wallet/files/cardcovers/lspcover-1-10.png"
A2 = "file:///data/user/0/com.finshell.wallet/files/cardcovers/lspcover-1-20.png"
B = "file:///data/user/0/com.finshell.wallet/files/cardcovers/lspcover-2-10.png"
KSU = "file:///data/user/0/com.finshell.wallet/files/cardcovers/Door.png"


class CoverSqlTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.classes = tempfile.TemporaryDirectory()
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", cls.classes.name,
                        str(SOURCE), str(ROOT / "tests/DumpPlan.java")], check=True)

    @classmethod
    def tearDownClass(cls):
        cls.classes.cleanup()

    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.db.executescript("""
            CREATE TABLE NFC_CARD (_id INTEGER PRIMARY KEY, DISPLAY_NAME TEXT, CARD_IMG TEXT);
            CREATE TABLE ENTRANCE_CARD (_id INTEGER PRIMARY KEY, CARD_NAME TEXT, CARD_THUMB_URL TEXT,
                LOCAL_IMG_PATH TEXT, LOCAL_IMG_SEL_PATH TEXT);
            INSERT INTO NFC_CARD VALUES (1, 'Door', 'https://s/door.png'), (2, 'Bus', 'https://s/bus.png'),
                (3, 'It''s', NULL);
            INSERT INTO ENTRANCE_CARD VALUES (1, 'Door', 'https://s/t.png', '/data/a.png', '/data/b.png');
        """)

    def apply(self, covers, entrance=True):
        args = ["1" if entrance else "0"] + [part for cover in covers for part in cover]
        out = subprocess.run(["java", "-cp", self.classes.name, "io.github.dipsysu.walletcover.DumpPlan", *args],
                             check=True, capture_output=True, text=True, encoding="utf-8").stdout
        with self.db:
            for record in filter(None, out.split("\x1e")):
                sql, *params = record.split("\x1f")
                self.db.execute(sql, params)

    def image(self, name):
        return self.db.execute("SELECT CARD_IMG FROM NFC_CARD WHERE DISPLAY_NAME = ?", (name,)).fetchone()[0]

    def objects(self):
        return {row[0] for row in self.db.execute(
            "SELECT name FROM sqlite_master WHERE name LIKE 'lsp%' OR name LIKE 'local%'")}

    def test_force_and_restore(self):
        self.apply([("Door", A), ("It's", B)])
        self.assertEqual(self.image("Door"), A)
        self.assertEqual(self.image("It's"), B)
        self.assertEqual(self.image("Bus"), "https://s/bus.png")
        self.assertEqual(self.db.execute("SELECT CARD_THUMB_URL, LOCAL_IMG_PATH, LOCAL_IMG_SEL_PATH "
                                         "FROM ENTRANCE_CARD").fetchone(), (A, A, A))
        self.apply([("Door", A), ("It's", B)])  # every wallet start repeats it
        self.apply([])
        self.assertEqual(self.image("Door"), "https://s/door.png")
        # This card had no server value to go back to, so it keeps the last picture.
        self.assertEqual(self.image("It's"), B)
        self.assertEqual(self.db.execute("SELECT CARD_THUMB_URL, LOCAL_IMG_PATH, LOCAL_IMG_SEL_PATH "
                                         "FROM ENTRANCE_CARD").fetchone(),
                         ("https://s/t.png", "/data/a.png", "/data/b.png"))
        self.assertEqual(self.objects(), set())

    def test_server_refresh_is_reverted_and_remembered(self):
        self.apply([("Door", A)])
        self.db.execute("UPDATE NFC_CARD SET CARD_IMG = 'https://s/door-v2.png' WHERE _id = 1")
        self.assertEqual(self.image("Door"), A)
        self.db.execute("UPDATE NFC_CARD SET CARD_IMG = NULL WHERE _id = 1")
        self.assertEqual(self.image("Door"), A)
        self.db.execute("INSERT INTO NFC_CARD VALUES (9, 'Door', 'https://s/door-v3.png')")
        self.assertEqual(self.db.execute("SELECT CARD_IMG FROM NFC_CARD WHERE _id = 9").fetchone()[0], A)
        self.db.execute("DELETE FROM NFC_CARD WHERE _id = 9")
        self.db.execute("UPDATE NFC_CARD SET CARD_IMG = 'https://s/bus-v2.png' WHERE _id = 2")
        self.assertEqual(self.image("Bus"), "https://s/bus-v2.png")
        self.apply([("Bus", B)])
        # Card 1 goes back to its own newest server value, not to the one card 9 brought.
        self.assertEqual(self.image("Door"), "https://s/door-v2.png")
        self.assertEqual(self.image("Bus"), B)

    def test_replacing_the_picture_keeps_the_original(self):
        self.apply([("Door", A)])
        self.apply([("Door", A2)])
        self.assertEqual(self.image("Door"), A2)
        self.db.execute("UPDATE ENTRANCE_CARD SET CARD_THUMB_URL = 'https://s/t2.png'")
        self.apply([("Door", A2)])
        self.assertEqual(self.db.execute("SELECT CARD_THUMB_URL FROM ENTRANCE_CARD").fetchone()[0], A2)
        self.apply([])
        self.assertEqual(self.image("Door"), "https://s/door.png")
        self.assertEqual(self.db.execute("SELECT CARD_THUMB_URL FROM ENTRANCE_CARD").fetchone()[0],
                         "https://s/t2.png")

    def test_restore_defaults_clears_every_cover_and_preserves_latest_originals(self):
        self.apply([("Door", A), ("Bus", B)])
        self.assertEqual(self.image("Door"), A)
        self.assertEqual(self.image("Bus"), B)
        self.assertEqual(self.db.execute("SELECT CARD_THUMB_URL, LOCAL_IMG_PATH, LOCAL_IMG_SEL_PATH "
                                         "FROM ENTRANCE_CARD").fetchone(), (A, A, A))

        # While enabled, the NFC trigger remembers the wallet's newest server cover.
        self.db.execute("UPDATE NFC_CARD SET CARD_IMG = 'https://s/door-v2.png' WHERE _id = 1")
        self.assertEqual(self.image("Door"), A)
        # The entrance list has no trigger, so its newest server values are collected on its next sync.
        self.db.execute("UPDATE ENTRANCE_CARD SET CARD_THUMB_URL = 'https://s/t2.png', "
                        "LOCAL_IMG_PATH = '/data/a2.png', LOCAL_IMG_SEL_PATH = '/data/b2.png'")
        self.apply([("Door", A), ("Bus", B)])

        self.apply([])  # The settings page's global restore-defaults action.
        self.assertEqual(self.image("Door"), "https://s/door-v2.png")
        self.assertEqual(self.image("Bus"), "https://s/bus.png")
        self.assertEqual(self.db.execute("SELECT CARD_THUMB_URL, LOCAL_IMG_PATH, LOCAL_IMG_SEL_PATH "
                                         "FROM ENTRANCE_CARD").fetchone(),
                         ("https://s/t2.png", "/data/a2.png", "/data/b2.png"))
        self.assertEqual(self.db.execute("SELECT COUNT(*) FROM NFC_CARD").fetchone()[0], 3)
        self.assertEqual(self.objects(), set())

        # Repeating the action is safe and the wallet can update normally afterwards.
        self.apply([])
        self.db.execute("UPDATE NFC_CARD SET CARD_IMG = 'https://s/door-v3.png' WHERE _id = 1")
        self.assertEqual(self.image("Door"), "https://s/door-v3.png")
        self.assertEqual(self.objects(), set())

    def test_takes_over_from_the_kernelsu_module(self):
        self.db.executescript(f"""
            CREATE TABLE local_card_cover (display_name TEXT PRIMARY KEY, uri TEXT NOT NULL);
            INSERT INTO local_card_cover VALUES ('Door', '{KSU}');
            UPDATE NFC_CARD SET CARD_IMG = '{KSU}' WHERE _id = 1;
            UPDATE ENTRANCE_CARD SET CARD_THUMB_URL = '{KSU}', LOCAL_IMG_PATH = '{KSU}', LOCAL_IMG_SEL_PATH = '{KSU}';
            CREATE TRIGGER local_cover_upd AFTER UPDATE OF CARD_IMG ON NFC_CARD FOR EACH ROW
            WHEN EXISTS (SELECT 1 FROM local_card_cover c
                         WHERE c.display_name = NEW.DISPLAY_NAME AND c.uri != NEW.CARD_IMG)
            BEGIN UPDATE NFC_CARD SET CARD_IMG = (SELECT uri FROM local_card_cover
                  WHERE display_name = NEW.DISPLAY_NAME) WHERE _id = NEW._id; END;
        """)
        self.apply([])  # enabled, nothing chosen yet: the old module keeps working
        self.assertEqual(self.objects(), {"local_card_cover", "local_cover_upd"})
        self.assertEqual(self.image("Door"), KSU)
        self.apply([("Door", A)])
        self.assertEqual(self.image("Door"), A)
        self.assertFalse({name for name in self.objects() if name.startswith("local")})
        # The server value was already lost, so removal leaves the last picture in place.
        self.apply([])
        self.assertEqual(self.image("Door"), A)
        self.assertEqual(self.objects(), set())

    def images(self):
        return self.db.execute("SELECT _id, CARD_IMG FROM NFC_CARD ORDER BY _id").fetchall()

    def test_cards_of_one_name_go_back_to_their_own_pictures(self):
        self.db.execute("INSERT INTO NFC_CARD VALUES (4, 'Door', 'https://s/office.png')")
        self.apply([("Door", A)])
        self.assertEqual(self.images()[0::3], [(1, A), (4, A)])
        self.db.execute("UPDATE NFC_CARD SET CARD_IMG = 'https://s/office-v2.png' WHERE _id = 4")
        self.assertEqual(self.images()[3], (4, A))
        self.apply([("Door", A)])
        self.apply([])
        self.assertEqual(self.images()[0::3], [(1, "https://s/door.png"), (4, "https://s/office-v2.png")])
        self.assertEqual(self.objects(), set())

    def test_upgrade_from_the_first_version(self):
        # What 1.0.0 left: one original per name and triggers that know no per-card table.
        self.db.executescript(f"""
            INSERT INTO NFC_CARD VALUES (4, 'Door', '{A}');
            UPDATE NFC_CARD SET CARD_IMG = '{A}' WHERE _id = 1;
            CREATE TABLE lsp_card_cover (display_name TEXT PRIMARY KEY, uri TEXT NOT NULL, original TEXT,
                keep INTEGER NOT NULL DEFAULT 1);
            INSERT INTO lsp_card_cover VALUES ('Door', '{A}', 'https://s/door.png', 1);
            CREATE TRIGGER lsp_cover_upd_v1 AFTER UPDATE OF CARD_IMG ON NFC_CARD FOR EACH ROW
            WHEN EXISTS (SELECT 1 FROM lsp_card_cover c
                         WHERE c.display_name = NEW.DISPLAY_NAME AND c.uri IS NOT NEW.CARD_IMG)
            BEGIN UPDATE NFC_CARD SET CARD_IMG = (SELECT uri FROM lsp_card_cover
                  WHERE display_name = NEW.DISPLAY_NAME) WHERE _id = NEW._id; END;
        """)
        self.apply([("Door", A)])
        self.assertNotIn("lsp_cover_upd_v1", self.objects())
        self.db.execute("UPDATE NFC_CARD SET CARD_IMG = 'https://s/office.png' WHERE _id = 4")
        self.assertEqual(self.images()[3], (4, A))
        self.apply([])
        # Card 1 has only the value kept by name. Card 4 has its own since the upgrade.
        self.assertEqual(self.images()[0::3], [(1, "https://s/door.png"), (4, "https://s/office.png")])
        self.assertEqual(self.objects(), set())

    def test_without_the_entrance_table(self):
        self.db.execute("DROP TABLE ENTRANCE_CARD")
        self.apply([("Door", A)], entrance=False)
        self.assertEqual(self.image("Door"), A)
        self.apply([], entrance=False)
        self.assertEqual(self.image("Door"), "https://s/door.png")


if __name__ == "__main__":
    print("SQLite", sqlite3.sqlite_version, file=sys.stderr)
    unittest.main()
