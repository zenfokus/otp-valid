package com.beemdevelopment.aegis.ui.dialogs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.vault.sync.SyncAuthException;
import com.beemdevelopment.aegis.vault.sync.SyncTransportException;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class WebDavDialogTest {
    @Test
    public void validateAndNormalizeUrl_rejectsHttpAndUserinfo() {
        WebDavDialog.UrlValidation http = WebDavDialog.validateAndNormalizeUrl("http://cloud.example/aegis-sync.json");
        assertNull(http.uri);
        assertEquals(R.string.webdav_error_https_required, http.errorRes);

        WebDavDialog.UrlValidation userInfo = WebDavDialog.validateAndNormalizeUrl("https://alice:secret@cloud.example/aegis-sync.json");
        assertNull(userInfo.uri);
        assertEquals(R.string.webdav_error_no_userinfo, userInfo.errorRes);

        WebDavDialog.UrlValidation query = WebDavDialog.validateAndNormalizeUrl("https://cloud.example/aegis-sync.json?token=1");
        assertNull(query.uri);
        assertEquals(R.string.webdav_error_url_invalid, query.errorRes);

        WebDavDialog.UrlValidation empty = WebDavDialog.validateAndNormalizeUrl("   ");
        assertNull(empty.uri);
        assertEquals(R.string.webdav_error_url_required, empty.errorRes);
    }

    @Test
    public void validateAndNormalizeUrl_appendsDefaultFilenameForFolder() {
        WebDavDialog.UrlValidation folder = WebDavDialog.validateAndNormalizeUrl("https://CLOUD.EXAMPLE/remote.php/dav/files/alice/");
        assertEquals(0, folder.errorRes);
        assertNotNull(folder.uri);
        assertEquals("https://cloud.example/remote.php/dav/files/alice/aegis-sync.json", folder.uri.toString());

        WebDavDialog.UrlValidation file = WebDavDialog.validateAndNormalizeUrl("https://cloud.example/dav/custom.json");
        assertEquals(0, file.errorRes);
        assertNotNull(file.uri);
        assertEquals("https://cloud.example/dav/custom.json", file.uri.toString());
    }

    @Test
    public void formatHostAndFile_formatsSummary() {
        assertEquals("cloud.example · aegis-sync.json",
                WebDavDialog.formatHostAndFile(Uri.parse("https://cloud.example/remote.php/dav/files/alice/aegis-sync.json")));
    }

    @Test
    public void unsupportedServerHasLocalizedErrorAndSafePersistedMessage() {
        com.beemdevelopment.aegis.vault.sync.SyncUnsupportedServerException error =
                new com.beemdevelopment.aegis.vault.sync.SyncUnsupportedServerException();
        assertEquals(com.beemdevelopment.aegis.R.string.webdav_error_strong_etag_required,
                WebDavDialog.mapTestError(error));
        Preferences prefs = new Preferences(ApplicationProvider.getApplicationContext());
        prefs.setSyncLastResult(Preferences.BackupResult.syncFailure(error));
        assertTrue(prefs.getSyncLastResult().getError().contains(error.SAFE_MESSAGE));
    }

    @Test
    public void syncLastResult_preservesSafeWebDavErrorsAndSanitizesUnknown() {
        Preferences prefs = new Preferences(ApplicationProvider.getApplicationContext());
        prefs.clearSyncState(true);

        prefs.setSyncLastResult(Preferences.BackupResult.syncFailure(new SyncAuthException("HTTP 401 cloud.example")));
        assertTrue(prefs.getSyncLastResult().getError().contains("HTTP 401 cloud.example"));

        prefs.setSyncLastResult(Preferences.BackupResult.syncFailure(new SyncTransportException("TLS certificate invalid cloud.example")));
        assertTrue(prefs.getSyncLastResult().getError().contains("TLS certificate invalid cloud.example"));

        prefs.setSyncLastResult(Preferences.BackupResult.syncFailure(new SyncTransportException("Cloud file missing; explicit recreation required")));
        assertTrue(prefs.getSyncLastResult().getError().contains("Cloud file missing"));

        prefs.setSyncLastResult(Preferences.BackupResult.syncFailure(new SyncTransportException("SECRET_TOKEN")));
        assertFalse(prefs.getSyncLastResult().getError().contains("SECRET_TOKEN"));
        assertTrue(prefs.getSyncLastResult().getError().contains("Sync failed"));
    }
}
