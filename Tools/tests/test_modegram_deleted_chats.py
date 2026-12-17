"""Local deleted-chat access regressions; UI and Android file loading need device tests."""
import pathlib
import sqlite3
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
JAVA = ROOT / 'TMessagesProj/src/main/java/org/telegram'
RES = ROOT / 'TMessagesProj/src/main/res'


class DeletedChatsTest(unittest.TestCase):
    def test_marker_only_created_for_known_safe_dialog_with_saved_rows(self):
        db = sqlite3.connect(':memory:')
        try:
            db.executescript('''CREATE TABLE dialogs(did INTEGER PRIMARY KEY, ttl_period INTEGER);
                CREATE TABLE modegram_deleted_dialogs(uid INTEGER PRIMARY KEY);
                CREATE TABLE modegram_deleted_messages(uid INTEGER, mid INTEGER);
                INSERT INTO dialogs VALUES(1, 0), (2, NULL), (3, 60), (4, 0);
                INSERT INTO modegram_deleted_messages VALUES(1, 1), (2, 1), (3, 1);''')
            sql = '''INSERT OR IGNORE INTO modegram_deleted_dialogs(uid)
                SELECT d.did FROM dialogs AS d WHERE d.did = ? AND d.ttl_period = 0
                AND EXISTS (SELECT 1 FROM modegram_deleted_messages AS a WHERE a.uid = d.did)'''
            for uid in (1, 2, 3, 4, 5):
                db.execute(sql, (uid,))
            self.assertEqual(db.execute('SELECT uid FROM modegram_deleted_dialogs').fetchall(), [(1,)])
            archive = (JAVA / 'messenger/modegram/DeletedMessageArchive.java').read_text(encoding='utf-8')
            part = archive[archive.index('public static void markDeletedDialog('):archive.index('public static ArrayList<Long> listDeletedDialogs(')]
            self.assertIn('d.ttl_period = 0', part)
            self.assertLess(part.index('DELETE FROM modegram_deleted_dialogs'), part.index('INSERT OR IGNORE INTO modegram_deleted_dialogs'))
        finally:
            db.close()

    def test_browsing_is_bounded_local_and_media_requires_tap(self):
        storage = (JAVA / 'messenger/MessagesStorage.java').read_text(encoding='utf-8')
        part = storage[storage.index('public void loadModeGramDeletedHistory('):storage.index('/** Remove one archived copy', storage.index('public void loadModeGramDeletedHistory('))]
        self.assertIn('listWindow(database, did, 1, maxId, 51, false)', part)
        self.assertNotIn('sendRequest(', part)
        page = (JAVA / 'ui/ModeGramDeletedChatsActivity.java').read_text(encoding='utf-8')
        self.assertIn('messages.size() > 50', page)
        self.assertIn('messages.get(messages.size() - 1).id - 1', page)
        self.assertIn('id == NotificationCenter.modeGramDeletedArchiveCleared', page)
        self.assertIn('row.setOnClickListener(v -> openOrDownload(message))', page)
        start = page.index('private void openOrDownload(')
        self.assertIn('getFileLoader().loadFile(', page[start:])
        self.assertNotIn('loadFile(', page[:start])
        settings = (JAVA / 'ui/ModeGramSettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('presentFragment(new ModeGramDeletedChatsActivity())', settings)

    def test_all_languages_have_viewer_labels(self):
        keys = {'ModeGramDeletedChats', 'ModeGramDeletedChatsInfo', 'ModeGramDeletedChatsEmpty',
                'ModeGramLoadOlder', 'ModeGramFromYou', 'ModeGramFromOthers', 'ModeGramOpenMedia',
                'ModeGramMediaDownloading', 'ModeGramMediaReady'}
        for locale in ('values', 'values-ru', 'values-uk'):
            strings = ET.parse(RES / locale / 'strings.xml').getroot().findall('string')
            names = [item.get('name') for item in strings]
            for key in keys:
                self.assertEqual(names.count(key), 1, (locale, key))


if __name__ == '__main__':
    unittest.main()
