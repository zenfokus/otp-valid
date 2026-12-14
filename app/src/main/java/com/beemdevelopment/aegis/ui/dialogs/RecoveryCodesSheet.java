package com.beemdevelopment.aegis.ui.dialogs;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Paint;
import android.os.Build;
import android.os.PersistableBundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.vault.RecoveryCode;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Collections;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * OTP Valid: shows the recovery codes of an account. The codes are hidden until tapped, each
 * one can be copied and marked as used, and a warning appears when only a few are left.
 */
public class RecoveryCodesSheet {
    /** From this number of unused codes on, the sheet suggests generating new ones. */
    public static final int LOW_THRESHOLD = 2;
    private static final String MASK = "•••• ••••";

    private final Activity _activity;
    private final VaultEntry _entry;
    private final Listener _listener;
    private final Set<RecoveryCode> _revealed = Collections.newSetFromMap(new IdentityHashMap<>());

    private BottomSheetDialog _dialog;
    private TextView _count;
    private View _warning;
    private TextView _warningText;
    private Button _reveal;
    private ViewGroup _cards;

    private RecoveryCodesSheet(Activity activity, VaultEntry entry, Listener listener) {
        _activity = activity;
        _entry = entry;
        _listener = listener;
    }

    public static void show(@NonNull Activity activity, @NonNull VaultEntry entry, @NonNull Listener listener) {
        new RecoveryCodesSheet(activity, entry, listener).show();
    }

    /**
     * Reports whether the account has so few unused codes left that new ones should be made.
     */
    public static boolean isLow(@NonNull VaultEntry entry) {
        return entry.hasRecoveryCodes() && entry.getUnusedRecoveryCodeCount() <= LOW_THRESHOLD;
    }

    private void show() {
        _dialog = new BottomSheetDialog(_activity, R.style.ThemeOverlay_Aegis_OptionsSheet);
        View view = LayoutInflater.from(_dialog.getContext()).inflate(R.layout.dialog_recovery_codes, null);
        String title = _entry.getIssuer().isEmpty() ? _entry.getName() : _entry.getIssuer();
        SheetChrome.setContent(_dialog, view, _activity.getString(R.string.recovery_codes)
                + (title.isEmpty() ? "" : " · " + title));

        _count = view.findViewById(R.id.recovery_codes_count);
        _warning = view.findViewById(R.id.recovery_codes_warning);
        _warningText = view.findViewById(R.id.recovery_codes_warning_text);
        _reveal = view.findViewById(R.id.recovery_codes_reveal);
        _cards = view.findViewById(R.id.recovery_codes_cards);

        _reveal.setOnClickListener(v -> {
            List<RecoveryCode> codes = _entry.getRecoveryCodes();
            if (_revealed.size() == codes.size()) {
                _revealed.clear();
            } else {
                _revealed.addAll(codes);
            }
            update();
        });

        update();
        Dialogs.showSecureDialog(_dialog);
    }

    private void update() {
        List<RecoveryCode> codes = _entry.getRecoveryCodes();
        int unused = _entry.getUnusedRecoveryCodeCount();
        _count.setText(_activity.getString(R.string.recovery_codes_remaining, unused, codes.size()));

        if (unused == 0) {
            _warningText.setText(R.string.recovery_codes_none_left);
            _warning.setVisibility(View.VISIBLE);
        } else if (isLow(_entry)) {
            _warningText.setText(R.string.recovery_codes_low);
            _warning.setVisibility(View.VISIBLE);
        } else {
            _warning.setVisibility(View.GONE);
        }

        _reveal.setText(!codes.isEmpty() && _revealed.size() == codes.size()
                ? R.string.recovery_codes_conceal : R.string.recovery_codes_reveal);

        _cards.removeAllViews();
        ViewGroup rows = SheetViews.addCard(_cards);
        LayoutInflater inflater = LayoutInflater.from(rows.getContext());
        for (int i = 0; i < codes.size(); i++) {
            if (i > 0) {
                View divider = new View(rows.getContext());
                divider.setBackgroundColor(MaterialColors.getColor(rows, R.attr.sheetDividerColor));
                ViewGroup.MarginLayoutParams params = new ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
                params.setMarginStart((int) (16 * _activity.getResources().getDisplayMetrics().density));
                rows.addView(divider, params);
            }
            rows.addView(createRow(inflater, rows, codes.get(i)));
        }
    }

    private View createRow(LayoutInflater inflater, ViewGroup parent, RecoveryCode code) {
        View row = inflater.inflate(R.layout.item_recovery_code, parent, false);
        CheckBox used = row.findViewById(R.id.recovery_code_used);
        TextView text = row.findViewById(R.id.recovery_code_text);
        TextView usedAt = row.findViewById(R.id.recovery_code_used_at);
        View area = row.findViewById(R.id.recovery_code_area);
        View copy = row.findViewById(R.id.recovery_code_copy);

        boolean revealed = _revealed.contains(code);
        text.setText(revealed ? code.getCode() : MASK);
        area.setContentDescription(revealed ? code.getCode() : _activity.getString(R.string.recovery_code_hidden));
        area.setOnClickListener(v -> {
            if (!_revealed.remove(code)) {
                _revealed.add(code);
            }
            update();
        });

        if (code.isUsed()) {
            text.setPaintFlags(text.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            text.setAlpha(0.5f);
            usedAt.setText(code.getUsedAt() > 0
                    ? _activity.getString(R.string.recovery_code_used_on,
                            DateFormat.getDateFormat(_activity).format(new Date(code.getUsedAt() * 1000)))
                    : _activity.getString(R.string.recovery_code_used));
            usedAt.setVisibility(View.VISIBLE);
        }

        used.setChecked(code.isUsed());
        used.setContentDescription(_activity.getString(R.string.recovery_code_used));
        used.setOnCheckedChangeListener((b, checked) -> setUsed(code, checked));

        copy.setOnClickListener(v -> {
            copyToClipboard(code.getCode());
            Toast.makeText(_activity, R.string.recovery_code_copied, Toast.LENGTH_SHORT).show();
            if (!code.isUsed()) {
                askMarkUsed(code);
            }
        });
        return row;
    }

    private void askMarkUsed(RecoveryCode code) {
        Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(_activity)
                .setTitle(R.string.recovery_code_mark_used_title)
                .setMessage(R.string.recovery_code_mark_used_message)
                .setPositiveButton(R.string.recovery_code_mark_used, (d, which) -> setUsed(code, true))
                .setNegativeButton(R.string.recovery_code_not_now, null)
                .create());
    }

    private void setUsed(RecoveryCode code, boolean used) {
        if (code.isUsed() == used) {
            return;
        }
        code.setUsed(used, System.currentTimeMillis() / 1000);
        _listener.onRecoveryCodesChanged(_entry);
        // let the check box finish its animation before the rows are rebuilt
        _cards.post(this::update);
    }

    @SuppressLint("InlinedApi")
    private void copyToClipboard(String text) {
        ClipboardManager clipboard = (ClipboardManager) _activity.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText("text/plain", text);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        clipboard.setPrimaryClip(clip);
    }

    public interface Listener {
        /**
         * Called after a code was marked as used or unused, so that the vault can be saved.
         */
        void onRecoveryCodesChanged(VaultEntry entry);
    }
}
