package com.beemdevelopment.aegis;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.provider.DocumentsContractCompat;
import androidx.preference.PreferenceManager;

import com.beemdevelopment.aegis.helpers.SearchHistory;
import com.beemdevelopment.aegis.util.JsonUtils;
import com.beemdevelopment.aegis.util.TimeUtils;
import com.beemdevelopment.aegis.vault.VaultBackupPermissionException;
import com.beemdevelopment.aegis.vault.sync.SyncPermissionException;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Preferences {
    public static final int AUTO_LOCK_OFF = 1 << 0;
    public static final int AUTO_LOCK_ON_BACK_BUTTON = 1 << 1;
    public static final int AUTO_LOCK_ON_MINIMIZE = 1 << 2;
    public static final int AUTO_LOCK_ON_DEVICE_LOCK = 1 << 3;

    public static final int SEARCH_IN_ISSUER = 1 << 0;
    public static final int SEARCH_IN_NAME = 1 << 1;
    public static final int SEARCH_IN_NOTE = 1 << 2;
    public static final int SEARCH_IN_GROUPS = 1 << 3;

    public static final int BACKUPS_VERSIONS_INFINITE = -1;

    public static final int[] AUTO_LOCK_SETTINGS = {
            AUTO_LOCK_ON_BACK_BUTTON,
            AUTO_LOCK_ON_MINIMIZE,
            AUTO_LOCK_ON_DEVICE_LOCK
    };

    public static final int[] SEARCH_BEHAVIOR_SETTINGS = {
            SEARCH_IN_ISSUER,
            SEARCH_IN_NAME,
            SEARCH_IN_NOTE,
            SEARCH_IN_GROUPS
    };

    private SharedPreferences _prefs;

    private final Context _syncContext;

    public Preferences(Context context) {
        _syncContext = context.getApplicationContext();
        _prefs = PreferenceManager.getDefaultSharedPreferences(context);

        if (getPasswordReminderTimestamp().getTime() == 0) {
            resetPasswordReminderTimestamp();
        }

        migratePreferences();
    }

    public void migratePreferences() {
        // Change copy on tap to copy behavior to new preference and delete the old key
        String prefCopyOnTapKey = "pref_copy_on_tap";
        if (_prefs.contains(prefCopyOnTapKey)) {

            boolean isCopyOnTapEnabled = _prefs.getBoolean(prefCopyOnTapKey, false);
            if (isCopyOnTapEnabled) {
                setCopyBehavior(CopyBehavior.SINGLETAP);
            }

            _prefs.edit().remove(prefCopyOnTapKey).apply();
        }
    }

    public boolean isTapToRevealEnabled() {
        return _prefs.getBoolean("pref_tap_to_reveal", false);
    }

    /**
     * OTP Valid: Secret Mode is the Aegis "tap to reveal" setting, also switched from the toolbar.
     */
    public void setTapToRevealEnabled(boolean enabled) {
        _prefs.edit().putBoolean("pref_tap_to_reveal", enabled).apply();
    }

    public boolean isGroupMultiselectEnabled() {
        return _prefs.getBoolean("pref_groups_multiselect", false);
    }

    public boolean isEntryHighlightEnabled() {
        return _prefs.getBoolean("pref_highlight_entry", false);
    }

    public boolean isHapticFeedbackEnabled() {
        return _prefs.getBoolean("pref_haptic_feedback", true);
    }

    public boolean isReadCodeAloudEnabled() {
        return _prefs.getBoolean("pref_read_code_aloud", false);
    }

    public boolean isPauseFocusedEnabled() {
        boolean dependenciesEnabled = isTapToRevealEnabled() || isEntryHighlightEnabled();
        if (!dependenciesEnabled) return false;
        return _prefs.getBoolean("pref_pause_entry", false);
    }

    public boolean isPanicTriggerEnabled() {
        return _prefs.getBoolean("pref_panic_trigger", false);
    }

    public void setIsPanicTriggerEnabled(boolean enabled) {
        _prefs.edit().putBoolean("pref_panic_trigger", enabled).apply();
    }

    public boolean isSecureScreenEnabled() {
        // screen security should be enabled by default, but not for debug builds
        return _prefs.getBoolean("pref_secure_screen", !BuildConfig.DEBUG);
    }

    public PassReminderFreq getPasswordReminderFrequency() {
        final String key = "pref_password_reminder_freq";
        if (_prefs.contains(key) || _prefs.getBoolean("pref_password_reminder", true)) {
            int i = _prefs.getInt(key, PassReminderFreq.BIWEEKLY.ordinal());
            return PassReminderFreq.fromInteger(i);
        }

        return PassReminderFreq.NEVER;
    }

    public void setPasswordReminderFrequency(PassReminderFreq freq) {
        _prefs.edit().putInt("pref_password_reminder_freq", freq.ordinal()).apply();
    }

    public boolean isPasswordReminderNeeded() {
        return isPasswordReminderNeeded(new Date().getTime());
    }

    boolean isPasswordReminderNeeded(long currTime) {
        PassReminderFreq freq = getPasswordReminderFrequency();
        if (freq == PassReminderFreq.NEVER) {
            return false;
        }

        long duration = currTime - getPasswordReminderTimestamp().getTime();
        return duration >= freq.getDurationMillis();
    }

    public Date getPasswordReminderTimestamp() {
        return new Date(_prefs.getLong("pref_password_reminder_counter", 0));
    }

    void setPasswordReminderTimestamp(long timestamp) {
        _prefs.edit().putLong("pref_password_reminder_counter", timestamp).apply();
    }

    public void resetPasswordReminderTimestamp() {
        setPasswordReminderTimestamp(new Date().getTime());
    }

    public boolean onlyShowNecessaryAccountNames() { return _prefs.getBoolean("pref_shared_issuer_account_name", false); }

    public boolean isFolderViewEnabled() {
        return _prefs.getBoolean("pref_folder_view", true);
    }

    public Set<String> getCollapsedFolders() {
        return new HashSet<>(_prefs.getStringSet("pref_collapsed_folders", Collections.emptySet()));
    }

    public void setCollapsedFolders(Set<String> keys) {
        _prefs.edit().putStringSet("pref_collapsed_folders", new HashSet<>(keys)).apply();
    }

    /**
     * OTP Valid: ids of the accounts last opened from the search, newest first.
     */
    public List<UUID> getSearchHistory() {
        return SearchHistory.parse(_prefs.getString("pref_search_history", null));
    }

    public void setSearchHistory(List<UUID> history) {
        if (history.isEmpty()) {
            _prefs.edit().remove("pref_search_history").apply();
        } else {
            _prefs.edit().putString("pref_search_history", SearchHistory.serialize(history)).apply();
        }
    }

    public boolean isIconVisible() {
        return _prefs.getBoolean("pref_show_icons", true);
    }

    public boolean getShowNextCode() {
        return _prefs.getBoolean("pref_show_next_code", false);
    }

    public boolean getShowExpirationState() {
        return _prefs.getBoolean("pref_expiration_state", true);
    }

    public CodeGrouping getCodeGroupSize() {
        String value = _prefs.getString("pref_code_group_size_string", "GROUPING_THREES");

        return CodeGrouping.valueOf(value);
    }

    public void setCodeGroupSize(CodeGrouping codeGroupSize) {
        _prefs.edit().putString("pref_code_group_size_string", codeGroupSize.name()).apply();
    }

    public boolean isIntroDone() {
        return _prefs.getBoolean("pref_intro", false);
    }

    private int getAutoLockMask() {
        final int def = AUTO_LOCK_ON_BACK_BUTTON | AUTO_LOCK_ON_DEVICE_LOCK;
        if (!_prefs.contains("pref_auto_lock_mask")) {
            return _prefs.getBoolean("pref_auto_lock", true) ? def : AUTO_LOCK_OFF;
        }

        return _prefs.getInt("pref_auto_lock_mask", def);
    }

    public int getSearchBehaviorMask() {
        final int def = SEARCH_IN_ISSUER | SEARCH_IN_NAME;

        return _prefs.getInt("pref_search_behavior_mask", def);
    }

    public boolean isSearchBehaviorTypeEnabled(int searchBehaviorType) {
        return (getSearchBehaviorMask() & searchBehaviorType) == searchBehaviorType;
    }

    public void setSearchBehaviorMask(int searchBehavior) {
        _prefs.edit().putInt("pref_search_behavior_mask", searchBehavior).apply();
    }

    public boolean isAutoLockEnabled() {
        return getAutoLockMask() != AUTO_LOCK_OFF;
    }

    public boolean isAutoLockTypeEnabled(int autoLockType) {
        return (getAutoLockMask() & autoLockType) == autoLockType;
    }

    public void setAutoLockMask(int autoLock) {
        _prefs.edit().putInt("pref_auto_lock_mask", autoLock).apply();
    }

    public void setIntroDone(boolean done) {
        _prefs.edit().putBoolean("pref_intro", done).apply();
    }

    public void setTapToRevealTime(int number) {
        _prefs.edit().putInt("pref_tap_to_reveal_time", number).apply();
    }

    public void setCurrentSortCategory(SortCategory category) {
        _prefs.edit().putInt("pref_current_sort_category", category.ordinal()).apply();
    }

    public SortCategory getCurrentSortCategory() {
        return SortCategory.fromInteger(_prefs.getInt("pref_current_sort_category", 0));
    }

    public int getTapToRevealTime() {
        return _prefs.getInt("pref_tap_to_reveal_time", 30);
    }

    public Theme getCurrentTheme() {
        return Theme.fromInteger(_prefs.getInt("pref_current_theme", Theme.AMOLED.ordinal()));
    }

    public void setCurrentTheme(Theme theme) {
        _prefs.edit().putInt("pref_current_theme", theme.ordinal()).apply();
    }

    public boolean isDynamicColorsEnabled() {
        return _prefs.getBoolean("pref_dynamic_colors", true);
    }

    public ViewMode getCurrentViewMode() {
        return ViewMode.fromInteger(_prefs.getInt("pref_current_view_mode", ViewMode.LIST.ordinal()));
    }

    public void setCurrentViewMode(ViewMode viewMode) {
        _prefs.edit().putInt("pref_current_view_mode", viewMode.ordinal()).apply();
    }

    // OTP Valid: configurable countdown (ring, ring with number, number only)
    public CountdownStyle getCountdownStyle() {
        return CountdownStyle.fromName(_prefs.getString("pref_countdown_style", CountdownStyle.RING.name()));
    }

    public void setCountdownStyle(CountdownStyle style) {
        _prefs.edit().putString("pref_countdown_style", style.name()).apply();
    }

    public CountdownColor getCountdownColor() {
        return CountdownColor.fromName(_prefs.getString("pref_countdown_color", null), CountdownColor.THEME);
    }

    public void setCountdownColor(CountdownColor color) {
        _prefs.edit().putString("pref_countdown_color", color.name()).apply();
    }

    public boolean isCountdownGradientEnabled() {
        return _prefs.getBoolean("pref_countdown_gradient", false);
    }

    public CountdownColor getCountdownGradientEndColor() {
        return CountdownColor.fromName(_prefs.getString("pref_countdown_gradient_end", null), CountdownColor.RED);
    }

    public void setCountdownGradientEndColor(CountdownColor color) {
        _prefs.edit().putString("pref_countdown_gradient_end", color.name()).apply();
    }

    public AccountNamePosition getAccountNamePosition() {
        return AccountNamePosition.fromInteger(_prefs.getInt("pref_account_name_position", AccountNamePosition.BELOW.ordinal()));
    }

    public void setAccountNamePosition(AccountNamePosition accountNamePosition) {
        _prefs.edit().putInt("pref_account_name_position", accountNamePosition.ordinal()).apply();
    }

    public Integer getUsageCount(UUID uuid) {
        Integer usageCount = getUsageCounts().get(uuid);

        return usageCount != null ? usageCount : 0;
    }

    public void resetUsageCount(UUID uuid) {
        Map<UUID, Integer> usageCounts = getUsageCounts();
        usageCounts.put(uuid, 0);

        setUsageCount(usageCounts);
    }

    public long getLastUsedTimestamp(UUID uuid) {
        Map<UUID, Long> timestamps = getLastUsedTimestamps();
        if (timestamps != null && timestamps.size() > 0){
            Long timestamp = timestamps.get(uuid);
            return timestamp != null ? timestamp : 0;
        }

        return 0;
    }

    public void clearUsageCount() {
        _prefs.edit().remove("pref_usage_count").apply();
    }

    public Map<UUID, Long> getLastUsedTimestamps() {
        Map<UUID, Long> lastUsedTimestamps = new HashMap<>();
        String lastUsedTimestamp = _prefs.getString("pref_last_used_timestamps", "");
        try {
            JSONArray arr = new JSONArray(lastUsedTimestamp);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject json = arr.getJSONObject(i);
                lastUsedTimestamps.put(UUID.fromString(json.getString("uuid")), json.getLong("timestamp"));
            }
        } catch (JSONException ignored) {
        }

        return lastUsedTimestamps;
    }

    public void setLastUsedTimestamps(Map<UUID, Long> lastUsedTimestamps) {
        JSONArray lastUsedTimestampJson = new JSONArray();
        for (Map.Entry<UUID, Long> entry : lastUsedTimestamps.entrySet()) {
            JSONObject entryJson = new JSONObject();
            try {
                entryJson.put("uuid", entry.getKey());
                entryJson.put("timestamp", entry.getValue());
                lastUsedTimestampJson.put(entryJson);
            } catch (JSONException e) {
                e.printStackTrace();
            }
        }

        _prefs.edit().putString("pref_last_used_timestamps", lastUsedTimestampJson.toString()).apply();
    }

    public Map<UUID, Integer> getUsageCounts() {
        Map<UUID, Integer> usageCounts = new HashMap<>();
        String usageCount = _prefs.getString("pref_usage_count", "");
        try {
            JSONArray arr = new JSONArray(usageCount);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject json = arr.getJSONObject(i);
                usageCounts.put(UUID.fromString(json.getString("uuid")), json.getInt("count"));
            }
        } catch (JSONException ignored) {
        }

        return usageCounts;
    }

    public void setUsageCount(Map<UUID, Integer> usageCounts) {
        JSONArray usageCountJson = new JSONArray();
        for (Map.Entry<UUID, Integer> entry : usageCounts.entrySet()) {
            JSONObject entryJson = new JSONObject();
            try {
                entryJson.put("uuid", entry.getKey());
                entryJson.put("count", entry.getValue());
                usageCountJson.put(entryJson);
            } catch (JSONException e) {
                e.printStackTrace();
            }
        }

        _prefs.edit().putString("pref_usage_count", usageCountJson.toString()).apply();
    }

    public int getTimeout() {
        return _prefs.getInt("pref_timeout", -1);
    }

    public String getLanguage() {
        return _prefs.getString("pref_lang", "system");
    }

    public void setLanguage(String lang) {
        _prefs.edit().putString("pref_lang", lang).apply();
    }

    public boolean isWidgetAccountNamesEnabled() {
        return _prefs.getBoolean("pref_widget_account_names", false);
    }

    public boolean isLanguageSynced() {
        return _prefs.getBoolean("pref_lang_synced", false);
    }

    public void setLanguageSynced(boolean synced) {
        _prefs.edit().putBoolean("pref_lang_synced", synced).apply();
    }

    public Locale getLocale() {
        String lang = getLanguage();

        if (lang.equals("system")) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                return Resources.getSystem().getConfiguration().getLocales().get(0);
            } else {
                return Resources.getSystem().getConfiguration().locale;
            }
        }

        String[] parts = lang.split("_");
        if (parts.length == 1) {
            return new Locale(parts[0]);
        }

        return new Locale(parts[0], parts[1]);
    }

    public boolean isAndroidBackupsEnabled() {
        return _prefs.getBoolean("pref_android_backups", false);
    }

    public void setIsAndroidBackupsEnabled(boolean enabled) {
        _prefs.edit().putBoolean("pref_android_backups", enabled).apply();
        setAndroidBackupResult(null);
    }

    public boolean isBackupsEnabled() {
        return _prefs.getBoolean("pref_backups", false);
    }

    public void setIsBackupsEnabled(boolean enabled) {
        _prefs.edit().putBoolean("pref_backups", enabled).apply();
        setBuiltInBackupResult(null);
    }

    /**
     * OTP Valid: whether the user turned down the offer to get an icon pack.
     */
    public boolean isIconPackOfferDismissed() {
        return _prefs.getBoolean("pref_icon_pack_offer_dismissed", false);
    }

    public void setIconPackOfferDismissed(boolean dismissed) {
        _prefs.edit().putBoolean("pref_icon_pack_offer_dismissed", dismissed).apply();
    }

    /**
     * OTP Valid: set after an import without an icon pack, so the vault offers one when it shows again.
     */
    public boolean isIconPackOfferPending() {
        return _prefs.getBoolean("pref_icon_pack_offer_pending", false);
    }

    public void setIconPackOfferPending(boolean pending) {
        _prefs.edit().putBoolean("pref_icon_pack_offer_pending", pending).apply();
    }

    /**
     * OTP Valid: whether the faint logo shows on the vault home screen.
     */
    public boolean isVaultLogoEnabled() {
        return _prefs.getBoolean("pref_vault_logo", true);
    }

    /**
     * OTP Valid: whether the app looks for new versions on GitHub by itself (GitHub build only).
     */
    public boolean isUpdateCheckEnabled() {
        return _prefs.getBoolean("pref_update_check", false);
    }

    public void setUpdateCheckEnabled(boolean enabled) {
        _prefs.edit().putBoolean("pref_update_check", enabled).putBoolean("pref_update_prompt_shown", true).apply();
    }

    /**
     * OTP Valid: whether the user was asked once about the automatic update check.
     */
    public boolean isUpdatePromptShown() {
        return _prefs.getBoolean("pref_update_prompt_shown", false);
    }

    public void setUpdatePromptShown(boolean shown) {
        _prefs.edit().putBoolean("pref_update_prompt_shown", shown).apply();
    }

    public long getUpdateLastCheck() {
        return _prefs.getLong("pref_update_last_check", 0);
    }

    public void setUpdateLastCheck(long time) {
        _prefs.edit().putLong("pref_update_last_check", time).apply();
    }

    public boolean isSupportHintEnabled() {
        return _prefs.getBoolean("pref_support_hint", true);
    }

    public void setIsSupportHintEnabled(boolean enabled) {
        _prefs.edit().putBoolean("pref_support_hint", enabled).apply();
    }

    public long getFirstLaunchTime() {
        return _prefs.getLong("pref_first_launch_time", 0);
    }

    public int getLaunchCount() {
        return _prefs.getInt("pref_launch_count", 0);
    }

    /**
     * Remembers the time of the first launch and counts the launches of the app.
     */
    public void recordLaunch(long now) {
        SharedPreferences.Editor editor = _prefs.edit();
        if (getFirstLaunchTime() == 0) {
            editor.putLong("pref_first_launch_time", now);
        }
        editor.putInt("pref_launch_count", Math.min(getLaunchCount() + 1, Integer.MAX_VALUE - 1));
        editor.apply();
    }

    public boolean isBackupReminderEnabled() {
        return _prefs.getBoolean("pref_backup_reminder", true);
    }

    public void setIsBackupReminderEnabled(boolean enabled) {
        _prefs.edit().putBoolean("pref_backup_reminder", enabled).apply();
    }

    /**
     * OTP Valid: whether failed backups are shown as a notice above the list.
     */
    public boolean isBackupErrorCardEnabled() {
        return _prefs.getBoolean("pref_backup_error_card", true);
    }

    public void setIsBackupErrorCardEnabled(boolean enabled) {
        _prefs.edit().putBoolean("pref_backup_error_card", enabled).apply();
    }

    public Uri getBackupsLocation() {
        String str = _prefs.getString("pref_backups_location", null);
        if (str != null) {
            return Uri.parse(str);
        }

        return null;
    }

    public boolean getFocusSearchEnabled() {
        return _prefs.getBoolean("pref_focus_search", false);
    }

    public void setFocusSearch(boolean enabled) {
        _prefs.edit().putBoolean("pref_focus_search", enabled).apply();
    }

    public void setLatestExportTimeNow() {
        _prefs.edit().putLong("pref_export_latest", new Date().getTime()).apply();
        setIsBackupReminderNeeded(false);
    }

    public Date getLatestBackupOrExportTime() {
        List<Date> dates = new ArrayList<>();

        long l = _prefs.getLong("pref_export_latest", 0);
        if (l > 0) {
            dates.add(new Date(l));
        }

        BackupResult builtinRes = getBuiltInBackupResult();
        if (builtinRes != null) {
            dates.add(builtinRes.getTime());
        }

        BackupResult androidRes = getAndroidBackupResult();
        if (androidRes != null) {
            dates.add(androidRes.getTime());
        }

        if (dates.size() == 0) {
            return null;
        }

        return Collections.max(dates, Date::compareTo);
    }

    public void setBackupsLocation(Uri location) {
        _prefs.edit().putString("pref_backups_location", location == null ? null : location.toString()).apply();
    }

    public int getBackupsVersionCount() {
        return _prefs.getInt("pref_backups_versions", 5);
    }

    public void setBackupsVersionCount(int versions) {
        _prefs.edit().putInt("pref_backups_versions", versions).apply();
    }

    public void setAndroidBackupResult(@Nullable BackupResult res) {
        setBackupResult(false, res);
    }

    public void setBuiltInBackupResult(@Nullable BackupResult res) {
        setBackupResult(true, res);
    }

    @Nullable
    public BackupResult getAndroidBackupResult() {
        return getBackupResult(false);
    }

    @Nullable
    public BackupResult getBuiltInBackupResult() {
        return getBackupResult(true);
    }

    @Nullable
    public Preferences.BackupResult getErroredBackupResult() {
        Preferences.BackupResult res = getBuiltInBackupResult();
        if (res != null && !res.isSuccessful()) {
            return res;
        }
        res = getAndroidBackupResult();
        if (res != null && !res.isSuccessful()) {
            return res;
        }
        return null;
    }

    private void setBackupResult(boolean isBuiltInBackup, @Nullable BackupResult res) {
        String json = null;
        if (res != null) {
            res.setIsBuiltIn(isBuiltInBackup);
            json = res.toJson();
        }
        _prefs.edit().putString(getBackupResultKey(isBuiltInBackup), json).apply();
    }

    @Nullable
    private BackupResult getBackupResult(boolean isBuiltInBackup) {
        String json = _prefs.getString(getBackupResultKey(isBuiltInBackup), null);
        if (json == null) {
            return null;
        }

        try {
            BackupResult res = BackupResult.fromJson(json);
            res.setIsBuiltIn(isBuiltInBackup);
            return res;
        } catch (JSONException e) {
            return null;
        }
    }

    private static String getBackupResultKey(boolean isBuiltInBackup) {
        return isBuiltInBackup ? "pref_backups_result_builtin": "pref_backups_result_android";
    }

    @Nullable
    public Uri getSyncUri() {
        String str = _prefs.getString("pref_sync_uri", null);
        return str != null ? Uri.parse(str) : null;
    }

    public void setSyncUri(@Nullable Uri uri) {
        Uri oldUri = getSyncUri();
        if (!java.util.Objects.equals(oldUri, uri)) {
            new com.beemdevelopment.aegis.vault.sync.WebDavCredentialStore(this).delete();
        }
        if (oldUri != null && "content".equals(oldUri.getScheme()) && !oldUri.equals(uri)) {
            try {
                _syncContext.getContentResolver().releasePersistableUriPermission(oldUri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // Permission may already have been revoked by the provider.
            }
        }
        SharedPreferences.Editor editor = _prefs.edit()
                .putString("pref_sync_uri", uri == null ? null : uri.toString());
        if (!java.util.Objects.equals(oldUri, uri)) {
            editor.putString("pref_sync_session_id", uri == null ? null : java.util.UUID.randomUUID().toString());
        }
        editor.apply();
    }

    public boolean isSyncEnabled() {
        return getSyncUri() != null;
    }

    @Nullable
    public String getSyncBaseHash() {
        return _prefs.getString("pref_sync_base_hash", null);
    }

    public void setSyncBaseHash(@Nullable String hash) {
        _prefs.edit().putString("pref_sync_base_hash", hash).apply();
    }

    public boolean isSyncDirty() {
        return _prefs.getBoolean("pref_sync_dirty", false);
    }

    public void setSyncDirty(boolean dirty) {
        _prefs.edit().putBoolean("pref_sync_dirty", dirty).apply();
    }

    public void setSyncLastResult(@Nullable BackupResult res) {
        String json = res == null ? null : new BackupResult(res._time,
                res._error == null ? null : res._errorClass + ": "
                + BackupResult.sanitizeSyncMessage(res._errorClass, res._errorMessage),
                res._isPermissionError).toJson();
        _prefs.edit().putString("pref_sync_last_result", json).apply();
    }

    @Nullable
    public BackupResult getSyncLastResult() {
        String json = _prefs.getString("pref_sync_last_result", null);
        if (json == null) {
            return null;
        }
        try {
            return BackupResult.fromJson(json);
        } catch (JSONException e) {
            return null;
        }
    }

    public String getSyncSessionId() { return _prefs.getString("pref_sync_session_id", null); }

    public java.io.File getSyncDirectory() {
        return new java.io.File(_syncContext.getFilesDir(), "sync");
    }

    public String getSyncBaseId() { return _prefs.getString("pref_sync_base_id", null); }
    public void setSyncBaseId(String id) { _prefs.edit().putString("pref_sync_base_id", id).apply(); }
    public long getSyncLastSuccess() { return _prefs.getLong("pref_sync_last_success", 0); }
    public void setSyncLastSuccess(long time) { _prefs.edit().putLong("pref_sync_last_success", time).apply(); }
    public int getSyncRollbacks() { return _prefs.getInt("pref_sync_rollbacks", 0); }
    public void setSyncRollbacks(int count) { _prefs.edit().putInt("pref_sync_rollbacks", count).apply(); }
    public int getSyncConflicts() { return _prefs.getInt("pref_sync_conflicts", 0); }
    public void setSyncConflicts(int count) { _prefs.edit().putInt("pref_sync_conflicts", count).apply(); }
    public String getSyncNotice() { return _prefs.getString("pref_sync_notice", null); }
    public void setSyncNotice(String notice) { _prefs.edit().putString("pref_sync_notice", notice).apply(); }

    public void clearSyncState() { clearSyncState(false); }

    public void clearSyncState(boolean panic) {
        synchronized (com.beemdevelopment.aegis.vault.sync.SyncBaseStore.class) {
            setSyncUri(null);
            if (panic) { com.beemdevelopment.aegis.vault.sync.SyncBaseStore.clear(getSyncDirectory()); }
            else {
                java.io.File[] files = getSyncDirectory().listFiles();
                if (files != null) { for (java.io.File file : files) {
                    if (!file.getName().startsWith("pre-join-")) {
                        com.beemdevelopment.aegis.vault.sync.SyncBaseStore.clear(file);
                    }
                } }
                getSyncDirectory().delete(); // Empty directories only; recovery copies survive.
            }
            _prefs.edit()
                    .remove("pref_sync_uri")
                    .remove("pref_sync_base_hash")
                    .remove("pref_sync_dirty")
                    .remove("pref_sync_session_id")
                    .remove("pref_sync_base_id")
                    .remove("pref_sync_last_success")
                    .remove("pref_sync_conflicts")
                    .remove("pref_sync_notice").remove("pref_sync_rollbacks")
                    .remove("pref_sync_last_result")
                    .apply();
        }
    }

    public void setIsBackupReminderNeeded(boolean needed) {
        if (isBackupsReminderNeeded() != needed) {
            _prefs.edit().putBoolean("pref_backups_reminder_needed", needed).apply();
        }
    }

    public boolean isBackupsReminderNeeded() {
        return _prefs.getBoolean("pref_backups_reminder_needed", false);
    }

    public void setIsPlaintextBackupWarningNeeded(boolean needed) {
        _prefs.edit().putBoolean("pref_plaintext_backup_warning_needed", needed).apply();
    }

    public boolean isPlaintextBackupWarningNeeded() {
        return !isPlaintextBackupWarningDisabled()
                && _prefs.getBoolean("pref_plaintext_backup_warning_needed", false);
    }

    public void setIsPlaintextBackupWarningDisabled(boolean disabled) {
        _prefs.edit().putBoolean("pref_plaintext_backup_warning_disabled", disabled).apply();
    }

    public boolean isPlaintextBackupWarningDisabled() {
        return _prefs.getBoolean("pref_plaintext_backup_warning_disabled", false);
    }

    public boolean isPinKeyboardEnabled() {
        return _prefs.getBoolean("pref_pin_keyboard", false);
    }

    public boolean isTimeSyncWarningEnabled() {
        return _prefs.getBoolean("pref_warn_time_sync", true);
    }

    public void setIsTimeSyncWarningEnabled(boolean enabled) {
        _prefs.edit().putBoolean("pref_warn_time_sync", enabled).apply();
    }

    public CopyBehavior getCopyBehavior() {
        return CopyBehavior.fromInteger(_prefs.getInt("pref_current_copy_behavior", CopyBehavior.SINGLETAP.ordinal()));
    }

    public void setCopyBehavior(CopyBehavior copyBehavior) {
        _prefs.edit().putInt("pref_current_copy_behavior", copyBehavior.ordinal()).apply();
    }

    public boolean isMinimizeOnCopyEnabled() {
        return _prefs.getBoolean("pref_minimize_on_copy", false);
    }

    /**
     * Returns after how many seconds a copied code is cleared from the clipboard, or 0 if
     * the clipboard should not be cleared automatically.
     */
    public int getClipboardClearTime() {
        return _prefs.getInt("pref_clipboard_clear_time", 45);
    }

    public void setClipboardClearTime(int seconds) {
        _prefs.edit().putInt("pref_clipboard_clear_time", seconds).apply();
    }

    public void setGroupFilter(Set<UUID> groupFilter) {
        JSONArray json = new JSONArray(groupFilter);
        _prefs.edit().putString("pref_group_filter_uuids", json.toString()).apply();
    }

    public Set<UUID> getGroupFilter() {
        String raw = _prefs.getString("pref_group_filter_uuids", null);
        if (raw == null || raw.isEmpty()) {
            return Collections.emptySet();
        }

        try {
            JSONArray json = new JSONArray(raw);
            Set<UUID> filter = new HashSet<>();
            for (int i = 0; i < json.length(); i++) {
                filter.add(json.isNull(i) ? null : UUID.fromString(json.getString(i)));
            }
            return filter;
        } catch (JSONException e) {
            return Collections.emptySet();
        }
    }

    @NonNull
    public BackupsVersioningStrategy getBackupVersioningStrategy() {
        Uri uri = getBackupsLocation();
        if (uri == null) {
            return BackupsVersioningStrategy.UNDEFINED;
        }
        if (DocumentsContractCompat.isTreeUri(uri)) {
            return BackupsVersioningStrategy.MULTIPLE_BACKUPS;
        } else {
            return BackupsVersioningStrategy.SINGLE_BACKUP;
        }
    }

    public static class BackupResult {
        private final Date _time;
        private boolean _isBuiltIn;
        private final String _error;
        private String _errorClass;
        private String _errorMessage;
        private final boolean _isPermissionError;

        public BackupResult(@Nullable Exception e) {
            this(new Date(), e == null ? null : e.toString(),
                    e instanceof VaultBackupPermissionException || e instanceof SyncPermissionException);
            _errorClass = e == null ? null : e.getClass().getName();
            _errorMessage = e == null ? null : e.getMessage();
        }

        public static BackupResult syncFailure(Throwable e) {
            String errorClass = e.getClass().getName();
            return new BackupResult(new Date(), errorClass + ": " + sanitizeSyncMessage(errorClass, e.getMessage()),
                    e instanceof SyncPermissionException);
        }

        private static String sanitizeSyncMessage(@Nullable String errorClass, @Nullable String rawMessage) {
            if (com.beemdevelopment.aegis.vault.sync.SyncCredentialException.class.getName().equals(errorClass)) {
                return com.beemdevelopment.aegis.vault.sync.SyncCredentialException.SAFE_MESSAGE;
            }
            if (com.beemdevelopment.aegis.vault.sync.VaultSyncManager.MissingCloudFileException.class.getName().equals(errorClass)) {
                return "Cloud file missing; explicit recreation required";
            }
            if (com.beemdevelopment.aegis.vault.sync.SyncUnsupportedServerException.class.getName().equals(errorClass)) {
                return com.beemdevelopment.aegis.vault.sync.SyncUnsupportedServerException.SAFE_MESSAGE;
            }
            if (rawMessage != null) {
                if (com.beemdevelopment.aegis.vault.sync.SyncAuthException.class.getName().equals(errorClass)
                        && rawMessage.matches("HTTP (401|403) (?:[A-Za-z0-9.-]+|\\[[0-9A-Fa-f:.%]+\\])")) {
                    return rawMessage;
                }
                if (com.beemdevelopment.aegis.vault.sync.SyncTransportException.class.getName().equals(errorClass)) {
                    if ("Cloud file missing; explicit recreation required".equals(rawMessage)
                            || "Cloud file exceeds 8 MB".equals(rawMessage)
                            || rawMessage.matches("TLS certificate invalid (?:[A-Za-z0-9.-]+|\\[[0-9A-Fa-f:.%]+\\])")
                            || rawMessage.matches("HTTP (404|409) (?:[A-Za-z0-9.-]+|\\[[0-9A-Fa-f:.%]+\\]) directory missing")
                            || rawMessage.matches("HTTP 507 (?:[A-Za-z0-9.-]+|\\[[0-9A-Fa-f:.%]+\\]) storage full")
                            || "Redirect rejected".equals(rawMessage)) {
                        return rawMessage;
                    }
                }
            }
            return "Sync failed";
        }

        private BackupResult(Date time, @Nullable String error, boolean isPermissionError) {
            _time = time;
            _error = error;
            if (error != null) {
                String[] parts = error.split(": ", 2);
                _errorClass = parts[0];
                _errorMessage = parts.length > 1 ? parts[1] : null;
            }
            _isPermissionError = isPermissionError;
        }

        @Nullable
        public String getError() {
            return _error;
        }

        public boolean isSuccessful() {
            return _error == null;
        }

        public Date getTime() {
            return _time;
        }

        public String getElapsedSince(Context context) {
            return TimeUtils.getElapsedSince(context, _time);
        }

        public boolean isBuiltIn() {
            return _isBuiltIn;
        }

        private void setIsBuiltIn(boolean isBuiltIn) {
            _isBuiltIn = isBuiltIn;
        }

        public boolean isPermissionError() {
            return _isPermissionError;
        }

        public String toJson() {
            JSONObject obj = new JSONObject();

            try {
                obj.put("time", _time.getTime());
                obj.put("error", _error == null ? JSONObject.NULL : _error);
                obj.put("isPermissionError", _isPermissionError);
            } catch (JSONException e) {
                throw new RuntimeException(e);
            }

            return obj.toString();
        }

        public static BackupResult fromJson(String json) throws JSONException {
            JSONObject obj = new JSONObject(json);
            long time = obj.getLong("time");
            String error = JsonUtils.optString(obj, "error");
            boolean isPermissionError = obj.optBoolean("isPermissionError");
            return new BackupResult(new Date(time), error, isPermissionError);
        }
    }

    public enum CodeGrouping {
        HALVES(-1),
        NO_GROUPING(-2),
        GROUPING_TWOS(2),
        GROUPING_THREES(3),
        GROUPING_FOURS(4);

        private final int _value;
        CodeGrouping(int value) {
            _value = value;
        }

        public int getValue() {
            return _value;
        }
    }
}
