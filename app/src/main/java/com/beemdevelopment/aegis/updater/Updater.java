package com.beemdevelopment.aegis.updater;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.beemdevelopment.aegis.BuildConfig;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.ui.dialogs.Dialogs;
import com.beemdevelopment.aegis.ui.dialogs.FormSheet;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * OTP Valid: the in-app updater of the GitHub build. After the user agreed once, it looks for
 * a new release at most once a day when the vault opens; the user can also check by hand.
 * Nothing is sent but the request for the latest release and the downloads.
 */
public final class Updater {
    static final long CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000;
    private static final int MIN_LAUNCHES_FOR_CONSENT = 2;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean CHECKING = new AtomicBoolean(false);
    private static boolean _consentShown;

    private Updater() {

    }

    public static boolean isAvailable() {
        return BuildConfig.UPDATER;
    }

    /**
     * Called when the unlocked vault shows. Asks once whether to check automatically, and then
     * checks if that is turned on and the last check is a day ago.
     */
    public static void onVaultShown(@NonNull Activity activity, @NonNull Preferences prefs) {
        if (!isAvailable()) {
            return;
        }
        if (!prefs.isUpdatePromptShown()) {
            if (!_consentShown && prefs.getLaunchCount() >= MIN_LAUNCHES_FOR_CONSENT) {
                _consentShown = true;
                showConsent(activity, prefs);
            }
            return;
        }
        if (prefs.isUpdateCheckEnabled() && isCheckDue(prefs.getUpdateLastCheck(), System.currentTimeMillis())) {
            check(activity, prefs, false);
        }
    }

    static boolean isCheckDue(long lastCheck, long now) {
        return lastCheck > now || now - lastCheck >= CHECK_INTERVAL_MS;
    }

    private static void showConsent(@NonNull Activity activity, @NonNull Preferences prefs) {
        FormSheet sheet = new FormSheet(activity).setTitle(R.string.update_consent_title);
        sheet.setPrimary(R.string.yes, () -> {
            prefs.setUpdateCheckEnabled(true);
            sheet.dismiss();
            check(activity, prefs, false);
        });
        sheet.setSecondary(R.string.no, sheet::dismiss);
        sheet.setOnDismiss(d -> prefs.setUpdatePromptShown(true));
        sheet.show();
    }

    /**
     * Looks for a new release. When asked by hand, the user also learns when there is none or
     * the check failed; automatic checks stay silent then.
     */
    public static void check(@NonNull Activity activity, @NonNull Preferences prefs, boolean manual) {
        if (!isAvailable() || !CHECKING.compareAndSet(false, true)) {
            return;
        }
        prefs.setUpdateLastCheck(System.currentTimeMillis());
        UpdateClient client = UpdateClient.create(activity);
        Handler main = new Handler(Looper.getMainLooper());
        EXECUTOR.execute(() -> {
            UpdateInfo info = null;
            boolean failed = false;
            try {
                info = client.fetchLatest();
            } catch (UpdateClient.NoReleaseException e) {
                info = null;
            } catch (Exception e) {
                failed = true;
            } finally {
                CHECKING.set(false);
            }

            UpdateInfo result = info;
            boolean error = failed;
            main.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (result != null && Versions.isNewer(result.getVersion(), BuildConfig.VERSION_NAME)) {
                    showUpdate(activity, result);
                } else if (manual) {
                    Toast.makeText(activity, error ? R.string.update_check_failed : R.string.update_none, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private static void showUpdate(@NonNull Activity activity, @NonNull UpdateInfo info) {
        FormSheet sheet = new FormSheet(activity)
                .setTitle(activity.getString(R.string.update_available, info.getVersion()))
                .setMessage(info.getNotes().isEmpty() ? null : info.getNotes());
        sheet.setPrimary(R.string.update_action, () -> download(activity, sheet, info));
        sheet.setSecondary(R.string.update_later, sheet::dismiss);
        sheet.show();
    }

    private static void download(@NonNull Activity activity, @NonNull FormSheet sheet, @NonNull UpdateInfo info) {
        UpdateClient client = UpdateClient.create(activity);
        File dir = new File(activity.getCacheDir(), "updates");
        deleteContents(dir);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File apk = new File(dir, info.getApkName());
        AtomicBoolean handedOver = new AtomicBoolean(false);

        sheet.setTitle(R.string.update_downloading).setMessage(null);
        LinearProgressIndicator progress = (LinearProgressIndicator) sheet.inflate(R.layout.view_download_progress);
        sheet.getPrimaryButton().setVisibility(View.GONE);
        sheet.setSecondary(android.R.string.cancel, sheet::dismiss);
        sheet.setOnDismiss(d -> {
            client.cancel();
            if (!handedOver.get()) {
                //noinspection ResultOfMethodCallIgnored
                apk.delete();
            }
        });

        Handler main = new Handler(Looper.getMainLooper());
        EXECUTOR.execute(() -> {
            Exception error = null;
            try {
                client.downloadApk(info, apk, (done, total) -> {
                    long size = total > 0 ? total : info.getApkSize();
                    if (size > 0) {
                        main.post(() -> {
                            progress.setIndeterminate(false);
                            progress.setProgressCompat((int) Math.min(100, done * 100 / size), true);
                        });
                    }
                });
                UpdateVerifier.checkApk(activity, apk);
            } catch (Exception e) {
                error = e;
                //noinspection ResultOfMethodCallIgnored
                apk.delete();
            }

            Exception failure = error;
            main.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed() || client.isCancelled()) {
                    return;
                }
                if (failure != null) {
                    sheet.dismiss();
                    Dialogs.showErrorDialog(activity, R.string.update_failed, failure);
                    return;
                }
                progress.setVisibility(View.GONE);
                sheet.setTitle(activity.getString(R.string.update_available, info.getVersion()));
                sheet.setPrimary(R.string.update_install, () -> install(activity, sheet, apk, handedOver));
                sheet.setSecondary(R.string.update_later, sheet::dismiss);
                install(activity, sheet, apk, handedOver);
            });
        });
    }

    private static void install(@NonNull Activity activity, @NonNull FormSheet sheet, @NonNull File apk,
                                @NonNull AtomicBoolean handedOver) {
        if (!UpdateInstaller.canInstall(activity)) {
            // the sheet stays open, so the user can tap install after allowing it
            activity.startActivity(UpdateInstaller.getPermissionIntent(activity));
            return;
        }
        if (!apk.isFile() || !handedOver.compareAndSet(false, true)) {
            return;
        }
        sheet.dismiss();
        Handler main = new Handler(Looper.getMainLooper());
        EXECUTOR.execute(() -> {
            try {
                UpdateInstaller.install(activity.getApplicationContext(), apk);
            } catch (Exception e) {
                main.post(() -> {
                    if (!activity.isFinishing() && !activity.isDestroyed()) {
                        Dialogs.showErrorDialog(activity, R.string.update_failed, e);
                    }
                });
            }
        });
    }

    private static void deleteContents(@NonNull File dir) {
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }
}
