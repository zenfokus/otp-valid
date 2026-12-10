package com.beemdevelopment.aegis.importers.otpauth;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal reader for Apple binary property lists ("bplist00").
 *
 * Values map to: Boolean, Long, Double, String, byte[], {@link Uid}, List and Map.
 * Dates are returned as Double (seconds since 2001-01-01).
 */
public final class BinaryPlist {
    private static final byte[] MAGIC = "bplist00".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_DEPTH = 64;

    private final byte[] _data;
    private final int _offsetIntSize;
    private final int _refSize;
    private final long[] _offsets;

    private BinaryPlist(byte[] data) throws PlistException {
        _data = data;
        if (data.length < MAGIC.length + 32 || !Arrays.equals(Arrays.copyOf(data, MAGIC.length), MAGIC)) {
            throw new PlistException("Not a binary property list");
        }

        int trailer = data.length - 32;
        _offsetIntSize = data[trailer + 6] & 0xff;
        _refSize = data[trailer + 7] & 0xff;
        long numObjects = readUInt(trailer + 8, 8);
        long offsetTable = readUInt(trailer + 24, 8);
        if (_offsetIntSize < 1 || _offsetIntSize > 8 || _refSize < 1 || _refSize > 8
                || numObjects < 1 || numObjects > data.length
                || offsetTable < MAGIC.length || offsetTable + numObjects * _offsetIntSize > trailer) {
            throw new PlistException("Corrupt property list trailer");
        }

        _offsets = new long[(int) numObjects];
        for (int i = 0; i < numObjects; i++) {
            _offsets[i] = readUInt((int) offsetTable + i * _offsetIntSize, _offsetIntSize);
        }
    }

    public static Object parse(byte[] data) throws PlistException {
        BinaryPlist plist = new BinaryPlist(data);
        long top = plist.readUInt(data.length - 32 + 16, 8);
        return plist.readObject(top, 0);
    }

    private long readUInt(int pos, int size) throws PlistException {
        if (pos < 0 || pos + size > _data.length) {
            throw new PlistException("Unexpected end of property list");
        }
        long value = 0;
        for (int i = 0; i < size; i++) {
            value = (value << 8) | (_data[pos + i] & 0xff);
        }
        return value;
    }

    private Object readObject(long ref, int depth) throws PlistException {
        if (ref < 0 || ref >= _offsets.length) {
            throw new PlistException("Invalid object reference");
        }
        if (depth > MAX_DEPTH) {
            throw new PlistException("Property list nested too deeply");
        }

        int pos = (int) _offsets[(int) ref];
        if (pos < MAGIC.length || pos >= _data.length - 32) {
            throw new PlistException("Invalid object offset");
        }

        int marker = _data[pos] & 0xff;
        int type = marker >> 4;
        int info = marker & 0x0f;

        switch (type) {
            case 0x0:
                if (info == 0x8) {
                    return Boolean.FALSE;
                } else if (info == 0x9) {
                    return Boolean.TRUE;
                }
                return null;
            case 0x1: {
                int size = 1 << info;
                if (size > 8) {
                    throw new PlistException("Unsupported integer size");
                }
                // 8 byte integers are signed; reading the raw bits into a long keeps the sign
                return readUInt(pos + 1, size);
            }
            case 0x2: {
                int size = 1 << info;
                if (size == 4) {
                    return (double) Float.intBitsToFloat((int) readUInt(pos + 1, 4));
                } else if (size == 8) {
                    return Double.longBitsToDouble(readUInt(pos + 1, 8));
                }
                throw new PlistException("Unsupported real size");
            }
            case 0x3:
                return Double.longBitsToDouble(readUInt(pos + 1, 8));
            case 0x4: {
                int[] len = readLength(pos, info);
                return slice(len[1], len[0]);
            }
            case 0x5: {
                int[] len = readLength(pos, info);
                return new String(slice(len[1], len[0]), StandardCharsets.US_ASCII);
            }
            case 0x6: {
                int[] len = readLength(pos, info);
                return new String(slice(len[1], len[0] * 2), StandardCharsets.UTF_16BE);
            }
            case 0x8:
                return new Uid(readUInt(pos + 1, info + 1));
            case 0xA: {
                int[] len = readLength(pos, info);
                List<Object> list = new ArrayList<>(len[0]);
                for (int i = 0; i < len[0]; i++) {
                    list.add(readObject(readUInt(len[1] + i * _refSize, _refSize), depth + 1));
                }
                return Collections.unmodifiableList(list);
            }
            case 0xD: {
                int[] len = readLength(pos, info);
                Map<String, Object> map = new LinkedHashMap<>();
                for (int i = 0; i < len[0]; i++) {
                    Object key = readObject(readUInt(len[1] + i * _refSize, _refSize), depth + 1);
                    Object value = readObject(readUInt(len[1] + (len[0] + i) * _refSize, _refSize), depth + 1);
                    map.put(String.valueOf(key), value);
                }
                return Collections.unmodifiableMap(map);
            }
            default:
                throw new PlistException(String.format("Unsupported object type: 0x%x", marker));
        }
    }

    /**
     * @return {count, start position of the payload}
     */
    private int[] readLength(int pos, int info) throws PlistException {
        if (info != 0x0f) {
            return new int[]{info, pos + 1};
        }
        int intMarker = _data[pos + 1] & 0xff;
        if ((intMarker >> 4) != 0x1) {
            throw new PlistException("Invalid length marker");
        }
        int size = 1 << (intMarker & 0x0f);
        long count = readUInt(pos + 2, size);
        if (count < 0 || count > _data.length) {
            throw new PlistException("Invalid length");
        }
        return new int[]{(int) count, pos + 2 + size};
    }

    private byte[] slice(int start, int length) throws PlistException {
        if (length < 0 || start + length > _data.length) {
            throw new PlistException("Unexpected end of property list");
        }
        return Arrays.copyOfRange(_data, start, start + length);
    }

    public static final class Uid {
        private final long _value;

        public Uid(long value) {
            _value = value;
        }

        public long getValue() {
            return _value;
        }
    }

    public static class PlistException extends Exception {
        public PlistException(String message) {
            super(message);
        }
    }
}
