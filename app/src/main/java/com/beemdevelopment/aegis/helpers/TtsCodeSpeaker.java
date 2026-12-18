package com.beemdevelopment.aegis.helpers;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.os.ConfigurationCompat;

import com.beemdevelopment.aegis.R;

import java.util.List;
import java.util.Locale;

/**
 * Speaks OTP codes digit-by-digit using the device's local TextToSpeech engine.
 * Codes are never logged, sent over the network, or persisted.
 */
public class TtsCodeSpeaker {
    private static final long GROUP_PAUSE_MS = 350L;

    private final Context _context;
    private TextToSpeech _tts;
    private boolean _ready;
    private String _pendingCode;
    private Locale _pendingLocale;

    public TtsCodeSpeaker(@NonNull Context context) {
        _context = context;
    }

    public void speak(@NonNull String code) {
        List<String> groups = TtsCodeFormatter.formatGroups(code);
        if (groups.isEmpty()) {
            return;
        }

        Locale locale = getCurrentLocale();
        if (_tts != null && _ready) {
            if (!applyLanguage(locale)) {
                return;
            }
            speakGroups(groups);
            return;
        }

        _pendingCode = code;
        _pendingLocale = locale;
        if (_tts != null) {
            return;
        }

        try {
            _tts = new TextToSpeech(_context, status -> {
                String pendingCode = _pendingCode;
                Locale pendingLocale = _pendingLocale;
                _pendingCode = null;
                _pendingLocale = null;

                if (_tts == null) {
                    return;
                }

                if (status != TextToSpeech.SUCCESS) {
                    showToast(R.string.tts_unavailable);
                    shutdown();
                    return;
                }

                _ready = true;
                if (pendingCode != null && pendingLocale != null && applyLanguage(pendingLocale)) {
                    speakGroups(TtsCodeFormatter.formatGroups(pendingCode));
                }
            });
        } catch (Exception e) {
            _pendingCode = null;
            _pendingLocale = null;
            _tts = null;
            _ready = false;
            showToast(R.string.tts_unavailable);
        }
    }

    public void shutdown() {
        _pendingCode = null;
        _pendingLocale = null;
        _ready = false;
        if (_tts != null) {
            _tts.stop();
            _tts.shutdown();
            _tts = null;
        }
    }

    private Locale getCurrentLocale() {
        Locale locale = ConfigurationCompat.getLocales(_context.getResources().getConfiguration()).get(0);
        return locale != null ? locale : Locale.getDefault();
    }

    private boolean applyLanguage(@NonNull Locale locale) {
        if (_tts == null) {
            return false;
        }
        int result = _tts.setLanguage(locale);
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            showToast(R.string.tts_language_unavailable);
            return false;
        }
        return true;
    }

    private void speakGroups(@NonNull List<String> groups) {
        if (_tts == null || groups.isEmpty()) {
            return;
        }

        _tts.speak(groups.get(0), TextToSpeech.QUEUE_FLUSH, null, "otp_group_0");
        for (int i = 1; i < groups.size(); i++) {
            _tts.playSilentUtterance(GROUP_PAUSE_MS, TextToSpeech.QUEUE_ADD, "otp_pause_" + i);
            _tts.speak(groups.get(i), TextToSpeech.QUEUE_ADD, null, "otp_group_" + i);
        }
    }

    private void showToast(int messageRes) {
        Toast.makeText(_context, messageRes, Toast.LENGTH_SHORT).show();
    }
}
