package com.beemdevelopment.aegis.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Paint;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.ClipboardHelper;
import com.beemdevelopment.aegis.otp.OtpInfo;
import com.beemdevelopment.aegis.otp.OtpInfoException;
import com.beemdevelopment.aegis.otp.SteamInfo;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.otp.YandexInfo;
import com.beemdevelopment.aegis.ui.views.EntryHolder;
import com.beemdevelopment.aegis.ui.views.TotpProgressBar;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.google.android.material.color.MaterialColors;

import java.util.UUID;

/**
 * OTP Valid: shows one code in digits as large as the screen allows, to type it in on a
 * computer, a TV or a console. Tapping copies the code, back closes the view. The screen stays
 * on while it is open. In Secret Mode the code starts hidden and a first tap reveals it.
 */
public class BigCodeActivity extends AegisActivity {
    private static final String EXTRA_ENTRY_UUID = "entryUUID";
    private static final String STATE_HIDDEN = "hidden";
    private static final int UPDATE_INTERVAL_MILLIS = 250;
    private static final int EXPIRING_MILLIS = 7000;
    private static final int ROTATE_MILLIS = 250;
    // Below this content height (landscape on phones) the next code and account name are left out
    private static final int COMPACT_HEIGHT_DP = 460;

    private final Handler _handler = new Handler(Looper.getMainLooper());
    private final Runnable _hideRunnable = this::hide;
    private final Runnable _loopRunnable = () -> updateCodes(true);

    private VaultEntry _entry;
    private boolean _hidden;

    private ViewGroup _content;
    private TextView _name;
    private TextView _code;
    private TextView _hint;
    private View _timer;
    private TotpProgressBar _progress;
    private TextView _seconds;
    private TextView _nextLabel;
    private TextView _nextCode;

    public static Intent createIntent(Context context, VaultEntry entry) {
        Intent intent = new Intent(context, BigCodeActivity.class);
        intent.putExtra(EXTRA_ENTRY_UUID, entry.getUUID());
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (abortIfOrphan(savedInstanceState)) {
            return;
        }

        UUID uuid = (UUID) getIntent().getSerializableExtra(EXTRA_ENTRY_UUID);
        if (uuid == null || !_vaultManager.isVaultLoaded()
                || (_entry = _vaultManager.getVault().getEntryByUUID(uuid)) == null) {
            finish();
            return;
        }

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_big_code);

        View root = findViewById(R.id.big_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        root.setOnClickListener(this::onTap);
        findViewById(R.id.big_close).setOnClickListener(v -> finish());

        _content = findViewById(R.id.big_content);
        _name = findViewById(R.id.big_account_name);
        _code = findViewById(R.id.big_code);
        _hint = findViewById(R.id.big_hint);
        _timer = findViewById(R.id.big_timer);
        _progress = findViewById(R.id.big_progress);
        _seconds = findViewById(R.id.big_seconds);
        _nextLabel = findViewById(R.id.big_next_label);
        _nextCode = findViewById(R.id.big_next_code);

        TextView issuer = findViewById(R.id.big_issuer);
        if (_entry.getIssuer().isEmpty()) {
            issuer.setText(_entry.getName());
            _name.setText("");
        } else {
            issuer.setText(_entry.getIssuer());
            _name.setText(_entry.getName());
        }

        OtpInfo info = _entry.getInfo();
        if (info instanceof TotpInfo) {
            _progress.setProgressTintList(ColorStateList.valueOf(MaterialColors.getColor(_progress, R.attr.colorProgressbar)));
            _progress.setPeriod(((TotpInfo) info).getPeriod());
        } else {
            _timer.setVisibility(View.GONE);
        }

        _hidden = savedInstanceState != null
                ? savedInstanceState.getBoolean(STATE_HIDDEN)
                : _prefs.isTapToRevealEnabled();

        _content.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) {
                v.post(this::fitCode);
            }
        });

        updateCodes(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (_entry == null) {
            return;
        }
        if (_entry.getInfo() instanceof TotpInfo) {
            _progress.start();
        }
        updateCodes(false);
        if (!_hidden && _prefs.isTapToRevealEnabled()) {
            scheduleHide();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        _handler.removeCallbacksAndMessages(null);
        if (_progress != null) {
            _progress.stop();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_HIDDEN, _hidden);
    }

    private void onTap(View view) {
        if (_hidden) {
            _hidden = false;
            updateCodes(false);
            fitCode();
            scheduleHide();
            return;
        }

        String otp = getOtp(0, false);
        if (otp == null) {
            return;
        }
        ClipboardHelper.copySensitive(this, otp);

        if (_prefs.isHapticFeedbackEnabled()) {
            view.performHapticFeedback(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? HapticFeedbackConstants.CONFIRM
                    : HapticFeedbackConstants.VIRTUAL_KEY);
        }
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
    }

    /**
     * In Secret Mode a revealed code hides again after the tap to reveal timeout.
     */
    private void scheduleHide() {
        _handler.removeCallbacks(_hideRunnable);
        _handler.postDelayed(_hideRunnable, _prefs.getTapToRevealTime() * 1000L);
    }

    private void hide() {
        _hidden = true;
        updateCodes(false);
        fitCode();
    }

    private void updateCodes(boolean fromLoop) {
        _handler.removeCallbacks(_loopRunnable);

        String code = getDisplayCode(0);
        CharSequence oldCode = _code.getText();
        if (!code.contentEquals(oldCode)) {
            boolean lengthChanged = oldCode.length() != code.length();
            _code.setText(code);
            _code.setContentDescription(_hidden ? getString(R.string.big_code_hidden) : getOtp(0, false));
            if (fromLoop && oldCode.length() > 0) {
                animateRotation();
            }
            if (lengthChanged) {
                _content.post(this::fitCode);
            }
        }
        _hint.setText(_hidden ? R.string.big_code_tap_to_reveal : R.string.big_code_tap_to_copy);

        OtpInfo info = _entry.getInfo();
        if (info instanceof TotpInfo) {
            TotpInfo totp = (TotpInfo) info;
            long tillRotation = totp.getMillisTillNextRotation();
            int seconds = (int) ((tillRotation + 999) / 1000);
            _seconds.setText(getString(R.string.big_code_seconds, seconds));

            boolean expiring = _prefs.getShowExpirationState()
                    && tillRotation <= EXPIRING_MILLIS
                    && totp.getPeriod() * 1000L > EXPIRING_MILLIS;
            _code.setTextColor(MaterialColors.getColor(_code, _hidden ? R.attr.colorCodeHidden
                    : expiring ? R.attr.colorCodeExpiring : R.attr.colorCode));

            String nextCode = getDisplayCode(1);
            if (!nextCode.contentEquals(_nextCode.getText())) {
                _nextCode.setText(nextCode);
                _nextCode.setContentDescription(_hidden ? getString(R.string.big_code_hidden)
                        : getString(R.string.next_code_label, nextCode));
            }

            _handler.postDelayed(_loopRunnable, Math.min(UPDATE_INTERVAL_MILLIS, tillRotation + 15));
        } else {
            _code.setTextColor(MaterialColors.getColor(_code, _hidden ? R.attr.colorCodeHidden : R.attr.colorCode));
        }
    }

    /**
     * A new code slides in from below with a short fade.
     */
    private void animateRotation() {
        float shift = 12 * getResources().getDisplayMetrics().density;
        _code.animate().cancel();
        _code.setAlpha(0f);
        _code.setTranslationY(shift);
        _code.animate().alpha(1f).translationY(0f).setDuration(ROTATE_MILLIS).start();
    }

    /**
     * Makes the code as large as the free space allows. On a short screen (landscape) the account
     * name and the next code are left out, so the code itself can be bigger.
     */
    private void fitCode() {
        int width = _content.getWidth() - _content.getPaddingLeft() - _content.getPaddingRight();
        int height = _content.getHeight() - _content.getPaddingTop() - _content.getPaddingBottom();
        if (width <= 0 || height <= 0 || _code.getText().length() == 0) {
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        boolean compact = height < COMPACT_HEIGHT_DP * density;
        boolean showNext = !compact && _entry.getInfo() instanceof TotpInfo;
        _nextLabel.setVisibility(showNext ? View.VISIBLE : View.GONE);
        _nextCode.setVisibility(showNext ? View.VISIBLE : View.GONE);
        _name.setVisibility(compact || _name.getText().length() == 0 ? View.GONE : View.VISIBLE);

        // Height left for the code once everything else in the column has its place
        int others = 0;
        for (int i = 0; i < _content.getChildCount(); i++) {
            View child = _content.getChildAt(i);
            if (child == _code || child.getVisibility() == View.GONE) {
                continue;
            }
            child.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
            others += child.getMeasuredHeight() + params.topMargin + params.bottomMargin;
        }
        ViewGroup.MarginLayoutParams codeParams = (ViewGroup.MarginLayoutParams) _code.getLayoutParams();
        float heightLeft = height - others - codeParams.topMargin - codeParams.bottomMargin;

        // Measure at a reference size, then scale to the space available
        final float ref = 100f;
        Paint paint = new Paint(_code.getPaint());
        paint.setTextSize(ref);
        float textWidth = paint.measureText(_code.getText().toString());
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float lineHeight = metrics.descent - metrics.ascent;

        float size = Math.min(ref * width * 0.95f / textWidth, ref * heightLeft / lineHeight);
        size = Math.max(size, 24 * density);
        _code.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
    }

    /**
     * The code as shown: grouped with a clear gap, or as stars in Secret Mode.
     */
    private String getDisplayCode(int offset) {
        String otp = getOtp(offset, true);
        if (otp == null) {
            return getString(R.string.error_all_caps);
        }
        return _hidden ? EntryHolder.getHiddenCode(otp) : otp;
    }

    private String getOtp(int offset, boolean grouped) {
        OtpInfo info = _entry.getInfo();
        try {
            String otp;
            if (info instanceof TotpInfo) {
                TotpInfo totp = (TotpInfo) info;
                otp = totp.getOtp((System.currentTimeMillis() / 1000) + ((long) offset * totp.getPeriod()));
            } else {
                otp = info.getOtp();
            }

            if (grouped && !(info instanceof SteamInfo || info instanceof YandexInfo)) {
                otp = formatBigCode(otp);
            }
            return otp;
        } catch (OtpInfoException e) {
            return null;
        }
    }

    /**
     * Splits the code into two halves where that works (6 digits: "482 913", 8 digits:
     * "4829 1302"), otherwise into groups of three. This does not follow the grouping setting of
     * the list, as large digits are easiest to read in two blocks.
     */
    static String formatBigCode(String code) {
        int length = code.length();
        int groupSize = length % 2 == 0 && length <= 8 ? length / 2 : 3;
        if (groupSize < 2) {
            return code;
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) {
            if (i != 0 && i % groupSize == 0) {
                sb.append(' ');
            }
            sb.append(code.charAt(i));
        }
        return sb.toString();
    }
}
