package com.beemdevelopment.aegis.vault.sync;

import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.slots.SlotList;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Stable JSON encoding. Array order is significant, except for the header slot set. */
public final class SyncCanonical {
    private SyncCanonical() {}

    public static String canonicalize(Object value) throws JSONException {
        if (value == null || value == JSONObject.NULL) {
            return "null";
        }
        if (value instanceof JSONObject) {
            JSONObject obj = (JSONObject) value;
            List<String> keys = new ArrayList<>();
            obj.keys().forEachRemaining(keys::add);
            keys.sort(String::compareTo);
            List<String> fields = new ArrayList<>();
            for (String key : keys) {
                fields.add(JSONObject.quote(key) + ":" + canonicalize(obj.get(key)));
            }
            return "{" + String.join(",", fields) + "}";
        }
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            List<String> values = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                values.add(canonicalize(array.get(i)));
            }
            return "[" + String.join(",", values) + "]";
        }
        if (value instanceof String) {
            return JSONObject.quote((String) value);
        }
        if (value instanceof Number) {
            return JSONObject.numberToString((Number) value);
        }
        if (value instanceof Boolean) {
            return value.toString();
        }
        throw new IllegalArgumentException("Unsupported JSON value");
    }

    public static String hash(Object value) throws JSONException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonicalize(value).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >>> 4) & 15, 16));
                hex.append(Character.forDigit(b & 15, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String entryHash(JSONObject entry) throws JSONException {
        return hash(entry);
    }

    public static String entryHash(VaultEntry entry) throws JSONException {
        return entryHash(entry.toJson());
    }

    public static String slotsHash(SlotList slots) throws JSONException {
        return slotsHash(slots.toJson());
    }

    public static String slotsHash(JSONArray slots) throws JSONException {
        List<JSONObject> sorted = new ArrayList<>();
        for (int i = 0; i < slots.length(); i++) {
            JSONObject slot = slots.getJSONObject(i);
            // Validate before sorting rather than hiding malformed header identities.
            java.util.UUID.fromString(slot.getString("uuid"));
            sorted.add(slot);
        }
        sorted.sort(Comparator.comparing(s -> s.optString("uuid")));
        JSONArray array = new JSONArray();
        for (JSONObject slot : sorted) {
            array.put(slot);
        }
        return hash(array);
    }

    static boolean equal(Object a, Object b) throws JSONException {
        return canonicalize(a).equals(canonicalize(b));
    }

    static JSONObject copy(JSONObject obj) throws JSONException {
        return new JSONObject(obj.toString());
    }
}
