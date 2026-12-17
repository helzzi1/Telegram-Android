"""Checks for local dialog-preview refresh; Android UI requires device testing."""
import pathlib
import sqlite3
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2] / 'TMessagesProj/src/main/java/org/telegram'


class DialogPreviewTest(unittest.TestCase):
    def test_live_and_saved_candidates_after_forgetting_copies(self):
        db = sqlite3.connect(':memory:')
        db.executescript('''
            CREATE TABLE messages_v2(uid INTEGER, mid INTEGER, date INTEGER);
            CREATE TABLE modegram_deleted_messages(uid INTEGER, mid INTEGER, date INTEGER);
            INSERT INTO messages_v2 VALUES(1, 10, 100), (1, 11, 110), (2, 90, 900);
            INSERT INTO modegram_deleted_messages VALUES(1, 12, 120), (1, 13, 130);
        ''')
        def candidate():
            live = db.execute('SELECT mid, date FROM messages_v2 WHERE uid = ? AND date != 0 ORDER BY date DESC, mid DESC LIMIT 1', (1,)).fetchone()
            saved = db.execute('SELECT mid, date FROM modegram_deleted_messages WHERE uid = ? ORDER BY mid DESC LIMIT 1', (1,)).fetchone()
            return max((row for row in (live, saved) if row), key=lambda row: (row[1], row[0]))
        self.assertEqual(candidate()[0], 13)
        db.execute('DELETE FROM modegram_deleted_messages WHERE uid = 1 AND mid = 13')
        self.assertEqual(candidate()[0], 12)
        db.execute('DELETE FROM modegram_deleted_messages WHERE uid = 1 AND mid = 12')
        self.assertEqual(candidate()[0], 11)
        db.close()

    def test_refresh_does_not_change_server_dialog_or_overwrite_new_update(self):
        controller = (ROOT / 'messenger/MessagesController.java').read_text()
        storage = (ROOT / 'messenger/MessagesStorage.java').read_text()
        chat = (ROOT / 'ui/ChatActivity.java').read_text()
        method = controller[controller.index('public void refreshModeGramDialogPreview'):controller.index('public void markDialogMessageAsDeleted')]
        self.assertIn('current.get(0) != expected', method)
        self.assertIn('NotificationCenter.dialogsNeedReload', method)
        self.assertNotIn('top_message =', method)
        self.assertIn('refreshModeGramDialogPreview(localDialogId, localCopy.getId())', chat)
        load = storage[storage.index('public void loadModeGramDialogPreview'):storage.index('/** Remove one archived copy', storage.index('public void loadModeGramDialogPreview'))]
        self.assertIn('DeletedMessageArchive.listWindow', load)
        self.assertIn('ORDER BY date DESC, mid DESC LIMIT 1', load)
        self.assertNotIn('UPDATE dialogs', load)


if __name__ == '__main__':
    unittest.main()
