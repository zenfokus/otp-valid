package com.beemdevelopment.aegis.ui.dialogs;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.R;
import com.google.android.material.color.MaterialColors;

/**
 * OTP Valid: the building blocks that all bottom sheets share: cards with rows,
 * hairlines between the rows and an optional value, chevron or check mark per row.
 */
public final class SheetViews {
    public static final int END_NONE = 0;
    public static final int END_CHEVRON = 1;
    public static final int END_CHECK = 2;

    private SheetViews() {

    }

    /**
     * Adds a new card to the given container and returns the view group for its rows.
     */
    public static ViewGroup addCard(@NonNull ViewGroup container) {
        View card = LayoutInflater.from(container.getContext()).inflate(R.layout.item_sheet_card, container, false);
        if (container.getChildCount() == 0) {
            ((ViewGroup.MarginLayoutParams) card.getLayoutParams()).topMargin = 0;
        }
        container.addView(card);
        return card.findViewById(R.id.sheet_card_rows);
    }

    /**
     * Adds a row to a card. A hairline is added above every row but the first one.
     */
    public static View addRow(@NonNull ViewGroup rows, @DrawableRes int iconId, @NonNull CharSequence label,
                              @Nullable CharSequence value, int end, boolean destructive, boolean insetDivider) {
        LayoutInflater inflater = LayoutInflater.from(rows.getContext());
        if (rows.getChildCount() > 0) {
            View divider = inflater.inflate(R.layout.item_sheet_divider, rows, false);
            if (!insetDivider) {
                ((ViewGroup.MarginLayoutParams) divider.getLayoutParams()).setMarginStart(
                        rows.getResources().getDimensionPixelSize(R.dimen.sheet_divider_inset_no_icon));
            }
            rows.addView(divider);
        }

        View row = inflater.inflate(R.layout.item_sheet_row, rows, false);
        ImageView icon = row.findViewById(R.id.sheet_row_icon);
        TextView labelView = row.findViewById(R.id.sheet_row_label);
        TextView valueView = row.findViewById(R.id.sheet_row_value);
        ImageView endView = row.findViewById(R.id.sheet_row_end);

        int textColor = destructive
                ? MaterialColors.getColor(row, R.attr.sheetDestructiveColor)
                : MaterialColors.getColor(row, com.google.android.material.R.attr.colorOnSurface);
        int iconColor = destructive
                ? textColor
                : MaterialColors.getColor(row, com.google.android.material.R.attr.colorOnSurfaceVariant);

        labelView.setText(label);
        labelView.setTextColor(textColor);
        if (iconId == 0) {
            icon.setVisibility(View.GONE);
        } else {
            icon.setImageResource(iconId);
            icon.setImageTintList(ColorStateList.valueOf(iconColor));
        }

        if (value != null) {
            valueView.setText(value);
            valueView.setVisibility(View.VISIBLE);
        }

        if (end == END_CHEVRON) {
            endView.setImageResource(R.drawable.ic_otp_chevron_right);
            endView.setImageTintList(ColorStateList.valueOf(
                    MaterialColors.getColor(row, com.google.android.material.R.attr.colorOutline)));
            endView.setVisibility(View.VISIBLE);
        } else if (end == END_CHECK) {
            endView.setImageResource(R.drawable.ic_outline_check_24);
            endView.setImageTintList(ColorStateList.valueOf(MaterialColors.getColor(row, R.attr.sheetAccentColor)));
            endView.setContentDescription(row.getContext().getString(R.string.selected));
            endView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            endView.setVisibility(View.VISIBLE);
            row.setSelected(true);
        }

        rows.addView(row);
        return row;
    }
}
