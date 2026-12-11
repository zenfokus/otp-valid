package com.beemdevelopment.aegis.helpers;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.ui.dialogs.OptionsBottomSheet;

import java.util.concurrent.TimeUnit;

/**
 * The notice that asks for support (a GitHub star or Ko-fi). It only shows up once the app has been
 * in use for a while.
 */
public final class SupportHint {
    public static final long MIN_USAGE_MILLIS = TimeUnit.DAYS.toMillis(14);
    public static final int MIN_LAUNCHES = 10;

    private SupportHint() {

    }

    /**
     * @param enabled          whether the notice is turned on in the settings
     * @param hiddenThisLaunch whether it was hidden until the next launch
     * @param firstLaunchTime  the time of the first launch, or 0 if unknown
     * @param launchCount      how often the app was launched
     * @param now              the current time
     */
    public static boolean shouldShow(boolean enabled, boolean hiddenThisLaunch, long firstLaunchTime, int launchCount, long now) {
        if (!enabled || hiddenThisLaunch) {
            return false;
        }
        if (launchCount >= MIN_LAUNCHES) {
            return true;
        }
        return firstLaunchTime > 0 && now - firstLaunchTime >= MIN_USAGE_MILLIS;
    }

    /**
     * Offers the ways to support the app: a star on GitHub and Ko-fi. Both open in the browser.
     */
    public static void openSupportPage(Context context) {
        new OptionsBottomSheet(context)
                .setTitle(R.string.support_title)
                .addOption(R.drawable.ic_outline_star_24, R.string.support_github_star,
                        () -> openUrl(context, context.getString(R.string.github_url)))
                .addQuietOption(R.drawable.ic_otp_heart, R.string.kofi_name,
                        () -> openUrl(context, context.getString(R.string.kofi_url)))
                .show();
    }

    private static void openUrl(Context context, String url) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            context.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(context, R.string.support_no_browser, Toast.LENGTH_SHORT).show();
        }
    }
}
