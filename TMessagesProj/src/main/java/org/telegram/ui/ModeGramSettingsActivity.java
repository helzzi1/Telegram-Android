package org.telegram.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.widget.CheckBox;
import android.widget.Toast;
import org.telegram.messenger.modegram.ModeGramSettings.GhostOption;
import android.graphics.Color;

import android.view.View;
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
import org.telegram.ui.Components.Switch;

import static org.telegram.ui.ModeGramViews.*;

public class ModeGramSettingsActivity extends BaseFragment {
    private final boolean options;
    private LinearLayout content;
    private Switch ghostCell;
    private TextView status;

    public ModeGramSettingsActivity() { this(false); }
    private ModeGramSettingsActivity(boolean options) { this.options = options; }

    private interface ToggleAction { void set(boolean enabled); }
    private int dp(float value) { return AndroidUtilities.dp(value); }

    @Override protected boolean useSimpleActionBar() { return true; }

    @Override public View createView(Context context) {
        setHasOwnBackground(true);
        simpleActionBar.setBackButtonImage(R.drawable.ic_ab_back);
        simpleActionBar.setTitle(LocaleController.getString(options ? R.string.ModeGramGhost : R.string.ModeGramBrand));
        simpleActionBar.setTitleColor(WHITE);
        simpleActionBar.setItemsColor(WHITE, false);
        simpleActionBar.setBackgroundColor(BG);
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        ScrollView scroll = new ScrollView(context);
        fragmentView = scroll;
        scroll.setBackgroundColor(BG);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(10), dp(12), dp(28));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        LinearLayout hero = card(true);
        LinearLayout top = line(context);
        hero.addView(top);
        status = banner(top, R.drawable.mg_ghost, R.string.ModeGramGhost);
        ghostCell = toggle(top, R.string.ModeGramGhost, ModeGramSettings.isGhostEnabled(), enabled -> {
            ModeGramSettings.setGhostEnabled(enabled);
            refreshStatus();
        });
        refreshStatus();
        if (options) {
            heading(R.string.ModeGramGhostOptions);
            LinearLayout panel = card(false);
            addGhostOption(panel, GhostOption.ONLINE, R.string.ModeGramGhostOnline);
            addGhostOption(panel, GhostOption.READ, R.string.ModeGramGhostRead);
            addGhostOption(panel, GhostOption.STORIES, R.string.ModeGramGhostStories);
            addGhostOption(panel, GhostOption.TYPING, R.string.ModeGramGhostTyping);
            addGhostOption(panel, GhostOption.RECORDING, R.string.ModeGramGhostRecording);
            addGhostOption(panel, GhostOption.UPLOADS, R.string.ModeGramGhostUploads);
            addGhostOption(panel, GhostOption.PLAYBACK, R.string.ModeGramGhostPlayback);
            TextView note = label(context, R.string.ModeGramGhostShortInfo, 14, MUTED);
            note.setPadding(dp(10), dp(14), dp(10), 0);
            content.addView(note);
        } else {
            link(hero, R.drawable.msg_settings_old, R.string.ModeGramConfigure,
                    () -> presentFragment(new ModeGramSettingsActivity(true)));
            heading(R.string.ModeGramMessages);
            LinearLayout messages = card(false);
            toggle(item(messages, R.drawable.msg_delete, R.string.ModeGramAntiDeletion),
                    R.string.ModeGramAntiDeletion, ModeGramSettings.isAntiDeletionEnabled(), ModeGramSettings::setAntiDeletionEnabled);
            toggle(item(messages, R.drawable.msg_edit, R.string.ModeGramEditedHistory),
                    R.string.ModeGramEditedHistory, ModeGramSettings.isEditedHistoryEnabled(), ModeGramSettings::setEditedHistoryEnabled);
            link(messages, R.drawable.msg_archive, R.string.ModeGramDeletedChats,
                    () -> presentFragment(new ModeGramDeletedChatsActivity()));
            link(messages, R.drawable.msg_autodelete, R.string.ModeGramExpiringMedia,
                    () -> presentFragment(new ModeGramDeletedChatsActivity(true)));
            heading(R.string.ModeGramDownloads);
            toggle(item(card(false), R.drawable.msg_download, R.string.ModeGramFastDownload),
                    R.string.ModeGramFastDownload, ModeGramSettings.isFastDownloadEnabled(), ModeGramSettings::setFastDownloadEnabled);
        }
        return scroll;
    }

    private void refreshStatus() {
        boolean enabled = ModeGramSettings.isGhostEnabled();
        if (enabled && options) {
            int count = 0;
            for (GhostOption option : GhostOption.values()) if (ModeGramSettings.includes(option)) count++;
            status.setText(LocaleController.formatString(R.string.ModeGramCount, count));
        } else {
            status.setText(LocaleController.getString(enabled ? R.string.ModeGramEnabled : R.string.ModeGramDisabled));
        }
    }

    @Override public void onResume() {
        super.onResume();
        if (ghostCell != null) {
            ghostCell.setChecked(ModeGramSettings.isGhostEnabled(), false);
            refreshStatus();
        }
    }

    private LinearLayout card(boolean hero) {
        LinearLayout group = new LinearLayout(content.getContext());
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(surface(hero));
        content.addView(group, new LinearLayout.LayoutParams(-1, -2));
        return group;
    }

    private void heading(int id) {
        TextView title = label(content.getContext(), id, 17, ACCENT);
        title.setPadding(dp(6), dp(20), dp(6), dp(10));
        content.addView(title);
    }

    private LinearLayout item(LinearLayout parent, int icon, int title) {
        if (parent.getChildCount() > 0) divider(parent);
        LinearLayout row = line(parent.getContext());
        ImageView image = new ImageView(row.getContext());
        image.setImageResource(icon);
        image.setColorFilter(ACCENT);
        row.addView(image, dp(24), dp(24));
        TextView name = label(row.getContext(), title, 16, WHITE);
        name.setPadding(dp(12), 0, dp(6), 0);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        parent.addView(row);
        return row;
    }

    private void link(LinearLayout parent, int icon, int title, Runnable open) {
        LinearLayout row = item(parent, icon, title);
        TextView arrow = label(row.getContext(), 0, 26, MUTED);
        arrow.setText(LocaleController.isRTL ? "‹" : "›");
        row.addView(arrow);
        row.setOnClickListener(v -> open.run());
    }

    private Switch toggle(LinearLayout row, int title, boolean enabled, ToggleAction action) {
        Context context = row.getContext();
        Theme.ResourcesProvider colors = key -> {
            if (key == Theme.key_switchTrack) return 0xFF777D8A;
            if (key == Theme.key_switchTrackChecked) return 0xFFA44AFF;
            if (key == Theme.key_windowBackgroundWhite) return Color.WHITE;
            return Theme.getColor(key, getResourceProvider());
        };
        Switch button = new Switch(context, colors);
        button.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        button.setChecked(enabled, false);
        button.setContentDescription(LocaleController.getString(title));
        row.addView(button, dp(37), dp(20));
        View.OnClickListener change = v -> {
            boolean next = !button.isChecked();
            action.set(next);
            button.setChecked(next, true);
        };
        row.setOnClickListener(change);
        button.setOnClickListener(change);
        return button;
    }

    private void addGhostOption(LinearLayout panel, GhostOption option, int title) {
        if (panel.getChildCount() > 0) divider(panel);
        CheckBox box = new CheckBox(panel.getContext());
        box.setText(LocaleController.getString(title));
        box.setTextColor(WHITE);
        box.setTextSize(15);
        box.setMinHeight(dp(56));
        box.setPadding(dp(10), dp(8), dp(10), dp(8));
        box.setButtonTintList(ColorStateList.valueOf(0xFFBB98FF));
        box.setChecked(ModeGramSettings.includes(option));
        box.setOnClickListener(v -> {
            if (!ModeGramSettings.setIncluded(option, box.isChecked())) {
                box.setChecked(true);
                Toast.makeText(box.getContext(), LocaleController.getString(R.string.ModeGramGhostKeepOne),
                        Toast.LENGTH_SHORT).show();
            }
            refreshStatus();
        });
        panel.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

}
