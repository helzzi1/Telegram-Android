package org.telegram.ui;

import android.content.Context;
import android.graphics.Typeface;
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
    private Switch ghostCell, nightSwitch;
    private TextView status, headline;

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
        headline = label(context, R.string.ModeGramGhost, 19, WHITE);
        status = banner(top, R.drawable.mg_ghost, headline);
        ghostCell = toggle(top, R.string.ModeGramGhost, ModeGramSettings.isGhostEnabled(), enabled -> {
            ModeGramSettings.setGhostEnabled(enabled);
            refreshStatus();
        });
        refreshStatus();
        if (options) {
            heading(R.string.ModeGramGhostOptions);
            LinearLayout panel = card(false);
            addGhostOption(panel, GhostOption.ONLINE, R.drawable.mg_online, R.string.ModeGramGhostOnline);
            addGhostOption(panel, GhostOption.READ, R.drawable.mg_read, R.string.ModeGramGhostRead);
            addGhostOption(panel, GhostOption.STORIES, R.drawable.mg_stories, R.string.ModeGramGhostStories);
            addGhostOption(panel, GhostOption.TYPING, R.drawable.mg_typing, R.string.ModeGramGhostTyping);
            addGhostOption(panel, GhostOption.RECORDING, R.drawable.mg_recording, R.string.ModeGramGhostRecording);
            addGhostOption(panel, GhostOption.UPLOADS, R.drawable.mg_uploads, R.string.ModeGramGhostUploads);
            addGhostOption(panel, GhostOption.PLAYBACK, R.drawable.mg_playback, R.string.ModeGramGhostPlayback);
            TextView note = label(context, R.string.ModeGramGhostShortInfo, 14, MUTED);
            note.setPadding(dp(10), dp(14), dp(10), 0);
            note.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.mg_info, 0, 0, 0);
            note.setCompoundDrawablePadding(dp(10));
            content.addView(note);
        } else {
            link(hero, R.drawable.mg_gear, R.string.ModeGramConfigure,
                    () -> presentFragment(new ModeGramSettingsActivity(true)));
            heading(R.string.MgAppearance);
            LinearLayout appearance = card(false);
            nightSwitch = toggle(item(appearance, R.drawable.mg_gear, R.string.MgNight),
                    R.string.MgNight, ModeGramLook.enabled(), enabled -> {
                        ModeGramLook.apply(enabled, ModeGramLook.choice());
                        if (parentLayout != null) parentLayout.rebuildFragments(0);
                    });
            link(appearance, R.drawable.mg_edit, R.string.MgBubbles, this::chooseBubbles);
            TextView hint = label(context, R.string.MgClassicHint, 14, MUTED);
            hint.setPadding(dp(8), dp(8), dp(8), 0);
            content.addView(hint);
            heading(R.string.ModeGramMessages);
            LinearLayout messages = card(false);
            toggle(item(messages, R.drawable.mg_delete, R.string.ModeGramAntiDeletion),
                    R.string.ModeGramAntiDeletion, ModeGramSettings.isAntiDeletionEnabled(), ModeGramSettings::setAntiDeletionEnabled);
            toggle(item(messages, R.drawable.mg_edit, R.string.ModeGramEditedHistory),
                    R.string.ModeGramEditedHistory, ModeGramSettings.isEditedHistoryEnabled(), ModeGramSettings::setEditedHistoryEnabled);
            link(messages, R.drawable.mg_box, R.string.ModeGramDeletedChats,
                    () -> presentFragment(new ModeGramDeletedChatsActivity()));
            link(messages, R.drawable.mg_timer, R.string.ModeGramExpiringMedia,
                    () -> presentFragment(new ModeGramDeletedChatsActivity(true)));
            heading(R.string.ModeGramDownloads);
            toggle(item(card(false), R.drawable.mg_bolt, R.string.ModeGramFastDownload),
                    R.string.ModeGramFastDownload, ModeGramSettings.isFastDownloadEnabled(), ModeGramSettings::setFastDownloadEnabled);
        }
        return scroll;
    }

    private void chooseBubbles() {
        if (getParentActivity() == null) return;
        Context context = getParentActivity();
        android.app.Dialog sheet = new android.app.Dialog(context);
        sheet.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        ScrollView scroll = new ScrollView(context);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(18), dp(12), dp(20));
        body.setBackground(surface(false));
        scroll.addView(body);
        TextView title = label(context, R.string.MgBubbles, 20, WHITE);
        title.setGravity(android.view.Gravity.CENTER);
        body.addView(title);
        int[] choice = {ModeGramLook.choice()};
        TextView plain = label(context, R.string.MgPlain, 16, WHITE);
        plain.setGravity(android.view.Gravity.CENTER);
        plain.setMinHeight(dp(48));
        body.addView(plain);
        LinearLayout[] tiles = new LinearLayout[4];
        Runnable refresh = () -> {
            plain.setSelected(choice[0] < 0);
            plain.setTextColor(choice[0] < 0 ? ACCENT : WHITE);
            plain.setText((choice[0] < 0 ? "✓  " : "") + LocaleController.getString(R.string.MgPlain));
            for (int i = 0; i < tiles.length; i++) {
                boolean selected = choice[0] == i;
                tiles[i].setSelected(selected);
                android.graphics.drawable.GradientDrawable bg = surface(selected);
                bg.setStroke(dp(2), selected ? ACCENT : 0xFF373153);
                tiles[i].setBackground(bg);
                tiles[i].getChildAt(1).setSelected(selected);
                ((TextView) tiles[i].getChildAt(1)).setText((selected ? "✓  " : "") +
                        LocaleController.getString(ModeGramLook.NAMES[i]));
            }
        };
        plain.setOnClickListener(v -> { choice[0] = -1; refresh.run(); });
        for (int row = 0; row < 2; row++) {
            LinearLayout pair = new LinearLayout(context);
            body.addView(pair);
            for (int col = 0; col < 2; col++) {
                final int index = 2 * row + col;
                LinearLayout tile = tiles[index] = new LinearLayout(context);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(android.view.Gravity.CENTER);
                tile.setPadding(dp(6), dp(6), dp(6), dp(10));
                ImageView art = new ImageView(context);
                art.setImageResource(ModeGramLook.PREVIEWS[index]);
                tile.addView(art, -1, dp(74));
                tile.addView(label(context, ModeGramLook.NAMES[index], 15, WHITE));
                tile.setOnClickListener(v -> { choice[0] = index; refresh.run(); });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
                params.setMargins(dp(4), dp(4), dp(4), dp(4));
                pair.addView(tile, params);
            }
        }
        refresh.run();
        TextView apply = label(context, R.string.MgApply, 17, WHITE);
        apply.setGravity(android.view.Gravity.CENTER);
        apply.setBackground(surface(true));
        apply.setMinHeight(dp(50));
        apply.setOnClickListener(v -> {
            ModeGramLook.apply(true, choice[0]);
            nightSwitch.setChecked(true, true);
            sheet.dismiss();
            if (parentLayout != null) parentLayout.rebuildFragments(0);
        });
        LinearLayout.LayoutParams button = new LinearLayout.LayoutParams(-1, -2);
        button.topMargin = dp(12);
        body.addView(apply, button);
        TextView hint = label(context, R.string.MgBioHint, 14, MUTED);
        hint.setPadding(dp(8), dp(12), dp(8), dp(4));
        body.addView(hint);
        TextView share = label(context, R.string.MgShareStyle, 16, ACCENT);
        share.setGravity(android.view.Gravity.CENTER);
        share.setMinHeight(dp(48));
        share.setOnClickListener(v -> {
            long id = getUserConfig().getClientUserId();
            org.telegram.tgnet.TLRPC.UserFull info = getMessagesController().getUserFull(id);
            if (info == null) {
                getMessagesController().loadFullUser(getUserConfig().getCurrentUser(), classGuid, true);
                Toast.makeText(context, LocaleController.getString(R.string.MgLoadingBio), Toast.LENGTH_SHORT).show();
                return;
            }
            String draft = ModeGramLook.withStyle(info.about, choice[0]);
            if (draft.codePointCount(0, draft.length()) > getMessagesController().getAboutLimit()) {
                Toast.makeText(context, LocaleController.getString(R.string.MgBioLong), Toast.LENGTH_LONG).show();
                return;
            }
            apply.performClick();
            presentFragment(new ChangeBioActivity().withModeGramDraft(draft));
        });
        body.addView(share);
        sheet.setContentView(scroll);
        sheet.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        sheet.getWindow().setGravity(android.view.Gravity.BOTTOM);
        sheet.setCanceledOnTouchOutside(true);
        showDialog(sheet);
        sheet.getWindow().setLayout(-1, -2);
    }

    private void refreshStatus() {
        boolean enabled = ModeGramSettings.isGhostEnabled();
        if (options) headline.setText(LocaleController.getString(enabled ? R.string.ModeGramActive : R.string.ModeGramInactive));
        if (options) {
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
        group.setBackground(hero ? sky(group.getContext()) : surface(false));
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
        row.addView(image, dp(24), dp(24));
        TextView name = label(row.getContext(), title, 16, WHITE);
        name.setPadding(dp(12), 0, dp(6), 0);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        parent.addView(row);
        return row;
    }

    private void link(LinearLayout parent, int icon, int title, Runnable open) {
        LinearLayout row = item(parent, icon, title);
        row.addView(chevron(row.getContext()), dp(24), dp(24));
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
        row.addView(button, dp(40), dp(24));
        View.OnClickListener change = v -> {
            boolean next = !button.isChecked();
            action.set(next);
            button.setChecked(next, true);
        };
        row.setOnClickListener(change);
        button.setOnClickListener(change);
        return button;
    }

    private void addGhostOption(LinearLayout panel, GhostOption option, int icon, int title) {
        if (panel.getChildCount() > 0) divider(panel);
        CheckBox box = new CheckBox(panel.getContext());
        box.setText(LocaleController.getString(title));
        box.setTextColor(WHITE);
        box.setTextSize(16);
        box.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        box.setButtonDrawable((android.graphics.drawable.Drawable) null);
        box.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, R.drawable.mg_selection, 0);
        box.setCompoundDrawablePadding(dp(12));
        box.setMinHeight(dp(58));
        box.setPadding(dp(14), dp(10), dp(14), dp(10));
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
