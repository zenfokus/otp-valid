package com.beemdevelopment.aegis.ui.dialogs;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDragHandleView;
import com.google.android.material.color.MaterialColors;

/**
 * OTP Valid: gives every bottom sheet the same header: the handle, the title on the left
 * and a round close button on the right. The header stays in place while the content
 * below it scrolls.
 */
public final class SheetChrome {
    private SheetChrome() {

    }

    /**
     * Sets the content of the dialog below a shared header and returns the header's title view.
     */
    public static TextView setContent(@NonNull BottomSheetDialog dialog, @NonNull View content, @Nullable CharSequence title) {
        return setContent(dialog, content, title, false);
    }

    /**
     * Like {@link #setContent(BottomSheetDialog, View, CharSequence)}, but with fill set the
     * content takes all the height below the header, for sheets of a fixed height.
     */
    public static TextView setContent(@NonNull BottomSheetDialog dialog, @NonNull View content, @Nullable CharSequence title, boolean fill) {
        LayoutInflater inflater = LayoutInflater.from(dialog.getContext());
        LinearLayout root = new LinearLayout(dialog.getContext());
        root.setOrientation(LinearLayout.VERTICAL);

        View header = inflater.inflate(R.layout.view_sheet_header, root, false);
        root.addView(header);
        hideHandles(content);
        root.addView(content, fill
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView titleView = header.findViewById(R.id.sheet_title);
        setTitle(titleView, title);

        ImageView close = header.findViewById(R.id.sheet_close);
        close.setImageTintList(ColorStateList.valueOf(
                MaterialColors.getColor(close, com.google.android.material.R.attr.colorOnSurface)));
        close.setOnClickListener(v -> dialog.cancel());

        if (fill) {
            dialog.setContentView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            dialog.setContentView(root);
        }
        return titleView;
    }

    public static void setTitle(@NonNull TextView titleView, @Nullable CharSequence title) {
        titleView.setText(title);
        boolean hasTitle = title != null && title.length() > 0;

        // without a title the close button sits in the row of the handle, at the same
        // distance from the edge as the cards below it
        ViewGroup titleRow = (ViewGroup) titleView.getParent();
        ViewGroup header = (ViewGroup) titleRow.getParent();
        FrameLayout top = header.findViewById(R.id.sheet_top);
        View close = header.findViewById(R.id.sheet_close);
        ((ViewGroup) close.getParent()).removeView(close);
        Resources res = header.getResources();
        int size = res.getDimensionPixelSize(R.dimen.sheet_close_size);
        if (hasTitle) {
            titleRow.addView(close, new LinearLayout.LayoutParams(size, size));
            titleRow.setVisibility(View.VISIBLE);
        } else {
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(size, size, Gravity.END | Gravity.TOP);
            params.topMargin = res.getDimensionPixelSize(R.dimen.sheet_close_top);
            params.bottomMargin = res.getDimensionPixelSize(R.dimen.sheet_close_bottom);
            params.setMarginEnd(res.getDimensionPixelSize(R.dimen.sheet_close_end));
            top.addView(close, params);
            titleRow.setVisibility(View.GONE);
        }
    }

    /**
     * Hides the close button, for sheets that may only be left through one of their choices.
     */
    public static void hideClose(@NonNull BottomSheetDialog dialog) {
        View close = dialog.findViewById(R.id.sheet_close);
        if (close != null) {
            close.setVisibility(View.GONE);
        }
    }

    private static void hideHandles(View view) {
        if (view instanceof BottomSheetDragHandleView) {
            view.setVisibility(View.GONE);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                hideHandles(group.getChildAt(i));
            }
        }
    }
}
