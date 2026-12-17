"""Regression checks for ModeGram's bounded database work; not a device benchmark."""
import pathlib
import sqlite3
import unittest

JAVA = pathlib.Path(__file__).resolve().parents[2] / 'TMessagesProj/src/main/java/org/telegram/messenger'


class ModeGramPerformanceTest(unittest.TestCase):
    def test_batched_unknown_ttl_lookup_preserves_pending_and_known_values(self):
        db = sqlite3.connect(':memory:')
        db.executescript('CREATE TABLE dialogs(did INTEGER PRIMARY KEY, ttl_period INTEGER);'
                         'CREATE TABLE modegram_pending_ttl(did INTEGER PRIMARY KEY);')
        db.executemany('INSERT INTO dialogs VALUES (?, ?)',
                       [(i, None if i % 3 == 0 else (0 if i % 3 == 1 else 60)) for i in range(1, 601)])
        db.executemany('INSERT INTO modegram_pending_ttl VALUES (?)', [(i,) for i in range(30, 601, 30)])
        ids = list(range(1, 651))
        found = []
        for start in range(0, len(ids), 200):
            batch = ids[start:start + 200]
            query = ('SELECT d.did FROM dialogs AS d WHERE d.did IN (' + ','.join(map(str, batch)) +
                     ') AND d.ttl_period IS NULL AND NOT EXISTS '
                     '(SELECT 1 FROM modegram_pending_ttl AS p WHERE p.did = d.did)')
            found.extend(row[0] for row in db.execute(query))
        self.assertEqual(set(found), {i for i in range(1, 601) if i % 3 == 0 and i % 30 != 0})
        query_without_pending_table = 'SELECT d.did FROM dialogs AS d WHERE d.did IN (3,30,99) AND d.ttl_period IS NULL'
        db.execute('DROP TABLE modegram_pending_ttl')
        self.assertEqual({row[0] for row in db.execute(query_without_pending_table)}, {3, 30, 99})
        db.close()
        source = (JAVA / 'MessagesStorage.java').read_text()
        part = source[source.index('public void findModeGramUnknownTtls'):source.index('public void confirmModeGramUnknownTtls')]
        self.assertIn('batch.size() == 200', part)
        self.assertIn('d.ttl_period IS NULL', part)
        self.assertIn('NOT EXISTS (SELECT 1 FROM modegram_pending_ttl', part)
        self.assertNotIn('modeGramTtlChangePending(did)', part)

    def test_ttl_confirmations_are_batched_and_requests_deduplicated(self):
        storage = (JAVA / 'MessagesStorage.java').read_text()
        part = storage[storage.index('public void confirmModeGramUnknownTtls'):storage.index('public void setDialogTtl')]
        self.assertLess(part.index('database.beginTransaction()'), part.index('for (TLRPC.Dialog dialog : dialogs)'))
        self.assertIn('if (transactionStarted) database.commitTransaction()', part)
        self.assertLess(part.index('DeletedMessageArchive.clearDialog(database, did)'), part.index('UPDATE dialogs SET ttl_period'))
        controller = (JAVA / 'MessagesController.java').read_text()
        part = controller[controller.index('private void refreshModeGramUnknownTtls'):controller.index('private final LongSparseArray<Long> peerDialogsRequested')]
        self.assertIn('modeGramTtlChecksInFlight.add(dialog.id)', part)
        self.assertIn('modeGramTtlChecksInFlight.removeAll(requested)', part)
        self.assertIn('modeGramTtlChecksInFlight.remove(did)', part)
        self.assertLess(part.index('confirmModeGramUnknownTtls('), part.index('modeGramTtlChecksInFlight.removeAll(requested)'))

    def test_expiring_media_table_is_checked_once_per_capture_batch(self):
        source = (JAVA / 'modegram/ExpiringMediaArchive.java').read_text()
        part = source[source.index('public static void capture('):source.index('public static ArrayList<Long> listDialogs')]
        self.assertIn('boolean tableReady = false', part)
        self.assertIn('if (!tableReady)', part)
        self.assertLess(part.index('ensureTable(db)'), part.index('tableReady = true'))


if __name__ == '__main__':
    unittest.main()
