package com.beemdevelopment.aegis.receivers;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.beemdevelopment.aegis.BuildConfig;
import com.beemdevelopment.aegis.helpers.ClipboardHelper;

/**
 * Fired by the alarm that ClipboardHelper schedules after copying a code. Clears the
 * clipboard if it still contains that code.
 */
public class ClipboardClearReceiver extends BroadcastReceiver {
    public static final String ACTION_CLEAR_CLIPBOARD
            = String.format("%s.CLEAR_CLIPBOARD", BuildConfig.APPLICATION_ID);
    public static final String EXTRA_TOKEN = "token";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!ACTION_CLEAR_CLIPBOARD.equals(intent.getAction())) {
            return;
        }

        ClipboardHelper.clearIfOurs(context, intent.getStringExtra(EXTRA_TOKEN));
    }
}
