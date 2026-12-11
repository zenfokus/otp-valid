package com.beemdevelopment.aegis.updater;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

public class UpdateInfoTest {
    private static final String BASE = "https://github.com/zenfokus/otp-valid/releases/download/";
    private static final String BODY = "First stable release.\r\n\r\n## What's new\r\n"
            + "- Home screen widget\r\n- **Bold** and [a link](https://example.com)\r\n- `Code`\r\n\r\n"
            + "## Verify the download\r\n- APK SHA-256: `abc`\r\n";

    private static JSONObject release(String tag, String... assetNames) throws JSONException {
        JSONArray assets = new JSONArray();
        for (String name : assetNames) {
            assets.put(new JSONObject()
                    .put("name", name)
                    .put("size", 8003152)
                    .put("browser_download_url", BASE + tag + "/" + name));
        }
        return new JSONObject()
                .put("tag_name", tag)
                .put("draft", false)
                .put("prerelease", false)
                .put("body", BODY)
                .put("assets", assets);
    }

    @Test
    public void readsARelease() throws JSONException {
        UpdateInfo info = UpdateInfo.fromJson(release("v1.0.1", "otp-valid-1.0.1.apk", "SHA256SUMS"), UpdateEndpoints.github());
        assertNotNull(info);
        assertEquals("1.0.1", info.getVersion());
        assertEquals("otp-valid-1.0.1.apk", info.getApkName());
        assertEquals(BASE + "v1.0.1/otp-valid-1.0.1.apk", info.getApkUrl());
        assertEquals(BASE + "v1.0.1/SHA256SUMS", info.getSumsUrl());
        assertEquals(8003152, info.getApkSize());
        assertEquals("• Home screen widget\n• Bold and a link\n• Code", info.getNotes());
    }

    @Test
    public void skipsDraftsAndPreReleases() throws JSONException {
        assertNull(UpdateInfo.fromJson(release("v1.0.1", "otp-valid-1.0.1.apk", "SHA256SUMS").put("prerelease", true), UpdateEndpoints.github()));
        assertNull(UpdateInfo.fromJson(release("v1.0.1", "otp-valid-1.0.1.apk", "SHA256SUMS").put("draft", true), UpdateEndpoints.github()));
    }

    @Test
    public void needsTheApkAndTheChecksums() throws JSONException {
        assertNull(UpdateInfo.fromJson(release("v1.0.1", "SHA256SUMS"), UpdateEndpoints.github()));
        assertNull(UpdateInfo.fromJson(release("v1.0.1", "otp-valid-1.0.1.apk"), UpdateEndpoints.github()));
        assertNull(UpdateInfo.fromJson(release("v1.0.1", "otp-valid-1.0.0.apk", "SHA256SUMS"), UpdateEndpoints.github()));
        assertNull(UpdateInfo.fromJson(release("nightly", "otp-valid-nightly.apk", "SHA256SUMS"), UpdateEndpoints.github()));
    }

    @Test
    public void ignoresAssetsFromOtherPlaces() throws JSONException {
        JSONObject json = release("v1.0.1", "otp-valid-1.0.1.apk", "SHA256SUMS");
        json.getJSONArray("assets").getJSONObject(0)
                .put("browser_download_url", "https://example.com/otp-valid-1.0.1.apk");
        assertNull(UpdateInfo.fromJson(json, UpdateEndpoints.github()));
    }

    @Test
    public void summarizesNotesWithoutAList() {
        assertEquals("Bug fixes and a link", UpdateInfo.summarizeNotes("## Changes\n\nBug fixes and [a link](https://x)\n\nMore text"));
        assertEquals("", UpdateInfo.summarizeNotes(null));
        assertEquals("", UpdateInfo.summarizeNotes(""));
    }

    @Test
    public void limitsLongNotes() {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            body.append("- item ").append(i).append('\n');
        }
        assertEquals(8, UpdateInfo.summarizeNotes(body.toString()).split("\n").length);
    }
}
