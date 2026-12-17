package org.telegram.messenger.modegram;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Hardware/OS-bound recovery proof. Caller must first request fresh system authentication.
 * This does not encrypt Telegram chat content. Never call on the UI thread. */
public final class ChatDeviceRecovery {
    private static final String PREFIX = "modegram_chat_recovery_";
    private static final int AUTH_SECONDS = 30;
    private static final int SECRET_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private ChatDeviceRecovery() { }

    public static boolean isDeviceSecure(Context context) {
        KeyguardManager manager = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        return manager != null && manager.isDeviceSecure();
    }

    private static KeyStore keyStore() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        return store;
    }

    private static byte[] additionalData(long accountId, long dialogId) {
        if (accountId <= 0 || dialogId == 0) throw new IllegalArgumentException("Invalid identity");
        return ("ModeGram chat recovery v1:" + accountId + ":" + dialogId).getBytes(StandardCharsets.UTF_8);
    }

    /** Create only after successful device authentication. Clean up with delete() if setup fails. */
    public static String create(Context context, long accountId, long dialogId) throws Exception {
        if (!isDeviceSecure(context)) throw new IllegalStateException("Device credential unavailable");
        byte[] aad = additionalData(accountId, dialogId);
        String alias = PREFIX + UUID.randomUUID().toString();
        byte[] secret = new byte[SECRET_BYTES];
        RANDOM.nextBytes(secret);
        boolean success = false;
        try {
            KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(alias,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setUserAuthenticationRequired(true);
            if (Build.VERSION.SDK_INT >= 30) {
                spec.setUserAuthenticationParameters(AUTH_SECONDS,
                        KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL);
            } else {
                spec.setUserAuthenticationValidityDurationSeconds(AUTH_SECONDS);
            }
            if (Build.VERSION.SDK_INT >= 24) spec.setInvalidatedByBiometricEnrollment(false);
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(spec.build());
            SecretKey key = generator.generateKey();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            cipher.updateAAD(aad);
            byte[] encrypted = cipher.doFinal(secret);
            String record = "1:" + alias + ":" + Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":" +
                    Base64.encodeToString(encrypted, Base64.NO_WRAP);
            Arrays.fill(encrypted, (byte) 0);
            success = true;
            return record;
        } finally {
            Arrays.fill(secret, (byte) 0);
            Arrays.fill(aad, (byte) 0);
            if (!success) {
                try { keyStore().deleteEntry(alias); } catch (Exception ignored) { }
            }
        }
    }

    /** Fail closed on cancelled auth, missing/invalidated keys, changed identities or damaged data. */
    public static boolean verify(Context context, long accountId, long dialogId, String record) {
        if (record == null || record.length() > 512 || !isDeviceSecure(context)) return false;
        byte[] plaintext = null;
        byte[] aad = null;
        try {
            String[] parts = record.split(":", -1);
            if (parts.length != 4 || !"1".equals(parts[0]) || !validAlias(parts[1])) return false;
            byte[] iv = Base64.decode(parts[2], Base64.NO_WRAP);
            byte[] encrypted = Base64.decode(parts[3], Base64.NO_WRAP);
            if (iv.length != 12 || encrypted.length != SECRET_BYTES + 16) return false;
            SecretKey key = (SecretKey) keyStore().getKey(parts[1], null);
            if (key == null) return false;
            aad = additionalData(accountId, dialogId);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            cipher.updateAAD(aad);
            plaintext = cipher.doFinal(encrypted);
            return plaintext.length == SECRET_BYTES;
        } catch (Exception e) {
            return false;
        } finally {
            if (plaintext != null) Arrays.fill(plaintext, (byte) 0);
            if (aad != null) Arrays.fill(aad, (byte) 0);
        }
    }

    /** Delete only aliases created by this feature. */
    public static void delete(String record) throws Exception {
        if (record == null || record.length() > 512) return;
        String[] parts = record.split(":", -1);
        if (parts.length == 4 && "1".equals(parts[0]) && validAlias(parts[1])) keyStore().deleteEntry(parts[1]);
    }

    private static boolean validAlias(String alias) {
        if (!alias.startsWith(PREFIX)) return false;
        try {
            String uuid = alias.substring(PREFIX.length());
            return UUID.fromString(uuid).toString().equals(uuid);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
