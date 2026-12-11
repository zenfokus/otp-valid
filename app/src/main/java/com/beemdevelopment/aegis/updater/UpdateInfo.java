package com.beemdevelopment.aegis.updater;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * OTP Valid: a release on GitHub that offers an APK and its checksums.
 */
public class UpdateInfo {
    static final String SUMS_NAME = "SHA256SUMS";
    private static final int MAX_NOTES_LINES = 8;
    private static final int MAX_NOTES_LENGTH = 600;

    private final String _version;
    private final String _apkName;
    private final String _apkUrl;
    private final long _apkSize;
    private final String _sumsUrl;
    private final String _notes;

    UpdateInfo(String version, String apkName, String apkUrl, long apkSize, String sumsUrl, String notes) {
        _version = version;
        _apkName = apkName;
        _apkUrl = apkUrl;
        _apkSize = apkSize;
        _sumsUrl = sumsUrl;
        _notes = notes;
    }

    /**
     * Reads the answer of the GitHub API for a release.
     *
     * @return the release, or null if it is a draft or a pre-release, has no readable version
     * or lacks the APK or SHA256SUMS at an allowed address
     */
    @Nullable
    public static UpdateInfo fromJson(@NonNull JSONObject release, @NonNull UpdateEndpoints endpoints) throws JSONException {
        if (release.optBoolean("draft", false) || release.optBoolean("prerelease", false)) {
            return null;
        }
        String tag = release.getString("tag_name");
        int[] parsed = Versions.parse(tag);
        if (parsed == null) {
            return null;
        }
        String version = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;

        String expectedApk = "otp-valid-" + version + ".apk";
        String apkUrl = null;
        long apkSize = -1;
        String sumsUrl = null;
        JSONArray assets = release.optJSONArray("assets");
        if (assets == null) {
            return null;
        }
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            String name = asset.optString("name");
            String url = asset.optString("browser_download_url", null);
            if (!endpoints.isReleaseAsset(url)) {
                continue;
            }
            if (name.equals(expectedApk)) {
                apkUrl = url;
                apkSize = asset.optLong("size", -1);
            } else if (name.equals(SUMS_NAME)) {
                sumsUrl = url;
            }
        }
        if (apkUrl == null || sumsUrl == null) {
            return null;
        }

        return new UpdateInfo(version, expectedApk, apkUrl, apkSize, sumsUrl, summarizeNotes(release.optString("body", "")));
    }

    /**
     * Keeps the first list of the release notes, as plain lines, or the first paragraph if
     * there is no list.
     */
    @NonNull
    static String summarizeNotes(@Nullable String body) {
        if (body == null) {
            return "";
        }
        List<String> items = new ArrayList<>();
        String paragraph = null;
        boolean inList = false;
        for (String raw : body.replace("\r", "").split("\n")) {
            String line = raw.trim();
            boolean item = line.startsWith("- ") || line.startsWith("* ");
            if (item) {
                inList = true;
                if (items.size() < MAX_NOTES_LINES) {
                    items.add("• " + stripMarkdown(line.substring(2)));
                }
            } else if (inList) {
                break;
            } else if (paragraph == null && !line.isEmpty() && !line.startsWith("#")) {
                paragraph = stripMarkdown(line);
            }
        }

        String result = items.isEmpty() ? (paragraph == null ? "" : paragraph) : String.join("\n", items);
        if (result.length() > MAX_NOTES_LENGTH) {
            result = result.substring(0, MAX_NOTES_LENGTH).trim() + "…";
        }
        return result;
    }

    private static String stripMarkdown(String text) {
        return text.replaceAll("\\[([^\\]]*)]\\([^)]*\\)", "$1")
                .replace("**", "")
                .replace("`", "")
                .trim();
    }

    public String getVersion() {
        return _version;
    }

    public String getApkName() {
        return _apkName;
    }

    public String getApkUrl() {
        return _apkUrl;
    }

    /**
     * @return the size GitHub states for the APK, or -1
     */
    public long getApkSize() {
        return _apkSize;
    }

    public String getSumsUrl() {
        return _sumsUrl;
    }

    public String getNotes() {
        return _notes;
    }
}
