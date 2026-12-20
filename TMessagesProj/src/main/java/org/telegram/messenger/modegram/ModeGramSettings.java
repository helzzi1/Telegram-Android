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
    private static final String EDITED_HISTORY = "edited_history_enabled";
    private static final String FAST_DOWNLOAD = "fast_download_enabled";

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

    public static boolean isEditedHistoryEnabled() {
        return preferences().getBoolean(EDITED_HISTORY, true);
    }

    public static void setEditedHistoryEnabled(boolean enabled) {
        preferences().edit().putBoolean(EDITED_HISTORY, enabled).apply();
    }

    // Preserve the previous standalone protection without silently enabling
    // unrelated options. Commit both keys together before the first toggle.
    private static SharedPreferences ghostPreferences() {
        SharedPreferences prefs = preferences();
        if (prefs.getBoolean(HIDE_READ, false)) {
            synchronized (ModeGramSettings.class) {
                if (prefs.getBoolean(HIDE_READ, false)) {
                    int previous = prefs.getBoolean(GHOST, false) ? prefs.getInt(GHOST_OPTIONS, ALL_OPTIONS) : 0;
                    int reads = GhostOption.READ.bit | GhostOption.STORIES.bit | GhostOption.PLAYBACK.bit;
                    prefs.edit().putInt(GHOST_OPTIONS, previous | reads).putBoolean(GHOST, true)
                            .remove(HIDE_READ).apply();
                }
            }
        }
        return prefs;
    }

    public static boolean isHideReadEnabled() {
        return hideReadReceipts();
    }

    public static boolean isFastDownloadEnabled() {
        return preferences().getBoolean(FAST_DOWNLOAD, false);
    }

    public static void setFastDownloadEnabled(boolean enabled) {
        preferences().edit().putBoolean(FAST_DOWNLOAD, enabled).apply();
    }

    // Stable bits are stored separately from the master switch and manual settings.
    public enum GhostOption {
        ONLINE(1), READ(2), STORIES(4), TYPING(8), RECORDING(16), UPLOADS(32), PLAYBACK(64);

        private final int bit;

        GhostOption(int bit) {
            this.bit = bit;
        }
    }

    private static final String GHOST_OPTIONS = "ghost_options_v1";
    private static final int ALL_OPTIONS = 127;

    private static int ghostMask() {
        return ghostPreferences().getInt(GHOST_OPTIONS, ALL_OPTIONS);
    }

    public static boolean includes(GhostOption option) {
        return (ghostMask() & option.bit) != 0;
    }

    public static boolean setIncluded(GhostOption option, boolean checked) {
        int mask = ghostMask();
        int next = checked ? mask | option.bit : mask & ~option.bit;
        if ((next & ALL_OPTIONS) == 0) return false;
        preferences().edit().putInt(GHOST_OPTIONS, next).apply();
        if (option == GhostOption.ONLINE && isGhostEnabled()) {
            org.telegram.messenger.MessagesController.onModeGramGhostChanged();
        }
        return true;
    }

    public static boolean hides(GhostOption option) {
        return isGhostEnabled() && includes(option);
    }

    public static boolean hideReadReceipts() {
        return hides(GhostOption.READ);
    }

    public static boolean hideStoryViews() {
        return hides(GhostOption.STORIES);
    }

    public static boolean hidePlayback() {
        return hides(GhostOption.PLAYBACK);
    }

    // Action codes are defined by MessagesController.sendTyping.
    public static boolean hideActivity(int action) {
        switch (action) {
            case 1: case 7:
                return hides(GhostOption.RECORDING);
            case 3: case 4: case 5: case 8: case 9:
                return hides(GhostOption.UPLOADS);
            case 2: // Cancellation clears an existing indicator.
                return false;
            default:
                return hides(GhostOption.TYPING);
        }
    }

    public static boolean isGhostEnabled() {
        return ghostPreferences().getBoolean(GHOST, false);
    }

    public static void setGhostEnabled(boolean enabled) {
        ghostPreferences().edit().putBoolean(GHOST, enabled).apply();
        org.telegram.messenger.MessagesController.onModeGramGhostChanged();
    }
}
