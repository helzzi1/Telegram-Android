"""Source-level checks only; Telegram presence needs two-device testing."""
import pathlib
import unittest

JAVA = pathlib.Path(__file__).resolve().parents[2] / 'TMessagesProj/src/main/java/org/telegram/messenger'


class GhostAfterSendTest(unittest.TestCase):
    def test_offline_request_is_guarded_and_coalesced(self):
        source = (JAVA / 'MessagesController.java').read_text()
        part = source[source.index('public void requestModeGramOfflineAfterSend()'):source.index('public void updateTimerProc()')]
        self.assertGreaterEqual(part.count('!ModeGramSettings.isGhostEnabled()'), 2)
        self.assertIn('!getUserConfig().isClientActivated()', part)
        self.assertIn('modeGramOfflineInFlight', part)
        self.assertIn('modeGramOfflineScheduled', part)
        self.assertIn('1000 - (SystemClock.elapsedRealtime() - modeGramLastOfflineAttempt)', part)
        self.assertIn('request.offline = true', part)
        self.assertIn('Utilities.stageQueue.postRunnable', part)
        self.assertNotIn('request.offline = false', part)

    def test_only_successful_non_scheduled_sends_trigger_update(self):
        source = (JAVA / 'SendMessagesHelper.java').read_text()
        self.assertEqual(source.count('getMessagesController().requestModeGramOfflineAfterSend();'), 3)
        forward = source[source.index('final boolean scheduledOnline = scheduleDate == 0x7FFFFFFE;'):]
        self.assertIn('error == null && response != null && scheduleDate == 0', forward[:1000])
        multi = source[source.index('protected void performSendMessageRequestMulti('):source.index('private void performSendMessageRequest(', source.index('protected void performSendMessageRequestMulti('))]
        self.assertIn('error == null && response != null && !scheduled', multi)
        self.assertIn('TL_messages_sendMultiMedia', multi)
        single = source[source.index('protected void performSendMessageRequest(final TLObject req'):]
        self.assertIn('error == null && response != null && !scheduled', single)
        self.assertIn('TL_messages_sendMessage', single)
        self.assertIn('TL_messages_sendMedia', single)


if __name__ == '__main__':
    unittest.main()
