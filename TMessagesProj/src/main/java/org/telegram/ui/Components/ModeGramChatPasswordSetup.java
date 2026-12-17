package org.telegram.ui.Components;

import android.content.Context;
import android.content.DialogInterface;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.CheckBox;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.modegram.ChatPasswordStore;
import org.telegram.messenger.modegram.ChatDeviceRecovery;
import org.telegram.ui.ActionBar.AlertDialog;

import java.util.Arrays;

/** Setup UI, to be used only after chat-entry and notification protection are connected. */
public final class ModeGramChatPasswordSetup {
    private ModeGramChatPasswordSetup() { }

    private static EditText passwordInput(Context context, int hint) {
        EditText field = new EditText(context);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(128)});
        field.setHint(LocaleController.getString(hint));
        field.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(8));
        return field;
    }

    public static AlertDialog show(Context context, long accountUserId, long dialogId, Runnable onCreated) {
        return show(context, accountUserId, dialogId, false, false, onCreated);
    }

    public static AlertDialog showForChange(Context context, long accountUserId, long dialogId, Runnable onChanged) {
        return show(context, accountUserId, dialogId, true, false, onChanged);
    }

    public static AlertDialog showForRecovery(Context context, long accountUserId, long dialogId, Runnable onRecovered) {
        return show(context, accountUserId, dialogId, false, true, onRecovered);
    }

    private static AlertDialog show(Context context, long accountUserId, long dialogId, boolean changing, boolean recovering, Runnable onCreated) {
        EditText oldPassword = changing ? passwordInput(context, R.string.ModeGramChatPasswordOld) : null;
        EditText password = passwordInput(context, R.string.ModeGramChatPasswordHint);
        EditText confirm = passwordInput(context, R.string.ModeGramChatPasswordRepeat);
        CheckBox recovery = recovering || (changing && ChatPasswordStore.hasRecovery(accountUserId, dialogId)) ? null : new CheckBox(context);
        if (recovery != null) {
            recovery.setText(LocaleController.getString(R.string.ModeGramRecoveryEnable));
            recovery.setChecked(false);
        }
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(12), 0, AndroidUtilities.dp(12), 0);
        if (oldPassword != null) container.addView(oldPassword, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        container.addView(password, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        container.addView(confirm, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        if (recovery != null) container.addView(recovery, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(LocaleController.getString(recovering ? R.string.ModeGramRecoveryTitle :
                changing ? R.string.ModeGramChatPasswordChange : R.string.ModeGramChatPasswordCreate));
        builder.setView(container);
        builder.setPositiveButton(LocaleController.getString(R.string.Save), null);
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        dialog.setOnDismissListener(d -> { if (oldPassword != null) oldPassword.setText(""); password.setText(""); confirm.setText(""); });
        dialog.show();
        View save = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        View cancel = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
        if (save != null) save.setOnClickListener(v -> {
            int length = password.length();
            if (length < 4 || length > 128) {
                password.setError(LocaleController.getString(R.string.ModeGramChatPasswordLength));
                return;
            }
            if (changing && (oldPassword.length() < 4 || oldPassword.length() > 128)) {
                oldPassword.setError(LocaleController.getString(R.string.ModeGramChatPasswordLength));
                return;
            }
            char[] first = new char[length];
            char[] second = new char[confirm.length()];
            password.getText().getChars(0, first.length, first, 0);
            confirm.getText().getChars(0, second.length, second, 0);
            boolean matches = Arrays.equals(first, second);
            Arrays.fill(second, '\0');
            if (!matches) {
                Arrays.fill(first, '\0');
                confirm.setText("");
                confirm.setError(LocaleController.getString(R.string.ModeGramChatPasswordMismatch));
                return;
            }
            char[] old = changing ? new char[oldPassword.length()] : null;
            if (old != null) {
                oldPassword.getText().getChars(0, old.length, old, 0);
                oldPassword.setText("");
                oldPassword.setEnabled(false);
            }
            password.setText("");
            confirm.setText("");
            save.setEnabled(false);
            if (cancel != null) cancel.setEnabled(false);
            password.setEnabled(false);
            confirm.setEnabled(false);
            dialog.setCancelable(false);
            dialog.setCanceledOnTouchOutside(false);
            final boolean enableRecovery = recovery != null && recovery.isChecked();
            if (recovery != null) recovery.setEnabled(false);
            Runnable savePassword = () -> Utilities.globalQueue.postRunnable(() -> {
                ChatPasswordStore.Check result;
                String recoveryRecord = null;
                try {
                    if (recovering) {
                        result = ChatPasswordStore.recover(accountUserId, dialogId, first);
                    } else if (changing && enableRecovery) {
                        recoveryRecord = ChatDeviceRecovery.create(context, accountUserId, dialogId);
                        result = ChatPasswordStore.verifyAndChangeWithRecovery(accountUserId, dialogId, old, first, recoveryRecord);
                    } else if (changing) {
                        result = ChatPasswordStore.verifyAndChange(accountUserId, dialogId, old, first);
                    } else if (enableRecovery) {
                        recoveryRecord = ChatDeviceRecovery.create(context, accountUserId, dialogId);
                        result = ChatPasswordStore.createWithRecovery(accountUserId, dialogId, first, recoveryRecord)
                                ? ChatPasswordStore.Check.MATCH : ChatPasswordStore.Check.ERROR;
                    } else {
                        result = ChatPasswordStore.create(accountUserId, dialogId, first) ? ChatPasswordStore.Check.MATCH : ChatPasswordStore.Check.ERROR;
                    }
                } catch (Exception e) {
                    result = ChatPasswordStore.Check.ERROR;
                } finally {
                    Arrays.fill(first, '\0');
                    if (old != null) Arrays.fill(old, '\0');
                }
                if (result != ChatPasswordStore.Check.MATCH && recoveryRecord != null && !ChatPasswordStore.hasRecovery(accountUserId, dialogId)) {
                    try { ChatDeviceRecovery.delete(recoveryRecord); } catch (Exception ignored) { }
                }
                final ChatPasswordStore.Check checked = result;
                AndroidUtilities.runOnUIThread(() -> {
                    if (!dialog.isShowing()) return;
                    if (checked == ChatPasswordStore.Check.MATCH) {
                        dialog.dismiss();
                        if (onCreated != null) onCreated.run();
                    } else {
                        save.setEnabled(true);
                        if (cancel != null) cancel.setEnabled(true);
                        password.setEnabled(true);
                        confirm.setEnabled(true);
                        if (recovery != null) recovery.setEnabled(true);
                        if (oldPassword != null) oldPassword.setEnabled(true);
                        dialog.setCancelable(true);
                        if (changing && (checked == ChatPasswordStore.Check.WRONG || checked == ChatPasswordStore.Check.BLOCKED)) {
                            oldPassword.setError(LocaleController.getString(checked == ChatPasswordStore.Check.BLOCKED
                                    ? R.string.ModeGramChatPasswordBlocked : R.string.ModeGramChatPasswordIncorrect));
                            oldPassword.requestFocus();
                        } else {
                            password.setError(LocaleController.getString(R.string.ModeGramChatPasswordSaveFailed));
                        }
                    }
                });
            });
            if (enableRecovery || recovering) {
                ModeGramDeviceAuth.authenticate(ok -> {
                    if (ok && dialog.isShowing()) {
                        savePassword.run();
                    } else {
                        Arrays.fill(first, '\0');
                        if (old != null) Arrays.fill(old, '\0');
                        if (!dialog.isShowing()) return;
                        save.setEnabled(true);
                        if (cancel != null) cancel.setEnabled(true);
                        password.setEnabled(true);
                        confirm.setEnabled(true);
                        if (recovery != null) recovery.setEnabled(true);
                        if (oldPassword != null) oldPassword.setEnabled(true);
                        dialog.setCancelable(true);
                        password.setError(LocaleController.getString(R.string.ModeGramDeviceAuthFailed));
                    }
                });
            } else {
                savePassword.run();
            }
        });
        password.requestFocus();
        return dialog;
    }
}
