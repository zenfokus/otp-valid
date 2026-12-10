package com.beemdevelopment.aegis.ui.dialogs;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.otp.HotpInfo;
import com.beemdevelopment.aegis.otp.OtpInfo;
import com.beemdevelopment.aegis.otp.OtpInfoException;
import com.beemdevelopment.aegis.otp.SteamInfo;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.otp.YandexInfo;
import com.beemdevelopment.aegis.ui.glide.GlideHelper;
import com.beemdevelopment.aegis.ui.views.EntryHolder;
import com.beemdevelopment.aegis.ui.views.TotpProgressBar;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.color.MaterialColors;

/**
 * OTP Valid: the sheet that opens on a long press on an account in list and grid mode.
 * It shows the current code and the actions for this account.
 */
public class EntrySheet {
    private static final int COPY_DONE_MILLIS = 1400;
    private static final int UPDATE_INTERVAL_MILLIS = 500;

    private final Activity _activity;
    private final VaultEntry _entry;
    private final String _folderName;
    private final Preferences _prefs;
    private final Listener _listener;
    private final Handler _handler = new Handler(Looper.getMainLooper());

    private BottomSheetDialog _dialog;
    private TextView _code;
    private TextView _nextCode;
    private View _codes;
    private float _codeTextSize;
    private float _nextTextSize;
    private TotpProgressBar _progress;
    private ImageView _copyDone;
    private ImageView _refresh;

    private EntrySheet(Activity activity, VaultEntry entry, String folderName, Preferences prefs, Listener listener) {
        _activity = activity;
        _entry = entry;
        _folderName = folderName;
        _prefs = prefs;
        _listener = listener;
    }

    public static void show(@NonNull Activity activity, @NonNull VaultEntry entry, @NonNull String folderName,
                            @NonNull Preferences prefs, @NonNull Listener listener) {
        new EntrySheet(activity, entry, folderName, prefs, listener).show();
    }

    private void show() {
        _dialog = new BottomSheetDialog(_activity, R.style.ThemeOverlay_Aegis_EntrySheet);
        View view = LayoutInflater.from(_dialog.getContext()).inflate(R.layout.dialog_entry_sheet, null);
        _dialog.setContentView(view);

        ImageView icon = view.findViewById(R.id.sheet_icon);
        GlideHelper.loadEntryIcon(Glide.with(_activity), _entry, icon);

        TextView issuer = view.findViewById(R.id.sheet_issuer);
        TextView name = view.findViewById(R.id.sheet_account_name);
        if (_entry.getIssuer().isEmpty()) {
            issuer.setText(_entry.getName());
            name.setVisibility(View.GONE);
        } else {
            issuer.setText(_entry.getIssuer());
            name.setText(_entry.getName());
            name.setVisibility(_entry.getName().isEmpty() ? View.GONE : View.VISIBLE);
        }

        _code = view.findViewById(R.id.sheet_code);
        _nextCode = view.findViewById(R.id.sheet_next_code);
        _codes = view.findViewById(R.id.sheet_codes);
        _codeTextSize = _code.getTextSize();
        _nextTextSize = _nextCode.getTextSize();
        _codes.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) {
                v.post(this::fitCodes);
            }
        });
        _progress = view.findViewById(R.id.sheet_progress);
        _copyDone = view.findViewById(R.id.sheet_copy_done);
        _refresh = view.findViewById(R.id.sheet_refresh);

        OtpInfo info = _entry.getInfo();
        if (info instanceof TotpInfo) {
            _progress.setProgressTintList(ColorStateList.valueOf(MaterialColors.getColor(_progress, R.attr.colorProgressbar)));
            _progress.setPeriod(((TotpInfo) info).getPeriod());
            _progress.start();
        } else {
            _progress.setVisibility(View.GONE);
            _nextCode.setVisibility(View.GONE);
        }

        if (info instanceof HotpInfo) {
            _refresh.setVisibility(View.VISIBLE);
            _refresh.setOnClickListener(v -> {
                try {
                    ((HotpInfo) info).incrementCounter();
                } catch (OtpInfoException e) {
                    throw new RuntimeException(e);
                }
                _listener.onCounterIncrement(_entry);
                updateCodes();
            });
        }

        view.findViewById(R.id.sheet_code_area).setOnClickListener(v -> {
            _listener.onCopy(_entry);
            performHaptic(v, Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? HapticFeedbackConstants.CONFIRM
                    : HapticFeedbackConstants.VIRTUAL_KEY);
            showCopyDone();
        });

        view.findViewById(R.id.sheet_share_qr).setOnClickListener(v -> {
            _dialog.dismiss();
            _listener.onShareQr(_entry);
        });

        // Quick actions
        setupTile(view.findViewById(R.id.sheet_tile_copy), R.drawable.ic_outline_content_copy_24, R.string.copy, () -> _listener.onCopy(_entry));
        setupTile(view.findViewById(R.id.sheet_tile_pin), R.drawable.ic_otp_pin,
                _entry.isFavorite() ? R.string.sheet_unpin : R.string.sheet_pin, () -> _listener.onTogglePin(_entry));
        setupTile(view.findViewById(R.id.sheet_tile_edit), R.drawable.ic_outline_edit_24, R.string.edit, () -> _listener.onEdit(_entry));

        // Rows: folder and selection, then deleting in a card of its own
        ViewGroup cards = view.findViewById(R.id.sheet_cards);
        ViewGroup rows = SheetViews.addCard(cards);
        addRow(rows, R.drawable.ic_outline_folder_24, R.string.group, _folderName, SheetViews.END_CHEVRON, false, () -> _listener.onMoveToFolder(_entry));
        addRow(rows, R.drawable.ic_outline_check_24, R.string.sheet_select, null, SheetViews.END_NONE, false, () -> _listener.onSelect(_entry));
        addRow(SheetViews.addCard(cards), R.drawable.ic_outline_delete_24, R.string.action_delete, null, SheetViews.END_NONE, true, () -> _listener.onDelete(_entry));

        _dialog.setOnShowListener(d -> {
            FrameLayout sheet = _dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
                behavior.setSkipCollapsed(true);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
            performHaptic(view, HapticFeedbackConstants.LONG_PRESS);
        });
        _dialog.setOnDismissListener(d -> {
            _handler.removeCallbacksAndMessages(null);
            _progress.stop();
        });

        updateCodes();
        Dialogs.showSecureDialog(_dialog);
    }

    private void setupTile(View tile, @DrawableRes int iconId, @StringRes int labelId, Runnable action) {
        ((ImageView) tile.findViewById(R.id.sheet_tile_icon)).setImageResource(iconId);
        ((TextView) tile.findViewById(R.id.sheet_tile_label)).setText(labelId);
        tile.setContentDescription(_activity.getString(labelId));
        tile.setOnClickListener(v -> {
            _dialog.dismiss();
            action.run();
        });
    }

    private void addRow(ViewGroup rows, @DrawableRes int iconId, @StringRes int labelId, String value, int end, boolean destructive, Runnable action) {
        View row = SheetViews.addRow(rows, iconId, _activity.getString(labelId), value, end, destructive, true);
        row.setOnClickListener(v -> {
            _dialog.dismiss();
            action.run();
        });
    }

    private void updateCodes() {
        _handler.removeCallbacksAndMessages(null);

        String code = getOtp(0);
        if (!code.contentEquals(_code.getText())) {
            boolean rotated = _code.getText().length() > 0;
            _code.setText(code);
            if (rotated) {
                // A short crossfade when a new period begins
                _code.setAlpha(0.3f);
                _code.animate().alpha(1f).setDuration(220).start();
            }
        }

        OtpInfo info = _entry.getInfo();
        if (info instanceof TotpInfo) {
            TotpInfo totp = (TotpInfo) info;
            // OTP Valid: the next code is always shown to the right of the current one
            String nextCode = getOtp(1);
            if (!nextCode.contentEquals(_nextCode.getText())) {
                boolean rotated = _nextCode.getText().length() > 0;
                _nextCode.setText(nextCode);
                _nextCode.setContentDescription(_activity.getString(R.string.next_code_label, nextCode));
                if (rotated) {
                    _nextCode.setAlpha(0.3f);
                    _nextCode.animate().alpha(1f).setDuration(220).start();
                }
                _codes.post(this::fitCodes);
            }

            _handler.postDelayed(this::updateCodes, UPDATE_INTERVAL_MILLIS);
        }
    }

    /**
     * OTP Valid: makes the code and the next code smaller when they don't fit on one line,
     * for example with 8 digits on a narrow display.
     */
    private void fitCodes() {
        int available = _codes.getWidth();
        if (available <= 0) {
            return;
        }

        float codeSize = _codeTextSize;
        float nextSize = _nextTextSize;
        float minNextSize = _nextTextSize * 0.8f;
        for (int i = 0; i < 16; i++) {
            _code.setTextSize(TypedValue.COMPLEX_UNIT_PX, codeSize);
            _nextCode.setTextSize(TypedValue.COMPLEX_UNIT_PX, nextSize);
            if (getCodesWidth() <= available) {
                return;
            }
            codeSize *= 0.94f;
            nextSize = Math.max(minNextSize, nextSize * 0.97f);
        }
    }

    private float getCodesWidth() {
        float width = _code.getPaint().measureText(_code.getText().toString());
        if (_nextCode.getVisibility() == View.VISIBLE) {
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) _nextCode.getLayoutParams();
            width += params.getMarginStart()
                    + _nextCode.getCompoundPaddingLeft()
                    + _nextCode.getCompoundPaddingRight()
                    + _nextCode.getPaint().measureText(_nextCode.getText().toString());
        }
        return width;
    }

    private String getOtp(int offset) {
        OtpInfo info = _entry.getInfo();
        try {
            String otp;
            if (info instanceof TotpInfo) {
                TotpInfo totp = (TotpInfo) info;
                otp = totp.getOtp((System.currentTimeMillis() / 1000) + ((long) offset * totp.getPeriod()));
            } else {
                otp = info.getOtp();
            }

            if (!(info instanceof SteamInfo || info instanceof YandexInfo)) {
                otp = EntryHolder.formatCode(otp, _prefs.getCodeGroupSize());
            }
            return otp;
        } catch (OtpInfoException e) {
            return _activity.getString(R.string.error_all_caps);
        }
    }

    private void showCopyDone() {
        _copyDone.setVisibility(View.VISIBLE);
        _progress.setAlpha(0f);
        _refresh.setAlpha(0f);
        _code.postDelayed(() -> {
            _copyDone.setVisibility(View.GONE);
            _progress.setAlpha(1f);
            _refresh.setAlpha(1f);
        }, COPY_DONE_MILLIS);
    }

    private void performHaptic(View view, int feedback) {
        if (_prefs.isHapticFeedbackEnabled()) {
            view.performHapticFeedback(feedback);
        }
    }

    public interface Listener {
        void onCopy(VaultEntry entry);
        void onTogglePin(VaultEntry entry);
        void onEdit(VaultEntry entry);
        void onMoveToFolder(VaultEntry entry);
        void onShareQr(VaultEntry entry);
        void onSelect(VaultEntry entry);
        void onDelete(VaultEntry entry);
        void onCounterIncrement(VaultEntry entry);
    }
}
