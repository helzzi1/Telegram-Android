package org.telegram.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;

import static org.telegram.messenger.AndroidUtilities.dp;

final class ModeGramViews {
    static final int BG = 0xFF0A0914, CARD = 0xFF1C1B2A, WHITE = 0xFFF7F6FF;
    static final int MUTED = 0xFFB6B3CF, ACCENT = 0xFFE2A6FF;


    static GradientDrawable surface(boolean hero) {
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                hero ? new int[]{0xFF57208E, 0xFF351263, 0xFF260B4C} : new int[]{0xFF201F2D, CARD, 0xFF191827});
        bg.setCornerRadius(dp(18));
        bg.setStroke(Math.max(1, dp(0.45f)), hero ? 0xFF9955DA : 0xFF39364F);
        return bg;
    }

    static LayerDrawable sky(Context context) {
        return new LayerDrawable(new android.graphics.drawable.Drawable[]{
                surface(true), context.getDrawable(R.drawable.mg_sky)
        });
    }

    static ImageView chevron(Context context) {
        ImageView arrow = new ImageView(context);
        arrow.setImageResource(R.drawable.mg_chevron);
        arrow.setPaddingRelative(dp(6), 0, 0, 0);
        return arrow;
    }

    static LinearLayout line(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(dp(14), dp(8), dp(14), dp(8));
        return row;
    }

    static TextView label(Context context, int id, int size, int color) {
        TextView view = new TextView(context);
        if (id != 0) view.setText(LocaleController.getString(id));
        view.setTextSize(size);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        if (size >= 17) view.setTypeface(Typeface.DEFAULT_BOLD);
        else if (size == 16) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    static TextView banner(LinearLayout row, int image, TextView title) {
        Context context = row.getContext();
        boolean archive = image == R.drawable.mg_archive;
        boolean compact = context.getResources().getConfiguration().screenWidthDp < 360;
        row.setMinimumHeight(dp(archive ? 124 : 100));
        row.setPadding(dp(6), dp(8), dp(14), dp(8));
        ImageView art = new ImageView(context);
        art.setImageResource(image);
        int width = compact ? 72 : (archive ? 108 : 98);
        row.addView(art, dp(width), dp(archive ? 108 : 84));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(6), 0, dp(4), 0);
        title.setTextSize(compact ? 17 : 19);
        labels.addView(title);
        TextView state = label(context, 0, 14, 0xFFE0C5FF);
        state.setPadding(0, dp(4), 0, 0);
        labels.addView(state);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        return state;
    }

    static void divider(LinearLayout parent) {
        View line = new View(parent.getContext());
        line.setBackgroundColor(0x44A8A0C5);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.45f)));
        params.setMarginStart(dp(14));
        params.setMarginEnd(dp(14));
        parent.addView(line, params);
    }
}
