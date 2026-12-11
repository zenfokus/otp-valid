package com.beemdevelopment.aegis.updater;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdateEndpointsTest {
    private final UpdateEndpoints _endpoints = UpdateEndpoints.github();

    @Test
    public void allowsHttpsToGitHub() {
        assertTrue(_endpoints.isAllowed(UpdateEndpoints.LATEST_RELEASE_URL));
        assertTrue(_endpoints.isAllowed("https://github.com/zenfokus/otp-valid/releases/download/v1.0.0/otp-valid-1.0.0.apk"));
        assertTrue(_endpoints.isAllowed("https://release-assets.githubusercontent.com/github-production-release-asset/1?sp=r"));
        assertTrue(_endpoints.isAllowed("https://objects.githubusercontent.com/x"));
        assertTrue(_endpoints.isAllowed("https://GitHub.com:443/x"));
    }

    @Test
    public void blocksOtherAddresses() {
        assertFalse(_endpoints.isAllowed("http://api.github.com/repos/zenfokus/otp-valid/releases/latest"));
        assertFalse(_endpoints.isAllowed("https://api.github.com.example.com/"));
        assertFalse(_endpoints.isAllowed("https://example.com/otp-valid.apk"));
        assertFalse(_endpoints.isAllowed("https://github.com:8443/x"));
        assertFalse(_endpoints.isAllowed("https://user@github.com/x"));
        assertFalse(_endpoints.isAllowed("ftp://github.com/x"));
        assertFalse(_endpoints.isAllowed("not a url"));
        assertFalse(_endpoints.isAllowed((String) null));
    }

    @Test
    public void releaseAssetsMustBelongToOtpValid() {
        assertTrue(_endpoints.isReleaseAsset("https://github.com/zenfokus/otp-valid/releases/download/v1.0.1/otp-valid-1.0.1.apk"));
        assertTrue(_endpoints.isReleaseAsset("https://github.com/zenfokus/otp-valid/releases/download/v1.0.1/SHA256SUMS"));
        assertFalse(_endpoints.isReleaseAsset("https://github.com/someone/otp-valid/releases/download/v1.0.1/otp-valid-1.0.1.apk"));
        assertFalse(_endpoints.isReleaseAsset("https://github.com/zenfokus/otp-valid/releases/download/../../../evil/x.apk"));
        assertFalse(_endpoints.isReleaseAsset("https://github.com/zenfokus/otp-valid/releases/download/v1/x.apk?redirect=1"));
        assertFalse(_endpoints.isReleaseAsset("https://objects.githubusercontent.com/zenfokus/otp-valid/releases/download/v1/x.apk"));
        assertFalse(_endpoints.isReleaseAsset("http://github.com/zenfokus/otp-valid/releases/download/v1/x.apk"));
        assertFalse(_endpoints.isReleaseAsset(null));
    }
}
