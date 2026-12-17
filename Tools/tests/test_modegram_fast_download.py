import unittest
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'TMessagesProj/src/main/java/org/telegram'

class FastDownloadTests(unittest.TestCase):
    def test_opt_in_only_large_normal_documents_inside_existing_budget(self):
        settings = (JAVA / 'messenger/modegram/ModeGramSettings.java').read_text()
        self.assertIn('getBoolean(FAST_DOWNLOAD, false)', settings)
        source = (JAVA / 'messenger/FileLoadOperation.java').read_text()
        part = source[source.index('private void updateDownloadByteBudget()'):source.index('// Same branch of start()')]
        self.assertIn('if (useDownloadByteBudget)', part)
        self.assertIn('downloadImprovementKillswitch', part)
        self.assertIn('!isPreloadVideoOperation', part)
        self.assertIn('key == null && !encryptFile', part)
        self.assertIn('ModeGramSettings.isFastDownloadEnabled()', part)
        self.assertIn('totalBytesCount >= bigFileSizeFrom', part)
        self.assertIn('TL_inputDocumentFileLocation', part)
        self.assertIn('!isStory && !isStream && !forceSmallChunk', part)
        self.assertIn('Math.max(downloadConnectionsCount, 4)', part)
        self.assertIn('RequestFlagDownloadByteBudget', source)
        self.assertNotIn('isPremium() || ModeGramSettings', part)

    def test_toggle_and_localizations(self):
        ui = (JAVA / 'ui/ModeGramSettingsActivity.java').read_text()
        self.assertIn('ModeGramSettings.setFastDownloadEnabled(enabled)', ui)
        for lang in ('values', 'values-ru', 'values-uk'):
            tree = ET.parse(ROOT / 'TMessagesProj/src/main/res' / lang / 'strings.xml')
            for name in ('ModeGramFastDownload', 'ModeGramFastDownloadInfo'):
                self.assertEqual(len(tree.findall("string[@name='%s']" % name)), 1)

if __name__ == '__main__':
    unittest.main()
