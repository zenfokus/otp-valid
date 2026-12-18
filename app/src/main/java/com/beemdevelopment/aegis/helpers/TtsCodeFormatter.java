package com.beemdevelopment.aegis.helpers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Formats OTP codes for digit-by-digit text-to-speech output while preserving displayed groups.
 */
public final class TtsCodeFormatter {
    private static final String DIGIT_SEPARATOR = ", ";
    private static final String GROUP_SEPARATOR = ". ";

    private TtsCodeFormatter() {
    }

    /**
     * Splits a formatted OTP code into speech-ready groups, separating characters within each
     * group so TTS engines read them individually instead of as multi-digit numbers.
     */
    public static List<String> formatGroups(String code) {
        if (code == null) {
            return Collections.emptyList();
        }

        String trimmed = code.trim();
        if (trimmed.isEmpty()) {
            return Collections.emptyList();
        }

        String[] rawGroups = trimmed.split("\\s+");
        List<String> result = new ArrayList<>(rawGroups.length);
        for (String group : rawGroups) {
            if (!group.isEmpty()) {
                result.add(separateCharacters(group));
            }
        }
        return result;
    }

    /**
     * Formats an OTP code as a single speech string with pauses between digits and groups.
     */
    public static String format(String code) {
        List<String> groups = formatGroups(code);
        if (groups.isEmpty()) {
            return "";
        }
        return String.join(GROUP_SEPARATOR, groups);
    }

    private static String separateCharacters(String group) {
        StringBuilder sb = new StringBuilder(group.length() * 3);
        for (int i = 0; i < group.length(); i++) {
            if (i > 0) {
                sb.append(DIGIT_SEPARATOR);
            }
            sb.append(group.charAt(i));
        }
        return sb.toString();
    }
}
