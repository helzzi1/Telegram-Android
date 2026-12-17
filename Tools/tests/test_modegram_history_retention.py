"""History capture checks; Android display and Telegram updates require device tests."""
import pathlib
import sqlite3
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
JAVA = ROOT / 'TMessagesProj/src/main/java/org/telegram/messenger'


class HistoryRetentionTest(unittest.TestCase):
    def test_batched_descending_scan_has_no_gaps_or_duplicates(self):
        db = sqlite3.connect(':memory:')
        try:
            db.execute('CREATE TABLE messages_v2(uid INTEGER, mid INTEGER)')
            ids = list(range(1, 1201))
            db.executemany('INSERT INTO messages_v2 VALUES (?, ?)', [(7, n) for n in ids])
            db.execute('INSERT INTO messages_v2 VALUES (?, ?)', (7, -1))
            db.execute('INSERT INTO messages_v2 VALUES (?, ?)', (8, 100))
            before = 901
            visited = []
            while True:
                rows = db.execute('SELECT mid FROM messages_v2 WHERE uid = ? AND mid > 0 AND mid < ? ORDER BY mid DESC LIMIT 200', (7, before)).fetchall()
                if not rows:
                    break
                batch = [x[0] for x in rows]
                visited.extend(batch)
                before = batch[-1]
            self.assertEqual(visited, list(range(900, 0, -1)))
        finally:
            db.close()

    def test_capture_is_bounded_and_uses_normal_safety_checks(self):
        archive = (JAVA / 'modegram/DeletedMessageArchive.java').read_text(encoding='utf-8')
        part = archive[archive.index('public static ArrayList<Integer> captureCachedHistory('):archive.index('// The native SQLite wrapper', archive.index('public static ArrayList<Integer> captureCachedHistory('))]
        self.assertIn('LIMIT 200', part)
        self.assertIn('captureRemoteDeletions(db, dialogId, ids, deletedAt)', part)
        self.assertIn('before = ids.get(ids.size() - 1)', part)
        self.assertIn('DialogObject.isEncryptedDialog(dialogId)', part)
        self.assertIn('previewLimit - preview.size()', part)

    def test_user_clear_saves_before_deletion_and_does_not_erase_archive(self):
        storage = (JAVA / 'MessagesStorage.java').read_text(encoding='utf-8')
        start = storage.index('public void deleteDialog(long did, int messagesOnly)')
        part = storage[start:storage.index('public void onDeleteQueryComplete(', start)]
        self.assertIn('(messagesOnly == 0 || messagesOnly == 1)', part)
        self.assertIn('ModeGramSettings.isAntiDeletionEnabled()', part)
        self.assertLess(part.index('captureCachedHistory(database, did'),
                        part.index('DELETE FROM messages_v2 WHERE uid = '))
        disabled = part[part.index('} else if (did != 0 && !DialogObject.isEncryptedDialog(did))'):part.index('} else {\n                        DeletedMessageArchive.clearDialog(database, did);')]
        self.assertIn('markDeletedDialog(database, did)', disabled)
        self.assertNotIn('clearDialog(database, did)', disabled)
        self.assertIn('messagesOnly == 1 && !modeGramPreview.isEmpty()', part)


if __name__ == '__main__':
    unittest.main()
