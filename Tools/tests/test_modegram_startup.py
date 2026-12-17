"""Source-level checks; startup performance must still be measured on device."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]

class StartupTest(unittest.TestCase):
    def test_only_explicit_test_build_disables_development_diagnostics(self):
        gradle = (ROOT / 'TMessagesProj/build.gradle').read_text()
        self.assertIn("project.findProperty('modegramFastTest') == 'true'", gradle)
        workflow = (ROOT / '.github/workflows/android-debug.yml').read_text()
        self.assertEqual(workflow.count('-PmodegramFastTest=true'), 2)
        flags = (ROOT / 'TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java').read_text()
        self.assertIn('BuildConfig.MODEGRAM_FAST_TEST', flags)
        self.assertIn('sharedPreferences.getBoolean("logsEnabled", false)', flags)
        self.assertIn('DEBUG_VERSION || sharedPreferences.getBoolean("logsEnabled", DEBUG_VERSION)', flags)
        launch = (ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/LaunchActivity.java').read_text()
        self.assertIn('BuildVars.DEBUG_VERSION && !BuildConfig.MODEGRAM_FAST_TEST', launch)
        self.assertIn('BuildConfig.DEBUG_PRIVATE_VERSION && !BuildConfig.MODEGRAM_FAST_TEST', launch)
        self.assertIn('ApplicationLoader.postInitApplication()', launch)

if __name__ == '__main__':
    unittest.main()
