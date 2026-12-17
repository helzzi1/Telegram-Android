"""Checks the standalone launcher resource wiring and density dimensions."""
import pathlib
import struct
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
RES = ROOT / 'TMessagesProj_AppStandalone/src/main/res'
ANDROID = '{http://schemas.android.com/apk/res/android}'
DENSITIES = {'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}


class ModeGramLauncherTest(unittest.TestCase):
    def test_manifest_and_adaptive_icon_use_modegram_resources(self):
        manifest = ET.parse(ROOT / 'TMessagesProj/config/release/AndroidManifest_standalone.xml').getroot()
        app = manifest.find('application')
        self.assertEqual(app.get(ANDROID + 'icon'), '@mipmap/ic_launcher_sa')
        self.assertEqual(app.get(ANDROID + 'roundIcon'), '@mipmap/ic_launcher_sa')
        default_alias = next(alias for alias in app.findall('activity-alias')
                             if alias.get(ANDROID + 'name') == 'org.telegram.messenger.DefaultIcon')
        self.assertEqual(default_alias.get(ANDROID + 'icon'), '@mipmap/ic_launcher_sa')
        self.assertEqual(default_alias.get(ANDROID + 'roundIcon'), '@mipmap/ic_launcher_sa')
        adaptive = ET.parse(RES / 'mipmap-anydpi-v26/ic_launcher_sa.xml').getroot()
        self.assertEqual(adaptive.find('foreground').get(ANDROID + 'drawable'), '@mipmap/modegram_icon_foreground')
        self.assertEqual(adaptive.find('background').get(ANDROID + 'drawable'), '@drawable/modegram_launcher_background')
        ET.parse(RES / 'drawable/modegram_launcher_background.xml')

    def test_android_splash_uses_modegram_artwork(self):
        override = ET.parse(RES / 'drawable/tg_splash_320.xml').getroot()
        self.assertEqual(override.tag, 'bitmap')
        self.assertEqual(override.get(ANDROID + 'src'), '@drawable/modegram_splash')
        header = (RES / 'drawable-nodpi/modegram_splash.png').read_bytes()[:26]
        self.assertEqual(header[:8], b'\x89PNG\r\n\x1a\n')
        self.assertEqual(struct.unpack('>II', header[16:24]), (320, 320))
        self.assertEqual(header[25], 6)
        for path in ('values-v31/styles.xml', 'values-night/styles.xml'):
            style = ET.parse(ROOT / 'TMessagesProj/src/main/res' / path).getroot()
            start = next(s for s in style.findall('style') if s.get('name') == 'Theme.TMessages.Start')
            icon = next(i for i in start.findall('item') if i.get('name') == 'android:windowSplashScreenAnimatedIcon')
            self.assertEqual(icon.text, '@drawable/tg_splash_320')

    def test_every_density_has_rgba_launcher_and_foreground(self):
        for density, scale in DENSITIES.items():
            for name, dp in [('ic_launcher_sa', 48), ('modegram_icon_foreground', 108)]:
                with self.subTest(density=density, name=name):
                    path = RES / ('mipmap-' + density) / (name + '.png')
                    header = path.read_bytes()[:26]
                    self.assertEqual(header[:8], b'\x89PNG\r\n\x1a\n')
                    self.assertEqual(header[12:16], b'IHDR')
                    width, height = struct.unpack('>II', header[16:24])
                    self.assertEqual((width, height), (round(dp * scale),) * 2)
                    self.assertEqual(header[25], 6)  # RGBA, supports transparent cutout


if __name__ == '__main__':
    unittest.main()
