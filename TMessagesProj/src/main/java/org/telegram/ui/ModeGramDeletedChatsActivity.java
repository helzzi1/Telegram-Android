package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.text.TextUtils;
import android.graphics.drawable.GradientDrawable;
import static org.telegram.ui.ModeGramViews.*;
import static org.telegram.messenger.AndroidUtilities.dp;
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
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ModeGramChatPasswordPrompt;

import java.io.File;
import java.util.ArrayList;

/** Read-only local archive for active and removed chats. */
public class ModeGramDeletedChatsActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate, DownloadController.FileDownloadProgressListener {
    private final long dialogId;
    private final String title;
    private final boolean expiringMedia;
    private LinearLayout content;
    private TextView more;
    private ListView list;
    private BaseAdapter adapter;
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
        if (adapter != null) adapter.notifyDataSetChanged();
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
        simpleActionBar.setTitleColor(WHITE);
        simpleActionBar.setItemsColor(WHITE, false);
        simpleActionBar.setBackgroundColor(BG);
        root.setBackgroundColor(BG);
        if (dialogId == 0) {
            list = new ListView(context);
            list.setPadding(dp(12), dp(10), dp(12), dp(24));
            list.setDivider(null);
            list.setClipToPadding(false);
            root.addView(list, LayoutHelper.createFrame(-1, -1));
            LinearLayout header = new LinearLayout(context);
            header.setOrientation(LinearLayout.VERTICAL);
            LinearLayout hero = line(context);
            hero.setBackground(sky(context));
            banner(hero, R.drawable.mg_archive, label(context, R.string.ModeGramArchive, 19, WHITE))
                    .setText(LocaleController.getString(R.string.ModeGramPickChat));
            header.addView(hero);
            header.setPadding(0, 0, 0, dp(14));
            list.addHeaderView(header, null, false);
            ListView target = list;
            getMessagesStorage().loadModeGramDeletedDialogs(expiringMedia, dialogs -> {
                if (list == target && !isFinishing()) showDialogs(dialogs);
            });
            return root;
        }
        before = Integer.MAX_VALUE;
        loading = false;
        more = null;
        ScrollView scroll = new ScrollView(context);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        addNote(LocaleController.getString(expiringMedia ? R.string.ModeGramExpiringMediaInfo : R.string.ModeGramDeletedChatsInfo));
        loadPage();
        return root;
    }

    private TextView textRow(CharSequence text, boolean clickable) {
        TextView row = new TextView(getContext());
        row.setText(text);
        row.setTextSize(16);
        row.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(16), AndroidUtilities.dp(21), AndroidUtilities.dp(16));
        row.setBackgroundColor(CARD);
        row.setTextColor(clickable ? ACCENT : WHITE);
        content.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void addNote(CharSequence text) {
        TextView note = textRow(text, false);
        note.setTextSize(14);
        note.setBackgroundColor(BG);
        note.setTextColor(MUTED);
    }

    private void showDialogs(ArrayList<MessagesStorage.ModeGramDeletedDialog> dialogs) {
        if (dialogs.isEmpty()) {
            TextView empty = label(list.getContext(), R.string.ModeGramDeletedChatsEmpty, 15, MUTED);
            empty.setGravity(Gravity.CENTER);
            list.addFooterView(empty, null, false);
        }
        adapter = new BaseAdapter() {
            @Override public int getCount() { return dialogs.size(); }
            @Override public MessagesStorage.ModeGramDeletedDialog getItem(int i) { return dialogs.get(i); }
            @Override public long getItemId(int i) { return getItem(i).id; }
            @Override public View getView(int i, View recycled, ViewGroup parent) {
                ArchiveRow holder = recycled == null ? new ArchiveRow(parent.getContext()) : (ArchiveRow) recycled.getTag();
                holder.bind(getItem(i), i == 0, i == getCount() - 1);
                return holder.row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            Object item = parent.getItemAtPosition(position);
            if (item instanceof MessagesStorage.ModeGramDeletedDialog) {
                MessagesStorage.ModeGramDeletedDialog dialog = (MessagesStorage.ModeGramDeletedDialog) item;
                presentFragment(new ModeGramDeletedChatsActivity(dialog.id, dialog.title, expiringMedia));
            }
        });
    }

    private static final int[][] AVATARS = {
            {0xFFF381FF, 0xFF8120C1}, {0xFF59DEFF, 0xFF1862FF}, {0xFFFFCC52, 0xFFD229D7},
            {0xFF78FA82, 0xFF00A7C6}, {0xFFFF829C, 0xFFF01E87}
    };

    private final class ArchiveRow {
        final LinearLayout row;
        final TextView avatar, name, preview, time;
        final GradientDrawable background = new GradientDrawable();
        final GradientDrawable circle = new GradientDrawable();
        final android.graphics.drawable.LayerDrawable separator;
        int generation;
        long boundId, boundUser;
        boolean boundLocked;

        ArchiveRow(Context context) {
            row = line(context);
            row.setTag(this);
            row.setMinimumHeight(dp(68));
            separator = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                    new android.graphics.drawable.ColorDrawable(0x44A8A0C5)
            });
            separator.setLayerInset(0, dp(14), 0, dp(14), 0);
            separator.setLayerHeight(0, Math.max(1, dp(0.45f)));
            separator.setLayerGravity(0, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
            background.setColors(new int[]{0xFF201F2D, CARD, 0xFF191827});
            background.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
            row.setBackground(background);
            avatar = label(context, 0, 20, WHITE);
            avatar.setGravity(Gravity.CENTER);
            circle.setShape(GradientDrawable.OVAL);
            circle.setOrientation(GradientDrawable.Orientation.TL_BR);
            avatar.setBackground(circle);
            row.addView(avatar, dp(44), dp(44));
            LinearLayout labels = new LinearLayout(context);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.setPadding(dp(12), 0, dp(6), 0);
            name = label(context, 0, 16, WHITE);
            preview = label(context, 0, 14, MUTED);
            preview.setPadding(0, dp(3), 0, 0);
            for (TextView field : new TextView[]{name, preview}) {
                field.setSingleLine();
                field.setEllipsize(TextUtils.TruncateAt.END);
                labels.addView(field);
            }
            row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
            time = label(context, 0, 13, MUTED);
            row.addView(time);
            row.addView(chevron(context), dp(24), dp(24));
        }

        void bind(MessagesStorage.ModeGramDeletedDialog dialog, boolean first, boolean last) {
            long user = getUserConfig().getClientUserId();
            int top = first ? dp(18) : 0, bottom = last ? dp(18) : 0;
            row.setForeground(last ? null : separator);
            background.setCornerRadii(new float[]{top,top,top,top,bottom,bottom,bottom,bottom});
            boolean locked = ChatPasswordStore.isLocked(user, dialog.id);
            if (generation != 0 && boundId == dialog.id && boundUser == user && boundLocked == locked) return;
            int token = ++generation;
            boundId = dialog.id;
            boundUser = user;
            boundLocked = locked;
            int[] palette = AVATARS[(int) Math.abs(dialog.id % AVATARS.length)];
            circle.setColors(palette);
            name.setText(dialog.title);
            avatar.setText(dialog.title.isEmpty() ? "?" : dialog.title.substring(0, dialog.title.offsetByCodePoints(0, 1)));
            time.setText("");
            preview.setText("");
            preview.setVisibility(View.GONE);
            if (locked) {
                preview.setVisibility(View.VISIBLE);
                preview.setText(LocaleController.getString(R.string.ModeGramLocked));
                return;
            }
            if (expiringMedia) return;
            getMessagesStorage().loadModeGramArchivePreview(dialog.id, messages -> {
                if (token != generation || isFinishing() || messages.isEmpty()
                        || user != getUserConfig().getClientUserId() || ChatPasswordStore.isLocked(user, dialog.id)) return;
                TLRPC.Message message = messages.get(0);
                String text = message.message;
                if (TextUtils.isEmpty(text)) {
                    text = LocaleController.getString(MessageObject.isVoiceMessage(message) ? R.string.ModeGramVoice
                            : MessageObject.isPhoto(message) ? R.string.ModeGramPhoto : R.string.ModeGramAttachment);
                }
                preview.setText(text.length() > 180 ? text.substring(0, 180) : text);
                preview.setVisibility(View.VISIBLE);
                time.setText(LocaleController.getInstance().getFormatterDay().format(new java.util.Date(message.date * 1000L)));
            });
        }
    }

    private void loadPage() {
        if (loading || before <= 0) return;
        loading = true;
        LinearLayout target = content;
        if (more != null) { content.removeView(more); more = null; }
        getMessagesStorage().loadModeGramDeletedHistory(dialogId, before, expiringMedia, messages -> {
            if (isFinishing() || content != target) return;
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
