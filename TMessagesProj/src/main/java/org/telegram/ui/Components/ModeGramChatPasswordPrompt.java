package org.telegram.ui.Components;

import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.modegram.ChatPasswordStore;
import org.telegram.ui.ActionBar.AlertDialog;

import java.util.Arrays;

/** Password verification UI. The caller must keep its protected content blocked until onSuccess. */
public final class ModeGramChatPasswordPrompt {
    private ModeGramChatPasswordPrompt() { }

    public static AlertDialog show(Context context, long accountUserId, long dialogId,
                                   Runnable onSuccess, Runnable onCancel) {
        return show(context, accountUserId, dialogId, false, onSuccess, onCancel);
    }

    public static AlertDialog showForRemoval(Context context, long accountUserId, long dialogId,
                                             Runnable onSuccess, Runnable onCancel) {
        return show(context, accountUserId, dialogId, true, onSuccess, onCancel);
    }

    private static AlertDialog show(Context context, long accountUserId, long dialogId, boolean remove,
                                    Runnable onSuccess, Runnable onCancel) {
        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint(LocaleController.getString(R.string.ModeGramChatPasswordHint));
        input.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(8));
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(12), 0, AndroidUtilities.dp(12), 0);
        container.addView(input, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(LocaleController.getString(remove ? R.string.ModeGramChatPasswordRemove : R.string.ModeGramChatPasswordTitle));
        builder.setView(container);
        builder.setPositiveButton(LocaleController.getString(remove ? R.string.Delete : R.string.ModeGramChatPasswordUnlock), null);
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        if (!remove && ChatPasswordStore.hasRecovery(accountUserId, dialogId)) {
            builder.setNeutralButton(LocaleController.getString(R.string.ModeGramRecoveryForgot), null);
        }
        AlertDialog dialog = builder.create();
        final boolean[] accepted = {false};
        dialog.setOnDismissListener(d -> {
            input.setText("");
            if (!accepted[0] && onCancel != null) onCancel.run();
        });
        dialog.show();
        View button = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        View cancel = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
        View forgot = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
        if (forgot != null) forgot.setOnClickListener(v -> {
            if (!dialog.isShowing() || !v.isEnabled()) return;
            ModeGramChatPasswordSetup.showForRecovery(context, accountUserId, dialogId, () -> {
                if (!dialog.isShowing()) return;
                accepted[0] = true;
                dialog.dismiss();
                if (onSuccess != null) onSuccess.run();
            });
        });
        if (button != null) button.setOnClickListener(v -> {
            if (!v.isEnabled()) return;
            int length = input.length();
            if (length < 4 || length > 128) {
                input.setError(LocaleController.getString(R.string.ModeGramChatPasswordLength));
                return;
            }
            char[] password = new char[length];
            input.getText().getChars(0, length, password, 0);
            input.setText("");
            button.setEnabled(false);
            if (cancel != null) cancel.setEnabled(false);
            if (forgot != null) forgot.setEnabled(false);
            input.setEnabled(false);
            dialog.setCancelable(false);
            dialog.setCanceledOnTouchOutside(false);
            Utilities.globalQueue.postRunnable(() -> {
                ChatPasswordStore.Check result;
                try {
                    result = remove ? ChatPasswordStore.verifyAndRemove(accountUserId, dialogId, password)
                            : ChatPasswordStore.verify(accountUserId, dialogId, password);
                } catch (RuntimeException e) {
                    result = ChatPasswordStore.Check.ERROR;
                } finally {
                    Arrays.fill(password, '\0');
                }
                final ChatPasswordStore.Check checked = result;
                AndroidUtilities.runOnUIThread(() -> {
                    if (!dialog.isShowing()) return;
                    if (checked == ChatPasswordStore.Check.MATCH) {
                        accepted[0] = true;
                        dialog.dismiss();
                        if (onSuccess != null) onSuccess.run();
                    } else {
                        button.setEnabled(true);
                        if (cancel != null) cancel.setEnabled(true);
                        if (forgot != null) forgot.setEnabled(true);
                        input.setEnabled(true);
                        dialog.setCancelable(true);
                        input.setError(LocaleController.getString(checked == ChatPasswordStore.Check.BLOCKED
                                ? R.string.ModeGramChatPasswordBlocked : R.string.ModeGramChatPasswordIncorrect));
                        input.requestFocus();
                    }
                });
            });
        });
        input.requestFocus();
        return dialog;
    }
}
