package org.telegram.ui;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.modegram.ChatPasswordStore;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ModeGramChatPasswordPrompt;
import org.telegram.ui.Components.ModeGramChatPasswordSetup;

/** Choose chats to add or remove local app-level passwords. */
public class ModeGramSecurityActivity extends BaseFragment {
    @Override protected boolean useSimpleActionBar() { return true; }

    @Override public View createView(Context context) {
        setHasOwnBackground(true);
        simpleActionBar.setBackButtonImage(R.drawable.ic_ab_back);
        simpleActionBar.setTitle(LocaleController.getString(R.string.ModeGramSecurity));
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        FrameLayout root = new FrameLayout(context);
        fragmentView = root;
        ThemeBind.backgroundColor(root, Theme.key_windowBackgroundGray, getResourceProvider());
        ScrollView scroll = new ScrollView(context);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        TextView choose = new TextView(context);
        choose.setText(LocaleController.getString(R.string.ModeGramChatPasswordChoose));
        choose.setTextSize(16);
        choose.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(16), AndroidUtilities.dp(21), AndroidUtilities.dp(16));
        ThemeBind.backgroundColor(choose, Theme.key_windowBackgroundWhite, getResourceProvider());
        ThemeBind.textColor(choose, Theme.key_windowBackgroundWhiteBlueText, getResourceProvider());
        choose.setOnClickListener(v -> selectChat());
        content.addView(choose, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView note = new TextView(context);
        note.setText(LocaleController.getString(R.string.ModeGramChatPasswordInfo));
        note.setTextSize(14);
        note.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(12), AndroidUtilities.dp(21), AndroidUtilities.dp(16));
        ThemeBind.textColor(note, Theme.key_windowBackgroundWhiteGrayText, getResourceProvider());
        content.addView(note, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return root;
    }

    private void selectChat() {
        Bundle args = new Bundle();
        args.putBoolean("onlySelect", true);
        args.putBoolean("checkCanWrite", false);
        args.putBoolean("canSelectTopics", false);
        args.putBoolean("resetDelegate", false);
        DialogsActivity picker = new DialogsActivity(args);
        picker.setCurrentAccount(currentAccount);
        picker.setDelegate((fragment, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topicsFragment) -> {
            if (dids == null || dids.size() != 1 || dids.get(0).dialogId == 0) return false;
            long did = dids.get(0).dialogId;
            long accountUserId = getUserConfig().getClientUserId();
            fragment.finishFragment();
            AndroidUtilities.runOnUIThread(() -> {
                if (isFinishing() || getParentActivity() == null || accountUserId <= 0) return;
                Runnable done = () -> {
                    if (getParentActivity() != null) Toast.makeText(getParentActivity(),
                            LocaleController.getString(R.string.ModeGramChatPasswordSaved), Toast.LENGTH_SHORT).show();
                };
                if (ChatPasswordStore.isLocked(accountUserId, did)) {
                    org.telegram.ui.ActionBar.AlertDialog.Builder choices = new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity());
                    choices.setTitle(LocaleController.getString(R.string.ModeGramChatPasswordTitle));
                    boolean hasRecovery = ChatPasswordStore.hasRecovery(accountUserId, did);
                    CharSequence[] items = hasRecovery ? new CharSequence[]{LocaleController.getString(R.string.ModeGramChatPasswordChange),
                            LocaleController.getString(R.string.ModeGramChatPasswordRemove), LocaleController.getString(R.string.ModeGramRecoveryForgot)}
                            : new CharSequence[]{LocaleController.getString(R.string.ModeGramChatPasswordChange),
                            LocaleController.getString(R.string.ModeGramChatPasswordRemove)};
                    choices.setItems(items, (dialog, which) -> {
                        if (getParentActivity() == null || isFinishing()) return;
                        if (which == 0) ModeGramChatPasswordSetup.showForChange(getParentActivity(), accountUserId, did, done);
                        else if (which == 1) ModeGramChatPasswordPrompt.showForRemoval(getParentActivity(), accountUserId, did, done, null);
                        else if (which == 2 && hasRecovery) ModeGramChatPasswordSetup.showForRecovery(getParentActivity(), accountUserId, did, done);
                    });
                    choices.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
                    showDialog(choices.create());
                } else {
                    ModeGramChatPasswordSetup.show(getParentActivity(), accountUserId, did, done);
                }
            }, 200);
            return true;
        });
        presentFragment(picker);
    }
}
