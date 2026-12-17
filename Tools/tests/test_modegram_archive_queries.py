"""Exercise SQL extracted from the actual Java archive implementation.

SQLite here is Python's SQLite, not Telegram's Android JNI wrapper. These tests
check query behaviour only; they do not test TL decoding or UI integration.
"""
import pathlib
import re
import sqlite3
import unittest


SOURCE = (pathlib.Path(__file__).resolve().parents[2] /
          'TMessagesProj/src/main/java/org/telegram/messenger/modegram/DeletedMessageArchive.java')


def query_from_java(method, statement, terminator, order='DESC'):
    source = SOURCE.read_text(encoding='utf-8')
    start = source.index(' ' + method + '(')
    end = source.find('\n    public static ', start + 1)
    section = source[start:end if end >= 0 else len(source)]
    match = re.search(r'db\.' + statement + r'\(\s*(.*?)' + terminator, section, re.S)
    if not match:
        raise AssertionError('SQL expression not found for ' + method)
    expression = match.group(1)
    token_pattern = r'"([^"\\]*(?:\\.[^"\\]*)*)"|\b(order)\b'
    tokens = re.findall(token_pattern, expression)
    remainder = re.sub(token_pattern, '', expression)
    if not tokens or remainder.replace('+', '').strip():
        raise AssertionError('Unsupported SQL expression for ' + method)
    return ''.join(text if text else order for text, variable in tokens)


class ActualArchiveQueriesTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(':memory:')
        self.db.executescript('''
            CREATE TABLE dialogs (did INTEGER PRIMARY KEY, ttl_period INTEGER);
            CREATE TABLE messages_v2 (uid INTEGER, mid INTEGER, data BLOB,
                out INTEGER, ttl INTEGER, is_channel INTEGER, PRIMARY KEY(uid, mid));
            CREATE TABLE modegram_deleted_messages (uid INTEGER NOT NULL,
                mid INTEGER NOT NULL, data BLOB NOT NULL, deleted_at INTEGER NOT NULL,
                PRIMARY KEY(uid, mid));
            CREATE TABLE modegram_deleted_dialogs (uid INTEGER PRIMARY KEY);
            CREATE TABLE messages_holes (uid INTEGER, start INTEGER, end INTEGER);
        ''')

    def tearDown(self):
        self.db.close()

    def test_batch_capture_reuses_table_only_after_success(self):
        source = SOURCE.read_text(encoding='utf-8')
        start = source.index('public static HashMap<Long, ArrayList<Integer>> captureRemoteDeletions')
        end = source.index('private static void stepDone', start)
        batch = source[start:end]
        self.assertIn('boolean tableReady = false', batch)
        self.assertIn('captureRemoteDeletion(db, resolvedDialogId, id, deletedAt, tableReady)', batch)
        self.assertIn('tableReady = true', batch)
        capture = source[source.index('private static boolean captureRemoteDeletion'):]
        self.assertIn('if (!tableReady) {\n                ensureTable(db);', capture)

    def test_history_resorts_only_after_adding_archived_rows(self):
        storage = (SOURCE.parents[1] / 'MessagesStorage.java').read_text(encoding='utf-8')
        start = storage.index('boolean modeGramNeedsResort = false;')
        end = storage.index('if (mentions_unread != 0)', start)
        section = storage[start:end]
        self.assertIn('modeGramNeedsResort = !decoded.isEmpty();', section)
        self.assertIn('if (modeGramNeedsResort)', section)

    def test_complete_cache_proof_rejects_nonterminal_holes(self):
        storage_path = SOURCE.parents[1] / 'MessagesStorage.java'
        storage = storage_path.read_text(encoding='utf-8')
        marker = 'SELECT 1 FROM messages_holes WHERE uid = ? AND (start != 1 OR end != 1) LIMIT 1'
        self.assertIn(marker, storage, str(storage_path))
        self.db.executemany('INSERT INTO messages_holes VALUES (?, ?, ?)',
                            [(1, 1, 1), (2, 1, 1), (2, 30, 60), (3, 0, 20)])
        self.assertIsNone(self.db.execute(marker, (1,)).fetchone())
        self.assertIsNotNone(self.db.execute(marker, (2,)).fetchone())
        self.assertIsNotNone(self.db.execute(marker, (3,)).fetchone())
        self.assertIsNone(self.db.execute(marker, (4,)).fetchone())
        # A missing terminal marker is not proof of completion; the Java caller
        # additionally requires isEnd before it runs this query.

    def test_actual_capture_query_distinguishes_unknown_ttl(self):
        sql = query_from_java('captureRemoteDeletion', 'queryFinalized', r',\s*dialogId')
        self.db.executemany('INSERT INTO dialogs VALUES (?, ?)', [(1, 0), (2, 60), (3, None)])
        self.db.executemany('INSERT INTO messages_v2 VALUES (?, 10, ?, 0, 0, 0)',
                            [(i, str(i).encode()) for i in (1, 2, 3, 4)])
        self.assertEqual(self.db.execute(sql, (1, 10)).fetchone(), (b'1', 0, 0, 0))
        self.assertEqual(self.db.execute(sql, (2, 10)).fetchone()[3], 60)
        self.assertIsNone(self.db.execute(sql, (3, 10)).fetchone()[3])
        self.assertIsNone(self.db.execute(sql, (4, 10)).fetchone()[3])
        self.assertIsNone(self.db.execute(sql, (1, 11)).fetchone())

    def test_failed_expiry_purge_must_not_enable_archive_reads(self):
        storage = (SOURCE.parents[1] / 'MessagesStorage.java').read_text(encoding='utf-8')
        method = storage[storage.index('public void setDialogTtl('):storage.index('public ArrayList<File> getDatabaseFiles()')]
        self.assertIn('confirmedByServer && ttl == 0', method)
        self.assertLess(method.index('DeletedMessageArchive.clearDialog(database, did)'),
                        method.index('UPDATE dialogs SET ttl_period = %d'))
        sql = query_from_java('get', 'queryFinalized', r',\s*dialogId')
        self.db.execute('INSERT INTO dialogs VALUES (1, 60)')
        self.db.execute('INSERT INTO modegram_deleted_messages VALUES (1, 10, ?, 1)', (b'old',))
        self.db.execute("CREATE TRIGGER fail_purge BEFORE DELETE ON modegram_deleted_messages BEGIN SELECT RAISE(FAIL, 'purge failed'); END")
        with self.assertRaises(sqlite3.IntegrityError):
            self.db.execute('DELETE FROM modegram_deleted_messages WHERE uid = ?', (1,))
            self.db.execute('UPDATE dialogs SET ttl_period = 0 WHERE did = 1')
        self.assertIsNone(self.db.execute(sql, (1, 10)).fetchone())
        self.db.execute('DROP TRIGGER fail_purge')
        self.db.execute('DELETE FROM modegram_deleted_messages WHERE uid = ?', (1,))
        self.db.execute('UPDATE dialogs SET ttl_period = 0 WHERE did = 1')
        self.assertIsNone(self.db.execute(sql, (1, 10)).fetchone())

    def test_actual_single_query_requires_safe_ttl_and_no_live_row(self):
        sql = query_from_java('get', 'queryFinalized', r',\s*dialogId')
        self.db.executemany('INSERT INTO dialogs VALUES (?, ?)', [(1, 0), (2, 60), (3, None)])
        self.db.executemany('INSERT INTO modegram_deleted_messages VALUES (?, 10, ?, 1)',
                            [(1, b'one'), (2, b'two'), (3, b'three'), (4, b'four')])
        self.assertEqual(self.db.execute(sql, (1, 10)).fetchone(), (b'one', 1))
        for did in (2, 3, 4):
            self.assertIsNone(self.db.execute(sql, (did, 10)).fetchone())
        self.db.execute('INSERT INTO messages_v2 VALUES (?, ?, ?, 0, 0, 0)', (1, 10, b'live'))
        self.assertIsNone(self.db.execute(sql, (1, 10)).fetchone())

    def test_complete_initial_cache_can_query_archive_before_oldest_live(self):
        self.db.execute('INSERT INTO dialogs VALUES (1, 0)')
        self.db.executemany('INSERT INTO messages_v2 VALUES (1, ?, ?, 0, 0, 0)',
                            [(99, b'live'), (100, b'live')])
        self.db.executemany('INSERT INTO modegram_deleted_messages VALUES (1, ?, ?, 1)',
                            [(95, b'a'), (80, b'b')])
        sql = query_from_java('listWindow', 'queryFinalized', r',\s*dialogId', 'DESC')
        self.assertEqual(self.db.execute(sql, (1, 99, 2147483647, 51)).fetchall(), [])
        rows = self.db.execute(sql, (1, 1, 2147483647, 51)).fetchall()
        self.assertEqual([r[0] for r in rows], [95, 80])

    def test_deleted_chat_snapshot_is_visible_only_without_live_dialog(self):
        sql = query_from_java('listWindow', 'queryFinalized', r',\s*dialogId', 'DESC')
        self.db.execute('INSERT INTO modegram_deleted_dialogs VALUES (1)')
        self.db.execute('INSERT INTO modegram_deleted_messages VALUES (1, 10, ?, 1)', (b'saved',))
        self.assertEqual([row[0] for row in self.db.execute(sql, (1, 1, 20, 51))], [10])
        self.db.execute('INSERT INTO dialogs VALUES (1, NULL)')
        self.assertEqual(self.db.execute(sql, (1, 1, 20, 51)).fetchall(), [])
        self.db.execute('UPDATE dialogs SET ttl_period = 60 WHERE did = 1')
        self.assertEqual(self.db.execute(sql, (1, 1, 20, 51)).fetchall(), [])
        self.db.execute('UPDATE dialogs SET ttl_period = 0 WHERE did = 1')
        self.assertEqual([row[0] for row in self.db.execute(sql, (1, 1, 20, 51))], [10])
        self.db.execute('INSERT INTO messages_v2 VALUES (1, 10, ?, 0, 0, 0)', (b'live',))
        self.assertEqual(self.db.execute(sql, (1, 1, 20, 51)).fetchall(), [])

    def test_actual_window_query_direction_bounds_and_live_duplicates(self):
        self.db.execute('INSERT INTO dialogs VALUES (1, 0)')
        self.db.executemany('INSERT INTO modegram_deleted_messages VALUES (1, ?, ?, 1)',
                            [(i, str(i).encode()) for i in range(10, 17)])
        self.db.execute('INSERT INTO messages_v2 VALUES (1, 13, ?, 0, 0, 0)', (b'live',))
        for order, expected in [('ASC', [11, 12, 14]), ('DESC', [15, 14, 12])]:
            sql = query_from_java('listWindow', 'queryFinalized', r',\s*dialogId', order)
            rows = self.db.execute(sql, (1, 11, 15, 3)).fetchall()
            self.assertEqual([r[0] for r in rows], expected)
        self.db.execute('UPDATE dialogs SET ttl_period = 10 WHERE did = 1')
        self.assertEqual(self.db.execute(sql, (1, 11, 15, 3)).fetchall(), [])


if __name__ == '__main__':
    unittest.main()
