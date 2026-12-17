"""SQL and source checks for local edit history, not Android or server integration."""
import pathlib
import sqlite3
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
JAVA = ROOT / 'TMessagesProj/src/main/java/org/telegram'
RES = ROOT / 'TMessagesProj/src/main/res'


class EditedHistoryTest(unittest.TestCase):
    def test_history_is_account_local_ordered_and_fails_closed_for_ttl(self):
        db = sqlite3.connect(':memory:')
        db.executescript('''
            CREATE TABLE dialogs(did INTEGER PRIMARY KEY, ttl_period INTEGER);
            CREATE TABLE modegram_deleted_dialogs(uid INTEGER PRIMARY KEY);
            CREATE TABLE modegram_edited_messages(id INTEGER PRIMARY KEY AUTOINCREMENT, uid INTEGER NOT NULL,
                mid INTEGER NOT NULL, text TEXT NOT NULL, saved_at INTEGER NOT NULL);
            CREATE INDEX modegram_edited_uid_mid ON modegram_edited_messages(uid, mid, id);
            INSERT INTO dialogs VALUES (1, 0), (2, NULL), (3, 60);
            INSERT INTO modegram_deleted_dialogs VALUES (4);
            INSERT INTO modegram_edited_messages(uid,mid,text,saved_at) VALUES
                (1,5,'first',1),(1,5,'second',2),(1,6,'other',3),
                (2,5,'unknown',4),(3,5,'ttl',5),(4,5,'deleted chat',6),(5,5,'unconfirmed',7);
        ''')
        q = ('SELECT a.text FROM modegram_edited_messages AS a WHERE a.uid = ? AND a.mid = ? AND '
             '(EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid AND d.ttl_period = 0) OR '
             '(NOT EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid) AND '
             'EXISTS (SELECT 1 FROM modegram_deleted_dialogs AS s WHERE s.uid = a.uid))) '
             'ORDER BY a.id DESC LIMIT 100')
        get = lambda did: [row[0] for row in db.execute(q, (did, 5))]
        self.assertEqual(get(1), ['second', 'first'])
        self.assertEqual(get(2), [])
        self.assertEqual(get(3), [])
        self.assertEqual(get(4), ['deleted chat'])
        self.assertEqual(get(5), [])
        db.execute('DELETE FROM modegram_edited_messages WHERE uid = ? AND mid = ?', (1, 5))
        self.assertEqual(get(1), [])
        self.assertEqual(db.execute('SELECT text FROM modegram_edited_messages WHERE uid=1').fetchall(), [('other',)])
        db.close()

    def test_update_is_captured_before_cache_overwrite_and_safety_checks_apply(self):
        controller = (JAVA / 'messenger/MessagesController.java').read_text()
        begin = controller.index('if (editingMessages != null) {')
        part = controller[begin:begin + 1200]
        self.assertLess(part.index('captureModeGramEditedMessages('), part.index('putMessages('))
        archive = (JAVA / 'messenger/modegram/EditedMessageArchive.java').read_text()
        for fragment in ('!ModeGramSettings.isEditedHistoryEnabled()', 'DialogObject.isEncryptedDialog(did)',
                         'cursor.isNull(2)', 'cursor.intValue(2) != 0', 'MessageObject.isSecretMedia(message)',
                         'DeletedMessagePolicy.matchesIdentity', 'TextUtils.equals(oldText, newText)',
                         'edited.edit_date != 0 && old.edit_date > edited.edit_date', 'previousInBatch.put'):
            self.assertIn(fragment, archive)
        self.assertNotIn('loadFile(', archive)

    def test_toggle_and_menu_and_cleanup(self):
        settings = (JAVA / 'messenger/modegram/ModeGramSettings.java').read_text()
        self.assertIn('getBoolean(EDITED_HISTORY, true)', settings)
        ui = (JAVA / 'ui/ModeGramSettingsActivity.java').read_text()
        self.assertIn('ModeGramSettings.setEditedHistoryEnabled(enabled)', ui)
        chat = (JAVA / 'ui/ChatActivity.java').read_text()
        self.assertIn('OPTION_MODEGRAM_EDIT_HISTORY', chat)
        self.assertIn('loadModeGramEditedHistory(', chat)
        storage = (JAVA / 'messenger/MessagesStorage.java').read_text()
        self.assertIn('EditedMessageArchive.remove(database, dialogId, messageId)', storage)
        archive = (JAVA / 'messenger/modegram/DeletedMessageArchive.java').read_text()
        self.assertIn('EditedMessageArchive.clearDialog(db, dialogId)', archive)
        self.assertIn('EditedMessageArchive.clear(db)', archive)
        for locale in ('values', 'values-ru', 'values-uk'):
            names = {node.get('name') for node in ET.parse(RES / locale / 'strings.xml').getroot().findall('string')}
            self.assertTrue({'ModeGramEditedHistory', 'ModeGramEditedHistoryInfo', 'ModeGramEditedHistoryEmpty',
                             'ModeGramEditedHistoryNoText', 'ModeGramEditedHistoryLimit'} <= names)


if __name__ == '__main__':
    unittest.main()
