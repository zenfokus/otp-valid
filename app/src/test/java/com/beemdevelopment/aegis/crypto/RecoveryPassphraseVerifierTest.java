package com.beemdevelopment.aegis.crypto;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;

public class RecoveryPassphraseVerifierTest {
    private static char[][] sampleWords() {
        return new char[][]{
                "alpha".toCharArray(),
                "bravo".toCharArray(),
                "charlie".toCharArray(),
                "delta".toCharArray(),
                "echo".toCharArray(),
                "foxtrot".toCharArray(),
                "golf".toCharArray(),
                "hotel".toCharArray(),
                "india".toCharArray(),
                "juliet".toCharArray(),
                "kilo".toCharArray(),
                "drop-down".toCharArray()
        };
    }

    @Test
    public void testSelectVerificationIndicesDistinctSortedAndInRange() {
        SecureRandom random = new SecureRandom();
        for (int run = 0; run < 200; run++) {
            int[] indices = RecoveryPassphraseVerifier.selectVerificationIndices(
                    RecoveryPassphraseVerifier.PASSPHRASE_WORD_COUNT,
                    RecoveryPassphraseVerifier.VERIFICATION_WORD_COUNT,
                    random
            );
            assertEquals(3, indices.length);

            Set<Integer> unique = new HashSet<>();
            for (int i = 0; i < indices.length; i++) {
                assertTrue(indices[i] >= 0 && indices[i] < 12);
                assertTrue(unique.add(indices[i]));
                if (i > 0) {
                    assertTrue(indices[i - 1] < indices[i]);
                }
            }
        }
    }

    @Test
    public void testSelectVerificationIndicesInvalidArgsThrow() {
        assertThrows(IllegalArgumentException.class,
                () -> RecoveryPassphraseVerifier.selectVerificationIndices(0, 1));
        assertThrows(IllegalArgumentException.class,
                () -> RecoveryPassphraseVerifier.selectVerificationIndices(12, 0));
        assertThrows(IllegalArgumentException.class,
                () -> RecoveryPassphraseVerifier.selectVerificationIndices(12, 13));
        assertThrows(IllegalArgumentException.class,
                () -> RecoveryPassphraseVerifier.selectVerificationIndices(12, 3, null));
    }

    @Test
    public void testVerifyWordsMatchesExactTrimmedAndCaseInsensitive() {
        char[][] words = sampleWords();
        int[] indices = new int[]{0, 4, 11};

        assertTrue(RecoveryPassphraseVerifier.verifyWords(words, indices, new char[][]{
                "alpha".toCharArray(),
                "echo".toCharArray(),
                "drop-down".toCharArray()
        }));

        assertTrue(RecoveryPassphraseVerifier.verifyWords(words, indices, new char[][]{
                "  Alpha ".toCharArray(),
                "\tECHO\n".toCharArray(),
                "Drop-Down".toCharArray()
        }));
    }

    @Test
    public void testVerifyWordsRejectsWrongWordOrPositionOrMalformedInput() {
        char[][] words = sampleWords();
        int[] indices = new int[]{0, 4, 11};

        // Swapped positions
        assertFalse(RecoveryPassphraseVerifier.verifyWords(words, indices, new char[][]{
                "echo".toCharArray(),
                "alpha".toCharArray(),
                "drop-down".toCharArray()
        }));

        // Empty input
        assertFalse(RecoveryPassphraseVerifier.verifyWords(words, indices, new char[][]{
                "alpha".toCharArray(),
                "".toCharArray(),
                "drop-down".toCharArray()
        }));

        // Duplicate index
        assertFalse(RecoveryPassphraseVerifier.verifyWords(words, new int[]{0, 0, 1}, new char[][]{
                "alpha".toCharArray(),
                "alpha".toCharArray(),
                "bravo".toCharArray()
        }));

        // Out of bounds index
        assertFalse(RecoveryPassphraseVerifier.verifyWords(words, new int[]{0, 4, 12}, new char[][]{
                "alpha".toCharArray(),
                "echo".toCharArray(),
                "drop-down".toCharArray()
        }));

        // Null / length mismatch
        assertFalse(RecoveryPassphraseVerifier.verifyWords(null, indices, new char[][]{"a".toCharArray()}));
        assertFalse(RecoveryPassphraseVerifier.verifyWords(words, indices, new char[][]{"alpha".toCharArray()}));
    }

    @Test
    public void testJoinWordsAndWipe() {
        char[][] words = new char[][]{
                "alpha".toCharArray(),
                "drop-down".toCharArray(),
                "kilo".toCharArray()
        };
        char[] joined = RecoveryPassphraseVerifier.joinWords(words, PassphraseGenerator.WORD_SEPARATOR);
        assertArrayEquals("alpha-drop-down-kilo".toCharArray(), joined);

        RecoveryPassphraseVerifier.wipe(joined);
        for (char c : joined) {
            assertEquals('\0', c);
        }

        RecoveryPassphraseVerifier.wipe(words);
        for (char[] word : words) {
            for (char c : word) {
                assertEquals('\0', c);
            }
        }
    }
}
