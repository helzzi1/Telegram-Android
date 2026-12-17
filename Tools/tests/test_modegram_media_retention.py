"""Regression checks for retained-media metadata and download policy.

These are SQL and source-level tests, not Android/network integration tests.
"""
import pathlib
import sqlite3
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
JAVA = ROOT / 'TMessagesProj/src/main/java/org/telegram'
RES = ROOT / 'TMessagesProj/src/main/res'


class RetainedMediaTest(unittest.TestCase):
    def test_raw_metadata_survives_without_downloading_file(self):
        db = sqlite3.connect(':memory:')
        try:
            db.executescript('''CREATE TABLE modegram_deleted_messages
                (uid INTEGER, mid INTEGER, data BLOB, deleted_at INTEGER, PRIMARY KEY(uid, mid));''')
            data = b'\x00message-with-media-identifiers-and-reference\x00'
            db.execute('INSERT OR IGNORE INTO modegram_deleted_messages(uid, mid, data, deleted_at) VALUES(?, ?, ?, ?)',
                       (12, 34, data, 56))
            self.assertEqual(db.execute('SELECT data FROM modegram_deleted_messages WHERE uid = ? AND mid = ?',
                                        (12, 34)).fetchone()[0], data)
            archive = (JAVA / 'messenger/modegram/DeletedMessageArchive.java').read_text(encoding='utf-8')
            self.assertIn('insert.bindByteBuffer(3, data)', archive)
            self.assertIn('message.readAttachPath(data, clientUserId)', archive)
            capture = archive[archive.index('private static boolean captureRemoteDeletion'):archive.index('public static ArrayList<Entry> list(')]
            self.assertNotIn('loadFile(', capture)
        finally:
            db.close()

    def test_retained_objects_do_not_trigger_automatic_full_download(self):
        source = (JAVA / 'messenger/DownloadController.java').read_text(encoding='utf-8')
        start = source.index('public boolean canDownloadMedia(MessageObject messageObject)')
        self.assertIn('if (messageObject.modeGramRetainedAfterDeletion) return false;', source[start:start + 500])
        for signature in ('public int canDownloadMedia(TLRPC.Message message)',
                          'public int canDownloadMedia(TLRPC.Message message, TLRPC.MessageMedia media)'):
            start = source.index(signature)
            self.assertIn('message.modeGramRetainedAfterDeletion) return 0;', source[start:start + 250])
        cell = (JAVA / 'ui/Cells/ChatMessageCell.java').read_text(encoding='utf-8')
        start = cell.index('void didPressButton(boolean animated, boolean video)')
        self.assertIn('FileLoader.getInstance(currentAccount).loadFile(', cell[start:start + 10000])

    def test_only_captured_ids_skip_file_deletion(self):
        source = (JAVA / 'messenger/MessagesStorage.java').read_text(encoding='utf-8')
        start = source.index('private static boolean modeGramSavedMedia(')
        end = source.index('private ArrayList<Long> markMessagesAsDeletedInternal', start)
        self.assertIn('captured.get(did)', source[start:end])
        self.assertIn('ids.contains(mid)', source[start:end])
        self.assertIn('HashSet<Integer> ids', source[start:end])
        self.assertIn('new HashSet<>(entry.getValue())', source[end:])
        self.assertEqual(source.count('!modeGramSavedMedia(modeGramCapturedIds, did, mid)'), 2)
        controller = (JAVA / 'messenger/MessagesController.java').read_text(encoding='utf-8')
        for fragment in ('markMessagesAsDeleted(dialogId, ids, false, forAll, 0, topicId, captured)',
                         'markMessagesAsDeleted(dialogId, ids, false, true, 0, 0, captured)',
                         'markMessagesAsDeleted(key, arrayList, false, true, 0, 0, captured)'):
            self.assertIn(fragment, controller)

    def test_download_failure_message_is_translated(self):
        cell = (JAVA / 'ui/Cells/ChatMessageCell.java').read_text(encoding='utf-8')
        start = cell.index('public void onFailedDownload(')
        self.assertIn('ModeGramMediaDownloadFailed', cell[start:start + 600])
        for locale in ('values', 'values-ru', 'values-uk'):
            tree = ET.parse(RES / locale / 'strings.xml')
            self.assertEqual(len([x for x in tree.getroot().findall('string')
                                  if x.get('name') == 'ModeGramMediaDownloadFailed']), 1)


if __name__ == '__main__':
    unittest.main()
