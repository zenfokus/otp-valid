package com.beemdevelopment.aegis.ui.dialogs;

import android.content.Context;
import android.content.DialogInterface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.beemdevelopment.aegis.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/**
 * OTP Valid: a bottom sheet for short inputs and settings: title, optional text, a few
 * fields and one main button over the full width. Used instead of pop-up dialogs, which
 * are kept for confirmations, warnings and errors.
 */
public class FormSheet {
    private final BottomSheetDialog _dialog;
    private final View _view;
    private final TextView _title;
    private final TextView _message;
    private final ViewGroup _content;
    private final Button _primary;
    private final Button _secondary;
    private boolean _showKeyboard;

    public FormSheet(@NonNull Context context) {
        _dialog = new BottomSheetDialog(context, R.style.ThemeOverlay_Aegis_OptionsSheet);
        _view = LayoutInflater.from(_dialog.getContext()).inflate(R.layout.dialog_form_sheet, null);
        _title = SheetChrome.setContent(_dialog, _view, null);
        _message = _view.findViewById(R.id.form_message);
        _content = _view.findViewById(R.id.form_content);
        _primary = _view.findViewById(R.id.form_primary);
        _secondary = _view.findViewById(R.id.form_secondary);
        _primary.setVisibility(View.GONE);
        ViewCompat.setOnApplyWindowInsetsListener(_view, (v, insets) -> {
            int ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            int nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), Math.max(0, ime - nav));
            return insets;
        });
    }

    /**
     * The themed context of the sheet, to inflate the fields with.
     */
    public Context getContext() {
        return _dialog.getContext();
    }

    public View inflate(@LayoutRes int layoutId) {
        View view = LayoutInflater.from(getContext()).inflate(layoutId, _content, false);
        setContent(view);
        return view;
    }

    public FormSheet setContent(@NonNull View view) {
        _content.removeAllViews();
        // the fields bring their own dialog padding, the sheet already has its own
        view.setPadding(0, 0, 0, view.getPaddingBottom());
        _content.addView(view);
        return this;
    }

    public FormSheet setTitle(@StringRes int titleId) {
        return setTitle(getContext().getString(titleId));
    }

    public FormSheet setTitle(CharSequence title) {
        SheetChrome.setTitle(_title, title);
        return this;
    }

    public FormSheet setMessage(@StringRes int messageId) {
        if (messageId != 0) {
            setMessage(getContext().getString(messageId));
        }
        return this;
    }

    public FormSheet setMessage(@Nullable CharSequence message) {
        _message.setText(message);
        _message.setVisibility(message == null ? View.GONE : View.VISIBLE);
        return this;
    }

    /**
     * Sets the main button. The action decides itself whether to dismiss the sheet.
     */
    public FormSheet setPrimary(@StringRes int labelId, @NonNull Runnable action) {
        _primary.setText(labelId);
        _primary.setVisibility(View.VISIBLE);
        _primary.setOnClickListener(v -> action.run());
        return this;
    }

    public FormSheet setSecondary(@StringRes int labelId, @NonNull Runnable action) {
        _secondary.setText(labelId);
        _secondary.setVisibility(View.VISIBLE);
        _secondary.setOnClickListener(v -> action.run());
        return this;
    }

    public Button getPrimaryButton() {
        return _primary;
    }

    public Button getSecondaryButton() {
        return _secondary;
    }

    public FormSheet setOnCancel(@Nullable DialogInterface.OnCancelListener listener) {
        _dialog.setOnCancelListener(listener);
        return this;
    }

    public FormSheet setOnDismiss(@Nullable DialogInterface.OnDismissListener listener) {
        _dialog.setOnDismissListener(listener);
        return this;
    }

    public FormSheet setCancelable(boolean cancelable) {
        _dialog.setCancelable(cancelable);
        return this;
    }

    /**
     * Opens the keyboard right away, for sheets whose only purpose is typing.
     */
    public FormSheet showKeyboard(@NonNull View field) {
        _showKeyboard = true;
        field.requestFocus();
        return this;
    }

    public void show() {
        if (_dialog.getWindow() != null) {
            _dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | (_showKeyboard ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    : WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN));
        }
        _dialog.setOnShowListener(d -> {
            FrameLayout sheet = _dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
                behavior.setSkipCollapsed(true);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        });
        Dialogs.showSecureDialog(_dialog);
    }

    /**
     * Shows a list of options that can each be switched on or off, saved with one button.
     * With requireOne set, saving needs at least one option switched on.
     */
    public static void showMultiChoice(@NonNull Context context, @StringRes int titleId, @NonNull CharSequence[] items,
                                       @NonNull boolean[] checked, boolean requireOne, @NonNull OnMultiChoiceListener listener) {
        FormSheet sheet = new FormSheet(context).setTitle(titleId);
        LinearLayout container = new LinearLayout(sheet.getContext());
        container.setOrientation(LinearLayout.VERTICAL);
        ViewGroup rows = SheetViews.addCard(container);
        sheet.setPrimary(R.string.save, () -> {
            listener.onChoices(checked);
            sheet.dismiss();
        });
        Button save = sheet.getPrimaryButton();
        Runnable updateSave = () -> {
            boolean any = false;
            for (boolean b : checked) {
                any |= b;
            }
            save.setEnabled(!requireOne || any);
        };

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            View row = SheetViews.addRow(rows, 0, items[i], null, SheetViews.END_CHECK, false);
            View check = row.findViewById(R.id.sheet_row_end);
            Runnable apply = () -> {
                check.setVisibility(checked[index] ? View.VISIBLE : View.INVISIBLE);
                row.setSelected(checked[index]);
            };
            apply.run();
            row.setOnClickListener(v -> {
                checked[index] = !checked[index];
                apply.run();
                updateSave.run();
            });
        }

        updateSave.run();
        sheet.setContent(container).show();
    }

    public interface OnMultiChoiceListener {
        void onChoices(boolean[] checked);
    }

    public void dismiss() {
        _dialog.dismiss();
    }

    public void cancel() {
        _dialog.cancel();
    }
}
