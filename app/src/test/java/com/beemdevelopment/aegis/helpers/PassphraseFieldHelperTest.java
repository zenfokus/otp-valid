package com.beemdevelopment.aegis.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.text.method.PasswordTransformationMethod;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.beemdevelopment.aegis.R;
import com.google.android.material.textfield.TextInputLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class PassphraseFieldHelperTest {
    private Context _themedContext;

    @Before
    public void setUp() {
        Context appContext = ApplicationProvider.getApplicationContext();
        _themedContext = new ContextThemeWrapper(appContext, R.style.Theme_Aegis_Light);
    }

    @Test
    public void testDialogPasswordLayoutGeneratePassphrase() {
        View view = LayoutInflater.from(_themedContext).inflate(R.layout.dialog_password, null, false);
        assertGeneratesSixWordPassphraseAndUpdatesUi(view);
    }

    @Test
    public void testSecuritySetupSlideLayoutGeneratePassphrase() {
        View view = LayoutInflater.from(_themedContext).inflate(R.layout.fragment_security_setup_slide, null, false);
        assertGeneratesSixWordPassphraseAndUpdatesUi(view);
    }

    private void assertGeneratesSixWordPassphraseAndUpdatesUi(View view) {
        EditText textPassword = view.findViewById(R.id.text_password);
        EditText textPasswordConfirm = view.findViewById(R.id.text_password_confirm);
        ProgressBar barPasswordStrength = view.findViewById(R.id.progressBar);
        TextView textPasswordStrength = view.findViewById(R.id.text_password_strength);
        TextInputLayout textPasswordWrapper = view.findViewById(R.id.text_password_wrapper);
        CheckBox visibilityCheckBox = view.findViewById(R.id.check_toggle_visibility);
        View generateButton = view.findViewById(R.id.button_generate_passphrase);
        TextView noticeView = view.findViewById(R.id.text_passphrase_notice);

        assertNotNull(generateButton);
        assertNotNull(noticeView);
        assertEquals(View.GONE, noticeView.getVisibility());
        assertFalse(visibilityCheckBox.isChecked());

        visibilityCheckBox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                textPassword.setTransformationMethod(null);
                textPasswordConfirm.setTransformationMethod(null);
            } else {
                textPassword.setTransformationMethod(new PasswordTransformationMethod());
                textPasswordConfirm.setTransformationMethod(new PasswordTransformationMethod());
            }
        });

        PasswordStrengthHelper passStrength = new PasswordStrengthHelper(
                textPassword, barPasswordStrength, textPasswordStrength, textPasswordWrapper);
        textPassword.addTextChangedListener(new SimpleTextWatcher(text -> passStrength.measure(_themedContext)));

        PassphraseFieldHelper.attach(
                _themedContext,
                generateButton,
                textPassword,
                textPasswordConfirm,
                visibilityCheckBox,
                noticeView
        );

        generateButton.performClick();

        String generated = textPassword.getText().toString();
        assertFalse(generated.isEmpty());
        assertEquals(6, generated.split("-").length);
        assertEquals(generated, textPasswordConfirm.getText().toString());
        assertTrue(visibilityCheckBox.isChecked());
        assertNull(textPassword.getTransformationMethod());
        assertNull(textPasswordConfirm.getTransformationMethod());
        assertEquals(View.VISIBLE, noticeView.getVisibility());
        assertTrue(barPasswordStrength.getProgress() > 0);
        assertFalse(textPasswordStrength.getText().toString().isEmpty());
    }
}
