package com.beemdevelopment.aegis.ui.dialogs;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.ArrayRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.beemdevelopment.aegis.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.List;

/**
 * OTP Valid: a bottom sheet that lets the user pick one option from a list. It replaces the
 * list dialogs of the app. The sheet is closed by swiping it down or by tapping outside of it.
 */
public class OptionsBottomSheet {
    private final Context _context;
    private final List<Option> _options = new ArrayList<>();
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
        _options.add(new Option(iconId, label, false, action));
        return this;
    }

    public OptionsBottomSheet addOption(@DrawableRes int iconId, @StringRes int labelId, @NonNull Runnable action) {
        return addOption(iconId, _context.getString(labelId), action);
    }

    public OptionsBottomSheet addDestructiveOption(@DrawableRes int iconId, @StringRes int labelId, @NonNull Runnable action) {
        _options.add(new Option(iconId, _context.getString(labelId), true, action));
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

        ViewGroup list = view.findViewById(R.id.options_list);
        boolean hasIcons = false;
        for (Option option : _options) {
            hasIcons |= option.iconId != 0;
        }
        for (int i = 0; i < _options.size(); i++) {
            if (i > 0) {
                View divider = LayoutInflater.from(list.getContext()).inflate(R.layout.item_options_divider, list, false);
                if (!hasIcons) {
                    ((ViewGroup.MarginLayoutParams) divider.getLayoutParams()).setMarginStart(
                            _context.getResources().getDimensionPixelSize(R.dimen.options_divider_inset_no_icon));
                }
                list.addView(divider);
            }
            addRow(list, _options.get(i), i == _selectedIndex);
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

    private void addRow(ViewGroup parent, Option option, boolean selected) {
        View row = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_options_row, parent, false);
        ImageView icon = row.findViewById(R.id.option_icon);
        TextView label = row.findViewById(R.id.option_label);
        ImageView check = row.findViewById(R.id.option_check);

        label.setText(option.label);
        if (option.iconId == 0) {
            icon.setVisibility(View.GONE);
        } else {
            icon.setImageResource(option.iconId);
        }

        int textColor = option.destructive
                ? MaterialColors.getColor(row, androidx.appcompat.R.attr.colorError)
                : MaterialColors.getColor(row, com.google.android.material.R.attr.colorOnSurface);
        int iconColor = option.destructive
                ? textColor
                : MaterialColors.getColor(row, com.google.android.material.R.attr.colorOnSurfaceVariant);
        label.setTextColor(textColor);
        icon.setImageTintList(ColorStateList.valueOf(iconColor));

        check.setVisibility(selected ? View.VISIBLE : View.GONE);
        row.setSelected(selected);

        row.setOnClickListener(v -> {
            _dialog.dismiss();
            option.action.run();
        });
        parent.addView(row);
    }

    private static class Option {
        final int iconId;
        final CharSequence label;
        final boolean destructive;
        final Runnable action;

        Option(int iconId, CharSequence label, boolean destructive, Runnable action) {
            this.iconId = iconId;
            this.label = label;
            this.destructive = destructive;
            this.action = action;
        }
    }
}
