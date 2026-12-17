"""Structural checks only; actual Android Keystore and authentication need device tests."""
import pathlib
import unittest

BASE = pathlib.Path(__file__).resolve().parents[2] / 'TMessagesProj/src/main/java/org/telegram'


class DeviceRecoveryTest(unittest.TestCase):
    def test_recovery_proof_is_bound_to_device_and_chat(self):
        source = (BASE / 'messenger/modegram/ChatDeviceRecovery.java').read_text()
        for fragment in ('KeyStore.getInstance("AndroidKeyStore")', '.setUserAuthenticationRequired(true)',
                         'KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL',
                         'setUserAuthenticationValidityDurationSeconds(AUTH_SECONDS)',
                         '"ModeGram chat recovery v1:" + accountId + ":" + dialogId',
                         'cipher.updateAAD(aad)', 'AES/GCM/NoPadding',
                         'manager.isDeviceSecure()', 'return false;', 'keyStore().deleteEntry(alias)'):
            self.assertIn(fragment, source)
        self.assertEqual(source.count('cipher.updateAAD(aad)'), 2)
        self.assertIn('UUID.randomUUID()', source)
        self.assertIn('validAlias(parts[1])', source)

    def test_change_requires_old_password_and_preserves_lock_on_failure(self):
        store = (BASE / 'messenger/modegram/ChatPasswordStore.java').read_text()
        part = store[store.index('public static synchronized Check verifyAndChange'):store.index('public static synchronized Check verifyAndRemove')]
        self.assertLess(part.index('verify(accountUserId, dialogId, oldPassword)'), part.index('ChatPasswordHash.create(newPassword)'))
        self.assertIn('if (result != Check.MATCH) return result;', part)
        self.assertNotIn('.remove(key(', part)
        page = (BASE / 'ui/ModeGramSecurityActivity.java').read_text()
        self.assertIn('ModeGramChatPasswordSetup.showForChange', page)
        self.assertIn('ModeGramChatPasswordPrompt.showForRemoval', page)


if __name__ == '__main__':
    unittest.main()
