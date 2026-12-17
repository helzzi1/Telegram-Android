package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.modegram.ChatPasswordStore;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ModeGramChatPasswordPrompt;

import java.io.File;
import java.util.ArrayList;

/** Read-only local copies of chats removed from Telegram's normal dialog list. */
public class ModeGramDeletedChatsActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate, DownloadController.FileDownloadProgressListener {
    private final long dialogId;
    private final String title;
    private final boolean expiringMedia;
    private LinearLayout content;
    private TextView more;
    private int before = Integer.MAX_VALUE;
    private boolean loading;
    private int observerTag;
    private org.telegram.ui.ActionBar.AlertDialog passwordDialog;
    private int passwordGeneration;
    private boolean archivePaused = true;

    public ModeGramDeletedChatsActivity() {
        this(0, null, false);
    }

    public ModeGramDeletedChatsActivity(boolean expiringMedia) {
        this(0, null, expiringMedia);
    }

    private ModeGramDeletedChatsActivity(long dialogId, String title, boolean expiringMedia) {
        this.dialogId = dialogId;
        this.title = title;
        this.expiringMedia = expiringMedia;
    }

    @Override
    public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) return false;
        getNotificationCenter().addObserver(this, NotificationCenter.modeGramDeletedArchiveCleared);
        observerTag = getDownloadController().generateObserverTag();
        return true;
    }

    @Override
    public void onResume() {
        super.onResume();
        archivePaused = false;
        if (dialogId == 0 || fragmentView == null) return;
        final long accountId = getUserConfig().getClientUserId();
        if (!ChatPasswordStore.isLocked(accountId, dialogId)) {
            fragmentView.setVisibility(View.VISIBLE);
            return;
        }
        fragmentView.setVisibility(View.INVISIBLE);
        AndroidUtilities.runOnUIThread(() -> {
            if (archivePaused || isFinishing() || getParentActivity() == null ||
                    passwordDialog != null && passwordDialog.isShowing()) return;
            final int generation = ++passwordGeneration;
            passwordDialog = ModeGramChatPasswordPrompt.show(getParentActivity(), accountId, dialogId, () -> {
                if (generation != passwordGeneration || archivePaused || isFinishing() ||
                        accountId != getUserConfig().getClientUserId()) return;
                passwordDialog = null;
                if (fragmentView != null) fragmentView.setVisibility(View.VISIBLE);
            }, () -> {
                if (generation != passwordGeneration) return;
                passwordDialog = null;
                if (!isFinishing()) finishFragment();
            });
        });
    }

    @Override
    public void onPause() {
        archivePaused = true;
        ++passwordGeneration;
        if (passwordDialog != null) {
            passwordDialog.dismiss();
            passwordDialog = null;
        }
        if (dialogId != 0 && fragmentView != null && ChatPasswordStore.isLocked(getUserConfig().getClientUserId(), dialogId)) {
            fragmentView.setVisibility(View.INVISIBLE);
        }
        super.onPause();
    }

    @Override
    public void onFragmentDestroy() {
        ++passwordGeneration;
        if (passwordDialog != null) {
            passwordDialog.dismiss();
            passwordDialog = null;
        }
        getNotificationCenter().removeObserver(this, NotificationCenter.modeGramDeletedArchiveCleared);
        getDownloadController().removeLoadingFileObserver(this);
        super.onFragmentDestroy();
    }

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        simpleActionBar.setBackButtonImage(R.drawable.ic_ab_back);
        simpleActionBar.setTitle(title == null ? LocaleController.getString(expiringMedia ? R.string.ModeGramExpiringMedia : R.string.ModeGramDeletedChats) : title);
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        FrameLayout root = new FrameLayout(context);
        fragmentView = root;
        if (dialogId != 0 && ChatPasswordStore.isLocked(getUserConfig().getClientUserId(), dialogId)) {
            root.setVisibility(View.INVISIBLE);
        }
        ThemeBind.backgroundColor(root, Theme.key_windowBackgroundGray, getResourceProvider());
        ScrollView scroll = new ScrollView(context);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        if (dialogId == 0) {
            getMessagesStorage().loadModeGramDeletedDialogs(expiringMedia, this::showDialogs);
        } else {
            addNote(LocaleController.getString(expiringMedia ? R.string.ModeGramExpiringMediaInfo : R.string.ModeGramDeletedChatsInfo));
            loadPage();
        }
        return root;
    }

    private TextView textRow(CharSequence text, boolean clickable) {
        TextView row = new TextView(getContext());
        row.setText(text);
        row.setTextSize(16);
        row.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(16), AndroidUtilities.dp(21), AndroidUtilities.dp(16));
        ThemeBind.backgroundColor(row, Theme.key_windowBackgroundWhite, getResourceProvider());
        ThemeBind.textColor(row, clickable ? Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteBlackText, getResourceProvider());
        content.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void addNote(CharSequence text) {
        TextView note = textRow(text, false);
        note.setTextSize(14);
        ThemeBind.backgroundColor(note, Theme.key_windowBackgroundGray, getResourceProvider());
        ThemeBind.textColor(note, Theme.key_windowBackgroundWhiteGrayText, getResourceProvider());
    }

    private void showDialogs(ArrayList<MessagesStorage.ModeGramDeletedDialog> dialogs) {
        if (isFinishing() || content == null) return;
        if (dialogs.isEmpty()) {
            addNote(LocaleController.getString(R.string.ModeGramDeletedChatsEmpty));
            return;
        }
        addNote(LocaleController.getString(expiringMedia ? R.string.ModeGramExpiringMediaInfo : R.string.ModeGramDeletedChatsInfo));
        for (MessagesStorage.ModeGramDeletedDialog dialog : dialogs) {
            textRow(dialog.title, true).setOnClickListener(v -> presentFragment(new ModeGramDeletedChatsActivity(dialog.id, dialog.title, expiringMedia)));
        }
    }

    private void loadPage() {
        if (loading || before <= 0) return;
        loading = true;
        if (more != null) { content.removeView(more); more = null; }
        getMessagesStorage().loadModeGramDeletedHistory(dialogId, before, expiringMedia, messages -> {
            if (isFinishing() || content == null) return;
            loading = false;
            boolean hasMore = messages.size() > 50;
            if (hasMore) messages.remove(messages.size() - 1);
            if (messages.isEmpty() && before == Integer.MAX_VALUE) {
                addNote(LocaleController.getString(R.string.ModeGramDeletedChatsEmpty));
            }
            for (TLRPC.Message message : messages) addMessage(message);
            if (hasMore && !messages.isEmpty()) {
                before = messages.get(messages.size() - 1).id - 1;
                more = textRow(LocaleController.getString(R.string.ModeGramLoadOlder), true);
                more.setOnClickListener(v -> loadPage());
            } else {
                before = 0;
            }
        });
    }

    private void addMessage(TLRPC.Message message) {
        TLRPC.MessageMedia media = MessageObject.getMedia(message);
        boolean hasFile = media != null && (MessageObject.getDocument(message) != null || media.photo != null);
        String text = message.message == null ? "" : message.message;
        String header = LocaleController.getString(message.out ? R.string.ModeGramFromYou : R.string.ModeGramFromOthers)
                + " · " + LocaleController.formatDateChat(message.date);
        String label = header + (text.isEmpty() ? "" : "\n" + text)
                + (hasFile ? "\n" + LocaleController.getString(R.string.ModeGramOpenMedia) : "");
        TextView row = textRow(label, hasFile);
        if (hasFile) row.setOnClickListener(v -> openOrDownload(message));
    }

    private void openOrDownload(TLRPC.Message message) {
        if (getParentActivity() == null) return;
        MessageObject object = new MessageObject(currentAccount, message, true, false);
        File file = message.attachPath == null || message.attachPath.isEmpty() ? null : new File(message.attachPath);
        if (file == null || !file.isFile()) file = getFileLoader().getPathToMessage(message);
        if (file != null && file.isFile()) {
            try {
                AndroidUtilities.openForView(object, getParentActivity(), getResourceProvider(), false);
            } catch (Exception e) {
                Toast.makeText(getContext(), LocaleController.getString(R.string.ModeGramMediaDownloadFailed), Toast.LENGTH_LONG).show();
            }
            return;
        }
        TLRPC.Document document = MessageObject.getDocument(message);
        TLRPC.MessageMedia media = MessageObject.getMedia(message);
        if (document != null) {
            getDownloadController().addLoadingFileObserver(FileLoader.getAttachFileName(document), object, this);
            getFileLoader().loadFile(document, object, FileLoader.PRIORITY_NORMAL_UP, 0);
        } else if (media != null && media.photo != null) {
            TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(media.photo.sizes, AndroidUtilities.getPhotoSize(true), false, null, true);
            if (size == null) return;
            getDownloadController().addLoadingFileObserver(FileLoader.getAttachFileName(size), object, this);
            getFileLoader().loadFile(ImageLocation.getForPhoto(size, media.photo), object, null, FileLoader.PRIORITY_NORMAL_UP, 0);
        } else {
            return;
        }
        Toast.makeText(getContext(), LocaleController.getString(R.string.ModeGramMediaDownloading), Toast.LENGTH_LONG).show();
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.modeGramDeletedArchiveCleared && (args.length == 0 || dialogId == 0 || (Long) args[0] == dialogId)) finishFragment();
    }
    @Override public int getObserverTag() { return observerTag; }
    @Override public void onFailedDownload(String fileName, boolean canceled) {
        if (!canceled && getContext() != null) Toast.makeText(getContext(), LocaleController.getString(R.string.ModeGramMediaDownloadFailed), Toast.LENGTH_LONG).show();
    }
    @Override public void onSuccessDownload(String fileName) {
        if (getContext() != null) Toast.makeText(getContext(), LocaleController.getString(R.string.ModeGramMediaReady), Toast.LENGTH_LONG).show();
    }
    @Override public void onProgressDownload(String fileName, long downloaded, long total) { }
    @Override public void onProgressUpload(String fileName, long uploaded, long total, boolean encrypted) { }
}
