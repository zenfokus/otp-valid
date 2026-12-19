package com.beemdevelopment.aegis.crypto;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PassphraseGeneratorTest {
    private static File resolveWordlistFile() {
        File fromAppDir = new File("src/main/res/raw/eff_large_wordlist.txt");
        if (fromAppDir.isFile()) {
            return fromAppDir;
        }
        File fromRepoRoot = new File("app/src/main/res/raw/eff_large_wordlist.txt");
        if (fromRepoRoot.isFile()) {
            return fromRepoRoot;
        }
        throw new IllegalStateException("Could not locate eff_large_wordlist.txt");
    }

    private static List<String> loadWordlist() throws IOException {
        return Files.readAllLines(resolveWordlistFile().toPath(), StandardCharsets.UTF_8);
    }

    private static List<String> buildValidSyntheticList() {
        List<String> words = new ArrayList<>(PassphraseGenerator.WORDLIST_SIZE);
        for (int i = 0; i < PassphraseGenerator.WORDLIST_SIZE; i++) {
            words.add("word" + i);
        }
        return words;
    }

    /**
     * Splits a hyphen-joined passphrase into words belonging to {@code wordSet}.
     * Handles EFF words that themselves contain hyphens (e.g. "drop-down").
     */
    private static List<String> splitPassphrase(String passphrase, Set<String> wordSet) {
        String[] parts = passphrase.split("-", -1);
        int n = parts.length;
        int[] nextSplit = new int[n + 1];
        for (int i = 0; i <= n; i++) {
            nextSplit[i] = -1;
        }
        nextSplit[n] = n;

        for (int i = n - 1; i >= 0; i--) {
            StringBuilder candidate = new StringBuilder();
            for (int j = i; j < n; j++) {
                if (j > i) {
                    candidate.append('-');
                }
                candidate.append(parts[j]);
                if (nextSplit[j + 1] != -1 && wordSet.contains(candidate.toString())) {
                    nextSplit[i] = j + 1;
                    break;
                }
            }
        }

        assertTrue("Passphrase could not be parsed into wordlist entries", nextSplit[0] != -1);

        List<String> words = new ArrayList<>();
        int idx = 0;
        while (idx < n) {
            int next = nextSplit[idx];
            StringBuilder word = new StringBuilder();
            for (int k = idx; k < next; k++) {
                if (k > idx) {
                    word.append('-');
                }
                word.append(parts[k]);
            }
            words.add(word.toString());
            idx = next;
        }
        return words;
    }

    @Test
    public void testGenerateWordCountAndWordlistMembership() throws IOException {
        List<String> wordlist = loadWordlist();
        assertEquals(PassphraseGenerator.WORDLIST_SIZE, wordlist.size());
        Set<String> wordSet = new HashSet<>(wordlist);

        PassphraseGenerator generator;
        try (InputStream in = new FileInputStream(resolveWordlistFile())) {
            generator = PassphraseGenerator.fromInputStream(in);
        }

        for (int count : new int[]{1, 6, 12}) {
            String passphrase = generator.generate(count);
            assertNotNull(passphrase);
            List<String> parsed = splitPassphrase(passphrase, wordSet);
            assertEquals(count, parsed.size());
            for (String word : parsed) {
                assertTrue("Word not in wordlist: " + word, wordSet.contains(word));
            }
        }
    }

    @Test
    public void testThousandRunsNotIdentical() throws IOException {
        List<String> wordlist = loadWordlist();
        PassphraseGenerator generator = new PassphraseGenerator(wordlist);

        Set<String> generated = new HashSet<>(1000);
        for (int i = 0; i < 1000; i++) {
            String passphrase = generator.generate(12);
            assertTrue("Duplicate passphrase generated on run " + i, generated.add(passphrase));
        }
        assertEquals(1000, generated.size());
    }

    @Test
    public void testEntropyBits() {
        double entropy12 = PassphraseGenerator.entropyBits(12);
        assertEquals(155.09775, entropy12, 0.1);
        assertEquals(0.0, PassphraseGenerator.entropyBits(0), 0.0);
    }

    @Test
    public void testDefectiveWordlistsThrow() {
        assertThrows(IllegalArgumentException.class, () -> new PassphraseGenerator(null));

        List<String> tooShort = buildValidSyntheticList();
        tooShort.remove(tooShort.size() - 1);
        assertThrows(IllegalArgumentException.class, () -> new PassphraseGenerator(tooShort));

        List<String> tooLong = buildValidSyntheticList();
        tooLong.add("extra");
        assertThrows(IllegalArgumentException.class, () -> new PassphraseGenerator(tooLong));

        List<String> duplicate = buildValidSyntheticList();
        duplicate.set(100, duplicate.get(0));
        assertThrows(IllegalArgumentException.class, () -> new PassphraseGenerator(duplicate));

        List<String> emptyEntry = buildValidSyntheticList();
        emptyEntry.set(42, "");
        assertThrows(IllegalArgumentException.class, () -> new PassphraseGenerator(emptyEntry));

        List<String> whitespaceEntry = buildValidSyntheticList();
        whitespaceEntry.set(42, " word42");
        assertThrows(IllegalArgumentException.class, () -> new PassphraseGenerator(whitespaceEntry));

        List<String> nullEntry = buildValidSyntheticList();
        nullEntry.set(42, null);
        assertThrows(IllegalArgumentException.class, () -> new PassphraseGenerator(nullEntry));

        byte[] shortStream = "alpha\nbeta\n".getBytes(StandardCharsets.UTF_8);
        assertThrows(IllegalArgumentException.class, () ->
                PassphraseGenerator.fromInputStream(new ByteArrayInputStream(shortStream)));
    }

    @Test
    public void testGenerateWords() throws IOException {
        List<String> wordlist = loadWordlist();
        Set<String> wordSet = new HashSet<>(wordlist);

        PassphraseGenerator generator;
        try (InputStream in = new FileInputStream(resolveWordlistFile())) {
            generator = PassphraseGenerator.fromInputStream(in);
        }

        char[][] words = generator.generateWords(12);
        assertEquals(12, words.length);
        for (char[] word : words) {
            assertTrue(wordSet.contains(new String(word)));
        }
    }

    @Test
    public void testInvalidArgumentsThrow() {
        PassphraseGenerator generator = new PassphraseGenerator(buildValidSyntheticList());
        assertThrows(IllegalArgumentException.class, () -> generator.generate(0));
        assertThrows(IllegalArgumentException.class, () -> generator.generate(-3));
        assertThrows(IllegalArgumentException.class, () -> generator.generateWords(0));
        assertThrows(IllegalArgumentException.class, () -> generator.generateWords(-3));
        assertThrows(IllegalArgumentException.class, () -> PassphraseGenerator.entropyBits(-1));
    }
}
