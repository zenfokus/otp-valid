package com.beemdevelopment.aegis.ui.dialogs;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.crypto.PassphraseGenerator;
import com.beemdevelopment.aegis.crypto.RecoveryPassphraseVerifier;
import com.beemdevelopment.aegis.helpers.EditTextHelper;
import com.beemdevelopment.aegis.ui.tasks.KeyDerivationTask;
import com.beemdevelopment.aegis.vault.slots.PasswordSlot;
import com.beemdevelopment.aegis.vault.slots.Slot;
import com.beemdevelopment.aegis.vault.slots.SlotException;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;

/**
 * Displays a newly generated 12-word recovery passphrase once in a FLAG_SECURE
 * window, verifies 3 random word positions, and derives a recovery PasswordSlot.
 */
public final class RecoveryPassphraseDialog {
    private final ComponentActivity _activity;
    private final Dialogs.PasswordSlotListener _listener;
    private final char[][] _words;
    private final int[] _verificationIndices;
    private final List<TextView> _wordViews = new ArrayList<>();

    private AlertDialog _dialog;
    private View _displayContainer;
    private View _verifyContainer;
    private TextView _verifyError;
    private TextInputEditText[] _verifyInputs;
    private boolean _keyDerivationStarted;
    private boolean _wiped;
    private DefaultLifecycleObserver _lifecycleObserver;

    private RecoveryPassphraseDialog(
            @NonNull ComponentActivity activity,
            @NonNull char[][] words,
            @NonNull Dialogs.PasswordSlotListener listener
    ) {
        _activity = activity;
        _words = words;
        _listener = listener;
        _verificationIndices = RecoveryPassphraseVerifier.selectVerificationIndices(
                words.length,
                RecoveryPassphraseVerifier.VERIFICATION_WORD_COUNT
        );
    }

    public static void show(
            @NonNull ComponentActivity activity,
            @NonNull Dialogs.PasswordSlotListener listener
    ) {
        char[][] words;
        try {
            PassphraseGenerator generator = PassphraseGenerator.fromContext(activity);
            words = generator.generateWords(RecoveryPassphraseVerifier.PASSPHRASE_WORD_COUNT);
        } catch (IOException | RuntimeException e) {
            Dialogs.showErrorDialog(activity, R.string.recovery_passphrase_generate_error, e);
            return;
        }

        new RecoveryPassphraseDialog(activity, words, listener).showInternal();
    }

    private void showInternal() {
        Context dialogContext = new MaterialAlertDialogBuilder(_activity).getContext();
        View view = LayoutInflater.from(dialogContext).inflate(R.layout.dialog_recovery_passphrase, null);

        _displayContainer = view.findViewById(R.id.recovery_display_container);
        _verifyContainer = view.findViewById(R.id.recovery_verify_container);
        _verifyError = view.findViewById(R.id.recovery_verify_error);

        LinearLayout grid = view.findViewById(R.id.recovery_words_grid);
        populateWordGrid(dialogContext, grid);

        TextInputLayout[] layouts = new TextInputLayout[]{
                view.findViewById(R.id.recovery_verify_layout_1),
                view.findViewById(R.id.recovery_verify_layout_2),
                view.findViewById(R.id.recovery_verify_layout_3)
        };
        _verifyInputs = new TextInputEditText[]{
                view.findViewById(R.id.recovery_verify_input_1),
                view.findViewById(R.id.recovery_verify_input_2),
                view.findViewById(R.id.recovery_verify_input_3)
        };
        for (int i = 0; i < _verificationIndices.length; i++) {
            layouts[i].setHint(_activity.getString(R.string.recovery_passphrase_word_hint, _verificationIndices[i] + 1));
        }

        _dialog = new MaterialAlertDialogBuilder(_activity)
                .setTitle(R.string.recovery_passphrase_display_title)
                .setView(view)
                .setPositiveButton(R.string.recovery_passphrase_next, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();

        Window window = _dialog.getWindow();
        if (window != null) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        }

        _dialog.setOnShowListener(d -> {
            Button positiveButton = _dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            positiveButton.setOnClickListener(v -> {
                if (_displayContainer.getVisibility() == View.VISIBLE) {
                    switchToVerificationStep(positiveButton);
                } else {
                    handleVerifyAndDerive();
                }
            });
        });

        _dialog.setOnDismissListener(d -> cleanupAfterClose());
        _dialog.setOnCancelListener(d -> cleanupAfterClose());

        _lifecycleObserver = new DefaultLifecycleObserver() {
            @Override
            public void onDestroy(@NonNull LifecycleOwner owner) {
                if (_dialog != null && _dialog.isShowing()) {
                    _dialog.cancel();
                } else {
                    cleanupAfterClose();
                }
            }
        };
        _activity.getLifecycle().addObserver(_lifecycleObserver);

        _dialog.show();
    }

    private void populateWordGrid(Context context, LinearLayout grid) {
        int rows = (_words.length + 1) / 2;
        int rowSpacing = dpToPx(context, 8);
        int colSpacing = dpToPx(context, 12);

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (r < rows - 1) {
                rowParams.bottomMargin = rowSpacing;
            }
            row.setLayoutParams(rowParams);

            int leftIndex = r;
            int rightIndex = r + rows;

            row.addView(createWordCell(context, leftIndex, colSpacing));
            if (rightIndex < _words.length) {
                row.addView(createWordCell(context, rightIndex, 0));
            }
            grid.addView(row);
        }
    }

    private View createWordCell(Context context, int index, int endMarginPx) {
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cellParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
        );
        cellParams.setMarginEnd(endMarginPx);
        cell.setLayoutParams(cellParams);

        TextView numberView = new TextView(context);
        numberView.setText((index + 1) + ".");
        numberView.setTextIsSelectable(false);
        numberView.setLongClickable(false);
        numberView.setMinWidth(dpToPx(context, 28));
        numberView.setAlpha(0.7f);

        TextView wordView = new TextView(context);
        wordView.setText(_words[index], 0, _words[index].length);
        wordView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        wordView.setTextIsSelectable(false);
        wordView.setLongClickable(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            wordView.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        _wordViews.add(wordView);

        cell.addView(numberView);
        cell.addView(wordView);
        return cell;
    }

    private void switchToVerificationStep(Button positiveButton) {
        _displayContainer.setVisibility(View.GONE);
        clearDisplayedWords();
        _verifyContainer.setVisibility(View.VISIBLE);
        _dialog.setTitle(R.string.recovery_passphrase_verify_title);
        positiveButton.setText(R.string.recovery_passphrase_confirm);
        _verifyInputs[0].requestFocus();
    }

    private void handleVerifyAndDerive() {
        char[][] userInputs = new char[_verifyInputs.length][];
        for (int i = 0; i < _verifyInputs.length; i++) {
            userInputs[i] = EditTextHelper.getEditTextChars(_verifyInputs[i]);
        }

        boolean valid = RecoveryPassphraseVerifier.verifyWords(_words, _verificationIndices, userInputs);
        RecoveryPassphraseVerifier.wipe(userInputs);

        if (!valid) {
            _verifyError.setVisibility(View.VISIBLE);
            return;
        }

        _verifyError.setVisibility(View.GONE);
        clearInputFields();

        char[] passphrase = RecoveryPassphraseVerifier.joinWords(_words, PassphraseGenerator.WORD_SEPARATOR);
        _keyDerivationStarted = true;
        _dialog.dismiss();

        PasswordSlot slot = new PasswordSlot();
        slot.setIsRecovery(true);
        KeyDerivationTask task = new KeyDerivationTask(_activity, new KeyDerivationTask.Callback() {
            @Override
            public void onTaskFinished(PasswordSlot passSlot, SecretKey key) {
                RecoveryPassphraseVerifier.wipe(passphrase);
                wipeWords();
                Cipher cipher;
                try {
                    cipher = Slot.createEncryptCipher(key);
                } catch (SlotException e) {
                    _listener.onException(e);
                    return;
                }
                _listener.onSlotResult(passSlot, cipher);
            }

            @Override
            public void onException(Throwable error) {
                RecoveryPassphraseVerifier.wipe(passphrase);
                wipeWords();
            }
        });
        KeyDerivationTask.Params params = new KeyDerivationTask.Params(slot, passphrase);
        task.execute(_activity.getLifecycle(), params);
    }

    private void clearDisplayedWords() {
        for (TextView wordView : _wordViews) {
            wordView.setText("");
        }
    }

    private void clearInputFields() {
        if (_verifyInputs != null) {
            for (TextInputEditText input : _verifyInputs) {
                if (input != null && input.getText() != null) {
                    input.getText().clear();
                }
            }
        }
    }

    private void wipeWords() {
        if (!_wiped) {
            _wiped = true;
            RecoveryPassphraseVerifier.wipe(_words);
        }
    }

    private void cleanupAfterClose() {
        clearDisplayedWords();
        clearInputFields();
        if (!_keyDerivationStarted) {
            wipeWords();
        }
        if (_lifecycleObserver != null) {
            _activity.getLifecycle().removeObserver(_lifecycleObserver);
            _lifecycleObserver = null;
        }
    }

    private static int dpToPx(Context context, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp,
                context.getResources().getDisplayMetrics()
        ));
    }
}
