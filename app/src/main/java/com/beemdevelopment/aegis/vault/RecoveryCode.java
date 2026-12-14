package com.beemdevelopment.aegis.vault;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.Objects;

/**
 * OTP Valid: a recovery code (backup code) that a service handed out when 2FA was set up.
 * Each code can be marked as used, optionally with the time it was used.
 */
public class RecoveryCode implements Serializable {
    private final String _code;
    private boolean _used;
    private long _usedAt;

    public RecoveryCode(@NonNull String code) {
        this(code, false, 0);
    }

    public RecoveryCode(@NonNull String code, boolean used, long usedAt) {
        _code = code;
        _used = used;
        _usedAt = used ? usedAt : 0;
    }

    @NonNull
    public String getCode() {
        return _code;
    }

    public boolean isUsed() {
        return _used;
    }

    /**
     * Returns the time the code was marked as used, in seconds since the epoch, or 0 if unknown.
     */
    public long getUsedAt() {
        return _usedAt;
    }

    /**
     * Marks the code as used at the given time (in seconds since the epoch), or as unused.
     */
    public void setUsed(boolean used, long usedAt) {
        _used = used;
        _usedAt = used ? usedAt : 0;
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("code", _code);
            obj.put("used", _used);
            obj.put("used_at", _used && _usedAt > 0 ? _usedAt : JSONObject.NULL);
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
        return obj;
    }

    @Nullable
    public static RecoveryCode fromJson(JSONObject obj) throws JSONException {
        String code = obj.getString("code").trim();
        if (code.isEmpty()) {
            return null;
        }
        boolean used = obj.optBoolean("used", false);
        long usedAt = obj.isNull("used_at") ? 0 : obj.optLong("used_at", 0);
        return new RecoveryCode(code, used, usedAt);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof RecoveryCode)) {
            return false;
        }
        RecoveryCode other = (RecoveryCode) o;
        return _code.equals(other._code) && _used == other._used && _usedAt == other._usedAt;
    }

    @Override
    public int hashCode() {
        return Objects.hash(_code, _used, _usedAt);
    }
}
