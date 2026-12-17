import unittest
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
CHAT = ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java'

class FirstMessageTests(unittest.TestCase):
    def test_menu_and_server_lookup(self):
        text = CHAT.read_text()
        self.assertIn('lazilyAddSubItem(modegram_first_message', text)
        self.assertIn('id == modegram_first_message', text)
        method = text[text.index('private void jumpToModeGramFirstMessage()'):text.index('public void jumpToDate(int date)')]
        for part in ('TL_messages_getHistory', 'request.offset_date = 1', 'request.add_offset = -1',
                     'request.limit = 1', 'bindRequestToGuid', 'cancelRequest', 'scrollToMessageId(firstId',
                     'mergeDialogId != 0', 'historyId != chatId', 'modeGramChatLocked', 'DialogObject.isEncryptedDialog'):
            self.assertIn(part, method)
        self.assertNotIn('jumpToDate(1)', method)

    def test_resources(self):
        ET.parse(ROOT / 'TMessagesProj/src/main/res/drawable/msg_modegram_first.xml')
        for lang in ('values', 'values-ru', 'values-uk'):
            tree = ET.parse(ROOT / 'TMessagesProj/src/main/res' / lang / 'strings.xml')
            self.assertEqual(len(tree.findall("string[@name='ModeGramFirstMessage']")), 1)

if __name__ == '__main__':
    unittest.main()
