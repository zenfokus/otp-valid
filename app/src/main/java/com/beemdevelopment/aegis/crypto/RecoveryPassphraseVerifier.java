package com.beemdevelopment.aegis.crypto;

import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Pure-Java helper for selecting random recovery passphrase word positions,
 * verifying user input against those positions, and wiping character buffers.
 */
public final class RecoveryPassphraseVerifier {
    public static final int PASSPHRASE_WORD_COUNT = 12;
    public static final int VERIFICATION_WORD_COUNT = 3;

    private RecoveryPassphraseVerifier() {
    }

    /**
     * Selects {@code count} distinct 0-based indices from {@code [0, totalWords)}
     * using a fresh {@link SecureRandom}, returned in ascending order.
     */
    public static int[] selectVerificationIndices(int totalWords, int count) {
        return selectVerificationIndices(totalWords, count, new SecureRandom());
    }

    /**
     * Selects {@code count} distinct 0-based indices from {@code [0, totalWords)}
     * using the provided {@link SecureRandom}, returned in ascending order.
     */
    public static int[] selectVerificationIndices(int totalWords, int count, SecureRandom random) {
        if (totalWords <= 0) {
            throw new IllegalArgumentException("totalWords must be positive");
        }
        if (count <= 0 || count > totalWords) {
            throw new IllegalArgumentException("count must be in [1, totalWords]");
        }
        if (random == null) {
            throw new IllegalArgumentException("random must not be null");
        }

        int[] pool = new int[totalWords];
        for (int i = 0; i < totalWords; i++) {
            pool[i] = i;
        }

        int[] selected = new int[count];
        for (int i = 0; i < count; i++) {
            int remaining = totalWords - i;
            int pick = i + random.nextInt(remaining);
            selected[i] = pool[pick];
            pool[pick] = pool[i];
        }

        Arrays.sort(selected);
        return selected;
    }

    /**
     * Verifies that each {@code userInputs[i]} matches {@code expectedWords[indices[i]]}
     * after trimming leading/trailing whitespace and ignoring ASCII case.
     */
    public static boolean verifyWords(char[][] expectedWords, int[] indices, char[][] userInputs) {
        if (expectedWords == null || indices == null || userInputs == null) {
            return false;
        }
        if (indices.length == 0 || indices.length != userInputs.length) {
            return false;
        }

        boolean[] seen = new boolean[expectedWords.length];
        for (int i = 0; i < indices.length; i++) {
            int idx = indices[i];
            if (idx < 0 || idx >= expectedWords.length || seen[idx]) {
                return false;
            }
            seen[idx] = true;

            char[] expected = expectedWords[idx];
            char[] actual = userInputs[i];
            if (expected == null || actual == null) {
                return false;
            }
            if (!equalsTrimmedIgnoreCase(expected, actual)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Joins {@code words} into a single {@code char[]} separated by {@code separator}.
     */
    public static char[] joinWords(char[][] words, char separator) {
        if (words == null || words.length == 0) {
            throw new IllegalArgumentException("words must not be null or empty");
        }

        int totalLength = words.length - 1;
        for (char[] word : words) {
            if (word == null || word.length == 0) {
                throw new IllegalArgumentException("word must not be null or empty");
            }
            totalLength += word.length;
        }

        char[] joined = new char[totalLength];
        int pos = 0;
        for (int i = 0; i < words.length; i++) {
            if (i > 0) {
                joined[pos++] = separator;
            }
            System.arraycopy(words[i], 0, joined, pos, words[i].length);
            pos += words[i].length;
        }
        return joined;
    }

    /**
     * Overwrites the contents of all given {@code char[]} buffers with {@code '\0'}.
     */
    public static void wipe(char[]... buffers) {
        if (buffers == null) {
            return;
        }
        for (char[] buffer : buffers) {
            if (buffer != null) {
                Arrays.fill(buffer, '\0');
            }
        }
    }

    private static boolean equalsTrimmedIgnoreCase(char[] expected, char[] actual) {
        int start = 0;
        int end = actual.length;
        while (start < end && Character.isWhitespace(actual[start])) {
            start++;
        }
        while (end > start && Character.isWhitespace(actual[end - 1])) {
            end--;
        }

        int len = end - start;
        if (len != expected.length) {
            return false;
        }

        for (int i = 0; i < len; i++) {
            if (Character.toLowerCase(expected[i]) != Character.toLowerCase(actual[start + i])) {
                return false;
            }
        }
        return true;
    }
}
