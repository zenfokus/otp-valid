package com.beemdevelopment.aegis.ui.views;

import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.ui.models.ErrorCardInfo;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

public class ErrorCardHolder extends RecyclerView.ViewHolder {
    public ErrorCardHolder(@NonNull View itemView, ErrorCardInfo info) {
        super(itemView);

        TextView errorTextView = itemView.findViewById(R.id.text_error_bar);
        errorTextView.setText(info.getMessage());

        MaterialCardView errorCard = itemView.findViewById(R.id.card_error);
        errorCard.setOnClickListener(info.getListener());

        // OTP Valid: a calmer card, the error colour mixed into the surface of the list
        int surface = MaterialColors.getColor(errorCard, com.google.android.material.R.attr.colorSurfaceContainer);
        int error = MaterialColors.getColor(errorCard, com.google.android.material.R.attr.colorErrorContainer);
        errorCard.setCardBackgroundColor(ColorUtils.blendARGB(surface, error, 0.45f));

        View closeButton = itemView.findViewById(R.id.button_close_error_bar);
        closeButton.setVisibility(info.getCloseListener() != null ? View.VISIBLE : View.GONE);
        closeButton.setOnClickListener(info.getCloseListener());
    }
}
