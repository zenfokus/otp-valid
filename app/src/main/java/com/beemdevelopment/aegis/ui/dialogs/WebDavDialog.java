package com.beemdevelopment.aegis.ui.dialogs;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.EditTextHelper;
import com.beemdevelopment.aegis.vault.sync.SyncAuthException;
import com.beemdevelopment.aegis.vault.sync.SyncTarget;
import com.beemdevelopment.aegis.vault.sync.SyncTransportException;
import com.beemdevelopment.aegis.vault.sync.WebDavCredentialStore;
import com.beemdevelopment.aegis.vault.sync.WebDavSyncTarget;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.net.URI;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class WebDavDialog {
    public static final String DEFAULT_FILENAME = "aegis-sync.json";

    private WebDavDialog() {}

    public interface Listener {
        /** Caller takes ownership of password and must wipe it. */
        void onWebDavConfigured(@NonNull Uri uri, @NonNull String username, @NonNull char[] password);
    }

    public static void showTargetChoiceDialog(
            @NonNull Context context,
            @StringRes int titleRes,
            @NonNull Runnable onSaf,
            @NonNull Runnable onWebDav) {
        String[] items = new String[] {
                context.getString(R.string.sync_target_saf),
                context.getString(R.string.sync_target_webdav)
        };
        Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(context)
                .setTitle(titleRes)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        onSaf.run();
                    } else if (which == 1) {
                        onWebDav.run();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create());
    }

    public static void show(
            @NonNull Context context,
            @StringRes int titleRes,
            @Nullable Uri fixedUri,
            @Nullable String initialUser,
            @NonNull Listener listener) {
        View view = LayoutInflater.from(new MaterialAlertDialogBuilder(context).getContext())
                .inflate(R.layout.dialog_webdav, null);

        TextInputLayout urlLayout = view.findViewById(R.id.text_webdav_url_layout);
        TextInputEditText urlInput = view.findViewById(R.id.text_webdav_url);
        TextInputLayout userLayout = view.findViewById(R.id.text_webdav_user_layout);
        TextInputEditText userInput = view.findViewById(R.id.text_webdav_user);
        TextInputLayout passwordLayout = view.findViewById(R.id.text_webdav_password_layout);
        TextInputEditText passwordInput = view.findViewById(R.id.text_webdav_password);
        Button testButton = view.findViewById(R.id.btn_webdav_test);
        ProgressBar testProgress = view.findViewById(R.id.progress_webdav_test);
        TextView testStatus = view.findViewById(R.id.text_webdav_test_status);

        if (fixedUri != null) {
            urlInput.setText(fixedUri.toString());
            urlInput.setEnabled(false);
            urlLayout.setEnabled(false);
            urlLayout.setHelperText(null);
        }
        if (initialUser != null) {
            userInput.setText(initialUser);
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(titleRes)
                .setView(view)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler mainHandler = new Handler(Looper.getMainLooper());
        dialog.setOnDismissListener(d -> {
            executor.shutdownNow();
            if (passwordInput.getText() != null) {
                passwordInput.getText().clear();
            }
        });

        dialog.setOnShowListener(d -> {
            Button positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);

            testButton.setOnClickListener(v -> {
                ValidatedInput input = validateInputs(context, fixedUri, urlLayout, urlInput, userLayout, userInput, passwordLayout, passwordInput);
                if (input == null) {
                    return;
                }
                testButton.setEnabled(false);
                positiveButton.setEnabled(false);
                testProgress.setVisibility(View.VISIBLE);
                testStatus.setVisibility(View.GONE);

                executor.execute(() -> {
                    TestResult result = runConnectionTest(input.uri, input.user, input.password);
                    mainHandler.post(() -> {
                        if (!dialog.isShowing()) {
                            return;
                        }
                        testButton.setEnabled(true);
                        positiveButton.setEnabled(true);
                        testProgress.setVisibility(View.GONE);
                        testStatus.setVisibility(View.VISIBLE);
                        if (result.errorRes == 0) {
                            int color = MaterialColors.getColor(context, R.attr.colorSuccess, WebDavDialog.class.getName());
                            testStatus.setTextColor(color);
                            String fileState = context.getString(result.fileExists
                                    ? R.string.webdav_test_file_exists : R.string.webdav_test_file_new);
                            String certState = context.getString(R.string.webdav_test_cert_valid);
                            String etagState = context.getString(result.strongEtag
                                    ? R.string.webdav_test_etag_strong : R.string.webdav_test_etag_weak);
                            testStatus.setText(result.fileExists
                                    ? context.getString(R.string.webdav_test_summary_existing, fileState, certState, etagState)
                                    : context.getString(R.string.webdav_test_summary_new, fileState, certState));
                        } else {
                            int color = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, WebDavDialog.class.getName());
                            testStatus.setTextColor(color);
                            testStatus.setText(result.errorRes);
                        }
                    });
                });
            });

            positiveButton.setOnClickListener(v -> {
                ValidatedInput input = validateInputs(context, fixedUri, urlLayout, urlInput, userLayout, userInput, passwordLayout, passwordInput);
                if (input == null) {
                    return;
                }
                dialog.dismiss();
                listener.onWebDavConfigured(input.uri, input.user, input.password);
            });
        });

        Dialogs.showSecureDialog(dialog);
    }

    @Nullable
    private static ValidatedInput validateInputs(
            Context context,
            @Nullable Uri fixedUri,
            TextInputLayout urlLayout,
            TextInputEditText urlInput,
            TextInputLayout userLayout,
            TextInputEditText userInput,
            TextInputLayout passwordLayout,
            TextInputEditText passwordInput) {
        urlLayout.setError(null);
        userLayout.setError(null);
        passwordLayout.setError(null);

        Uri uri;
        if (fixedUri != null) {
            uri = fixedUri;
        } else {
            String rawUrl = urlInput.getText() == null ? "" : urlInput.getText().toString().trim();
            UrlValidation urlResult = validateAndNormalizeUrl(rawUrl);
            if (urlResult.errorRes != 0) {
                urlLayout.setError(context.getString(urlResult.errorRes));
                return null;
            }
            uri = urlResult.uri;
            if (!rawUrl.equals(uri.toString())) {
                urlInput.setText(uri.toString());
            }
        }

        String user = userInput.getText() == null ? "" : userInput.getText().toString().trim();
        if (user.isEmpty()) {
            userLayout.setError(context.getString(R.string.webdav_error_user_required));
            return null;
        }
        if (user.indexOf(':') >= 0) {
            userLayout.setError(context.getString(R.string.webdav_error_username_colon));
            return null;
        }

        char[] password = EditTextHelper.getEditTextChars(passwordInput);
        if (password.length == 0) {
            Arrays.fill(password, '\0');
            passwordLayout.setError(context.getString(R.string.webdav_error_password_required));
            return null;
        }

        return new ValidatedInput(uri, user, password);
    }

    public static UrlValidation validateAndNormalizeUrl(@Nullable String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return new UrlValidation(null, R.string.webdav_error_url_required);
        }
        String trimmed = rawUrl.trim();
        URI parsed;
        try {
            parsed = new URI(trimmed).normalize();
        } catch (Exception e) {
            return new UrlValidation(null, R.string.webdav_error_url_invalid);
        }
        if ("http".equalsIgnoreCase(parsed.getScheme())) {
            return new UrlValidation(null, R.string.webdav_error_https_required);
        }
        if (!"https".equalsIgnoreCase(parsed.getScheme())) {
            return new UrlValidation(null, R.string.webdav_error_https_required);
        }
        if (parsed.getRawUserInfo() != null) {
            return new UrlValidation(null, R.string.webdav_error_no_userinfo);
        }
        if (parsed.getHost() == null || parsed.getHost().isEmpty()) {
            return new UrlValidation(null, R.string.webdav_error_url_invalid);
        }
        if (parsed.getRawQuery() != null || parsed.getRawFragment() != null) {
            return new UrlValidation(null, R.string.webdav_error_url_invalid);
        }
        String path = parsed.getRawPath();
        if (path == null || path.isEmpty()) {
            path = "/" + DEFAULT_FILENAME;
        } else if (path.endsWith("/")) {
            path = path + DEFAULT_FILENAME;
        }
        String normalized = "https://" + parsed.getHost().toLowerCase(java.util.Locale.ROOT)
                + (parsed.getPort() == -1 || parsed.getPort() == 443 ? "" : ":" + parsed.getPort())
                + path;
        Uri androidUri = Uri.parse(normalized);
        try {
            WebDavCredentialStore.canonicalTarget(androidUri);
        } catch (Exception e) {
            return new UrlValidation(null, R.string.webdav_error_url_invalid);
        }
        return new UrlValidation(androidUri, 0);
    }

    private static TestResult runConnectionTest(Uri uri, String user, char[] password) {
        try {
            WebDavSyncTarget target = new WebDavSyncTarget(uri, user, password);
            SyncTarget.Remote observed = target.testConnection();
            return new TestResult(observed.tag != null, target.hasStrongEtag(), 0);
        } catch (Exception e) {
            return new TestResult(false, false, mapTestError(e));
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    @StringRes
    public static int mapTestError(@NonNull Exception e) {
        if (e instanceof com.beemdevelopment.aegis.vault.sync.SyncUnsupportedServerException) {
            return R.string.webdav_error_strong_etag_required;
        }
        if (e instanceof SyncAuthException) {
            return R.string.webdav_test_error_auth;
        }
        if (e instanceof SyncTransportException) {
            String msg = e.getMessage();
            if (msg != null) {
                if (msg.startsWith("TLS certificate invalid")) {
                    return R.string.webdav_test_error_tls;
                }
                if (msg.endsWith("directory missing")) {
                    return R.string.webdav_test_error_dir_missing;
                }
                if (msg.endsWith("storage full")) {
                    return R.string.webdav_test_error_storage_full;
                }
                if (msg.equals("Redirect rejected")) {
                    return R.string.webdav_test_error_redirect;
                }
            }
        }
        return R.string.webdav_test_error_connection;
    }

    @NonNull
    public static String formatHostAndFile(@NonNull Uri uri) {
        String host = uri.getHost();
        String file = uri.getLastPathSegment();
        if (TextUtils.isEmpty(host)) {
            return uri.toString();
        }
        if (TextUtils.isEmpty(file)) {
            return host;
        }
        return host + " · " + file;
    }

    public static final class UrlValidation {
        @Nullable public final Uri uri;
        @StringRes public final int errorRes;

        UrlValidation(@Nullable Uri uri, @StringRes int errorRes) {
            this.uri = uri;
            this.errorRes = errorRes;
        }
    }

    private static final class ValidatedInput {
        final Uri uri;
        final String user;
        final char[] password;

        ValidatedInput(Uri uri, String user, char[] password) {
            this.uri = uri;
            this.user = user;
            this.password = password;
        }
    }

    private static final class TestResult {
        final boolean fileExists;
        final boolean strongEtag;
        @StringRes final int errorRes;

        TestResult(boolean fileExists, boolean strongEtag, @StringRes int errorRes) {
            this.fileExists = fileExists;
            this.strongEtag = strongEtag;
            this.errorRes = errorRes;
        }
    }
}
