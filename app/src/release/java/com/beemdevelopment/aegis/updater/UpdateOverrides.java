package com.beemdevelopment.aegis.updater;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.Set;

/**
 * OTP Valid: release builds always use GitHub and the release certificate. The debug version
 * of this class lets a test point the updater at a local server.
 */
final class UpdateOverrides {
    private UpdateOverrides() {

    }

    @Nullable
    static UpdateEndpoints getEndpoints(@NonNull Context context) {
        return null;
    }

    @NonNull
    static Set<String> getExtraCertificates(@NonNull Context context) {
        return Collections.emptySet();
    }
}
