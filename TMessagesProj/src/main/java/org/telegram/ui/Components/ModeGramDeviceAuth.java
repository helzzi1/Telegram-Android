package org.telegram.ui.Components;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Looper;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.LaunchActivity;

/** A single fresh system-auth request. All methods and callbacks are main-thread only. */
public final class ModeGramDeviceAuth {
    private static final int FIRST = 0x5780, LAST = 0x57bf;
    private static int nextCode = FIRST;
    private static Request active;

    private ModeGramDeviceAuth() { }

    public static void authenticate(Utilities.Callback<Boolean> callback) {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Main thread required");
        LaunchActivity activity = LaunchActivity.instance;
        if (active != null || activity == null || activity.isFinishing() || activity.isDestroyed()) {
            callback.run(false);
            return;
        }
        KeyguardManager manager = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
        if (manager == null || !manager.isDeviceSecure()) {
            callback.run(false);
            return;
        }
        Request request = new Request(activity, callback);
        active = request;
        try {
            if (Build.VERSION.SDK_INT >= 30) request.startBiometric();
            else request.startCredential();
        } catch (Exception e) {
            FileLog.e(e);
            request.finish(false);
        }
    }

    public static boolean onActivityResult(Activity activity, int code, int result) {
        if (code < FIRST || code > LAST) return false;
        Request request = active;
        if (request != null && request.activity == activity && request.credentialStarted && request.code == code) {
            request.finish(result == Activity.RESULT_OK);
        }
        return true;
    }

    public static void onActivityStopped(Activity activity) {
        Request request = active;
        if (request != null && request.activity == activity && !request.credentialStarted) request.finish(false);
    }

    public static void onActivityDestroyed(Activity activity) {
        Request request = active;
        if (request != null && request.activity == activity) request.finish(false);
    }

    private static final class Request {
        final LaunchActivity activity;
        Utilities.Callback<Boolean> callback;
        CancellationSignal cancellation;
        boolean credentialStarted;
        int code;

        Request(LaunchActivity activity, Utilities.Callback<Boolean> callback) {
            this.activity = activity;
            this.callback = callback;
        }

        @androidx.annotation.RequiresApi(30)
        void startBiometric() {
            cancellation = new CancellationSignal();
            new android.hardware.biometrics.BiometricPrompt.Builder(activity)
                    .setTitle(LocaleController.getString(R.string.ModeGramDeviceAuthTitle))
                    .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG |
                            android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    .build().authenticate(cancellation, activity.getMainExecutor(),
                            new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                                @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult result) {
                                    finish(true);
                                }
                                @Override public void onAuthenticationError(int error, CharSequence message) {
                                    if (active != Request.this || credentialStarted) return;
                                    if (error == android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                                            error == android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_CANCELED ||
                                            error == android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_NEGATIVE_BUTTON) {
                                        finish(false);
                                    } else {
                                        startCredential();
                                    }
                                }
                            });
        }

        @SuppressWarnings("deprecation")
        void startCredential() {
            if (active != this || credentialStarted) return;
            credentialStarted = true;
            if (cancellation != null) { cancellation.cancel(); cancellation = null; }
            try {
                KeyguardManager manager = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
                Intent intent = manager == null ? null : manager.createConfirmDeviceCredentialIntent(
                        LocaleController.getString(R.string.ModeGramDeviceAuthTitle), null);
                if (intent == null) { finish(false); return; }
                code = nextCode++;
                if (nextCode > LAST) nextCode = FIRST;
                activity.startActivityForResult(intent, code);
            } catch (Exception e) {
                FileLog.e(e);
                finish(false);
            }
        }

        void finish(boolean success) {
            if (active != this) return;
            active = null;
            if (cancellation != null) { cancellation.cancel(); cancellation = null; }
            Utilities.Callback<Boolean> done = callback;
            callback = null;
            if (done != null) done.run(success);
        }
    }
}
