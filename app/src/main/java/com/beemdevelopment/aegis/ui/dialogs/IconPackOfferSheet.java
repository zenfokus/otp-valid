package com.beemdevelopment.aegis.ui.dialogs;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.icons.IconPack;
import com.beemdevelopment.aegis.icons.IconPackDownloader;
import com.beemdevelopment.aegis.icons.IconPackExistsException;
import com.beemdevelopment.aegis.icons.IconPackManager;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * OTP Valid: offers the aegis-icons pack. The app does not ship it: on request it downloads
 * the official release (see {@link IconPackDownloader}), or the user picks a ZIP file.
 */
public final class IconPackOfferSheet {
    private IconPackOfferSheet() {

    }

    public interface Listener {
        void onInstalled(IconPack pack);
    }

    /**
     * @param onChoose opens the file picker for a ZIP
     * @param onNotNow called when the user turns the offer down, or null to leave that choice out
     */
    public static void show(@NonNull Context context, @NonNull IconPackManager manager, @NonNull Listener listener,
                            @NonNull Runnable onChoose, @Nullable Runnable onNotNow) {
        OptionsBottomSheet sheet = new OptionsBottomSheet(context)
                .setTitle(R.string.icon_pack_offer_title)
                .addOption(R.drawable.ic_outline_download_24, R.string.icon_pack_offer_download,
                        () -> download(context, manager, listener))
                .addExtraOption(R.drawable.ic_folder_zip, R.string.icon_pack_offer_choose, onChoose);
        if (onNotNow != null) {
            sheet.addExtraOption(0, R.string.icon_pack_offer_not_now, onNotNow);
        }
        sheet.show();
    }

    private static void download(Context context, IconPackManager manager, Listener listener) {
        IconPackDownloader downloader = new IconPackDownloader();
        FormSheet sheet = new FormSheet(context).setTitle(R.string.icon_pack_downloading);
        LinearProgressIndicator progress = (LinearProgressIndicator) sheet.inflate(R.layout.view_download_progress);
        sheet.setSecondary(android.R.string.cancel, sheet::cancel)
                .setOnCancel(d -> downloader.cancel());
        sheet.show();

        Handler main = new Handler(Looper.getMainLooper());
        ExecutorService executor = Executors.newSingleThreadExecutor();
        File file = new File(context.getCacheDir(), "aegis-icons-download.zip");
        executor.execute(() -> {
            IconPack pack = null;
            Exception error = null;
            try {
                downloader.download(file, (done, total) -> {
                    if (total > 0) {
                        main.post(() -> {
                            progress.setIndeterminate(false);
                            progress.setProgressCompat((int) (done * 100 / total), true);
                        });
                    }
                });
                try {
                    pack = manager.importPack(file);
                } catch (IconPackExistsException e) {
                    pack = e.getIconPack();
                }
            } catch (Exception e) {
                error = e;
            } finally {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                executor.shutdown();
            }

            IconPack result = pack;
            Exception failure = error;
            main.post(() -> {
                sheet.dismiss();
                if (result != null) {
                    listener.onInstalled(result);
                } else if (failure != null && !downloader.isCancelled()) {
                    Dialogs.showErrorDialog(context, R.string.icon_pack_import_error, failure);
                }
            });
        });
    }
}
