package org.telegram.messenger.modegram;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

import java.security.GeneralSecurityException;

/** Per-Telegram-user, per-dialog local password verifiers. Not a message encryption layer.
 * All mutating/verification operations must run off the UI thread. */
public final class ChatPasswordStore {
    private static final String PREFS = "modegram_chat_passwords";
    private static final long LOCKOUT_MILLIS = 30_000L;
    private static final int MAX_FAILURES = 5;

    private ChatPasswordStore() { }

    private static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(long accountUserId, long dialogId) {
        if (accountUserId <= 0 || dialogId == 0) throw new IllegalArgumentException("Invalid chat identity");
        return "chat_" + accountUserId + "_" + dialogId;
    }

    /** A corrupt or unreadable stored value is still considered locked. */
    public static boolean isLocked(long accountUserId, long dialogId) {
        if (accountUserId <= 0 || dialogId == 0) return true;
        try {
            return preferences().contains(key(accountUserId, dialogId));
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Do not overwrite an existing verifier without verifying it first. */
    public static synchronized boolean create(long accountUserId, long dialogId, char[] password) throws GeneralSecurityException {
        return createInternal(accountUserId, dialogId, password, null);
    }

    /** Recovery must already have passed a real Android Keystore operation for this chat. */
    public static synchronized boolean createWithRecovery(long accountUserId, long dialogId, char[] password, String recovery) throws GeneralSecurityException {
        if (recovery == null || !ChatDeviceRecovery.verify(ApplicationLoader.applicationContext, accountUserId, dialogId, recovery)) return false;
        return createInternal(accountUserId, dialogId, password, recovery);
    }

    private static boolean createInternal(long accountUserId, long dialogId, char[] password, String recovery) throws GeneralSecurityException {
        String key = key(accountUserId, dialogId);
        SharedPreferences prefs = preferences();
        if (prefs.contains(key)) return false;
        String verifier = ChatPasswordHash.create(password);
        SharedPreferences.Editor edit = prefs.edit().putString(key, verifier);
        if (recovery != null) edit.putString(key + "_recovery", recovery);
        return edit.commit();
    }

    public static synchronized boolean hasRecovery(long accountUserId, long dialogId) {
        try {
            String key = key(accountUserId, dialogId);
            SharedPreferences prefs = preferences();
            return prefs.contains(key) && prefs.contains(key + "_recovery");
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The caller must request fresh system auth first; the Keystore must also authorize decryption. */
    public static synchronized Check recover(long accountUserId, long dialogId, char[] newPassword) {
        try {
            String key = key(accountUserId, dialogId);
            SharedPreferences prefs = preferences();
            if (!prefs.contains(key)) return Check.NOT_LOCKED;
            String record = prefs.getString(key + "_recovery", null);
            if (!ChatDeviceRecovery.verify(ApplicationLoader.applicationContext, accountUserId, dialogId, record)) return Check.ERROR;
            String replacement = ChatPasswordHash.create(newPassword);
            return prefs.edit().putString(key, replacement).remove(key + "_failures").remove(key + "_until").commit()
                    ? Check.MATCH : Check.ERROR;
        } catch (GeneralSecurityException | RuntimeException e) {
            return Check.ERROR;
        }
    }

    public enum Check { MATCH, WRONG, BLOCKED, NOT_LOCKED, ERROR }

    public static synchronized Check verify(long accountUserId, long dialogId, char[] password) {
        String key = key(accountUserId, dialogId);
        SharedPreferences prefs = preferences();
        if (!prefs.contains(key)) return Check.NOT_LOCKED;
        try {
            long now = System.currentTimeMillis();
            long until = prefs.getLong(key + "_until", 0);
            if (until > now) return Check.BLOCKED;
            String verifier = prefs.getString(key, null);
            if (ChatPasswordHash.verify(password, verifier)) {
                return prefs.edit().remove(key + "_failures").remove(key + "_until").commit() ? Check.MATCH : Check.ERROR;
            }
            int failures = Math.max(0, prefs.getInt(key + "_failures", 0)) + 1;
            SharedPreferences.Editor edit = prefs.edit();
            if (failures >= MAX_FAILURES) {
                edit.putInt(key + "_failures", 0).putLong(key + "_until", now + LOCKOUT_MILLIS);
            } else {
                edit.putInt(key + "_failures", failures).remove(key + "_until");
            }
            return edit.commit() ? Check.WRONG : Check.ERROR;
        } catch (RuntimeException e) {
            // Do not unlock on corrupted preferences or a storage error.
            return Check.ERROR;
        }
    }

    /** Verify and replace atomically; a failed change never intentionally clears the lock. */
    public static synchronized Check verifyAndChange(long accountUserId, long dialogId, char[] oldPassword, char[] newPassword) {
        Check result = verify(accountUserId, dialogId, oldPassword);
        if (result != Check.MATCH) return result;
        try {
            String verifier = ChatPasswordHash.create(newPassword);
            return preferences().edit().putString(key(accountUserId, dialogId), verifier).commit()
                    ? Check.MATCH : Check.ERROR;
        } catch (GeneralSecurityException | RuntimeException e) {
            return Check.ERROR;
        }
    }

    /** Enable recovery while changing an existing password; never replace an existing proof. */
    public static synchronized Check verifyAndChangeWithRecovery(long accountUserId, long dialogId, char[] oldPassword, char[] newPassword, String recovery) {
        Check result = verify(accountUserId, dialogId, oldPassword);
        if (result != Check.MATCH) return result;
        try {
            String key = key(accountUserId, dialogId);
            SharedPreferences prefs = preferences();
            if (prefs.contains(key + "_recovery") || recovery == null ||
                    !ChatDeviceRecovery.verify(ApplicationLoader.applicationContext, accountUserId, dialogId, recovery)) return Check.ERROR;
            String verifier = ChatPasswordHash.create(newPassword);
            return prefs.edit().putString(key, verifier).putString(key + "_recovery", recovery).commit() ? Check.MATCH : Check.ERROR;
        } catch (GeneralSecurityException | RuntimeException e) {
            return Check.ERROR;
        }
    }

    public static synchronized Check verifyAndRemove(long accountUserId, long dialogId, char[] password) {
        Check result = verify(accountUserId, dialogId, password);
        if (result != Check.MATCH) return result;
        String key = key(accountUserId, dialogId);
        try {
            SharedPreferences prefs = preferences();
            String recovery = prefs.getString(key + "_recovery", null);
            if (!prefs.edit().remove(key).remove(key + "_failures").remove(key + "_until").remove(key + "_recovery").commit()) return Check.ERROR;
            try { ChatDeviceRecovery.delete(recovery); } catch (Exception ignored) { }
            return Check.MATCH;
        } catch (RuntimeException e) {
            return Check.ERROR;
        }
    }

    public static synchronized boolean remove(long accountUserId, long dialogId, char[] password) {
        return verifyAndRemove(accountUserId, dialogId, password) == Check.MATCH;
    }
}
