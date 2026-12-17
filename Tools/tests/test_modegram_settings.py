"""Static integration checks; they do not replace an Android device test."""
import pathlib
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
JAVA = ROOT / 'TMessagesProj/src/main/java/org/telegram'
RES = ROOT / 'TMessagesProj/src/main/res'


class ModeGramSettingsTest(unittest.TestCase):
    def test_settings_entry_above_account_and_opens_page(self):
        source = (JAVA / 'ui/SettingsActivity.java').read_text(encoding='utf-8')
        modegram = source.index('SettingCell.Factory.of(26,')
        account = source.index('SettingCell.Factory.of(1, IconBackgroundColors.BLUE', modegram)
        self.assertLess(modegram, account)
        self.assertIn('R.drawable.settings_modegram', source[modegram:account])
        self.assertIn('case 26:\n                presentSettingFragment(new ModeGramSettingsActivity());', source)
        ET.parse(RES / 'drawable/settings_modegram.xml')

    def test_toggle_uses_persistent_device_setting_and_animated_switch(self):
        setting = (JAVA / 'messenger/modegram/ModeGramSettings.java').read_text(encoding='utf-8')
        self.assertIn('getBoolean(ANTI_DELETION, true)', setting)
        self.assertIn('putBoolean(ANTI_DELETION, enabled).apply()', setting)
        page = (JAVA / 'ui/ModeGramSettingsActivity.java').read_text(encoding='utf-8')
        for fragment in ('ModeGramSettings.isAntiDeletionEnabled()',
                         'ModeGramSettings.setAntiDeletionEnabled(enabled)',
                         'toggle.setChecked(next, true)',
                         'Theme.key_switchTrack) return 0xFF777D8A',
                         'Theme.key_switchTrackChecked) return 0xFF34C759'):
            self.assertIn(fragment, page)
        switch = (JAVA / 'ui/Components/Switch.java').read_text(encoding='utf-8')
        self.assertIn('ObjectAnimator.ofFloat(this, "progress"', switch)

    def test_switch_blocks_only_new_captures_not_reads(self):
        source = (JAVA / 'messenger/modegram/DeletedMessageArchive.java').read_text(encoding='utf-8')
        batch = source[source.index('public static HashMap<Long, ArrayList<Integer>> captureRemoteDeletions'):source.index('private static void stepDone')]
        self.assertIn('!ModeGramSettings.isAntiDeletionEnabled()', batch)
        for method in ('public static Entry get(', 'public static ArrayList<Entry> listWindow('):
            start = source.index(method)
            end = source.find('\n    public static ', start + 1)
            self.assertNotIn('isAntiDeletionEnabled()', source[start:end if end >= 0 else len(source)])

    def test_expandable_descriptions_do_not_change_toggles(self):
        page = (JAVA / 'ui/ModeGramSettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('note.setVisibility(View.GONE)', page)
        help_part = page[page.index('private TextView newHelpButton'):page.index('@Override\n    public void onResume')]
        self.assertIn('TransitionManager.beginDelayedTransition(content, transition)', help_part)
        self.assertIn('note.setVisibility(note.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE)', help_part)
        self.assertNotIn('ModeGramSettings.set', help_part)
        for locale in ('values', 'values-ru', 'values-uk'):
            root = ET.parse(RES / locale / 'strings.xml').getroot()
            names = [e.get('name') for e in root.findall('string')]
            for name in ('AntiDeletion', 'EditedHistory', 'DeletedChats', 'ExpiringMedia', 'HideRead', 'Ghost', 'FastDownload'):
                self.assertEqual(names.count('ModeGram' + name + 'ShortInfo'), 1)

    def test_texts_present_in_all_supported_locales(self):
        names = {'ModeGramSettings', 'ModeGramSettingsSummary', 'ModeGramAntiDeletion', 'ModeGramAntiDeletionInfo'}
        for directory in ('values', 'values-ru', 'values-uk'):
            with self.subTest(locale=directory):
                root = ET.parse(RES / directory / 'strings.xml').getroot()
                found = [item.get('name') for item in root.findall('string') if item.get('name') in names]
                self.assertEqual(set(found), names)
                self.assertEqual(len(found), len(names))


if __name__ == '__main__':
    unittest.main()

class ModeGramPrivacyTest(unittest.TestCase):
    def test_privacy_defaults_and_controls(self):
        setting = (JAVA / 'messenger/modegram/ModeGramSettings.java').read_text(encoding='utf-8')
        page = (JAVA / 'ui/ModeGramSettingsActivity.java').read_text(encoding='utf-8')
        for key in ('HIDE_READ', 'GHOST'):
            self.assertIn('getBoolean(' + key + ', false)', setting)
        for name in ('HideRead', 'Ghost'):
            self.assertIn('ModeGramSettings.set' + name + 'Enabled(checked)', page)
            for locale in ('values', 'values-ru', 'values-uk'):
                root = ET.parse(RES / locale / 'strings.xml').getroot()
                names = [e.get('name') for e in root.findall('string')]
                self.assertEqual(names.count('ModeGram' + name), 1)
                self.assertEqual(names.count('ModeGram' + name + 'Info'), 1)

    def test_read_guards_include_queued_receipts_and_exclude_secret(self):
        source = (JAVA / 'messenger/MessagesController.java').read_text(encoding='utf-8')
        for start, end in [('public void markDialogAsRead(', 'boolean createReadTask;'),
                           ('private void completeReadTask(', 'if (task.replyId')]:
            part = source[source.index(start):source.index(end, source.index(start))]
            self.assertIn('ModeGramSettings.isHideReadEnabled()', part)
            self.assertIn('!DialogObject.isEncryptedDialog(', part)
        start = source.index('public void markDialogAsRead(')
        end = source.index('public void fetchCommunityPendingJoinRequests(', start)
        dialog = source[start:end]
        self.assertIn('getMessagesStorage().processPendingRead(dialogId, maxPositiveId, maxNegativeId, scheduledCount)', dialog)
        self.assertIn('dialog.unread_count = 0;', dialog)
        self.assertIn('if (createReadTask && !modeGramLocalRead)', dialog)
        self.assertNotIn('if (ModeGramSettings.isHideReadEnabled() && !DialogObject.isEncryptedDialog(dialogId)) return;', dialog)
        part = source[source.index('public void markMessageContentAsRead('):source.index('ArrayList<Integer> arrayList', source.index('public void markMessageContentAsRead('))]
        self.assertIn('!messageObject.isSecretMedia()', part)
        self.assertIn('messageObject.messageOwner.ttl_period == 0', part)
        location = (JAVA / 'messenger/LocationController.java').read_text(encoding='utf-8')
        self.assertIn('ModeGramSettings.isHideReadEnabled()', location[location.index('public void markLiveLoactionsAsRead('):])

    def test_ghost_blocks_normal_online_and_typing(self):
        source = (JAVA / 'messenger/MessagesController.java').read_text(encoding='utf-8')
        start = source.index('public void updateTimerProc()')
        end = source.index('if (updatesQueueChannels.size()', start)
        self.assertIn('!ModeGramSettings.isGhostEnabled() && !ignoreSetOnline', source[start:end])
        self.assertIn('req.offline = true', source[start:end])
        start = source.index('public boolean sendTyping(long dialogId, long threadMsgId, int action, String emojicon')
        self.assertIn('ModeGramSettings.isGhostEnabled()', source[start:start + 300])
