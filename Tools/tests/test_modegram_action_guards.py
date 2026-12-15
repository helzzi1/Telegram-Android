"""Static checks for local-only action gates, not Android UI tests."""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
JAVA = ROOT / 'TMessagesProj/src/main/java/org/telegram'


def method_prefix(relative_path, signature):
    text = (JAVA / relative_path).read_text(encoding='utf-8')
    match = re.search(signature + r'\s*\{', text)
    if not match:
        raise AssertionError('Method not found: ' + signature)
    # Inspect the opening guard rather than accepting an unrelated later use.
    return text[match.end():match.end() + 400]


class RetainedActionGuardsTest(unittest.TestCase):
    def test_message_capabilities_exclude_retained_copies(self):
        for method in ('canCompleteTodo', 'canAppendToTodo', 'canUnvote',
                       'needDrawShareButton', 'canSetReaction', 'canForwardMessage'):
            with self.subTest(method=method):
                prefix = method_prefix('messenger/MessageObject.java',
                                       r'public boolean ' + method + r'\(\)')
                self.assertIn('modeGramRetainedAfterDeletion', prefix)
                self.assertIn('return false', prefix)

    def test_ui_dispatchers_guard_retained_copies(self):
        methods = ('didPressBotButton', 'didPressCustomBotButton',
                   'didPressVoteButtons', 'didPressToDoButton', 'didPressSideButton')
        for method in methods:
            with self.subTest(method=method):
                prefix = method_prefix('ui/ChatActivity.java',
                                       r'public (?:boolean|void) ' + method + r'\(ChatMessageCell cell[^\)]*\)')
                self.assertIn('modeGramRetainedAfterDeletion', prefix)
                self.assertRegex(prefix, r'return(?: false)?;')

    def test_remote_history_boundary_keeps_already_retained_rows(self):
        text = (JAVA / 'ui/ChatActivity.java').read_text(encoding='utf-8')
        start = text.index('id == NotificationCenter.historyCleared')
        end = text.index('id == NotificationCenter.modeGramMessagesArchived', start)
        handler = text[start:end]
        self.assertIn('obj.modeGramRetainedAfterDeletion || mid <= 0', handler)
        self.assertNotIn('modeGramArchiveReadGuard.invalidateThrough', handler)

    def test_history_load_resets_discard_archive_page_state(self):
        text = (JAVA / 'ui/ChatActivity.java').read_text(encoding='utf-8')
        resets = list(re.finditer(r'waitingForLoad\.clear\(\);', text))
        self.assertTrue(resets)
        for reset in resets:
            self.assertRegex(text[reset.end():reset.end() + 100],
                             r'^\s*resetModeGramLoadingState\(\);')

    def test_pending_history_cannot_restore_removed_archive_rows(self):
        text = (JAVA / 'ui/ChatActivity.java').read_text(encoding='utf-8')
        handler = text[text.index('private void didReceivedNotification_messagesDidLoad'):]
        self.assertIn('modeGramArchivePageGuard.isStale(queryLoadIndex)', handler)
        self.assertIn('messArr.get(i).modeGramRetainedAfterDeletion', handler)
        self.assertIn('modeGramArchivePageGuard.finish(queryLoadIndex)', handler)
        cleared = text[text.index('id == NotificationCenter.modeGramDeletedArchiveCleared'):]
        self.assertIn('invalidatePendingModeGramArchivePages();', cleared[:1000])
        local = text[text.index('case OPTION_MODEGRAM_REMOVE_LOCAL:'):]
        self.assertIn('invalidatePendingModeGramArchivePages();', local[:1500])
        self.assertIn('!modeGramArchivePageGuard.isStale(queryIndex)', text)

    def test_album_boundary_checked_before_inserting_date_row(self):
        text = (JAVA / 'ui/ChatActivity.java').read_text(encoding='utf-8')
        start = text.index('private void restoreModeGramArchivedMessages(')
        end = text.index('private void processDeletedMessages(', start)
        method = text[start:end]
        self.assertLess(method.index('splitsLiveAlbum('), method.index('messages.add(insertion, dateObject)'))

    def test_multiselect_rejects_local_copies(self):
        prefix = method_prefix('ui/ChatActivity.java',
                               r'private void addToSelectedMessages\(MessageObject messageObject, boolean outside, boolean last\)')
        self.assertIn('modeGramRetainedAfterDeletion', prefix)
        self.assertIn('return;', prefix)


if __name__ == '__main__':
    unittest.main()
