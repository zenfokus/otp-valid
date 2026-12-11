package com.beemdevelopment.aegis.ui.preferences;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

/**
 * OTP Valid: the support row of the settings. Its icon keeps its own colour (a red heart)
 * instead of the tint that all other settings icons get.
 */
public class SupportPreference extends Preference {
    public SupportPreference(@NonNull Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public SupportPreference(@NonNull Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public SupportPreference(@NonNull Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public SupportPreference(@NonNull Context context) {
        super(context);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        View icon = holder.findViewById(android.R.id.icon);
        if (icon instanceof ImageView) {
            ((ImageView) icon).setImageTintList(null);
        }
    }
}
