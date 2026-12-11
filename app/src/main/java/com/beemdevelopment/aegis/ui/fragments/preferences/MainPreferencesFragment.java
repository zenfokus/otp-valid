package com.beemdevelopment.aegis.ui.fragments.preferences;

import android.os.Bundle;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.SupportHint;
import com.beemdevelopment.aegis.updater.Updater;

public class MainPreferencesFragment extends PreferencesFragment {
    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.preferences);

        requirePreference("pref_support").setOnPreferenceClickListener(preference -> {
            SupportHint.openSupportPage(requireContext());
            return true;
        });

        if (!Updater.isAvailable()) {
            getPreferenceScreen().removePreference(requirePreference("pref_section_updates"));
        }
    }
}
