package org.telegram.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;

import static org.telegram.messenger.AndroidUtilities.dp;

final class ModeGramViews {
    static final int BG = 0xFF0C0B16, CARD = 0xFF1C1B2A, WHITE = 0xFFF7F6FF;
    static final int MUTED = 0xFFB6B3CF, ACCENT = 0xFFDB99FF;


    static GradientDrawable surface(boolean hero) {
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                hero ? new int[]{0xFF5B208D, 0xFF371568, 0xFF290D50} : new int[]{CARD, CARD});
        bg.setCornerRadius(dp(18));
        bg.setStroke(1, hero ? 0xFF9955DA : 0xFF39364F);
        return bg;
    }

    static LinearLayout line(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(dp(12), dp(6), dp(12), dp(6));
        return row;
    }

    static TextView label(Context context, int id, int size, int color) {
        TextView view = new TextView(context);
        if (id != 0) view.setText(LocaleController.getString(id));
        view.setTextSize(size);
        view.setTextColor(color);
        if (size >= 16) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    static TextView banner(LinearLayout row, int image, int title) {
        Context context = row.getContext();
        row.setMinimumHeight(dp(100));
        ImageView art = new ImageView(context);
        art.setImageResource(image);
        row.addView(art, dp(84), dp(84));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(6), 0, dp(4), 0);
        labels.addView(label(context, title, 18, WHITE));
        TextView state = label(context, 0, 14, 0xFFE0C5FF);
        labels.addView(state);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        return state;
    }

    static void divider(LinearLayout parent) {
        View line = new View(parent.getContext());
        line.setBackgroundColor(0x44A8A0C5);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, 1);
        params.setMarginStart(dp(14));
        params.setMarginEnd(dp(14));
        parent.addView(line, params);
    }
}
