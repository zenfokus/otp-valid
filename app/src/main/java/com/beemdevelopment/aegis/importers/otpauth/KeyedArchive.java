package com.beemdevelopment.aegis.importers.otpauth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Decodes an NSKeyedArchiver property list into plain Java values.
 *
 * Foundation classes become their natural counterparts (NSString/NSMutableString to String,
 * NSData/NSMutableData to byte[], NSArray to List, NSDictionary to Map, NSDate to Double).
 * Any other class becomes a Map of its encoded keys, with "$classname" set.
 */
public final class KeyedArchive {
    private static final int MAX_DEPTH = 64;

    private final List<?> _objects;

    private KeyedArchive(List<?> objects) {
        _objects = objects;
    }

    public static Object decode(byte[] data) throws BinaryPlist.PlistException {
        Object plist = BinaryPlist.parse(data);
        if (!(plist instanceof Map)) {
            throw new BinaryPlist.PlistException("Not a keyed archive");
        }
        Map<?, ?> archive = (Map<?, ?>) plist;
        Object objects = archive.get("$objects");
        Object top = archive.get("$top");
        if (!(objects instanceof List) || !(top instanceof Map)) {
            throw new BinaryPlist.PlistException("Not a keyed archive");
        }

        KeyedArchive decoder = new KeyedArchive((List<?>) objects);
        Map<?, ?> topMap = (Map<?, ?>) top;
        Object root = topMap.containsKey("root") ? topMap.get("root") : topMap.values().stream().findFirst().orElse(null);
        return decoder.resolve(root, 0);
    }

    private Object resolve(Object value, int depth) throws BinaryPlist.PlistException {
        if (depth > MAX_DEPTH) {
            throw new BinaryPlist.PlistException("Archive nested too deeply");
        }
        if (!(value instanceof BinaryPlist.Uid)) {
            return value;
        }

        long index = ((BinaryPlist.Uid) value).getValue();
        if (index < 0 || index >= _objects.size()) {
            throw new BinaryPlist.PlistException("Invalid archive reference");
        }
        Object obj = _objects.get((int) index);
        if ("$null".equals(obj)) {
            return null;
        }
        if (!(obj instanceof Map)) {
            return obj;
        }

        Map<?, ?> map = (Map<?, ?>) obj;
        String className = getClassName(map.get("$class"));

        switch (className) {
            case "NSString":
            case "NSMutableString":
                return resolve(map.get("NS.string"), depth + 1);
            case "NSData":
            case "NSMutableData":
                return resolve(map.get("NS.data"), depth + 1);
            case "NSDate":
                return resolve(map.get("NS.time"), depth + 1);
            case "NSArray":
            case "NSMutableArray":
            case "NSSet":
            case "NSMutableSet":
            case "NSOrderedSet":
            case "NSMutableOrderedSet": {
                List<Object> list = new ArrayList<>();
                for (Object item : asList(map.get("NS.objects"))) {
                    list.add(resolve(item, depth + 1));
                }
                return Collections.unmodifiableList(list);
            }
            case "NSDictionary":
            case "NSMutableDictionary": {
                List<?> keys = asList(map.get("NS.keys"));
                List<?> values = asList(map.get("NS.objects"));
                if (keys.size() != values.size()) {
                    throw new BinaryPlist.PlistException("Malformed dictionary");
                }
                Map<String, Object> result = new LinkedHashMap<>();
                for (int i = 0; i < keys.size(); i++) {
                    result.put(String.valueOf(resolve(keys.get(i), depth + 1)), resolve(values.get(i), depth + 1));
                }
                return Collections.unmodifiableMap(result);
            }
            default: {
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("$classname", className);
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    String key = String.valueOf(entry.getKey());
                    if (!key.equals("$class")) {
                        result.put(key, resolve(entry.getValue(), depth + 1));
                    }
                }
                return Collections.unmodifiableMap(result);
            }
        }
    }

    private String getClassName(Object classRef) throws BinaryPlist.PlistException {
        if (!(classRef instanceof BinaryPlist.Uid)) {
            return "";
        }
        long index = ((BinaryPlist.Uid) classRef).getValue();
        if (index < 0 || index >= _objects.size() || !(_objects.get((int) index) instanceof Map)) {
            throw new BinaryPlist.PlistException("Invalid class reference");
        }
        Object name = ((Map<?, ?>) _objects.get((int) index)).get("$classname");
        return name instanceof String ? (String) name : "";
    }

    private static List<?> asList(Object value) throws BinaryPlist.PlistException {
        if (!(value instanceof List)) {
            throw new BinaryPlist.PlistException("Expected an array in the archive");
        }
        return (List<?>) value;
    }
}
