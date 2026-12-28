package com.beemdevelopment.aegis.ui.dialogs;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.NumberPicker;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.beemdevelopment.aegis.BackupsVersioningStrategy;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.EditTextHelper;
import com.beemdevelopment.aegis.helpers.PassphraseFieldHelper;
import com.beemdevelopment.aegis.helpers.PasswordStrengthHelper;
import com.beemdevelopment.aegis.helpers.SimpleTextWatcher;
import com.beemdevelopment.aegis.importers.DatabaseImporter;
import com.beemdevelopment.aegis.ui.tasks.KeyDerivationTask;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.slots.PasswordSlot;
import com.beemdevelopment.aegis.vault.slots.Slot;
import com.beemdevelopment.aegis.vault.slots.SlotException;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Arrays;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;

public class Dialogs {
    private Dialogs() {

    }

    public static void secureDialog(Dialog dialog) {
        if (new Preferences(dialog.getContext()).isSecureScreenEnabled()) {
            dialog.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    /**
     * OTP Valid: inflates the content of a dialog with the dialog theme, so that text fields
     * and other views inside it get the dialog look.
     */
    private static LayoutInflater dialogInflater(Context context) {
        return LayoutInflater.from(new MaterialAlertDialogBuilder(context).getContext());
    }

    public static void showSecureDialog(Dialog dialog) {
        secureDialog(dialog);
        dialog.show();
    }

    public static void showDeleteEntriesDialog(Context context, List<VaultEntry> services, DialogInterface.OnClickListener onDelete) {
        View view = dialogInflater(context).inflate(R.layout.dialog_delete_entry, null);
        TextView textMessage = view.findViewById(R.id.text_message);
        TextView textExplanation = view.findViewById(R.id.text_explanation);
        String entries = services.stream()
                .map(entry -> String.format("• %s", getVaultEntryName(context, entry)))
                .collect(Collectors.joining("\n"));
        textExplanation.setText(context.getString(R.string.delete_entry_explanation, entries));

        String title, message;
        if (services.size() > 1) {
            title = context.getString(R.string.delete_entries);
            message = context.getResources().getQuantityString(R.plurals.delete_entries_description, services.size(), services.size());
        } else {
            title = context.getString(R.string.delete_entry);
            message = context.getString(R.string.delete_entry_description);
        }
        textMessage.setText(message);

        showSecureDialog(new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Aegis_AlertDialog_Warning)
                .setTitle(title)
                .setView(view)
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setPositiveButton(android.R.string.yes, onDelete)
                .setNegativeButton(android.R.string.no, null)
                .create());
    }

    private static String getVaultEntryName(Context context, VaultEntry entry) {
        if (!entry.getIssuer().isEmpty() && !entry.getName().isEmpty()) {
            return String.format("%s (%s)", entry.getIssuer(), entry.getName());
        } else if (entry.getIssuer().isEmpty() && entry.getName().isEmpty()) {
            return context.getString(R.string.unknown_issuer);
        } else if (entry.getIssuer().isEmpty()) {
            return entry.getName();
        } else {
            return entry.getIssuer();
        }
    }

    public static void showDiscardDialog(Context context, DialogInterface.OnClickListener onSave, DialogInterface.OnClickListener onDiscard) {
        showSecureDialog(new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Aegis_AlertDialog_Warning)
                .setTitle(context.getString(R.string.discard_changes))
                .setMessage(context.getString(R.string.discard_changes_description))
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setPositiveButton(R.string.save, onSave)
                .setNegativeButton(R.string.discard, onDiscard)
                .create());
    }

    public static void showSetPasswordDialog(ComponentActivity activity, PasswordSlotListener listener) {
        showSetPasswordDialog(activity, true, 0, listener);
    }

    public static void showSetPasswordDialog(ComponentActivity activity, boolean cancelable, PasswordSlotListener listener) {
        showSetPasswordDialog(activity, cancelable, 0, listener);
    }

    public static void showSetPasswordDialog(ComponentActivity activity, boolean cancelable, @StringRes int explanationResId, PasswordSlotListener listener) {
        FormSheet sheet = new FormSheet(activity)
                .setTitle(R.string.set_password)
                .setCancelable(cancelable);
        if (new Preferences(activity).isSyncEnabled()) { sheet.setMessage(R.string.sync_password_history_warning); }
        View view = sheet.inflate(R.layout.dialog_password);
        TextView textExplanation = view.findViewById(R.id.text_password_explanation);
        if (explanationResId != 0) {
            textExplanation.setText(explanationResId);
        } else {
            textExplanation.setVisibility(View.GONE);
        }
        EditText textPassword = view.findViewById(R.id.text_password);
        EditText textPasswordConfirm = view.findViewById(R.id.text_password_confirm);
        ProgressBar barPasswordStrength = view.findViewById(R.id.progressBar);
        TextView textPasswordStrength = view.findViewById(R.id.text_password_strength);
        TextInputLayout textPasswordWrapper = view.findViewById(R.id.text_password_wrapper);
        CheckBox switchToggleVisibility = view.findViewById(R.id.check_toggle_visibility);
        View buttonGeneratePassphrase = view.findViewById(R.id.button_generate_passphrase);
        TextView textPassphraseNotice = view.findViewById(R.id.text_passphrase_notice);
        PasswordStrengthHelper passStrength = new PasswordStrengthHelper(
                textPassword, barPasswordStrength, textPasswordStrength, textPasswordWrapper);

        PassphraseFieldHelper.bindVisibilityToggle(textPassword, textPasswordConfirm, switchToggleVisibility);

        sheet.setPrimary(R.string.save, () -> {
                if (!EditTextHelper.areEditTextsEqual(textPassword, textPasswordConfirm)) {
                    return;
                }

                char[] password = EditTextHelper.getEditTextChars(textPassword);
                if (new com.beemdevelopment.aegis.Preferences(activity).isSyncEnabled()
                        && !new com.beemdevelopment.aegis.vault.sync.SyncPolicy()
                        .checkPassword(password, false).isAllowed()) {
                    Arrays.fill(password, '\0');
                    textPasswordWrapper.setError(activity.getString(R.string.sync_policy_password_too_weak));
                    return;
                }
                PasswordSlot slot = new PasswordSlot();
                KeyDerivationTask task = new KeyDerivationTask(activity, new KeyDerivationTask.Callback() {
                    @Override
                    public void onTaskFinished(PasswordSlot passSlot, SecretKey key) {
                        Arrays.fill(password, '\0');
                        Cipher cipher;
                        try {
                            cipher = Slot.createEncryptCipher(key);
                        } catch (SlotException e) {
                            listener.onException(e);
                            sheet.cancel();
                            return;
                        }
                        listener.onSlotResult(slot, cipher);
                        sheet.dismiss();
                    }

                    @Override
                    public void onException(Throwable error) {
                        Arrays.fill(password, '\0');
                        sheet.cancel();
                    }
                });
                KeyDerivationTask.Params params = new KeyDerivationTask.Params(slot, password);
                task.execute(activity.getLifecycle(), params);
        });
        Button buttonOK = sheet.getPrimaryButton();
        buttonOK.setEnabled(false);
        if (cancelable) {
            sheet.setSecondary(android.R.string.cancel, sheet::cancel);
        }

        TextWatcher watcher = new SimpleTextWatcher(text -> {
            boolean equal = EditTextHelper.areEditTextsEqual(textPassword, textPasswordConfirm);
            buttonOK.setEnabled(equal);
            passStrength.measure(activity);
        });
        textPassword.addTextChangedListener(watcher);
        textPasswordConfirm.addTextChangedListener(watcher);

        PassphraseFieldHelper.attach(
                activity,
                buttonGeneratePassphrase,
                textPassword,
                textPasswordConfirm,
                switchToggleVisibility,
                textPassphraseNotice
        );

        sheet.showKeyboard(textPassword).show();
    }

    private static void showTextInputDialog(Context context, @StringRes int titleId, @StringRes int messageId, @StringRes int hintId, TextInputListener listener, DialogInterface.OnCancelListener cancelListener, boolean isSecret,@Nullable String hint) {
        FormSheet sheet = new FormSheet(context).setTitle(titleId).setMessage(messageId);
        View view = sheet.inflate(R.layout.dialog_text_input);
        TextInputEditText input = view.findViewById(R.id.text_input);
        if(hint != null) {
            input.setText(hint);
        }
        sheet.setPrimary(android.R.string.ok, () -> {
            char[] text = EditTextHelper.getEditTextChars(input);
            listener.onTextInputResult(text);
            sheet.dismiss();
        });
        Button buttonOK = sheet.getPrimaryButton();
        buttonOK.setEnabled(input.getText() != null && input.getText().length() > 0);
        input.addTextChangedListener(new SimpleTextWatcher(text -> buttonOK.setEnabled(!text.toString().isEmpty())));
        TextInputLayout inputLayout = view.findViewById(R.id.text_input_layout);
        if (isSecret) {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        inputLayout.setHint(hintId);
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE && buttonOK.isEnabled()) {
                buttonOK.performClick();
                return true;
            }
            return false;
        });

        sheet.setOnCancel(cancelListener);
        sheet.showKeyboard(input).show();
    }

    public static void showTextInputDialog(Context context, @StringRes int titleId, @StringRes int hintId, TextInputListener listener, String text) {
        showTextInputDialog(context, titleId, 0, hintId, listener, null, false, text);
    }

    private static void showTextInputDialog(Context context, @StringRes int titleId, @StringRes int hintId, TextInputListener listener, boolean isSecret) {
        showTextInputDialog(context, titleId, 0, hintId, listener, null, isSecret, null);
    }

    public static void showTextInputDialog(Context context, @StringRes int titleId, @StringRes int hintId, TextInputListener listener) {
        showTextInputDialog(context, titleId, 0, hintId, listener, null, false, null);
    }

    public static void showPasswordInputDialog(Context context, TextInputListener listener) {
        showTextInputDialog(context, R.string.set_password, R.string.password, listener, true);
    }

    public static void showPasswordInputDialog(Context context, TextInputListener listener, DialogInterface.OnCancelListener cancelListener) {
        showTextInputDialog(context, R.string.set_password, 0, R.string.password, listener, cancelListener, true, null);
    }

    public static void showPasswordInputDialog(Context context, @StringRes int messageId, TextInputListener listener) {
        showTextInputDialog(context, R.string.set_password, messageId, R.string.password, listener, null, true, null);
    }

    public static void showPasswordInputDialog(Context context, @StringRes int messageId, TextInputListener listener, DialogInterface.OnCancelListener cancelListener) {
        showTextInputDialog(context, R.string.set_password, messageId, R.string.password, listener, cancelListener, true, null);
    }

    public static void showPasswordInputDialog(Context context, @StringRes int titleId, @StringRes int messageId, TextInputListener listener, DialogInterface.OnCancelListener cancelListener) {
        showTextInputDialog(context, titleId, messageId, R.string.password, listener, cancelListener, true, null);
    }

    public static void showCheckboxDialog(Context context, @StringRes int titleId, @StringRes int messageId, @StringRes int checkboxMessageId, CheckboxInputListener listener) {
        View view = dialogInflater(context).inflate(R.layout.dialog_checkbox, null);
        CheckBox checkBox = view.findViewById(R.id.checkbox);
        checkBox.setText(checkboxMessageId);

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context)
                .setTitle(titleId)
                .setView(view)
                .setNegativeButton(R.string.no, (dialog1, which) ->
                        listener.onCheckboxInputResult(false))
                .setPositiveButton(R.string.yes, (dialog1, which) ->
                        listener.onCheckboxInputResult(checkBox.isChecked()));

        if (messageId != 0) {
            builder.setMessage(messageId);
        }

        AlertDialog dialog = builder.create();

        final AtomicReference<Button> buttonOK = new AtomicReference<>();
        dialog.setOnShowListener(d -> {
            Button button = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            button.setEnabled(false);
            buttonOK.set(button);
        });

        checkBox.setOnCheckedChangeListener((buttonView, isChecked) -> buttonOK.get().setEnabled(isChecked));

        showSecureDialog(dialog);
    }

    public static void showTapToRevealTimeoutPickerDialog(Context context, int currentValue, NumberInputListener listener) {
        FormSheet sheet = new FormSheet(context).setTitle(R.string.set_number);
        View view = sheet.inflate(R.layout.dialog_number_picker);
        NumberPicker numberPicker = view.findViewById(R.id.numberPicker);
        numberPicker.setMinValue(1);
        numberPicker.setMaxValue(60);
        numberPicker.setValue(currentValue);
        numberPicker.setWrapSelectorWheel(true);

        sheet.setPrimary(R.string.save, () -> {
            listener.onNumberInputResult(numberPicker.getValue());
            sheet.dismiss();
        }).show();
    }

    public static void showBackupVersionsPickerDialog(Context context, int currentVersionCount, NumberInputListener listener) {
        String infinite = context.getString(R.string.pref_backups_versions_infinite);
        String[] values = {"5", "10", "15", "20", "25", "30", infinite};
        int[] numbers = {5, 10, 15, 20, 25, 30, Preferences.BACKUPS_VERSIONS_INFINITE};
        int selectedIndex;
        if (currentVersionCount == Preferences.BACKUPS_VERSIONS_INFINITE) {
            selectedIndex = numbers.length - 1;
        } else {
            selectedIndex = currentVersionCount / 5 - 1;
        }

        FormSheet sheet = new FormSheet(context).setTitle(R.string.set_number);
        View view = sheet.inflate(R.layout.dialog_number_picker);
        NumberPicker numberPicker = view.findViewById(R.id.numberPicker);
        numberPicker.setDisplayedValues(values);
        numberPicker.setMaxValue(values.length - 1);
        numberPicker.setMinValue(0);
        numberPicker.setValue(selectedIndex);
        numberPicker.setWrapSelectorWheel(false);

        sheet.setPrimary(R.string.save, () -> {
            int index = numberPicker.getValue();
            listener.onNumberInputResult(numbers[index]);
            sheet.dismiss();
        }).show();
    }

    public static void showErrorDialog(Context context, @StringRes int message, Exception e) {
        showErrorDialog(context, message, e, null);
    }

    public static void showErrorDialog(Context context, String message, Exception e) {
        showErrorDialog(context, message, e, null);
    }

    public static void showErrorDialog(Context context, @StringRes int message, CharSequence error) {
        showErrorDialog(context, message, error, null);
    }

    public static void showErrorDialog(Context context, @StringRes int message, Exception e, DialogInterface.OnClickListener listener) {
        showErrorDialog(context, message, e.toString(), listener);
    }

    public static void showErrorDialog(Context context, String message, Exception e, DialogInterface.OnClickListener listener) {
        showErrorDialog(context, message, e.toString(), listener);
    }

    public static void showErrorDialog(Context context, @StringRes int message, CharSequence error, DialogInterface.OnClickListener listener) {
        showErrorDialog(context, context.getString(message), error, listener);
    }

    public static void showErrorDialog(Context context, String message, CharSequence error, DialogInterface.OnClickListener listener) {
        View view = dialogInflater(context).inflate(R.layout.dialog_error, null);
        TextView textDetails = view.findViewById(R.id.error_details);
        textDetails.setText(error);
        TextView textMessage = view.findViewById(R.id.error_message);
        textMessage.setText(message);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Aegis_AlertDialog_Error)
                .setTitle(R.string.error_occurred)
                .setView(view)
                .setCancelable(false)
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setPositiveButton(android.R.string.ok, (dialog1, which) -> {
                    if (listener != null) {
                        listener.onClick(dialog1, which);
                    }
                })
                .setNeutralButton(R.string.details, (dialog1, which) -> {
                    textDetails.setVisibility(View.VISIBLE);
                })
                .create();

        dialog.setOnShowListener(d -> {
            Button button = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            button.setOnClickListener(v -> {
                if (textDetails.getVisibility() == View.GONE) {
                    textDetails.setVisibility(View.VISIBLE);
                    button.setText(R.string.copy);
                } else {
                    ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        ClipData clip = ClipData.newPlainText("text/plain", error);
                        clipboard.setPrimaryClip(clip);
                    }
                }
            });
        });

        Dialogs.showSecureDialog(dialog);
    }

    public static void showBackupErrorDialog(Context context, Preferences.BackupResult backupRes, DialogInterface.OnClickListener listener) {
        String system = context.getString(backupRes.isBuiltIn() ? R.string.backup_system_builtin : R.string.backup_system_android);
        @StringRes int details = backupRes.isPermissionError() ? R.string.backup_permission_error_dialog_details : R.string.backup_error_dialog_details;
        String message = context.getString(details, system, backupRes.getElapsedSince(context));
        Dialogs.showErrorDialog(context, message, backupRes.getError(), listener);
    }

    public static void showSyncErrorDialog(Context context, Preferences.BackupResult syncRes, DialogInterface.OnClickListener listener) {
        String system = context.getString(R.string.sync_system_cloud);
        @StringRes int details = syncRes.isPermissionError() ? R.string.backup_permission_error_dialog_details : R.string.backup_error_dialog_details;
        String message = context.getString(details, system, syncRes.getElapsedSince(context));
        Dialogs.showErrorDialog(context, message, syncRes.getError(), listener);
    }

    public static void showMultiErrorDialog(
            Context context, @StringRes int title, String message, List<CharSequence> messages, DialogInterface.OnClickListener listener) {
        Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Aegis_AlertDialog_Error)
                .setTitle(title)
                .setMessage(message)
                .setCancelable(false)
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    if (listener != null) {
                        listener.onClick(dialog, which);
                    }
                })
                .setNeutralButton(context.getString(R.string.details), (dialog, which) -> {
                    showDetailedMultiErrorDialog(context, title, messages, listener);
                })
                .create());
    }

    public static <T extends Throwable> void showMultiExceptionDialog(
            Context context, @StringRes int title, String message, List<T> errors, DialogInterface.OnClickListener listener) {
        List<CharSequence> messages = new ArrayList<>();
        for (Throwable e : errors) {
            messages.add(e.toString());
        }

        showMultiErrorDialog(context, title, message, messages, listener);
    }

    private static void showDetailedMultiErrorDialog(
            Context context, @StringRes int title, List<CharSequence> messages, DialogInterface.OnClickListener listener) {
        SpannableStringBuilder builder = new SpannableStringBuilder();
        for (CharSequence message : messages) {
            builder.append(message);
            builder.append("\n\n");
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Aegis_AlertDialog_Error)
                .setTitle(title)
                .setMessage(builder)
                .setCancelable(false)
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setPositiveButton(android.R.string.ok, (dialog1, which) -> {
                    if (listener != null) {
                        listener.onClick(dialog1, which);
                    }
                })
                .setNeutralButton(android.R.string.copy, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button button = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            button.setOnClickListener(v -> {
                ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData clip = ClipData.newPlainText("text/plain", builder.toString());
                clipboard.setPrimaryClip(clip);
                Toast.makeText(context, R.string.errors_copied, Toast.LENGTH_SHORT).show();
            });
        });

        Dialogs.showSecureDialog(dialog);
    }
    
    public static void showTimeSyncWarningDialog(Context context, Dialog.OnClickListener listener) {
        Preferences prefs = new Preferences(context);
        View view = dialogInflater(context).inflate(R.layout.dialog_time_sync, null);
        CheckBox checkBox = view.findViewById(R.id.check_warning_disable);

        showSecureDialog(new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Aegis_AlertDialog_Warning)
                .setTitle(R.string.time_sync_warning_title)
                .setView(view)
                .setCancelable(false)
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setPositiveButton(R.string.yes, (dialog, which) -> {
                    if (checkBox.isChecked()) {
                        prefs.setIsTimeSyncWarningEnabled(false);
                    }
                    if (listener != null) {
                        listener.onClick(dialog, which);
                    }
                })
                .setNegativeButton(R.string.no, (dialog, which) -> {
                    if (checkBox.isChecked()) {
                        prefs.setIsTimeSyncWarningEnabled(false);
                    }
                })
                .create());
    }

    public static void showImportersDialog(Context context, boolean isDirect, ImporterListener listener) {
        OptionsBottomSheet sheet = new OptionsBottomSheet(context).setTitle(R.string.choose_application);
        for (DatabaseImporter.Definition importer : DatabaseImporter.getImporters(isDirect)) {
            sheet.addOption(0, importer.getName(), () -> listener.onImporterSelectionResult(importer));
        }
        sheet.show();
    }

    public static void showPartialGoogleAuthImportWarningDialog(Context context, List<Integer> missingIndexes, int entries, List<CharSequence> scanningErrors, DialogInterface.OnClickListener dismissHandler) {
        String missingIndexesAsString = missingIndexes.stream()
                .map(index -> context.getString(R.string.missing_qr_code_descriptor, index + 1))
                .collect(Collectors.joining("\n"));

        View view = dialogInflater(context).inflate(R.layout.dialog_error, null);
        TextView errorDetails = view.findViewById(R.id.error_details);
        for (CharSequence error: scanningErrors) {
            errorDetails.append(error);
            errorDetails.append("\n\n");
        }

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Aegis_AlertDialog_Warning)
                .setTitle(R.string.partial_google_auth_import)
                .setMessage(context.getString(R.string.partial_google_auth_import_warning, missingIndexesAsString))
                .setView(view)
                .setCancelable(false)
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setPositiveButton(context.getResources().getQuantityString(R.plurals.import_partial_export_anyway, entries, entries), (dialog, which) -> {
                    dismissHandler.onClick(dialog, which);
                })
                .setNegativeButton(android.R.string.cancel, null);

        if (scanningErrors.size() > 0) {
            builder.setNeutralButton(R.string.show_error_details, null);
        }

        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            Button btnNeutral = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
            if (btnNeutral != null) {
                btnNeutral.setOnClickListener(b -> {
                    errorDetails.setVisibility(View.VISIBLE);
                    btnNeutral.setVisibility(View.GONE);
                });
            }
        });

        showSecureDialog(dialog);
    }

    public static void showBackupsVersioningStrategy(Context context, BackupsVersioningStrategy currentStrategy, BackupsVersioningStrategyListener listener) {
        FormSheet sheet = new FormSheet(context).setTitle(R.string.pref_backups_versioning_strategy_dialog_title);
        View view = sheet.inflate(R.layout.dialog_backups_versioning_strategy);
        RadioGroup radioGroup = view.findViewById(R.id.radio_group);
        RadioButton keepXVersionsButton = view.findViewById(R.id.keep_x_versions_button);
        RadioButton singleBackupButton = view.findViewById(R.id.single_backup_button);
        TextView warningText = view.findViewById(R.id.warning_text);
        CheckBox riskAccept = view.findViewById(R.id.risk_accept);
        final AtomicReference<Button> positiveButtonRef = new AtomicReference<>();
        radioGroup.setOnCheckedChangeListener((group, checkedId) -> {
            Button positiveButton = positiveButtonRef.get();
            if (positiveButton != null) {
                positiveButton.setEnabled(checkedId == keepXVersionsButton.getId());
            }
            int visibility = checkedId == singleBackupButton.getId() ? View.VISIBLE : View.GONE;
            warningText.setVisibility(visibility);
            riskAccept.setVisibility(visibility);
        });
        riskAccept.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Button positiveButton = positiveButtonRef.get();
            if (positiveButton != null) {
                positiveButton.setEnabled(isChecked);
            }
        });
        sheet.setPrimary(R.string.save, () -> {
            int checkedId = radioGroup.getCheckedRadioButtonId();
            if (checkedId == keepXVersionsButton.getId()) {
                listener.onStrategySelectionResult(BackupsVersioningStrategy.MULTIPLE_BACKUPS);
            } else if (checkedId == singleBackupButton.getId()) {
                listener.onStrategySelectionResult(BackupsVersioningStrategy.SINGLE_BACKUP);
            }
            sheet.dismiss();
        });
        positiveButtonRef.set(sheet.getPrimaryButton());
        if (currentStrategy == BackupsVersioningStrategy.MULTIPLE_BACKUPS) {
            radioGroup.check(keepXVersionsButton.getId());
        } else if (currentStrategy == BackupsVersioningStrategy.SINGLE_BACKUP) {
            radioGroup.check(singleBackupButton.getId());
        }
        sheet.show();
    }

    public interface CheckboxInputListener {
        void onCheckboxInputResult(boolean checkbox);
    }

    public interface NumberInputListener {
        void onNumberInputResult(int number);
    }

    public interface TextInputListener {
        void onTextInputResult(char[] text);
    }

    public interface PasswordSlotListener {
        void onSlotResult(PasswordSlot slot, Cipher cipher);
        void onException(Exception e);
    }

    public interface ImporterListener {
        void onImporterSelectionResult(DatabaseImporter.Definition definition);
    }

    public interface BackupsVersioningStrategyListener {
        void onStrategySelectionResult(BackupsVersioningStrategy strategy);
    }
}
