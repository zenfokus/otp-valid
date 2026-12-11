package com.beemdevelopment.aegis.ui.fragments.preferences;

import android.os.Bundle;

import androidx.preference.Preference;

import com.beemdevelopment.aegis.BuildConfig;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.updater.Updater;

/**
 * OTP Valid: settings of the in-app updater (GitHub build only).
 */
public class UpdatesPreferencesFragment extends PreferencesFragment {
    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.preferences_updates);

        requirePreference("pref_update_check").setOnPreferenceChangeListener((preference, newValue) -> {
            _prefs.setUpdatePromptShown(true);
            return true;
        });

        Preference checkNow = requirePreference("pref_update_check_now");
        checkNow.setSummary(BuildConfig.VERSION_NAME);
        checkNow.setOnPreferenceClickListener(preference -> {
            Updater.check(requireActivity(), _prefs, true);
            return true;
        });
    }
}
