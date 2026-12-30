package org.telegram.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import static org.telegram.messenger.AndroidUtilities.dp;

/** Device-local appearance. Never edits Telegram themes or peer wallpapers. */
public final class ModeGramLook {
    private ModeGramLook() {}
    static final int[] PREVIEWS = { R.drawable.mg_paws, R.drawable.mg_frogs, R.drawable.mg_space, R.drawable.mg_dream };
    static final int[] NAMES = { R.string.MgPaws, R.string.MgFrogs, R.string.MgSpace, R.string.MgDream };
    private static final int[][] COLORS = {
        {0xFFDFC0FF, 0xFFAB83EA}, {0xFFC1F9DB, 0xFF68CFBF},
        {0xFF413484, 0xFF202265}, {0xFFFFD6E9, 0xFFE5ACD7}
    };

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("modegram_settings", Context.MODE_PRIVATE);
    }

    private static int read(String key, int fallback) {
        int value = prefs().getInt(key, fallback);
        return value >= 0 && value < PREVIEWS.length ? value : fallback;
    }

    private static volatile int outgoing = read("look_out", -1);
    private static volatile boolean active = prefs().getBoolean("look_night", false);

    public static boolean enabled() { return active; }
    static int choice() { return outgoing; }

    static void apply(boolean enabled, int out) {
        prefs().edit().remove("look_in").putInt("look_out", out).putBoolean("look_night", enabled).apply();
        outgoing = out;
        active = enabled;
    }

    // Only an explicit last token in a visible Telegram bio advertises a style.
    // No message mutation, network lookup from a cell or local incoming fallback.
    static final String[] TAGS = {"[MG:paws]", "[MG:frogs]", "[MG:space]", "[MG:dream]"};

    public static int advertised(String bio) {
        if (bio != null) {
            String value = bio.trim();
            for (int i = 0; i < TAGS.length; i++) {
                int pos = value.length() - TAGS[i].length();
                if (value.endsWith(TAGS[i]) && (pos == 0 || Character.isWhitespace(value.charAt(pos - 1)))) return i;
            }
        }
        return -1;
    }

    static String withStyle(String bio, int style) {
        String text = bio == null ? "" : bio.trim();
        int old = advertised(text);
        if (old >= 0) text = text.substring(0, text.length() - TAGS[old].length()).trim();
        if (style < 0) return text;
        return text.isEmpty() ? TAGS[style] : text + " " + TAGS[style];
    }

    public static int styleFor(org.telegram.messenger.MessageObject message) {
        if (!active || message.type != org.telegram.messenger.MessageObject.TYPE_TEXT
                || message.isForwarded() || message.isSponsored() || message.isUnsupported()
                || message.modeGramRetainedAfterDeletion || !message.isMediaEmpty()) return -1;
        if (message.isOutOwner()) return outgoing;
        long sender = message.getSenderId();
        if (sender == 0 && message.messageOwner.from_id == null && !message.isOut()) {
            sender = message.getDialogId();
        }
        if (sender <= 0 || sender != message.getDialogId()) return -1;
        org.telegram.tgnet.TLRPC.UserFull user =
                org.telegram.messenger.MessagesController.getInstance(message.currentAccount).getUserFull(sender);
        return user == null ? -1 : advertised(user.about);
    }

    /** The picker artwork is sliced around the characters, so only the middle stretches. */
    public static final class Bubble {
        public final int style;
        private final Bitmap art;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Rect src = new Rect();
        private final RectF dst = new RectF();
        private final Path shape = new Path();
        private int width, height;
        private boolean rightTail;
        private Shader fill, veil;
        private static final int[] TOP = {37, 41, 22, 24};
        private static final int[] LEFT = {143, 110, 122, 144};
        private static final int[] RIGHT = {220, 167, 145, 170};

        public Bubble(Context context, int style) {
            this.style = style;
            art = ((BitmapDrawable) context.getDrawable(PREVIEWS[style])).getBitmap();
        }

        private void layout(int w, int h, boolean out, int inset) {
            width = w;
            height = h;
            rightTail = out;
            float r = Math.min(dp(21), Math.min(h * .49f, w * .25f));
            float lip = Math.min(dp(3), h * .07f);
            shape.rewind();
            shape.moveTo(r, lip);
            shape.cubicTo(w * .32f, lip * 2, w * .62f, -lip, w - r, lip);
            shape.quadTo(w, lip, w, r);
            shape.quadTo(w, h - r * .33f, w - r * .42f, h - lip * 2);
            if (out) shape.quadTo(w - r * .27f, h, w + dp(3), h);
            shape.quadTo(w - r * .55f, h, w - r, h - lip);
            shape.cubicTo(w * .64f, h - lip * 2, w * .43f, h + lip, r, h - lip);
            if (!out) {
                shape.quadTo(r * .4f, h, -dp(3), h);
                shape.quadTo(r * .22f, h - lip, r * .4f, h - lip * 2);
            }
            shape.quadTo(0, h - lip * 2, 0, h * .5f);
            shape.quadTo(0, lip, r, lip);
            shape.close();
            int[] palette = COLORS[style];
            fill = new LinearGradient(0, 0, 0, h, palette[0], palette[1], Shader.TileMode.CLAMP);
            int shade = palette[0] & 0xffffff;
            float start = Math.min(.44f, inset * .74f / w);
            veil = new LinearGradient(0, 0, w, 0,
                    new int[]{shade, shade | 0xc6000000, shade | 0xb0000000, shade | 0x03000000},
                    new float[]{start, Math.min(.60f, start + .14f), .89f, 1f}, Shader.TileMode.CLAMP);
        }

        private void slice(Canvas canvas, int x, int y, int end, int bottom, float l, float t, float r, float b) {
            if (l >= r || t >= b) return;
            src.set(x, y, end, bottom);
            dst.set(l, t, r, b);
            canvas.drawBitmap(art, src, dst, paint);
        }

        private int lastInset = -1;

        public void draw(Canvas canvas, Rect bounds, int alpha, int inset, boolean outgoing) {
            int w = bounds.width() - dp(8), h = bounds.height() - dp(2);
            if (w < dp(12) || h < dp(8)) return;
            if (w != width || h != height || outgoing != rightTail || inset != lastInset) {
                layout(w, h, outgoing, inset);
                lastInset = inset;
            }
            int save = canvas.save();
            canvas.translate(bounds.left + dp(outgoing ? 2 : 6), bounds.top + dp(1));
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(fill);
            paint.setAlpha(alpha);
            canvas.drawPath(shape, paint);
            paint.setShader(null);
            canvas.save();
            canvas.clipPath(shape);
            int aw = art.getWidth(), ah = art.getHeight();
            float left = Math.min(w * .44f, inset > 0 ? inset + dp(5) : dp(39));
            float right = Math.min(w * .36f, dp(53));
            float band = Math.min(h, dp(48));
            paint.setAlpha(inset == 0 ? alpha / 3 : alpha);
            // Extend a narrow strip of the painting through tall bubbles, keeping figures proportional.
            if (h > band) {
                slice(canvas, LEFT[style], TOP[style], LEFT[style] + 1, ah - 15, 0, 0, w, h);
            }
            slice(canvas, 0, 0, LEFT[style], ah, 0, h - band, left, h);
            slice(canvas, LEFT[style], TOP[style], RIGHT[style], ah - 9, left, h - band, w - right, h);
            slice(canvas, RIGHT[style], 0, aw, ah, w - right, 0, w, band);
            paint.setShader(veil);
            paint.setAlpha(alpha);
            canvas.drawPath(shape, paint);
            paint.setShader(null);
            canvas.restore();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(Color.WHITE);
            paint.setAlpha(alpha * 130 / 255);
            canvas.drawPath(shape, paint);
            canvas.restoreToCount(save);
        }
    }
}
