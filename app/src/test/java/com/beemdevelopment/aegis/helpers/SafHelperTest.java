package com.beemdevelopment.aegis.helpers;

import static org.junit.Assert.assertEquals;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class SafHelperTest {
    private static final String TEST_AUTHORITY = "com.beemdevelopment.aegis.test.saf";

    @Test
    public void testResolveFileDisplayNamePrefersQueriedDisplayName() {
        Uri uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3Avault.json");
        assertEquals("vault-sync.json", SafHelper.resolveFileDisplayName(uri, "vault-sync.json", "fallback.json"));
    }

    @Test
    public void testResolveFileDisplayNameFallsBackToDocumentFileName() {
        Uri uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3Avault.json");
        assertEquals("fallback.json", SafHelper.resolveFileDisplayName(uri, "   ", "fallback.json"));
    }

    @Test
    public void testResolveFileDisplayNameFallsBackToDecodedUri() {
        Uri uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3AFolder%2Fvault.json");
        assertEquals(
                "content://com.android.externalstorage.documents/document/primary:Folder/vault.json",
                SafHelper.resolveFileDisplayName(uri, null, "")
        );
    }

    @Test
    public void testResolveFileDisplayNameUsesLastSegmentForFileUri() {
        Uri uri = Uri.parse("file:///storage/emulated/0/Backups/aegis-sync.json");
        assertEquals("aegis-sync.json", SafHelper.resolveFileDisplayName(uri, null, null));
    }

    @Test
    public void testGetFileDisplayNameQueriesContentProvider() {
        Robolectric.buildContentProvider(FakeDisplayNameProvider.class).create(TEST_AUTHORITY);
        Context context = ApplicationProvider.getApplicationContext();

        Uri namedUri = Uri.parse("content://" + TEST_AUTHORITY + "/named/123");
        assertEquals("otp-sync.json", SafHelper.getFileDisplayName(context, namedUri));

        Uri unnamedUri = Uri.parse("content://" + TEST_AUTHORITY + "/unnamed/primary%3A456");
        assertEquals(
                "content://" + TEST_AUTHORITY + "/unnamed/primary:456",
                SafHelper.getFileDisplayName(context, unnamedUri)
        );
    }

    public static class FakeDisplayNameProvider extends ContentProvider {
        @Override
        public boolean onCreate() {
            return true;
        }

        @Nullable
        @Override
        public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection,
                            @Nullable String[] selectionArgs, @Nullable String sortOrder) {
            MatrixCursor cursor = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME});
            if (uri.getPath() != null && uri.getPath().startsWith("/named/")) {
                cursor.addRow(new Object[]{"otp-sync.json"});
            }
            return cursor;
        }

        @Nullable
        @Override
        public String getType(@NonNull Uri uri) {
            return "application/json";
        }

        @Nullable
        @Override
        public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
            return null;
        }

        @Override
        public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
            return 0;
        }

        @Override
        public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection,
                          @Nullable String[] selectionArgs) {
            return 0;
        }
    }
}
