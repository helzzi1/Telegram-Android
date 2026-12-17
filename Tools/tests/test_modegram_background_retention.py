"""Regression checks for offline/background deletion and safe TTL resolution.

Uses Python SQLite and source integration checks, not Telegram's Android runtime.
"""
import pathlib
import sqlite3
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
JAVA = ROOT / 'TMessagesProj/src/main/java/org/telegram/messenger'


class BackgroundRetentionTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(':memory:')
        self.db.executescript('''
            CREATE TABLE dialogs(did INTEGER PRIMARY KEY, ttl_period INTEGER);
            CREATE TABLE modegram_pending_ttl(did INTEGER PRIMARY KEY);
            CREATE TABLE modegram_deleted_messages(uid INTEGER, mid INTEGER);
        ''')

    def tearDown(self):
        self.db.close()

    def confirm_unknown(self, did, ttl):
        if self.db.execute('SELECT 1 FROM modegram_pending_ttl WHERE did = ?', (did,)).fetchone():
            return
        row = self.db.execute('SELECT ttl_period FROM dialogs WHERE did = ?', (did,)).fetchone()
        if row is None or row[0] is not None:
            return
        self.db.execute('DELETE FROM modegram_deleted_messages WHERE uid = ?', (did,))
        self.db.execute('UPDATE dialogs SET ttl_period = ? WHERE did = ? AND ttl_period IS NULL', (ttl, did))

    def test_server_confirmed_placeholder_can_be_captured_later(self):
        self.db.execute('INSERT INTO dialogs VALUES (1, NULL)')
        self.confirm_unknown(1, 0)
        self.assertEqual(self.db.execute('SELECT ttl_period FROM dialogs WHERE did = 1').fetchone(), (0,))

    def test_pending_local_change_is_not_overridden_by_dialog_refresh(self):
        self.db.execute('INSERT INTO dialogs VALUES (1, NULL)')
        self.db.execute('INSERT INTO modegram_pending_ttl VALUES (1)')
        self.confirm_unknown(1, 0)
        self.assertEqual(self.db.execute('SELECT ttl_period FROM dialogs WHERE did = 1').fetchone(), (None,))

    def test_expiry_and_known_states_are_not_weakened(self):
        self.db.executemany('INSERT INTO dialogs VALUES (?, ?)', [(1, None), (2, 60), (3, 0)])
        self.db.execute('INSERT INTO modegram_deleted_messages VALUES (1, 100)')
        self.confirm_unknown(1, 60)
        self.confirm_unknown(2, 0)
        self.confirm_unknown(3, 60)
        self.assertEqual(self.db.execute('SELECT ttl_period FROM dialogs ORDER BY did').fetchall(), [(60,), (60,), (0,)])
        self.assertEqual(self.db.execute('SELECT * FROM modegram_deleted_messages').fetchall(), [])

    def test_controller_captures_before_deleting_for_push_and_updates(self):
        source = (JAVA / 'MessagesController.java').read_text(encoding='utf-8')
        for method, end in [('protected void deleteMessagesByPush(', 'public void checkChatInviter('),
                            ('if (deletedMessages != null) {\n            for (int a = 0, size = deletedMessages.size();', 'if (deletedQuickReplyMessages != null)')]:
            start = source.index(method)
            part = source[start:source.index(end, start)]
            self.assertLess(part.index('captureModeGramDeletedMessages('), part.index('markMessagesAsDeleted('))
        self.assertIn('refreshModeGramUnknownTtls(dialogsRes.dialogs)', source)
        self.assertIn('confirmModeGramUnknownTtls(dialogsRes.dialogs)', source)

    def test_local_delete_captures_before_storage_deletion(self):
        source = (JAVA / 'MessagesController.java').read_text(encoding='utf-8')
        start = source.index('final boolean modeGramKeepLocalDeletion')
        end = source.index('if (cacheOnly) {', start)
        part = source[start:end]
        self.assertIn('ModeGramSettings.isAntiDeletionEnabled()', part)
        self.assertIn('!DialogObject.isEncryptedDialog(dialogId)', part)
        self.assertLess(part.index('captureModeGramDeletedMessages(dialogId, ids)'),
                        part.index('markMessagesAsDeleted(dialogId, ids'))
        self.assertIn('notifyModeGramRemoteDeletion(localChannelId, ids, captured)', part)
        policy = (JAVA / 'modegram/DeletedMessagePolicy.java').read_text(encoding='utf-8')
        self.assertNotIn('incoming &&', policy)

    def test_confirmation_is_fail_closed_and_pending_state_is_persistent(self):
        source = (JAVA / 'MessagesStorage.java').read_text(encoding='utf-8')
        start = source.index('public void confirmModeGramUnknownTtls(')
        part = source[start:source.index('public void setDialogTtl(', start)]
        self.assertIn('modeGramTtlChangePending(did)', part)
        self.assertIn('cursor.isNull(0)', part)
        self.assertLess(part.index('DeletedMessageArchive.clearDialog(database, did)'), part.index('UPDATE dialogs SET ttl_period'))
        self.assertIn('AND ttl_period IS NULL', part)
        self.assertIn('CREATE TABLE IF NOT EXISTS modegram_pending_ttl', source)
        self.assertIn('INSERT OR IGNORE INTO modegram_pending_ttl', source)


if __name__ == '__main__':
    unittest.main()
