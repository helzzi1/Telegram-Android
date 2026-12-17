import unittest
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java'


class CopyPartTests(unittest.TestCase):
    def test_next_to_copy_and_selectable(self):
        text = SOURCE.read_text()
        helper = text[text.index('private void addModeGramCopyPartOption'):text.index('public void fillMessageMenu')]
        self.assertIn('options.indexOf(OPTION_COPY)', helper)
        self.assertIn('copyIndex + 1', helper)
        self.assertIn('addModeGramCopyPartOption(icons, items, options)', text)
        case = text[text.index('case OPTION_MODEGRAM_COPY_PART:'):text.index('case OPTION_MODEGRAM_EDIT_HISTORY:')]
        self.assertIn('setTextIsSelectable(true)', case)
        self.assertIn('getModeGramSelectableText(selectedObject, selectedObjectGroup)', case)

    def test_copy_restrictions(self):
        text = SOURCE.read_text()
        helper = text[text.index('private CharSequence getModeGramSelectableText'):text.index('private void addModeGramCopyPartOption')]
        for guard in ('isPeerNoForwards()', 'message.messageOwner.noforwards', 'message.isEphemeral()',
                      'MessageObject.TYPE_PAID_MEDIA', 'part.messageOwner.noforwards', 'isHiddenSensitive()'):
            self.assertIn(guard, helper)

    def test_localizations(self):
        for lang in ('values', 'values-ru', 'values-uk'):
            root = ET.parse(ROOT / 'TMessagesProj/src/main/res' / lang / 'strings.xml').getroot()
            names = [item.get('name') for item in root if item.tag == 'string']
            for name in ('ModeGramCopyPart', 'ModeGramCopyPartHint'):
                self.assertEqual(names.count(name), 1)


if __name__ == '__main__':
    unittest.main()
