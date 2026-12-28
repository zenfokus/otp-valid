package com.beemdevelopment.aegis.helpers;

import android.content.Context;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.crypto.PassphraseGenerator;
import com.beemdevelopment.aegis.ui.dialogs.Dialogs;

import java.io.IOException;

/**
 * Wires a passphrase-generator button to password and confirmation fields,
 * enables visibility, and reveals the write-down notice.
 */
public final class PassphraseFieldHelper {
    public static final int DEFAULT_WORD_COUNT = 6;

    private PassphraseFieldHelper() {
    }

    /**
     * Attaches a click listener to {@code generateButton} that fills both password
     * fields with a generated {@value #DEFAULT_WORD_COUNT}-word passphrase, enables
     * {@code visibilityCheckBox}, and shows {@code noticeView}.
     */
    public static void attach(
            @NonNull Context context,
            @NonNull View generateButton,
            @NonNull EditText textPassword,
            @NonNull EditText textPasswordConfirm,
            @NonNull CheckBox visibilityCheckBox,
            @NonNull TextView noticeView
    ) {
        attach(context, generateButton, textPassword, textPasswordConfirm, visibilityCheckBox, noticeView, null);
    }

    /**
     * Binds {@code visibilityCheckBox} to toggle plain-text multi-line display vs.
     * masked single-line password display on both password fields without altering inputType.
     */
    public static void bindVisibilityToggle(
            @NonNull EditText textPassword,
            @NonNull EditText textPasswordConfirm,
            @NonNull CheckBox visibilityCheckBox
    ) {
        visibilityCheckBox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            applyFieldVisibility(textPassword, isChecked);
            applyFieldVisibility(textPasswordConfirm, isChecked);
            if (isChecked) {
                textPassword.clearFocus();
                textPasswordConfirm.clearFocus();
            }
        });
    }

    private static void applyFieldVisibility(@NonNull EditText field, boolean visible) {
        if (visible) {
            field.setTransformationMethod(null);
            field.setHorizontallyScrolling(false);
            field.setMaxLines(Integer.MAX_VALUE);
        } else {
            field.setMaxLines(1);
            field.setHorizontallyScrolling(true);
            field.setTransformationMethod(new PasswordTransformationMethod());
        }
    }

    static void attach(
            @NonNull Context context,
            @NonNull View generateButton,
            @NonNull EditText textPassword,
            @NonNull EditText textPasswordConfirm,
            @NonNull CheckBox visibilityCheckBox,
            @NonNull TextView noticeView,
            @Nullable PassphraseGenerator injectedGenerator
    ) {
        final PassphraseGenerator[] cachedGenerator = new PassphraseGenerator[]{injectedGenerator};
        generateButton.setOnClickListener(v -> {
            PassphraseGenerator generator = cachedGenerator[0];
            if (generator == null) {
                try {
                    generator = PassphraseGenerator.fromContext(context);
                    cachedGenerator[0] = generator;
                } catch (IOException | RuntimeException e) {
                    Dialogs.showErrorDialog(context, R.string.passphrase_generate_error, e);
                    return;
                }
            }
            applyGeneratedPassphrase(generator, textPassword, textPasswordConfirm, visibilityCheckBox, noticeView);
        });
    }

    static void applyGeneratedPassphrase(
            @NonNull PassphraseGenerator generator,
            @NonNull EditText textPassword,
            @NonNull EditText textPasswordConfirm,
            @NonNull CheckBox visibilityCheckBox,
            @NonNull TextView noticeView
    ) {
        String passphrase = generator.generate(DEFAULT_WORD_COUNT);
        textPassword.setText(passphrase);
        textPasswordConfirm.setText(passphrase);
        visibilityCheckBox.setChecked(true);
        noticeView.setVisibility(View.VISIBLE);
    }
}
