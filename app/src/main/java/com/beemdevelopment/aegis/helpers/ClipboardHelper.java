package com.beemdevelopment.aegis.helpers;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.receivers.ClipboardClearReceiver;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Copies sensitive text (OTP codes, otpauth URIs) to the clipboard and clears it again
 * after the time configured in the behavior settings.
 *
 * Clearing is scheduled twice: with a Handler on the main thread, which is exact as long
 * as the process lives, and with an AlarmManager alarm as a fallback for when the process
 * was killed in the meantime (e.g. after "minimize on copy"). Whichever fires first clears
 * the clipboard and cancels the other.
 */
public final class ClipboardHelper {
    /** Selectable clear times in seconds, 0 means off. Matches R.array.pref_clipboard_clear_time_titles. */
    public static final int[] CLEAR_TIMES = {0, 15, 30, 45, 60, 120};

    @VisibleForTesting
    static final String LABEL_PREFIX = "otp-valid-sensitive:";

    private static final int ALARM_REQUEST_CODE = 0x0C11;
    private static final SecureRandom RANDOM = new SecureRandom();

    @Nullable
    private static Handler _handler;
    @Nullable
    private static Runnable _pendingClear;

    private ClipboardHelper() {

    }

    /**
     * Copies the given text to the clipboard, marks it as sensitive so that the system hides
     * its preview, and schedules it to be cleared according to the user's preference.
     */
    @SuppressLint("InlinedApi")
    public static void copySensitive(@NonNull Context context, @NonNull String text) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }

        String token = newToken();
        ClipData clip = ClipData.newPlainText(LABEL_PREFIX + token, text);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        clipboard.setPrimaryClip(clip);

        int seconds = new Preferences(context).getClipboardClearTime();
        scheduleClear(context.getApplicationContext(), token, seconds);
    }

    private static void scheduleClear(Context context, String token, int seconds) {
        cancelScheduledClear(context);
        if (seconds <= 0) {
            return;
        }

        long delayMs = seconds * 1000L;
        _pendingClear = () -> clearIfOurs(context, token);
        getHandler().postDelayed(_pendingClear, delayMs);

        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            long triggerAt = SystemClock.elapsedRealtime() + delayMs;
            PendingIntent intent = getAlarmIntent(context, token);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, intent);
            } else {
                alarmManager.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, intent);
            }
        }
    }

    private static void cancelScheduledClear(Context context) {
        if (_pendingClear != null) {
            getHandler().removeCallbacks(_pendingClear);
            _pendingClear = null;
        }

        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            alarmManager.cancel(getAlarmIntent(context, null));
        }
    }

    /**
     * Clears the clipboard if it still holds the text we copied with the given token. If the
     * clipboard can't be read (Android 10+ denies reads to apps in the background), it is
     * cleared anyway, because we can't tell whether the code is still in there.
     */
    public static void clearIfOurs(@NonNull Context context, @Nullable String token) {
        cancelScheduledClear(context);

        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }

        String currentLabel = null;
        boolean readable;
        try {
            ClipDescription desc = clipboard.getPrimaryClipDescription();
            readable = desc != null;
            if (desc != null && desc.getLabel() != null) {
                currentLabel = desc.getLabel().toString();
            }
        } catch (SecurityException e) {
            readable = false;
        }

        if (!shouldClear(token, readable, currentLabel)) {
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            clipboard.clearPrimaryClip();
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""));
        }
    }

    @VisibleForTesting
    static boolean shouldClear(@Nullable String token, boolean readable, @Nullable String currentLabel) {
        if (token == null) {
            return false;
        }
        if (!readable) {
            return true;
        }
        return (LABEL_PREFIX + token).equals(currentLabel);
    }

    private static PendingIntent getAlarmIntent(Context context, @Nullable String token) {
        Intent intent = new Intent(context, ClipboardClearReceiver.class);
        intent.setAction(ClipboardClearReceiver.ACTION_CLEAR_CLIPBOARD);
        if (token != null) {
            intent.putExtra(ClipboardClearReceiver.EXTRA_TOKEN, token);
        }

        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(context, ALARM_REQUEST_CODE, intent, flags);
    }

    private static Handler getHandler() {
        if (_handler == null) {
            _handler = new Handler(Looper.getMainLooper());
        }
        return _handler;
    }

    private static String newToken() {
        return String.format(Locale.ROOT, "%016x", RANDOM.nextLong());
    }
}
