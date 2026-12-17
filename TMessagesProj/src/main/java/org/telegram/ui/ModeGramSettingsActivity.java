package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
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
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.LayoutHelper;

/** Settings that apply to ModeGram on this device, not to Telegram's server. */
public class ModeGramSettingsActivity extends BaseFragment {
    private TextCheckCell antiDeletionCell;
    private TextCheckCell hideReadCell;
    private TextCheckCell ghostCell;

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        simpleActionBar.setBackButtonImage(R.drawable.ic_ab_back);
        simpleActionBar.setTitle(LocaleController.getString(R.string.ModeGramSettings));
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        FrameLayout root = new FrameLayout(context);
        fragmentView = root;
        ThemeBind.backgroundColor(root, Theme.key_windowBackgroundGray, getResourceProvider());
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        // Telegram's switch animates its thumb and interpolates the track color
        // together. Override only this switch's palette, not the app theme.
        Theme.ResourcesProvider switchColors = key -> {
            if (key == Theme.key_switchTrack) return 0xFF8C929A;
            if (key == Theme.key_switchTrackChecked) return 0xFF34C759;
            if (key == Theme.key_windowBackgroundWhite) return 0xFFFFFFFF;
            return Theme.getColor(key, getResourceProvider());
        };
        antiDeletionCell = new TextCheckCell(context, switchColors);
        ThemeBind.backgroundColor(antiDeletionCell, Theme.key_windowBackgroundWhite, getResourceProvider());
        antiDeletionCell.setTextAndCheck(LocaleController.getString(R.string.ModeGramAntiDeletion),
                ModeGramSettings.isAntiDeletionEnabled(), false);
        antiDeletionCell.setOnClickListener(v -> {
            boolean enabled = !ModeGramSettings.isAntiDeletionEnabled();
            ModeGramSettings.setAntiDeletionEnabled(enabled);
            antiDeletionCell.setChecked(enabled);
        });
        content.addView(antiDeletionCell, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView description = new TextView(context);
        description.setTextSize(14);
        description.setText(LocaleController.getString(R.string.ModeGramAntiDeletionInfo));
        description.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(12), AndroidUtilities.dp(21), AndroidUtilities.dp(8));
        ThemeBind.textColor(description, Theme.key_windowBackgroundWhiteGrayText, getResourceProvider());
        content.addView(description, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView deletedChats = new TextView(context);
        deletedChats.setTextSize(16);
        deletedChats.setText(LocaleController.getString(R.string.ModeGramDeletedChats));
        deletedChats.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(16), AndroidUtilities.dp(21), AndroidUtilities.dp(16));
        ThemeBind.backgroundColor(deletedChats, Theme.key_windowBackgroundWhite, getResourceProvider());
        ThemeBind.textColor(deletedChats, Theme.key_windowBackgroundWhiteBlueText, getResourceProvider());
        deletedChats.setOnClickListener(v -> presentFragment(new ModeGramDeletedChatsActivity()));
        content.addView(deletedChats, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView expiringMedia = new TextView(context);
        expiringMedia.setTextSize(16);
        expiringMedia.setText(LocaleController.getString(R.string.ModeGramExpiringMedia));
        expiringMedia.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(16), AndroidUtilities.dp(21), AndroidUtilities.dp(16));
        ThemeBind.backgroundColor(expiringMedia, Theme.key_windowBackgroundWhite, getResourceProvider());
        ThemeBind.textColor(expiringMedia, Theme.key_windowBackgroundWhiteBlueText, getResourceProvider());
        expiringMedia.setOnClickListener(v -> presentFragment(new ModeGramDeletedChatsActivity(true)));
        content.addView(expiringMedia, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        hideReadCell = addPrivacyToggle(context, content, switchColors, R.string.ModeGramHideRead,
                R.string.ModeGramHideReadInfo, ModeGramSettings.isHideReadEnabled(), false);
        ghostCell = addPrivacyToggle(context, content, switchColors, R.string.ModeGramGhost,
                R.string.ModeGramGhostInfo, ModeGramSettings.isGhostEnabled(), true);
        return fragmentView;
    }

    private TextCheckCell addPrivacyToggle(Context context, LinearLayout content, Theme.ResourcesProvider colors,
                                           int title, int info, boolean enabled, boolean ghost) {
        TextCheckCell cell = new TextCheckCell(context, colors);
        ThemeBind.backgroundColor(cell, Theme.key_windowBackgroundWhite, getResourceProvider());
        cell.setTextAndCheck(LocaleController.getString(title), enabled, false);
        cell.setOnClickListener(v -> {
            boolean checked = ghost ? !ModeGramSettings.isGhostEnabled() : !ModeGramSettings.isHideReadEnabled();
            if (ghost) ModeGramSettings.setGhostEnabled(checked);
            else ModeGramSettings.setHideReadEnabled(checked);
            cell.setChecked(checked);
        });
        content.addView(cell, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView note = new TextView(context);
        note.setTextSize(14);
        note.setText(LocaleController.getString(info));
        note.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(12), AndroidUtilities.dp(21), AndroidUtilities.dp(16));
        ThemeBind.textColor(note, Theme.key_windowBackgroundWhiteGrayText, getResourceProvider());
        content.addView(note, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return cell;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (antiDeletionCell != null) {
            antiDeletionCell.setChecked(ModeGramSettings.isAntiDeletionEnabled());
        }
        if (hideReadCell != null) hideReadCell.setChecked(ModeGramSettings.isHideReadEnabled());
        if (ghostCell != null) ghostCell.setChecked(ModeGramSettings.isGhostEnabled());
    }
}
