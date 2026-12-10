package com.beemdevelopment.aegis.helpers;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import com.beemdevelopment.aegis.R;

import java.util.concurrent.TimeUnit;

/**
 * The notice that asks for support on Ko-fi. It only shows up once the app has been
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
     * Opens the Ko-fi page in the browser. The app itself has no internet access.
     */
    public static void openSupportPage(Context context) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(context.getString(R.string.kofi_url)));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            context.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(context, R.string.support_no_browser, Toast.LENGTH_SHORT).show();
        }
    }
}
