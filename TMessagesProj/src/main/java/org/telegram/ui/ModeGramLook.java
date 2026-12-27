package org.telegram.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import static org.telegram.messenger.AndroidUtilities.dp;

/** Device-local appearance. Never edits Telegram themes or peer wallpapers. */
public final class ModeGramLook {
    private ModeGramLook() {}
    static final int[] PREVIEWS = { R.drawable.mg_paws, R.drawable.mg_frogs, R.drawable.mg_space, R.drawable.mg_dream };
    static final int[] NAMES = { R.string.MgPaws, R.string.MgFrogs, R.string.MgSpace, R.string.MgDream };
    private static final int[] BADGES = { R.drawable.mg_badge0, R.drawable.mg_badge1, R.drawable.mg_badge2, R.drawable.mg_badge3 };
    private static final int[][] COLORS = {
        {0xFFDFC0FF, 0xFFAB83EA}, {0xFFC1F9DB, 0xFF68CFBF},
        {0xFF523B9C, 0xFF202265}, {0xFFFFD6E9, 0xFFE5ACD7}
    };

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("modegram_settings", Context.MODE_PRIVATE);
    }

    private static int read(String key, int fallback) {
        int value = prefs().getInt(key, fallback);
        return value >= 0 && value < PREVIEWS.length ? value : fallback;
    }

    private static volatile int incoming = read("look_in", 0);
    private static volatile int outgoing = read("look_out", 1);
    private static volatile boolean active = prefs().getBoolean("look_night", false);

    public static boolean enabled() { return active; }
    public static int choice(boolean out) { return out ? outgoing : incoming; }

    static void apply(boolean enabled, int in, int out) {
        prefs().edit().putInt("look_in", in).putInt("look_out", out).putBoolean("look_night", enabled).apply();
        incoming = in;
        outgoing = out;
        active = enabled;
    }

    public static final class Bubble {
        public final int style;
        private final Drawable badge;
        private final GradientDrawable fill;
        public Bubble(Context context, int style) {
            this.style = style;
            badge = context.getDrawable(BADGES[style]).mutate();
            fill = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, COLORS[style]);
            fill.setCornerRadius(dp(18));
            fill.setStroke(dp(1), 0x65FFFFFF);
        }

        public void draw(Canvas canvas, Rect bounds, int alpha, int inset, boolean outgoing) {
            int left = bounds.left + dp(outgoing ? 2 : 6);
            int right = bounds.right - dp(outgoing ? 6 : 2);
            int top = bounds.top + dp(1);
            int bottom = bounds.bottom - dp(1);
            fill.setBounds(left, top, right, bottom);
            fill.setAlpha(alpha);
            fill.draw(canvas);
            if (inset > 0) {
                int width = Math.min(inset + dp(3), bottom - top);
                int height = width * badge.getIntrinsicHeight() / badge.getIntrinsicWidth();
                int y = bottom - height;
                badge.setBounds(left, y, left + width, bottom);
                badge.setAlpha(alpha);
                badge.draw(canvas);
            }
        }
    }
}
