package com.beemdevelopment.aegis.ui.models;

import android.view.View;

import com.google.common.hash.HashCode;

import java.util.Objects;

public class ErrorCardInfo {
    private final String _message;
    private final View.OnClickListener _listener;
    // OTP Valid: the "X" at the end of the card, if the notice can be hidden
    private final View.OnClickListener _closeListener;

    public ErrorCardInfo(String message, View.OnClickListener listener) {
        this(message, listener, null);
    }

    public ErrorCardInfo(String message, View.OnClickListener listener, View.OnClickListener closeListener) {
        _message = message;
        _listener = listener;
        _closeListener = closeListener;
    }

    public View.OnClickListener getCloseListener() {
        return _closeListener;
    }

    public String getMessage() {
        return _message;
    }

    public View.OnClickListener getListener() {
        return _listener;
    }

    @Override
    public int hashCode() {
        return HashCode.fromString(_message).asInt();
    }

    @Override
    public boolean equals(Object o) {
        if (o == this) {
            return true;
        }
        if (!(o instanceof ErrorCardInfo)) {
            return false;
        }

        // This equality check purposefully ignores the onclick listener
        ErrorCardInfo info = (ErrorCardInfo) o;
        return Objects.equals(getMessage(), info.getMessage());
    }
}
