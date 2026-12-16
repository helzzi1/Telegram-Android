package org.telegram.messenger.modegram;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

/** Device-wide ModeGram settings, shared by all Telegram accounts on this device. */
public final class ModeGramSettings {
    private static final String PREFERENCES = "modegram_settings";
    private static final String ANTI_DELETION = "anti_deletion_enabled";
    private static final String HIDE_READ = "hide_read_enabled";
    private static final String GHOST = "ghost_enabled";

    private ModeGramSettings() {
    }

    private static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    /** Existing installs keep the enabled behavior until the user changes it. */
    public static boolean isAntiDeletionEnabled() {
        return preferences().getBoolean(ANTI_DELETION, true);
    }

    public static void setAntiDeletionEnabled(boolean enabled) {
        preferences().edit().putBoolean(ANTI_DELETION, enabled).apply();
    }

    public static boolean isHideReadEnabled() {
        return preferences().getBoolean(HIDE_READ, false);
    }

    public static void setHideReadEnabled(boolean enabled) {
        preferences().edit().putBoolean(HIDE_READ, enabled).apply();
    }

    public static boolean isGhostEnabled() {
        return preferences().getBoolean(GHOST, false);
    }

    public static void setGhostEnabled(boolean enabled) {
        preferences().edit().putBoolean(GHOST, enabled).apply();
    }
}
