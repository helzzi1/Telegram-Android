"""JVM verification of the password primitive; not an Android security audit."""
import pathlib
import shutil
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'TMessagesProj/src/main/java/org/telegram/messenger/modegram/ChatPasswordHash.java'


class PasswordHashTest(unittest.TestCase):
    def test_store_is_scoped_and_fails_closed(self):
        source = (SOURCE.parent / 'ChatPasswordStore.java').read_text()
        self.assertIn('"chat_" + accountUserId + "_" + dialogId', source)
        self.assertIn('if (accountUserId <= 0 || dialogId == 0) return true;', source)
        self.assertIn('if (prefs.contains(key)) return false;', source)
        self.assertIn('verifyAndRemove(accountUserId, dialogId, password) == Check.MATCH', source)
        self.assertIn('MAX_FAILURES = 5', source)
        self.assertIn('LOCKOUT_MILLIS = 30_000L', source)
        self.assertIn('return Check.ERROR;', source)

    def test_old_notification_action_fails_closed_for_locked_chat(self):
        source = (ROOT / 'TMessagesProj/src/main/java/org/telegram/messenger/WearReplyReceiver.java').read_text()
        self.assertEqual(source.count('ChatPasswordStore.isLocked('), 2)
        first = source.index('ChatPasswordStore.isLocked(')
        send = source.index('accountInstance.getSendMessagesHelper().sendMessage(')
        self.assertLess(first, send)
        self.assertIn('return;', source[first:source.index('if (DialogObject.isUserDialog', first)])
        self.assertIn('ChatPasswordStore.isLocked(', source[source.index('private void sendMessage('):send])

    def test_security_screen_selects_per_account_and_is_opened_from_settings(self):
        screen = (ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/ModeGramSecurityActivity.java').read_text()
        self.assertIn('picker.setCurrentAccount(currentAccount)', screen)
        self.assertIn('dids.size() != 1', screen)
        self.assertIn('ModeGramChatPasswordSetup.show(', screen)
        self.assertIn('ModeGramChatPasswordPrompt.showForRemoval(', screen)
        settings = (ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/SettingsActivity.java').read_text()
        self.assertIn('new ModeGramSecurityActivity()', settings)
        self.assertLess(settings.index('SettingCell.Factory.of(26,'), settings.index('SettingCell.Factory.of(27,'))

    def test_setup_confirms_and_clears_passwords_off_main_thread(self):
        source = (ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/Components/ModeGramChatPasswordSetup.java').read_text()
        self.assertIn('Arrays.equals(first, second)', source)
        self.assertIn("Arrays.fill(first, '\\0')", source)
        self.assertIn("Arrays.fill(second, '\\0')", source)
        self.assertIn('Utilities.globalQueue.postRunnable', source)
        self.assertIn('ChatPasswordStore.create(accountUserId, dialogId, first)', source)
        self.assertIn('dialog.setCancelable(false)', source)

    def test_prompt_verifies_off_ui_thread_and_does_not_unlock_after_cancel(self):
        source = (ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/Components/ModeGramChatPasswordPrompt.java').read_text()
        self.assertIn('Utilities.globalQueue.postRunnable', source)
        self.assertIn('Arrays.fill(password,', source)
        self.assertIn('if (!dialog.isShowing()) return;', source)
        self.assertIn('checked == ChatPasswordStore.Check.MATCH', source)
        self.assertIn('!accepted[0] && onCancel != null', source)
        self.assertIn('button.setEnabled(false)', source)

    @unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'JDK required')
    def test_store_isolation_and_rate_limit_with_mock_preferences(self):
        files = {
            'android/content/Context.java': '''package android.content;
public abstract class Context { public static final int MODE_PRIVATE = 0; public abstract SharedPreferences getSharedPreferences(String name, int mode); }''',
            'android/content/SharedPreferences.java': '''package android.content;
public interface SharedPreferences {
 boolean contains(String k); String getString(String k, String d); long getLong(String k, long d); int getInt(String k, int d); Editor edit();
 interface Editor { Editor putString(String k,String v); Editor putLong(String k,long v); Editor putInt(String k,int v); Editor remove(String k); boolean commit(); }
}''',
            'org/telegram/messenger/ApplicationLoader.java': '''package org.telegram.messenger;
public class ApplicationLoader { public static android.content.Context applicationContext; }''',
            'org/telegram/messenger/modegram/ChatDeviceRecovery.java': '''package org.telegram.messenger.modegram;
public class ChatDeviceRecovery { public static boolean verify(android.content.Context c,long a,long d,String s){return ("proof:"+a+":"+d).equals(s);} public static void delete(String s){} }''',
            'CheckStore.java': '''
import java.util.*;
import android.content.*;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.modegram.ChatPasswordStore;
public class CheckStore {
 static class Pref implements SharedPreferences, SharedPreferences.Editor {
  Map<String,Object> m = new HashMap<>();
  public boolean contains(String k){return m.containsKey(k);}
  public String getString(String k,String d){return (String)m.getOrDefault(k,d);}
  public long getLong(String k,long d){return (Long)m.getOrDefault(k,d);}
  public int getInt(String k,int d){return (Integer)m.getOrDefault(k,d);}
  public Editor edit(){return this;}
  public Editor putString(String k,String v){m.put(k,v);return this;}
  public Editor putLong(String k,long v){m.put(k,v);return this;}
  public Editor putInt(String k,int v){m.put(k,v);return this;}
  public Editor remove(String k){m.remove(k);return this;}
  public boolean commit(){return true;}
 }
 public static void main(String[] args) throws Exception {
  Pref pref = new Pref();
  ApplicationLoader.applicationContext = new Context(){public SharedPreferences getSharedPreferences(String n,int m){return pref;}};
  char[] one="1234".toCharArray(), two="5678".toCharArray();
  if (!ChatPasswordStore.isLocked(0,1) || ChatPasswordStore.isLocked(1,2)) throw new AssertionError("identity");
  if (!ChatPasswordStore.create(1,2,one) || !ChatPasswordStore.create(1,3,two) || !ChatPasswordStore.create(2,2,two)) throw new AssertionError("create");
  if (ChatPasswordStore.create(1,2,two)) throw new AssertionError("overwrite");
  if (!ChatPasswordStore.create(1,4,one)) throw new AssertionError("create change test");
  if (ChatPasswordStore.verifyAndChange(1,4,two,two) != ChatPasswordStore.Check.WRONG) throw new AssertionError("change wrong");
  if (ChatPasswordStore.verifyAndChange(1,4,one,two) != ChatPasswordStore.Check.MATCH) throw new AssertionError("change");
  if (ChatPasswordStore.verify(1,4,one) != ChatPasswordStore.Check.WRONG || ChatPasswordStore.verify(1,4,two) != ChatPasswordStore.Check.MATCH) throw new AssertionError("changed password");
  if (ChatPasswordStore.createWithRecovery(1,5,one,"bad")) throw new AssertionError("bad proof");
  if (!ChatPasswordStore.createWithRecovery(1,5,one,"proof:1:5") || !ChatPasswordStore.hasRecovery(1,5)) throw new AssertionError("enroll");
  if (ChatPasswordStore.recover(1,5,two) != ChatPasswordStore.Check.MATCH || ChatPasswordStore.verify(1,5,two) != ChatPasswordStore.Check.MATCH) throw new AssertionError("recover");
  if (ChatPasswordStore.recover(1,4,two) != ChatPasswordStore.Check.ERROR) throw new AssertionError("no proof");
  if (ChatPasswordStore.verifyAndChangeWithRecovery(1,4,one,one,"proof:1:4") != ChatPasswordStore.Check.WRONG || ChatPasswordStore.hasRecovery(1,4)) throw new AssertionError("enroll wrong old password");
  if (ChatPasswordStore.verifyAndChangeWithRecovery(1,4,two,one,"proof:1:4") != ChatPasswordStore.Check.MATCH || !ChatPasswordStore.hasRecovery(1,4)) throw new AssertionError("enable existing");
  if (ChatPasswordStore.recover(1,4,two) != ChatPasswordStore.Check.MATCH) throw new AssertionError("recover existing");
  if (!ChatPasswordStore.remove(1,5,two) || ChatPasswordStore.hasRecovery(1,5)) throw new AssertionError("remove proof");
  if (ChatPasswordStore.verify(1,3,one) != ChatPasswordStore.Check.WRONG) throw new AssertionError("scope");
  if (ChatPasswordStore.verify(1,2,one) != ChatPasswordStore.Check.MATCH) throw new AssertionError("match");
  for(int i=0;i<5;i++) if(ChatPasswordStore.verify(1,2,two) != ChatPasswordStore.Check.WRONG) throw new AssertionError("wrong");
  if(ChatPasswordStore.verify(1,2,one) != ChatPasswordStore.Check.BLOCKED) throw new AssertionError("rate limit");
  if(ChatPasswordStore.remove(1,3,one)) throw new AssertionError("remove wrong");
  if(!ChatPasswordStore.remove(1,3,two) || ChatPasswordStore.isLocked(1,3)) throw new AssertionError("remove");
  if(!ChatPasswordStore.isLocked(2,2)) throw new AssertionError("other account");
  pref.m.put("chat_2_2", "broken");
  if(ChatPasswordStore.verify(2,2,two) == ChatPasswordStore.Check.MATCH) throw new AssertionError("broken");
 }
}'''
        }
        with tempfile.TemporaryDirectory() as folder:
            for name, content in files.items():
                path = pathlib.Path(folder) / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content)
            store = SOURCE.parent / 'ChatPasswordStore.java'
            subprocess.run(['javac', '-d', folder, str(SOURCE), str(store)] +
                           [str(pathlib.Path(folder) / n) for n in files], check=True, capture_output=True, timeout=30)
            subprocess.run(['java', '-cp', folder, 'CheckStore'], check=True, capture_output=True, timeout=30)

    @unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'JDK required')
    def test_salt_password_and_fail_closed_records(self):
        harness = '''
import org.telegram.messenger.modegram.ChatPasswordHash;
public class CheckPassword {
    public static void main(String[] args) throws Exception {
        char[] pin = "123456".toCharArray();
        String first = ChatPasswordHash.create(pin);
        String second = ChatPasswordHash.create(pin);
        if (first.equals(second)) throw new AssertionError("salt");
        if (!ChatPasswordHash.verify(pin, first)) throw new AssertionError("valid");
        if (ChatPasswordHash.verify("654321".toCharArray(), first)) throw new AssertionError("wrong");
        if (ChatPasswordHash.verify(pin, first.replace("310000", "999999999"))) throw new AssertionError("iterations");
        if (ChatPasswordHash.verify(pin, "garbage")) throw new AssertionError("format");
        if (ChatPasswordHash.verify(pin, null)) throw new AssertionError("null");
        if (ChatPasswordHash.verify("123".toCharArray(), first)) throw new AssertionError("short");
    }
}
'''
        with tempfile.TemporaryDirectory() as folder:
            path = pathlib.Path(folder) / 'CheckPassword.java'
            path.write_text(harness)
            subprocess.run(['javac', '-d', folder, str(SOURCE), str(path)], check=True, capture_output=True, timeout=30)
            subprocess.run(['java', '-cp', folder, 'CheckPassword'], check=True, capture_output=True, timeout=30)


if __name__ == '__main__':
    unittest.main()
