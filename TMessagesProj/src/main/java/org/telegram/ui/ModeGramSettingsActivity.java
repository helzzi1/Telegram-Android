package org.telegram.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.widget.CheckBox;
import android.widget.Toast;
import org.telegram.messenger.modegram.ModeGramSettings.GhostOption;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.modegram.ModeGramSettings;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Switch;

/** ModeGram-only settings. Expanding help never changes a setting. */
public class ModeGramSettingsActivity extends BaseFragment {
    private static final int TEXT = 0xFFF3F4FF;
    private static final int MUTED = 0xFFA9B1D2;
    private LinearLayout content;
    private Switch antiDeletionCell, editedHistoryCell, hideReadCell, ghostCell, fastDownloadCell;

    private interface ToggleAction { void set(boolean enabled); }

    @Override
    protected boolean useSimpleActionBar() { return true; }

    private int dp(float value) { return AndroidUtilities.dp(value); }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        simpleActionBar.setBackButtonImage(R.drawable.ic_ab_back);
        simpleActionBar.setTitle(LocaleController.getString(R.string.ModeGramSettings));
        simpleActionBar.setTitleColor(TEXT);
        simpleActionBar.setItemsColor(0xFF858CFF, false);
        simpleActionBar.setBackgroundColor(0xFF090D20);
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });

        FrameLayout root = new FrameLayout(context);
        fragmentView = root;
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF050815, 0xFF10163D, 0xFF070A19}));
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(32));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        ghostCell = addToggle(context, R.drawable.ghost, R.string.ModeGramGhost,
                R.string.ModeGramGhostShortInfo, ModeGramSettings.isGhostEnabled(),
                checked -> ModeGramSettings.setGhostEnabled(checked));
        antiDeletionCell = addToggle(context, R.drawable.msg_delete, R.string.ModeGramAntiDeletion,
                R.string.ModeGramAntiDeletionShortInfo, ModeGramSettings.isAntiDeletionEnabled(),
                enabled -> ModeGramSettings.setAntiDeletionEnabled(enabled));
        editedHistoryCell = addToggle(context, R.drawable.msg_edit, R.string.ModeGramEditedHistory,
                R.string.ModeGramEditedHistoryShortInfo, ModeGramSettings.isEditedHistoryEnabled(),
                enabled -> ModeGramSettings.setEditedHistoryEnabled(enabled));
        addLink(context, R.drawable.msg_copy, R.string.ModeGramDeletedChats, R.string.ModeGramDeletedChatsShortInfo,
                () -> presentFragment(new ModeGramDeletedChatsActivity()));
        addLink(context, R.drawable.msg_videocall, R.string.ModeGramExpiringMedia, R.string.ModeGramExpiringMediaShortInfo,
                () -> presentFragment(new ModeGramDeletedChatsActivity(true)));
        hideReadCell = addToggle(context, R.drawable.msg_markunread, R.string.ModeGramHideRead,
                R.string.ModeGramHideReadShortInfo, ModeGramSettings.isHideReadEnabled(),
                checked -> ModeGramSettings.setHideReadEnabled(checked));
        fastDownloadCell = addToggle(context, R.drawable.msg_download, R.string.ModeGramFastDownload,
                R.string.ModeGramFastDownloadShortInfo, ModeGramSettings.isFastDownloadEnabled(),
                enabled -> ModeGramSettings.setFastDownloadEnabled(enabled));
        return fragmentView;
    }

    private Switch addToggle(Context context, int icon, int title, int description, boolean enabled, ToggleAction action) {
        LinearLayout group = newGroup(context);
        LinearLayout row = newRow(context, icon);
        group.addView(row);
        TextView label = newLabel(context, title);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        TextView note = newNote(context, description);
        boolean ghost = title == R.string.ModeGramGhost;
        if (ghost) {
            GradientDrawable banner = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFF352065, 0xFF522C92});
            banner.setCornerRadius(dp(20));
            row.setBackground(banner);
            addGhostOptions(context, group, row);
        } else {
            row.addView(newHelpButton(context, label.getText(), note));
        }
        Theme.ResourcesProvider colors = key -> {
            if (key == Theme.key_switchTrack) return 0xFF777D8A;
            if (key == Theme.key_switchTrackChecked) return ghost ? 0xFFAD80FF : 0xFF34C759;
            if (key == Theme.key_windowBackgroundWhite) return Color.WHITE;
            return Theme.getColor(key, getResourceProvider());
        };
        Switch toggle = new Switch(context, colors);
        toggle.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        toggle.setChecked(enabled, false);
        toggle.setContentDescription(label.getText());
        FrameLayout switchTarget = new FrameLayout(context);
        switchTarget.addView(toggle, LayoutHelper.createFrame(37, 20, Gravity.CENTER));
        row.addView(switchTarget, new LinearLayout.LayoutParams(dp(52), dp(52)));
        View.OnClickListener change = v -> {
            boolean next = !toggle.isChecked();
            action.set(next);
            toggle.setChecked(next, true);
        };
        row.setOnClickListener(change);
        switchTarget.setOnClickListener(change);
        toggle.setOnClickListener(change);
        if (!ghost) group.addView(note);
        return toggle;
    }

    private void addGhostOptions(Context context, LinearLayout group, LinearLayout row) {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(rounded(0xFF181D39, 18));
        panel.setPadding(dp(8), dp(6), dp(8), dp(10));
        panel.setVisibility(View.GONE);
        group.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        ImageView gear = new ImageView(context);
        gear.setImageResource(R.drawable.msg_settings_old);
        gear.setColorFilter(TEXT);
        gear.setScaleType(ImageView.ScaleType.CENTER);
        gear.setContentDescription(LocaleController.getString(R.string.ModeGramGhostOptions));
        gear.setOnClickListener(v -> {
            boolean open = panel.getVisibility() != View.VISIBLE;
            panel.setVisibility(open ? View.VISIBLE : View.GONE);
            gear.setSelected(open);
        });
        row.addView(gear, new LinearLayout.LayoutParams(dp(48), dp(52)));
        TextView header = newLabel(context, R.string.ModeGramGhostOptions);
        header.setPadding(dp(12), dp(10), dp(12), dp(6));
        panel.addView(header);
        addGhostOption(panel, GhostOption.ONLINE, R.string.ModeGramGhostOnline);
        addGhostOption(panel, GhostOption.READ, R.string.ModeGramGhostRead);
        addGhostOption(panel, GhostOption.STORIES, R.string.ModeGramGhostStories);
        addGhostOption(panel, GhostOption.TYPING, R.string.ModeGramGhostTyping);
        addGhostOption(panel, GhostOption.RECORDING, R.string.ModeGramGhostRecording);
        addGhostOption(panel, GhostOption.UPLOADS, R.string.ModeGramGhostUploads);
        addGhostOption(panel, GhostOption.PLAYBACK, R.string.ModeGramGhostPlayback);
        TextView note = newNote(context, R.string.ModeGramGhostShortInfo);
        note.setVisibility(View.VISIBLE);
        panel.addView(note);
    }

    private void addGhostOption(LinearLayout panel, GhostOption option, int title) {
        CheckBox box = new CheckBox(panel.getContext());
        box.setText(LocaleController.getString(title));
        box.setTextColor(TEXT);
        box.setTextSize(15);
        box.setMinHeight(dp(48));
        box.setButtonTintList(ColorStateList.valueOf(0xFFBB98FF));
        box.setChecked(ModeGramSettings.includes(option));
        box.setOnClickListener(v -> {
            if (!ModeGramSettings.setIncluded(option, box.isChecked())) {
                box.setChecked(true);
                Toast.makeText(box.getContext(), LocaleController.getString(R.string.ModeGramGhostKeepOne),
                        Toast.LENGTH_SHORT).show();
            }
        });
        panel.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addLink(Context context, int icon, int title, int description, Runnable open) {
        LinearLayout group = newGroup(context);
        LinearLayout row = newRow(context, icon);
        group.addView(row);
        TextView label = newLabel(context, title);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        TextView note = newNote(context, description);
        row.addView(newHelpButton(context, label.getText(), note));
        TextView arrow = new TextView(context);
        arrow.setText("›");
        arrow.setTextColor(0xFF8C9AE6);
        arrow.setTextSize(32);
        arrow.setGravity(Gravity.CENTER);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(44), dp(52)));
        row.setOnClickListener(v -> open.run());
        group.addView(note);
    }

    private LinearLayout newGroup(Context context) {
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(12);
        content.addView(group, params);
        return group;
    }

    private LinearLayout newRow(Context context, int icon) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(68));
        row.setPadding(dp(12), dp(2), dp(4), dp(2));
        GradientDrawable background = rounded(0xE5151C3B, 20);
        background.setStroke(dp(1), 0xFF29345C);
        row.setBackground(background);
        ImageView image = new ImageView(context);
        image.setImageResource(icon);
        image.setColorFilter(0xFFE5E8FF);
        image.setPadding(dp(8), dp(8), dp(8), dp(8));
        image.setBackground(rounded(0xFF415CF0, 12));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(42), dp(42));
        iconParams.setMargins(0, 0, dp(12), 0);
        row.addView(image, iconParams);
        return row;
    }

    private TextView newLabel(Context context, int title) {
        TextView text = new TextView(context);
        text.setText(LocaleController.getString(title));
        text.setTextColor(TEXT);
        text.setTextSize(16);
        text.setMaxLines(3);
        return text;
    }

    private TextView newNote(Context context, int description) {
        TextView note = new TextView(context);
        note.setText(LocaleController.getString(description));
        note.setTextColor(MUTED);
        note.setTextSize(14);
        note.setLineSpacing(dp(2), 1f);
        note.setPadding(dp(12), dp(10), dp(12), dp(6));
        note.setVisibility(View.GONE);
        return note;
    }

    private TextView newHelpButton(Context context, CharSequence title, TextView note) {
        TextView help = new TextView(context);
        help.setText("?");
        help.setTextColor(0xFF9CAAF2);
        help.setTextSize(18);
        help.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        help.setGravity(Gravity.CENTER);
        help.setBackground(new InsetDrawable(rounded(0xFF273256, 20), dp(8), dp(12), dp(8), dp(12)));
        help.setContentDescription(LocaleController.formatString(R.string.ModeGramExplainFunction, title));
        help.setOnClickListener(v -> {
            AutoTransition transition = new AutoTransition();
            transition.setDuration(180);
            TransitionManager.beginDelayedTransition(content, transition);
            note.setVisibility(note.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        });
        help.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(52)));
        return help;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (antiDeletionCell != null) antiDeletionCell.setChecked(ModeGramSettings.isAntiDeletionEnabled(), false);
        if (editedHistoryCell != null) editedHistoryCell.setChecked(ModeGramSettings.isEditedHistoryEnabled(), false);
        if (hideReadCell != null) hideReadCell.setChecked(ModeGramSettings.isHideReadEnabled(), false);
        if (ghostCell != null) ghostCell.setChecked(ModeGramSettings.isGhostEnabled(), false);
        if (fastDownloadCell != null) fastDownloadCell.setChecked(ModeGramSettings.isFastDownloadEnabled(), false);
    }
}
