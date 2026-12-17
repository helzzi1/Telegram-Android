"""Static security wiring checks. These cannot prove Android UI or device security."""
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2] / 'TMessagesProj/src/main/java/org/telegram'


class ChatLockPathsTest(unittest.TestCase):
    def test_chat_hides_drawing_and_touch_until_verified(self):
        source = (ROOT / 'ui/ChatActivity.java').read_text()
        self.assertIn('modeGramChatLocked = dialog_id != 0 && ChatPasswordStore.isLocked(', source)
        draw = source[source.index('protected void dispatchDraw(Canvas canvas)', source.index('class ChatActivityFragmentView')):]
        self.assertLess(draw.index('if (modeGramChatLocked)'), draw.index('super.dispatchDraw(canvas)'))
        self.assertIn('canvas.drawColor(getThemedColor(Theme.key_windowBackgroundWhite))', draw[:600])
        touch = source[source.index('public boolean dispatchTouchEvent(MotionEvent ev)', source.index('class ChatActivityFragmentView')):]
        self.assertIn('if (modeGramChatLocked) return true;', touch[:300])
        prompt = source[source.index('private void showModeGramChatPasswordIfNeeded()'):source.index('public void onResume()', source.index('private void showModeGramChatPasswordIfNeeded()'))]
        self.assertIn('ModeGramChatPasswordPrompt.show', prompt)
        self.assertIn('generation != modeGramPromptGeneration', prompt)
        self.assertIn('modeGramChatLocked = false', prompt)
        pause = source[source.index('public void onPause()'):]
        self.assertIn('++modeGramPromptGeneration', pause[:800])
        self.assertIn('modeGramChatLocked = true', pause[:800])

    def test_local_archive_chat_requires_unlock_on_resume(self):
        source = (ROOT / 'ui/ModeGramDeletedChatsActivity.java').read_text()
        self.assertIn('ModeGramChatPasswordPrompt.show', source)
        self.assertIn('fragmentView.setVisibility(View.INVISIBLE)', source)
        self.assertIn('generation != passwordGeneration', source)
        self.assertIn('++passwordGeneration', source[source.index('public void onPause()'):])

    def test_notification_does_not_offer_unverified_remote_input(self):
        source = (ROOT / 'messenger/NotificationsController.java').read_text()
        self.assertIn('if (!modeGramPasswordProtected && (!isChannel || isSupergroup)', source)
        self.assertIn('if (modeGramPasswordProtected && (!isChannel || isSupergroup)', source)
        self.assertIn('LocaleController.getString(R.string.Reply), protectedReply)', source)
        self.assertIn('PendingIntent.getActivity(ApplicationLoader.applicationContext, internalId,', source)
        receiver = (ROOT / 'messenger/WearReplyReceiver.java').read_text()
        self.assertEqual(receiver.count('ChatPasswordStore.isLocked('), 2)
        popup = (ROOT / 'ui/PopupNotificationActivity.java').read_text()
        self.assertGreaterEqual(popup.count('removeModeGramProtectedPopupMessages();'), 2)
        enter = (ROOT / 'ui/Components/ChatActivityEnterView.java').read_text()
        self.assertGreaterEqual(enter.count('if (modeGramBlockedPopupReply()) return false;'), 3)


if __name__ == '__main__':
    unittest.main()
