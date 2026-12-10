package com.beemdevelopment.aegis.ui.dialogs;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.ArrayRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.beemdevelopment.aegis.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.ArrayList;
import java.util.List;

/**
 * OTP Valid: a bottom sheet that lets the user pick one option. It replaces the list dialogs
 * of the app. The options are shown in a card; extra actions and destructive actions each get
 * a card of their own below it. The sheet is closed by swiping it down or tapping outside of it.
 */
public class OptionsBottomSheet {
    private final Context _context;
    private final List<Option> _options = new ArrayList<>();
    private final List<Option> _extraOptions = new ArrayList<>();
    private final List<Option> _destructiveOptions = new ArrayList<>();
    private CharSequence _title;
    private int _selectedIndex = -1;
    private BottomSheetDialog _dialog;

    public OptionsBottomSheet(@NonNull Context context) {
        _context = context;
    }

    public OptionsBottomSheet setTitle(@Nullable CharSequence title) {
        _title = title;
        return this;
    }

    public OptionsBottomSheet setTitle(@StringRes int titleId) {
        return setTitle(_context.getString(titleId));
    }

    public OptionsBottomSheet addOption(@DrawableRes int iconId, @NonNull CharSequence label, @NonNull Runnable action) {
        _options.add(new Option(iconId, label, action));
        return this;
    }

    public OptionsBottomSheet addOption(@DrawableRes int iconId, @StringRes int labelId, @NonNull Runnable action) {
        return addOption(iconId, _context.getString(labelId), action);
    }

    /**
     * Adds an extra action (like "New folder") in a card of its own below the options.
     */
    public OptionsBottomSheet addExtraOption(@DrawableRes int iconId, @StringRes int labelId, @NonNull Runnable action) {
        _extraOptions.add(new Option(iconId, _context.getString(labelId), action));
        return this;
    }

    /**
     * Adds a destructive action in a red card of its own at the bottom of the sheet.
     */
    public OptionsBottomSheet addDestructiveOption(@DrawableRes int iconId, @StringRes int labelId, @NonNull Runnable action) {
        _destructiveOptions.add(new Option(iconId, _context.getString(labelId), action));
        return this;
    }

    /**
     * Marks the option at the given index as the current choice. It gets a check mark.
     */
    public OptionsBottomSheet setSelectedIndex(int index) {
        _selectedIndex = index;
        return this;
    }

    /**
     * Shows a sheet with a plain list of choices. The current choice gets a check mark.
     */
    public static void showSingleChoice(@NonNull Context context, @NonNull CharSequence title, @NonNull CharSequence[] items, int checkedIndex, @NonNull OnChoiceListener listener) {
        OptionsBottomSheet sheet = new OptionsBottomSheet(context).setTitle(title);
        for (int i = 0; i < items.length; i++) {
            int index = i;
            sheet.addOption(0, items[i], () -> listener.onChoice(index));
        }
        sheet.setSelectedIndex(checkedIndex).show();
    }

    public static void showSingleChoice(@NonNull Context context, @StringRes int titleId, @NonNull CharSequence[] items, int checkedIndex, @NonNull OnChoiceListener listener) {
        showSingleChoice(context, context.getString(titleId), items, checkedIndex, listener);
    }

    public static void showSingleChoice(@NonNull Context context, @StringRes int titleId, @ArrayRes int itemsId, int checkedIndex, @NonNull OnChoiceListener listener) {
        showSingleChoice(context, context.getString(titleId), context.getResources().getTextArray(itemsId), checkedIndex, listener);
    }

    public interface OnChoiceListener {
        void onChoice(int index);
    }

    public void show() {
        _dialog = new BottomSheetDialog(_context, R.style.ThemeOverlay_Aegis_OptionsSheet);
        View view = LayoutInflater.from(_dialog.getContext()).inflate(R.layout.dialog_options_sheet, null);
        _dialog.setContentView(view);

        TextView title = view.findViewById(R.id.options_title);
        if (_title == null) {
            title.setVisibility(View.GONE);
        } else {
            title.setText(_title);
        }

        ViewGroup cards = view.findViewById(R.id.options_cards);
        addCard(cards, _options, false, _selectedIndex);
        addCard(cards, _extraOptions, false, -1);
        addCard(cards, _destructiveOptions, true, -1);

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

    private void addCard(ViewGroup cards, List<Option> options, boolean destructive, int selectedIndex) {
        if (options.isEmpty()) {
            return;
        }

        boolean hasIcons = false;
        for (Option option : options) {
            hasIcons |= option.iconId != 0;
        }

        ViewGroup rows = SheetViews.addCard(cards);
        for (int i = 0; i < options.size(); i++) {
            Option option = options.get(i);
            int end = i == selectedIndex ? SheetViews.END_CHECK : SheetViews.END_NONE;
            View row = SheetViews.addRow(rows, option.iconId, option.label, null, end, destructive, hasIcons);
            row.setOnClickListener(v -> {
                _dialog.dismiss();
                option.action.run();
            });
        }
    }

    private static class Option {
        final int iconId;
        final CharSequence label;
        final Runnable action;

        Option(int iconId, CharSequence label, Runnable action) {
            this.iconId = iconId;
            this.label = label;
            this.action = action;
        }
    }
}
