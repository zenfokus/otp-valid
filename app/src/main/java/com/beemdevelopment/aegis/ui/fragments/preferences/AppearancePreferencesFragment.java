package com.beemdevelopment.aegis.ui.fragments.preferences;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.beemdevelopment.aegis.AccountNamePosition;
import com.beemdevelopment.aegis.CountdownColor;
import com.beemdevelopment.aegis.CountdownStyle;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.Theme;
import com.beemdevelopment.aegis.ViewMode;
import com.beemdevelopment.aegis.helpers.AppLanguage;
import com.beemdevelopment.aegis.ui.GroupManagerActivity;
import com.beemdevelopment.aegis.ui.dialogs.Dialogs;
import com.beemdevelopment.aegis.ui.dialogs.OptionsBottomSheet;
import com.beemdevelopment.aegis.widgets.PinnedWidget;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Arrays;
import java.util.List;

public class AppearancePreferencesFragment extends PreferencesFragment {
    private Preference _groupsPreference;
    private Preference _resetUsageCountPreference;
    private Preference _currentAccountNamePositionPreference;
    private Preference _countdownStylePreference;
    private Preference _countdownColorPreference;
    private SwitchPreferenceCompat _countdownGradientPreference;
    private Preference _countdownGradientEndPreference;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.preferences_appearance);

        _groupsPreference = requirePreference("pref_groups");
        _groupsPreference.setOnPreferenceClickListener(preference -> {
            Intent intent = new Intent(requireContext(), GroupManagerActivity.class);
            startActivity(intent);
            return true;
        });

        _resetUsageCountPreference = requirePreference("pref_reset_usage_count");
        _resetUsageCountPreference.setOnPreferenceClickListener(preference -> {
            Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.preference_reset_usage_count)
                    .setMessage(R.string.preference_reset_usage_count_dialog)
                    .setPositiveButton(android.R.string.yes, (dialog, which) -> _prefs.clearUsageCount())
                    .setNegativeButton(android.R.string.no, null)
                    .create());
            return true;
        });

        int currentTheme = _prefs.getCurrentTheme().ordinal();
        Preference darkModePreference = requirePreference("pref_dark_mode");
        darkModePreference.setSummary(String.format("%s: %s", getString(R.string.selected), getResources().getStringArray(R.array.theme_titles)[currentTheme]));
        darkModePreference.setOnPreferenceClickListener(preference -> {
            int currentTheme1 = _prefs.getCurrentTheme().ordinal();

            OptionsBottomSheet.showSingleChoice(requireContext(), R.string.choose_theme, R.array.theme_titles, currentTheme1, i -> {
                _prefs.setCurrentTheme(Theme.fromInteger(i));

                requireActivity().recreate();
            });

            return true;
        });

        Preference dynamicColorsPreference = requirePreference("pref_dynamic_colors");
        dynamicColorsPreference.setEnabled(DynamicColors.isDynamicColorAvailable());
        dynamicColorsPreference.setOnPreferenceChangeListener((preference, newValue) -> {
            requireActivity().recreate();
            return true;
        });

        // OTP Valid: rewrite the widget cache with or without the account names
        requirePreference("pref_widget_account_names").setOnPreferenceChangeListener((preference, newValue) -> {
            if (_vaultManager.isVaultLoaded()) {
                PinnedWidget.update(requireContext(), _vaultManager.getVault().getEntries(), (Boolean) newValue);
            }
            return true;
        });

        Preference langPreference = requirePreference("pref_lang");
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.M) {
            String[] langs = getResources().getStringArray(R.array.pref_lang_values);
            String[] langNames = getResources().getStringArray(R.array.pref_lang_entries);
            List<String> langList = Arrays.asList(langs);
            int curLangIndex = Math.max(0, langList.indexOf(AppLanguage.get(requireContext(), _prefs)));
            langPreference.setSummary(langNames[curLangIndex]);
            langPreference.setOnPreferenceClickListener(preference -> {
                int selectedIndex = Math.max(0, langList.indexOf(AppLanguage.get(requireContext(), _prefs)));
                OptionsBottomSheet.showSingleChoice(requireContext(), R.string.pref_lang_title, langNames, selectedIndex, newLangIndex -> {
                    if (newLangIndex == selectedIndex) {
                        return;
                    }
                    AppLanguage.set(requireContext(), _prefs, langs[newLangIndex]);
                    langPreference.setSummary(langNames[newLangIndex]);

                    if (!AppLanguage.systemAppliesChange()) {
                        requireActivity().recreate();
                    }
                });
                return true;
            });
        } else {
            // Setting locale doesn't work on Marshmallow or below
            langPreference.setVisible(false);
        }

        int currentViewMode = _prefs.getCurrentViewMode().ordinal();
        Preference viewModePreference = requirePreference("pref_view_mode");
        viewModePreference.setSummary(String.format("%s: %s", getString(R.string.selected), getResources().getStringArray(R.array.view_mode_titles)[currentViewMode]));
        viewModePreference.setOnPreferenceClickListener(preference -> {
            int currentViewMode1 = _prefs.getCurrentViewMode().ordinal();

            OptionsBottomSheet.showSingleChoice(requireContext(), R.string.choose_view_mode, R.array.view_mode_titles, currentViewMode1, i -> {
                _prefs.setCurrentViewMode(ViewMode.fromInteger(i));
                viewModePreference.setSummary(String.format("%s: %s", getString(R.string.selected), getResources().getStringArray(R.array.view_mode_titles)[i]));
                refreshAccountNamePositionText();
            });

            return true;
        });

        Preference showExpirationStatePreference = requirePreference("pref_expiration_state");
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            showExpirationStatePreference.setSummary(getString(R.string.pref_expiration_state_fallback));
        }

        setUpCountdownPreferences();

        String[] codeGroupings = getResources().getStringArray(R.array.pref_code_groupings_values);
        String[] codeGroupingNames = getResources().getStringArray(R.array.pref_code_groupings);
        Preference codeDigitGroupingPreference = requirePreference("pref_code_group_size_string");
        codeDigitGroupingPreference.setOnPreferenceClickListener(preference -> {
            int currentCodeGroupingIndex = Arrays.asList(codeGroupings).indexOf(_prefs.getCodeGroupSize().name());

            OptionsBottomSheet.showSingleChoice(requireContext(), R.string.pref_code_group_size_title, codeGroupingNames, currentCodeGroupingIndex, newCodeGroupingIndex -> {
                _prefs.setCodeGroupSize(Preferences.CodeGrouping.valueOf(codeGroupings[newCodeGroupingIndex]));
            });
            return true;
        });

        int currentAccountNamePosition = _prefs.getAccountNamePosition().ordinal();
        _currentAccountNamePositionPreference = requirePreference("pref_account_name_position");
        _currentAccountNamePositionPreference.setSummary(String.format("%s: %s", getString(R.string.selected), getResources().getStringArray(R.array.account_name_position_titles)[currentAccountNamePosition]));
        _currentAccountNamePositionPreference.setOnPreferenceClickListener(preference -> {
            int currentAccountNamePosition1 = _prefs.getAccountNamePosition().ordinal();

            OptionsBottomSheet.showSingleChoice(requireContext(), R.string.choose_account_name_position, R.array.account_name_position_titles, currentAccountNamePosition1, i -> {
                _prefs.setAccountNamePosition(AccountNamePosition.fromInteger(i));
                _currentAccountNamePositionPreference.setSummary(String.format("%s: %s", getString(R.string.selected), getResources().getStringArray(R.array.account_name_position_titles)[i]));
                refreshAccountNamePositionText();
            });

            return true;
        });

        refreshAccountNamePositionText();
    }

    // OTP Valid: countdown style, and the color (or gradient) of the number
    private void setUpCountdownPreferences() {
        String[] styleTitles = getResources().getStringArray(R.array.countdown_style_titles);
        _countdownStylePreference = requirePreference("pref_countdown_style");
        _countdownStylePreference.setOnPreferenceClickListener(preference -> {
            OptionsBottomSheet.showSingleChoice(requireContext(), R.string.pref_countdown_style_title, styleTitles, _prefs.getCountdownStyle().ordinal(), i -> {
                _prefs.setCountdownStyle(CountdownStyle.values()[i]);
                refreshCountdownPreferences();
            });
            return true;
        });

        _countdownColorPreference = requirePreference("pref_countdown_color");
        _countdownColorPreference.setOnPreferenceClickListener(preference -> {
            OptionsBottomSheet.showSingleChoice(requireContext(), R.string.pref_countdown_color_title, getCountdownColorItems(), _prefs.getCountdownColor().ordinal(), i -> {
                _prefs.setCountdownColor(CountdownColor.values()[i]);
                refreshCountdownPreferences();
            });
            return true;
        });

        _countdownGradientPreference = requirePreference("pref_countdown_gradient");
        _countdownGradientPreference.setOnPreferenceChangeListener((preference, newValue) -> {
            _countdownGradientEndPreference.setEnabled(_prefs.getCountdownStyle() == CountdownStyle.NUMBER && (Boolean) newValue);
            return true;
        });

        _countdownGradientEndPreference = requirePreference("pref_countdown_gradient_end");
        _countdownGradientEndPreference.setOnPreferenceClickListener(preference -> {
            OptionsBottomSheet.showSingleChoice(requireContext(), R.string.pref_countdown_gradient_end_title, getCountdownColorItems(), _prefs.getCountdownGradientEndColor().ordinal(), i -> {
                _prefs.setCountdownGradientEndColor(CountdownColor.values()[i]);
                refreshCountdownPreferences();
            });
            return true;
        });

        refreshCountdownPreferences();
    }

    private void refreshCountdownPreferences() {
        CountdownStyle style = _prefs.getCountdownStyle();
        String[] styleTitles = getResources().getStringArray(R.array.countdown_style_titles);
        _countdownStylePreference.setSummary(String.format("%s: %s. %s", getString(R.string.selected), styleTitles[style.ordinal()], getString(R.string.pref_countdown_style_summary)));

        String[] colorTitles = getResources().getStringArray(R.array.countdown_color_titles);
        _countdownColorPreference.setSummary(String.format("%s: %s", getString(R.string.selected), colorTitles[_prefs.getCountdownColor().ordinal()]));
        _countdownGradientEndPreference.setSummary(String.format("%s: %s", getString(R.string.selected), colorTitles[_prefs.getCountdownGradientEndColor().ordinal()]));

        // the color settings only apply to the number on its own
        boolean numberOnly = style == CountdownStyle.NUMBER;
        _countdownColorPreference.setEnabled(numberOnly);
        _countdownGradientPreference.setEnabled(numberOnly);
        _countdownGradientEndPreference.setEnabled(numberOnly && _prefs.isCountdownGradientEnabled());
    }

    private CharSequence[] getCountdownColorItems() {
        String[] titles = getResources().getStringArray(R.array.countdown_color_titles);
        int themeColor = MaterialColors.getColor(requireContext(), R.attr.colorProgressbar, 0);
        CountdownColor[] colors = CountdownColor.values();
        CharSequence[] items = new CharSequence[colors.length];
        for (int i = 0; i < colors.length; i++) {
            // a colored dot in front of the name works as a small preview
            SpannableString item = new SpannableString("\u25CF  " + titles[i]);
            item.setSpan(new ForegroundColorSpan(colors[i].resolve(themeColor)), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            items[i] = item;
        }
        return items;
    }

    private void refreshAccountNamePositionText() {
        ViewMode viewMode = _prefs.getCurrentViewMode();
        boolean override = ((viewMode == ViewMode.TILES || viewMode.isListStyle()) && _prefs.getAccountNamePosition() == AccountNamePosition.END);

        if (override) {
            _currentAccountNamePositionPreference.setSummary(String.format("%s: %s. %s", getString(R.string.selected), getResources().getStringArray(R.array.account_name_position_titles)[_prefs.getAccountNamePosition().ordinal()], getString(R.string.pref_account_name_position_summary_override)));
        } else {
            _currentAccountNamePositionPreference.setSummary(String.format("%s: %s", getString(R.string.selected), getResources().getStringArray(R.array.account_name_position_titles)[_prefs.getAccountNamePosition().ordinal()]));
        }
    }
}
