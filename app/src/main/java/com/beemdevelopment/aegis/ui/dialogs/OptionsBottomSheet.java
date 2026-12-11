package com.beemdevelopment.aegis.ui.dialogs;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ArrayRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.beemdevelopment.aegis.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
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
    private final List<Option> _quietOptions = new ArrayList<>();
    private final List<Option> _destructiveOptions = new ArrayList<>();
    private CharSequence _title;
    private int _selectedIndex = -1;
    private boolean _tiles;
    private BottomSheetDialog _dialog;
    private Runnable _cancelAction;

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
     * Adds a low-key action in a muted card of its own at the very bottom of the sheet.
     */
    public OptionsBottomSheet addQuietOption(@DrawableRes int iconId, @StringRes int labelId, @NonNull Runnable action) {
        _quietOptions.add(new Option(iconId, _context.getString(labelId), action));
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
     * Shows the options as tiles instead of a list: the first option over the full width,
     * the others below it in one row.
     */
    public OptionsBottomSheet setTiles(boolean tiles) {
        _tiles = tiles;
        return this;
    }

    /**
     * Marks the option at the given index as the current choice. It gets a check mark.
     */
    /**
     * Runs when the sheet is closed without choosing an option.
     */
    public OptionsBottomSheet setOnCancel(@Nullable Runnable action) {
        _cancelAction = action;
        return this;
    }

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
        SheetChrome.setContent(_dialog, view, _title);

        ViewGroup cards = view.findViewById(R.id.options_cards);
        if (_tiles) {
            addTiles(cards, _options);
        } else {
            addCard(cards, _options, false, _selectedIndex);
        }
        addCard(cards, _extraOptions, false, -1);
        addCard(cards, _destructiveOptions, true, -1);
        addQuietCards(cards);

        if (_cancelAction != null) {
            _dialog.setOnCancelListener(d -> _cancelAction.run());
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
     * The quiet options, like the support row, are set apart from the actions and lightly
     * tinted with the colour of the heart.
     */
    private void addQuietCards(ViewGroup cards) {
        int first = cards.getChildCount();
        addCard(cards, _quietOptions, false, -1);
        for (int i = first; i < cards.getChildCount(); i++) {
            MaterialCardView card = (MaterialCardView) cards.getChildAt(i);
            ViewGroup rows = card.findViewById(R.id.sheet_card_rows);
            if (i == first) {
                SheetViews.setApart(rows);
            }
            int base = MaterialColors.getColor(card, R.attr.sheetCardColor);
            int tint = ContextCompat.getColor(card.getContext(), R.color.otp_support_heart);
            card.setCardBackgroundColor(ColorUtils.blendARGB(base, tint, 0.14f));
            // the icon keeps its own colours, like the red heart of the support row
            for (int j = 0; j < rows.getChildCount(); j++) {
                ImageView icon = rows.getChildAt(j).findViewById(R.id.sheet_row_icon);
                if (icon != null) {
                    icon.setImageTintList(null);
                }
            }
        }
    }

    private void addCard(ViewGroup cards, List<Option> options, boolean destructive, int selectedIndex) {
        if (options.isEmpty()) {
            return;
        }

        ViewGroup rows = SheetViews.addCard(cards);
        if (destructive && cards.getChildCount() > 1) {
            SheetViews.setApart(rows);
        }
        for (int i = 0; i < options.size(); i++) {
            Option option = options.get(i);
            int end = i == selectedIndex ? SheetViews.END_CHECK : SheetViews.END_NONE;
            View row = SheetViews.addRow(rows, option.iconId, option.label, null, end, destructive);
            row.setOnClickListener(v -> {
                _dialog.dismiss();
                option.action.run();
            });
        }
    }

    private void addTiles(ViewGroup cards, List<Option> options) {
        if (options.isEmpty()) {
            return;
        }

        cards.addView(createTile(cards, R.layout.item_sheet_wide_tile, options.get(0)));
        if (options.size() == 1) {
            return;
        }

        int gap = cards.getResources().getDimensionPixelSize(R.dimen.sheet_tile_gap);
        LinearLayout row = new LinearLayout(cards.getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        // The tiles have half a gap on each side
        params.setMarginStart(-gap / 2);
        params.setMarginEnd(-gap / 2);
        params.topMargin = gap;
        cards.addView(row, params);

        for (int i = 1; i < options.size(); i++) {
            row.addView(createTile(row, R.layout.item_sheet_big_tile, options.get(i)));
        }
    }

    private View createTile(ViewGroup parent, @LayoutRes int layoutId, Option option) {
        View tile = LayoutInflater.from(parent.getContext()).inflate(layoutId, parent, false);
        ((ImageView) tile.findViewById(R.id.sheet_tile_icon)).setImageResource(option.iconId);
        ((TextView) tile.findViewById(R.id.sheet_tile_label)).setText(option.label);
        tile.setOnClickListener(v -> {
            _dialog.dismiss();
            option.action.run();
        });
        return tile;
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
