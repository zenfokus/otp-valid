package com.beemdevelopment.aegis.ui.dialogs;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.EntrySearch;
import com.beemdevelopment.aegis.helpers.SearchHistory;
import com.beemdevelopment.aegis.otp.OtpInfo;
import com.beemdevelopment.aegis.otp.OtpInfoException;
import com.beemdevelopment.aegis.otp.SteamInfo;
import com.beemdevelopment.aegis.otp.YandexInfo;
import com.beemdevelopment.aegis.ui.glide.GlideHelper;
import com.beemdevelopment.aegis.ui.views.EntryHolder;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultGroup;
import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * OTP Valid: the search as a bottom sheet. Without text it lists the accounts last opened
 * from the search. The keyboard only opens once the search field is tapped.
 */
public class SearchSheet {
    private static final long REFRESH_MILLIS = 1000;
    private static final int HIDDEN_CHAR = '●';

    private final Activity _activity;
    private final Preferences _prefs;
    private final Collection<VaultEntry> _entries;
    private final Collection<VaultGroup> _groups;
    private final Listener _listener;
    private final Handler _handler = new Handler(Looper.getMainLooper());
    private final List<Row> _rows = new ArrayList<>();

    private BottomSheetDialog _dialog;
    private EditText _field;
    private View _clear;
    private View _recentHeader;
    private ViewGroup _cards;

    private SearchSheet(Activity activity, Preferences prefs, Collection<VaultEntry> entries,
                        Collection<VaultGroup> groups, Listener listener) {
        _activity = activity;
        _prefs = prefs;
        _entries = entries;
        _groups = groups;
        _listener = listener;
    }

    public static SearchSheet show(@NonNull Activity activity, @NonNull Preferences prefs,
                                   @NonNull Collection<VaultEntry> entries, @NonNull Collection<VaultGroup> groups,
                                   boolean focus, @NonNull Listener listener) {
        SearchSheet sheet = new SearchSheet(activity, prefs, entries, groups, listener);
        sheet.show(focus);
        return sheet;
    }

    public void dismiss() {
        if (_dialog != null) {
            _dialog.dismiss();
        }
    }

    private void show(boolean focus) {
        _dialog = new BottomSheetDialog(_activity, R.style.ThemeOverlay_Aegis_OptionsSheet);
        View view = LayoutInflater.from(_dialog.getContext()).inflate(R.layout.dialog_search_sheet, null);
        SheetChrome.setContent(_dialog, view, null, true);

        _field = view.findViewById(R.id.search_field);
        _clear = view.findViewById(R.id.search_clear);
        _recentHeader = view.findViewById(R.id.search_recent_header);
        _cards = view.findViewById(R.id.search_cards);

        int muted = MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurfaceVariant);
        ((ImageView) view.findViewById(R.id.search_icon)).setImageTintList(ColorStateList.valueOf(muted));
        ((ImageView) _clear).setImageTintList(ColorStateList.valueOf(muted));

        _clear.setOnClickListener(v -> _field.setText(null));
        view.findViewById(R.id.search_recent_clear).setOnClickListener(v -> {
            _prefs.setSearchHistory(new ArrayList<>());
            update();
        });
        _field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                update();
            }
        });
        _field.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard();
                return true;
            }
            return false;
        });

        // Keep the results above the keyboard
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            int ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            int nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), Math.max(ime, nav));
            return insets;
        });

        if (_dialog.getWindow() != null) {
            _dialog.getWindow().setSoftInputMode(focus
                    ? WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                    : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        }

        _dialog.setOnShowListener(d -> {
            FrameLayout sheet = _dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                ViewGroup.LayoutParams params = sheet.getLayoutParams();
                params.height = (int) (_activity.getResources().getDisplayMetrics().heightPixels * 0.9f);
                sheet.setLayoutParams(params);
                BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
                behavior.setSkipCollapsed(true);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
            if (focus) {
                _field.requestFocus();
            }
        });
        _dialog.setOnDismissListener(d -> _handler.removeCallbacksAndMessages(null));

        update();
        Dialogs.showSecureDialog(_dialog);
        scheduleRefresh();
    }

    private void update() {
        String query = _field.getText().toString();
        boolean hasQuery = !query.trim().isEmpty();
        _clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);

        List<VaultEntry> shown;
        if (hasQuery) {
            shown = EntrySearch.filter(_entries, query, _prefs.getSearchBehaviorMask(), _groups);
        } else {
            shown = resolveHistory();
        }
        _recentHeader.setVisibility(!hasQuery && !shown.isEmpty() ? View.VISIBLE : View.GONE);
        int gap = hasQuery ? _activity.getResources().getDimensionPixelSize(R.dimen.search_results_gap) : 0;
        _cards.setPadding(0, gap, 0, 0);

        _cards.removeAllViews();
        _rows.clear();
        if (shown.isEmpty()) {
            return;
        }

        LayoutInflater inflater = LayoutInflater.from(_cards.getContext());
        int cardGap = _cards.getResources().getDimensionPixelSize(R.dimen.sheet_separated_gap);
        for (VaultEntry entry : shown) {
            // every result is a card of its own
            ViewGroup rows = SheetViews.addCard(_cards);
            if (_cards.getChildCount() > 1) {
                ((ViewGroup.MarginLayoutParams) ((View) rows.getParent()).getLayoutParams()).topMargin = cardGap;
            }
            View row = inflater.inflate(R.layout.item_search_result, rows, false);
            bindRow(row, entry);
            rows.addView(row);
        }
    }

    private List<VaultEntry> resolveHistory() {
        List<VaultEntry> result = new ArrayList<>();
        for (UUID uuid : _prefs.getSearchHistory()) {
            for (VaultEntry entry : _entries) {
                if (entry.getUUID().equals(uuid)) {
                    result.add(entry);
                    break;
                }
            }
        }
        return result;
    }

    private void bindRow(View row, VaultEntry entry) {
        ImageView icon = row.findViewById(R.id.search_result_icon);
        TextView issuer = row.findViewById(R.id.search_result_issuer);
        TextView name = row.findViewById(R.id.search_result_name);
        TextView code = row.findViewById(R.id.search_result_code);

        GlideHelper.loadEntryIcon(Glide.with(_activity), entry, icon);
        boolean hasIssuer = !entry.getIssuer().isEmpty();
        issuer.setText(hasIssuer ? entry.getIssuer() : entry.getName());
        name.setText(entry.getName());
        name.setVisibility(hasIssuer && !entry.getName().isEmpty() ? View.VISIBLE : View.GONE);

        Row holder = new Row(entry, code);
        holder.refresh();
        _rows.add(holder);

        row.setOnClickListener(v -> {
            _prefs.setSearchHistory(SearchHistory.add(_prefs.getSearchHistory(), entry.getUUID()));
            hideKeyboard();
            _dialog.dismiss();
            _listener.onOpen(entry);
        });
    }

    private void scheduleRefresh() {
        _handler.postDelayed(() -> {
            for (Row row : _rows) {
                row.refresh();
            }
            scheduleRefresh();
        }, REFRESH_MILLIS);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) _activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(_field.getWindowToken(), 0);
        }
        _field.clearFocus();
    }

    private class Row {
        private final VaultEntry _entry;
        private final TextView _code;

        Row(VaultEntry entry, TextView code) {
            _entry = entry;
            _code = code;
        }

        void refresh() {
            _code.setText(getCode(_entry));
        }
    }

    @Nullable
    private String getCode(VaultEntry entry) {
        OtpInfo info = entry.getInfo();
        try {
            String otp = info.getOtp();
            if (!(info instanceof SteamInfo || info instanceof YandexInfo)) {
                otp = EntryHolder.formatCode(otp, _prefs.getCodeGroupSize());
            }
            if (_prefs.isTapToRevealEnabled()) {
                otp = otp.replaceAll("\\S", Character.toString((char) HIDDEN_CHAR));
            }
            return otp;
        } catch (OtpInfoException e) {
            return _activity.getString(R.string.error_all_caps);
        }
    }

    public interface Listener {
        void onOpen(VaultEntry entry);
    }
}
