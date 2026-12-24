package com.beemdevelopment.aegis.helpers;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

public class SafHelper {
    private SafHelper() {

    }

    public static String getFileName(Context context, Uri uri) {
        if (uri.getScheme() != null && uri.getScheme().equals("content")) {
            try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int i = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (i != -1) {
                        return cursor.getString(i);
                    }
                }
            }
        }

        return uri.getLastPathSegment();
    }

    /**
     * Resolves a human-readable file name for {@code uri} using {@link OpenableColumns#DISPLAY_NAME}
     * and {@link DocumentFile#getName()}, falling back to the decoded URI string.
     */
    @NonNull
    public static String getFileDisplayName(@NonNull Context context, @NonNull Uri uri) {
        String queriedName = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index != -1) {
                        queriedName = cursor.getString(index);
                    }
                }
            } catch (RuntimeException ignored) {
                // Fall back to DocumentFile / URI if provider query fails or permission was revoked
            }
        }

        String documentName = null;
        if (queriedName == null || queriedName.trim().isEmpty()) {
            try {
                DocumentFile file = DocumentFile.fromSingleUri(context, uri);
                if (file != null) {
                    documentName = file.getName();
                }
            } catch (RuntimeException ignored) {
                // Fall back to URI
            }
        }

        return resolveFileDisplayName(uri, queriedName, documentName);
    }

    @NonNull
    static String resolveFileDisplayName(
            @NonNull Uri uri,
            @Nullable String queriedDisplayName,
            @Nullable String documentFileName
    ) {
        if (queriedDisplayName != null && !queriedDisplayName.trim().isEmpty()) {
            return queriedDisplayName;
        }
        if (documentFileName != null && !documentFileName.trim().isEmpty()) {
            return documentFileName;
        }
        if ("file".equals(uri.getScheme())) {
            String lastSegment = uri.getLastPathSegment();
            if (lastSegment != null && !lastSegment.trim().isEmpty()) {
                return lastSegment;
            }
        }
        return Uri.decode(uri.toString());
    }

    public static String getMimeType(Context context, Uri uri) {
        DocumentFile file = DocumentFile.fromSingleUri(context, uri);
        if (file != null) {
            String fileType = file.getType();
            if (fileType != null) {
                return fileType;
            }

            String ext = MimeTypeMap.getFileExtensionFromUrl(uri.toString());
            if (ext != null) {
                return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            }
        }

        return null;
    }
}
