"""SQLite-level regression tests for the disabled ModeGram archive prototype.

These tests do not replace Android integration or TL serialization tests.
Run with: python3 -m unittest discover -s Tools/tests
"""
import sqlite3
import unittest


class ArchiveSqlTests(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(':memory:')
        self.db.executescript('''
            CREATE TABLE dialogs (did INTEGER PRIMARY KEY, ttl_period INTEGER);
            CREATE TABLE messages_v2 (uid INTEGER, mid INTEGER, data BLOB,
                out INTEGER, ttl INTEGER, is_channel INTEGER, PRIMARY KEY(uid, mid));
            CREATE TABLE modegram_deleted_messages (uid INTEGER NOT NULL,
                mid INTEGER NOT NULL, data BLOB NOT NULL, deleted_at INTEGER NOT NULL,
                PRIMARY KEY(uid, mid));
        ''')

    def tearDown(self):
        self.db.close()

    def candidate(self, uid, mid):
        return self.db.execute('''SELECT m.data, m.out, m.ttl, d.ttl_period
            FROM messages_v2 AS m LEFT JOIN dialogs AS d ON d.did = m.uid
            WHERE m.uid = ? AND m.mid = ?''', (uid, mid)).fetchone()

    def test_expiration_is_available_and_unknown_is_not_zero(self):
        self.db.executemany('INSERT INTO dialogs VALUES (?, ?)', [(1, 0), (2, 60), (3, None)])
        self.db.executemany('INSERT INTO messages_v2 VALUES (?, ?, ?, 0, 0, 0)',
                            [(1, 8, b'a'), (2, 8, b'b'), (3, 8, b'c'), (4, 8, b'd')])
        self.assertEqual(self.candidate(1, 8)[3], 0)
        self.assertEqual(self.candidate(2, 8)[3], 60)
        self.assertIsNone(self.candidate(3, 8)[3])
        self.assertIsNone(self.candidate(4, 8)[3])
        self.assertIsNone(self.candidate(1, 9))

    def test_archive_identity_deduplication_and_deletion(self):
        insert = 'INSERT OR IGNORE INTO modegram_deleted_messages VALUES (?, ?, ?, ?)'
        self.db.execute(insert, (1, 5, b'first', 10))
        self.db.execute(insert, (1, 5, b'overwrite', 11))
        self.db.execute(insert, (2, 5, b'other', 12))
        self.db.execute('DELETE FROM modegram_deleted_messages WHERE uid = ? AND mid = ?', (1, 5))
        rows = self.db.execute('SELECT uid, data FROM modegram_deleted_messages').fetchall()
        self.assertEqual(rows, [(2, b'other')])

    def test_page_direction_starts_nearest_to_anchor(self):
        insert = 'INSERT INTO modegram_deleted_messages VALUES (?, ?, ?, ?)'
        self.db.executemany(insert, [(1, i, bytes([i]), i) for i in (11, 12, 13, 14)])
        query = ('SELECT mid FROM modegram_deleted_messages WHERE uid = ? AND mid >= ? '
                 'AND mid <= ? ORDER BY mid {} LIMIT ?')
        backward = self.db.execute(query.format('DESC'), (1, 11, 14, 2)).fetchall()
        forward = self.db.execute(query.format('ASC'), (1, 11, 14, 2)).fetchall()
        self.assertEqual(backward, [(14,), (13,)])
        self.assertEqual(forward, [(11,), (12,)])

    def test_archive_page_ignores_rows_still_present_in_live_storage(self):
        self.db.executemany('INSERT INTO modegram_deleted_messages VALUES (?, ?, ?, ?)',
                            [(1, 10, b'a', 1), (1, 11, b'b', 2), (2, 10, b'c', 3)])
        self.db.execute('INSERT INTO messages_v2 VALUES (?, ?, ?, 0, 0, 0)', (1, 10, b'live'))
        sql = '''SELECT a.mid FROM modegram_deleted_messages AS a
            WHERE a.uid = ? AND a.mid >= ? AND a.mid <= ?
            AND NOT EXISTS (SELECT 1 FROM messages_v2 AS live
                WHERE live.uid = a.uid AND live.mid = a.mid)
            ORDER BY a.mid DESC LIMIT ?'''
        self.assertEqual(self.db.execute(sql, (1, 1, 20, 101)).fetchall(), [(11,)])
        self.assertEqual(self.db.execute(sql, (2, 1, 20, 101)).fetchall(), [(10,)])

    def test_single_archive_read_rejects_live_duplicate(self):
        self.db.execute('INSERT INTO dialogs VALUES (?, ?)', (1, 0))
        self.db.execute('INSERT INTO modegram_deleted_messages VALUES (?, ?, ?, ?)', (1, 10, b'saved', 1))
        self.db.execute('INSERT INTO messages_v2 VALUES (?, ?, ?, 0, 0, 0)', (1, 10, b'live'))
        sql = '''SELECT a.data FROM modegram_deleted_messages AS a WHERE a.uid = ? AND a.mid = ?
            AND EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid AND d.ttl_period = 0)
            AND NOT EXISTS (SELECT 1 FROM messages_v2 AS live
                WHERE live.uid = a.uid AND live.mid = a.mid)'''
        self.assertIsNone(self.db.execute(sql, (1, 10)).fetchone())
        self.db.execute('DELETE FROM messages_v2 WHERE uid = ? AND mid = ?', (1, 10))
        self.assertEqual(self.db.execute(sql, (1, 10)).fetchone(), (b'saved',))

    def test_archive_reads_require_known_disabled_dialog_ttl(self):
        self.db.executemany('INSERT INTO dialogs VALUES (?, ?)', [(1, 0), (2, 60), (3, None)])
        self.db.executemany('INSERT INTO modegram_deleted_messages VALUES (?, ?, ?, ?)',
                            [(uid, 5, b'cached', 1) for uid in (1, 2, 3, 4)])
        visible = '''SELECT a.mid FROM modegram_deleted_messages AS a
            WHERE a.uid = ? AND a.mid >= ? AND a.mid <= ?
            AND EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid AND d.ttl_period = 0)
            AND NOT EXISTS (SELECT 1 FROM messages_v2 AS live
                WHERE live.uid = a.uid AND live.mid = a.mid)
            ORDER BY a.mid DESC LIMIT ?'''
        read = lambda uid: self.db.execute(visible, (uid, 1, 10, 10)).fetchall()
        self.assertEqual(read(1), [(5,)])
        for uid in (2, 3, 4):
            self.assertEqual(read(uid), [])
        self.db.execute('UPDATE dialogs SET ttl_period = 30 WHERE did = 1')
        self.assertEqual(read(1), [])
        # Hiding is not deletion: lifecycle cleanup is handled separately.
        self.assertEqual(self.db.execute(
            'SELECT count(*) FROM modegram_deleted_messages WHERE uid = 1').fetchone()[0], 1)

    def test_optimistic_auto_delete_disable_is_unknown_until_confirmation(self):
        self.db.execute('INSERT INTO dialogs VALUES (?, ?)', (1, 60))
        self.db.execute('INSERT INTO messages_v2 VALUES (?, ?, ?, 0, 0, 0)', (1, 8, b'cached'))
        # The local request to disable TTL is not a server confirmation.
        self.db.execute('UPDATE dialogs SET ttl_period = NULL WHERE did = ?', (1,))
        self.assertIsNone(self.candidate(1, 8)[3])
        # A successful, confirmed server update can establish zero.
        self.db.execute('UPDATE dialogs SET ttl_period = 0 WHERE did = ?', (1,))
        self.assertEqual(self.candidate(1, 8)[3], 0)

    def test_cached_zero_does_not_replace_unknown_ttl(self):
        self.db.executemany('INSERT INTO dialogs VALUES (?, ?)', [(1, None), (2, 0), (3, 60)])
        # Mirrors the conservative merge used for cached/full-info writes:
        # unknown or active TTL cannot become zero without explicit confirmation.
        def merge(uid, proposed):
            previous = self.db.execute('SELECT ttl_period FROM dialogs WHERE did = ?', (uid,)).fetchone()
            value = None if previous is not None and previous[0] != 0 and proposed == 0 else proposed
            self.db.execute('UPDATE dialogs SET ttl_period = ? WHERE did = ?', (value, uid))
        merge(1, 0)
        self.assertIsNone(self.db.execute('SELECT ttl_period FROM dialogs WHERE did = 1').fetchone()[0])
        merge(2, 0)
        self.assertEqual(self.db.execute('SELECT ttl_period FROM dialogs WHERE did = 2').fetchone()[0], 0)
        merge(3, 0)
        self.assertIsNone(self.db.execute('SELECT ttl_period FROM dialogs WHERE did = 3').fetchone()[0])
        merge(1, 60)
        self.assertEqual(self.db.execute('SELECT ttl_period FROM dialogs WHERE did = 1').fetchone()[0], 60)

    def test_provisional_dialog_ttl_remains_unknown_until_confirmed(self):
        self.db.execute('INSERT INTO dialogs VALUES (?, ?)', (1, None))
        self.db.execute('INSERT INTO messages_v2 VALUES (?, ?, ?, 0, 0, 0)', (1, 8, b'cached'))
        self.assertIsNone(self.candidate(1, 8)[3])
        self.db.execute('UPDATE dialogs SET ttl_period = ? WHERE did = ?', (0, 1))
        self.assertEqual(self.candidate(1, 8)[3], 0)

    def test_expiring_dialog_cleanup_does_not_reappear_after_ttl_disabled(self):
        self.db.executemany('INSERT INTO dialogs VALUES (?, ?)', [(1, 0), (2, 0)])
        self.db.executemany('INSERT INTO modegram_deleted_messages VALUES (?, ?, ?, ?)',
                            [(1, 5, b'one', 1), (2, 5, b'two', 1)])
        self.db.execute('DELETE FROM modegram_deleted_messages WHERE uid = ?', (1,))
        self.db.execute('UPDATE dialogs SET ttl_period = ? WHERE did = ?', (60, 1))
        self.db.execute('UPDATE dialogs SET ttl_period = ? WHERE did = ?', (0, 1))
        self.assertEqual(self.db.execute(
            'SELECT uid, mid FROM modegram_deleted_messages ORDER BY uid').fetchall(), [(2, 5)])

    def test_clearing_one_dialog_keeps_other_dialogs(self):
        insert = 'INSERT INTO modegram_deleted_messages VALUES (?, ?, ?, ?)'
        self.db.executemany(insert, [(1, 1, b'a', 1), (1, 2, b'b', 2), (2, 1, b'c', 3)])
        self.db.execute('DELETE FROM modegram_deleted_messages WHERE uid = ?', (1,))
        rows = self.db.execute('SELECT uid, mid, data FROM modegram_deleted_messages').fetchall()
        self.assertEqual(rows, [(2, 1, b'c')])

    def test_ambiguous_non_channel_id_does_not_select_channel(self):
        self.db.executemany('INSERT INTO messages_v2 VALUES (?, ?, ?, 0, 0, ?)',
                            [(1, 7, b'a', 0), (2, 7, b'b', 0), (-9, 7, b'c', 1)])
        result = self.db.execute('SELECT uid FROM messages_v2 WHERE mid = ? AND is_channel = 0 LIMIT 2', (7,)).fetchall()
        self.assertEqual({row[0] for row in result}, {1, 2})


if __name__ == '__main__':
    unittest.main()
