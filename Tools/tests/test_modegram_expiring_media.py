"""Tests of expiring-media metadata policy; not Android/TL/network integration."""
import pathlib
import sqlite3
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
JAVA = ROOT / 'TMessagesProj/src/main/java/org/telegram'
RES = ROOT / 'TMessagesProj/src/main/res'


class ExpiringMediaTest(unittest.TestCase):
    def test_capture_is_metadata_only_and_preserves_lifecycle(self):
        archive = (JAVA / 'messenger/modegram/ExpiringMediaArchive.java').read_text(encoding='utf-8')
        for fragment in ('ModeGramSettings.isAntiDeletionEnabled()',
                         'DialogObject.isEncryptedDialog(did)',
                         'cursor.isNull(1)', 'cursor.intValue(1) != 0',
                         'message.ttl_period != 0', 'message.expire_date != 0',
                         'media.ttl_seconds <= 0', 'DeletedMessagePolicy.matchesIdentity(',
                         'insert.bindByteBuffer(3, data)'):
            self.assertIn(fragment, archive)
        self.assertNotIn('loadFile(', archive)
        self.assertNotIn('deleteFiles(', archive)
        storage = (JAVA / 'messenger/MessagesStorage.java').read_text(encoding='utf-8')
        part = storage[storage.index('public void emptyMessagesMedia('):]
        self.assertLess(part.index('ExpiringMediaArchive.capture('), part.index('addFilesToDelete('))
        self.assertIn('addFilesToDelete(', part)
        normal = (JAVA / 'messenger/modegram/DeletedMessageArchive.java').read_text(encoding='utf-8')
        self.assertIn('ExpiringMediaArchive.capture(db, dialogId, messageIds, deletedAt)', normal)
        self.assertIn('ExpiringMediaArchive.clearDialog(db, dialogId)', normal)
        self.assertIn('ExpiringMediaArchive.clear(db)', normal)

    def test_only_safe_live_or_confirmed_orphan_dialogs_are_visible(self):
        db = sqlite3.connect(':memory:')
        try:
            db.executescript('''CREATE TABLE dialogs(did INTEGER PRIMARY KEY, ttl_period INTEGER);
                CREATE TABLE modegram_deleted_dialogs(uid INTEGER PRIMARY KEY);
                CREATE TABLE modegram_expiring_media(uid INTEGER, mid INTEGER, data BLOB, saved_at INTEGER);
                INSERT INTO dialogs VALUES(1, 0), (2, NULL), (3, 60);
                INSERT INTO modegram_deleted_dialogs VALUES(2), (3), (4);
                INSERT INTO modegram_expiring_media VALUES(1,10,X'01',1),(2,10,X'02',1),
                    (3,10,X'03',1),(4,10,X'04',1),(5,10,X'05',1);''')
            sql = '''SELECT DISTINCT a.uid FROM modegram_expiring_media AS a
                WHERE EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid AND d.ttl_period = 0)
                OR (NOT EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid)
                AND EXISTS (SELECT 1 FROM modegram_deleted_dialogs AS s WHERE s.uid = a.uid)) ORDER BY a.uid'''
            self.assertEqual(db.execute(sql).fetchall(), [(1,), (4,)])
            db.execute('DELETE FROM modegram_deleted_dialogs WHERE uid = 4')
            self.assertEqual(db.execute(sql).fetchall(), [(1,)])
        finally:
            db.close()

    def test_user_is_warned_and_viewer_is_manual(self):
        settings = (JAVA / 'ui/ModeGramSettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('new ModeGramDeletedChatsActivity(true)', settings)
        page = (JAVA / 'ui/ModeGramDeletedChatsActivity.java').read_text(encoding='utf-8')
        self.assertIn('ModeGramExpiringMediaInfo', page)
        self.assertIn('row.setOnClickListener(v -> openOrDownload(message))', page)
        for locale in ('values', 'values-ru', 'values-uk'):
            strings = ET.parse(RES / locale / 'strings.xml').getroot().findall('string')
            for name in ('ModeGramExpiringMedia', 'ModeGramExpiringMediaInfo'):
                self.assertEqual(sum(item.get('name') == name for item in strings), 1)


if __name__ == '__main__':
    unittest.main()
