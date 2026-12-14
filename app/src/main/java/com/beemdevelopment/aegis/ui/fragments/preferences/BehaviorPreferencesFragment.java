package com.beemdevelopment.aegis.ui.fragments.preferences;

import android.os.Bundle;

import androidx.preference.Preference;

import com.beemdevelopment.aegis.CopyBehavior;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.ClipboardHelper;
import com.beemdevelopment.aegis.ui.dialogs.FormSheet;
import com.beemdevelopment.aegis.ui.dialogs.OptionsBottomSheet;

public class BehaviorPreferencesFragment extends PreferencesFragment {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.preferences_behavior);

        Preference currentSearchBehaviorPreference = requirePreference("pref_search_behavior");
        currentSearchBehaviorPreference.setSummary(getSearchBehaviorSummary());
        currentSearchBehaviorPreference.setOnPreferenceClickListener((preference) -> {
            final int[] items = Preferences.SEARCH_BEHAVIOR_SETTINGS;
            final String[] textItems = getResources().getStringArray(R.array.pref_search_behavior_types);
            final boolean[] checkedItems = new boolean[items.length];
            for (int i = 0; i < items.length; i++) {
                checkedItems[i] = _prefs.isSearchBehaviorTypeEnabled(items[i]);
            }

            FormSheet.showMultiChoice(requireContext(), R.string.pref_search_behavior_prompt, textItems, checkedItems, true, checked -> {
                int searchBehavior = 0;
                for (int i = 0; i < checked.length; i++) {
                    if (checked[i]) {
                        searchBehavior |= items[i];
                    }
                }

                _prefs.setSearchBehaviorMask(searchBehavior);
                currentSearchBehaviorPreference.setSummary(getSearchBehaviorSummary());
            });
            return true;
        });

        int currentCopyBehavior = _prefs.getCopyBehavior().ordinal();
        Preference copyBehaviorPreference = requirePreference("pref_copy_behavior");
        copyBehaviorPreference.setSummary(String.format("%s: %s", getString(R.string.selected), getResources().getStringArray(R.array.copy_behavior_titles)[currentCopyBehavior]));
        copyBehaviorPreference.setOnPreferenceClickListener(preference -> {
            int currentCopyBehavior1 = _prefs.getCopyBehavior().ordinal();

            OptionsBottomSheet.showSingleChoice(requireContext(), R.string.choose_copy_behavior, R.array.copy_behavior_titles, currentCopyBehavior1, i -> {
                _prefs.setCopyBehavior(CopyBehavior.fromInteger(i));
                copyBehaviorPreference.setSummary(String.format("%s: %s", getString(R.string.selected), getResources().getStringArray(R.array.copy_behavior_titles)[i]));
            });

            return true;
        });

        Preference clipboardClearPreference = requirePreference("pref_clipboard_clear_time");
        clipboardClearPreference.setSummary(getClipboardClearSummary(_prefs.getClipboardClearTime()));
        clipboardClearPreference.setOnPreferenceClickListener(preference -> {
            int checked = getClipboardClearIndex(_prefs.getClipboardClearTime());
            OptionsBottomSheet.showSingleChoice(requireContext(), R.string.pref_clipboard_clear_time_prompt, R.array.pref_clipboard_clear_time_titles, checked, i -> {
                int seconds = ClipboardHelper.CLEAR_TIMES[i];
                _prefs.setClipboardClearTime(seconds);
                clipboardClearPreference.setSummary(getClipboardClearSummary(seconds));
            });
            return true;
        });

        Preference entryPausePreference = requirePreference("pref_pause_entry");
        entryPausePreference.setEnabled(_prefs.isTapToRevealEnabled() || _prefs.isEntryHighlightEnabled());

        Preference entryHighlightPreference = requirePreference("pref_highlight_entry");
        entryHighlightPreference.setOnPreferenceChangeListener((preference, newValue) -> {
            entryPausePreference.setEnabled(_prefs.isTapToRevealEnabled() || (boolean) newValue);
            return true;
        });
    }

    private static int getClipboardClearIndex(int seconds) {
        int[] times = ClipboardHelper.CLEAR_TIMES;
        for (int i = 0; i < times.length; i++) {
            if (times[i] == seconds) {
                return i;
            }
        }
        return 0;
    }

    private String getClipboardClearSummary(int seconds) {
        int index = getClipboardClearIndex(seconds);
        if (ClipboardHelper.CLEAR_TIMES[index] == 0) {
            return getString(R.string.pref_clipboard_clear_time_off);
        }
        String title = getResources().getStringArray(R.array.pref_clipboard_clear_time_titles)[index];
        return getString(R.string.pref_clipboard_clear_time_summary, title);
    }

    private String getSearchBehaviorSummary() {
        final int[] settings = Preferences.SEARCH_BEHAVIOR_SETTINGS;
        final String[] descriptions = getResources().getStringArray(R.array.pref_search_behavior_types);

        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < settings.length; i++) {
            if (_prefs.isSearchBehaviorTypeEnabled(settings[i])) {
                if (builder.length() != 0) {
                    builder.append(", ");
                }

                builder.append(descriptions[i].toLowerCase());
            }
        }

        return getString(R.string.pref_search_behavior_summary, builder.toString());
    }
}
