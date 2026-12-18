package com.beemdevelopment.aegis.crypto;

import android.content.Context;

import com.beemdevelopment.aegis.R;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Generates Diceware passphrases from a validated 7776-word EFF large wordlist.
 */
public class PassphraseGenerator {
    public static final int WORDLIST_SIZE = 7776;
    public static final char WORD_SEPARATOR = '-';
    private static final double LOG2_WORDLIST_SIZE = Math.log(WORDLIST_SIZE) / Math.log(2.0);

    private final List<String> _words;
    private final SecureRandom _random;

    public PassphraseGenerator(List<String> words) {
        this(words, new SecureRandom());
    }

    PassphraseGenerator(List<String> words, SecureRandom random) {
        if (random == null) {
            throw new IllegalArgumentException("SecureRandom must not be null");
        }
        _words = validateAndCopyWords(words);
        _random = random;
    }

    public static PassphraseGenerator fromContext(Context context) throws IOException {
        if (context == null) {
            throw new IllegalArgumentException("Context must not be null");
        }
        try (InputStream inputStream = context.getResources().openRawResource(R.raw.eff_large_wordlist)) {
            return fromInputStream(inputStream);
        }
    }

    public static PassphraseGenerator fromInputStream(InputStream inputStream) throws IOException {
        if (inputStream == null) {
            throw new IllegalArgumentException("InputStream must not be null");
        }
        List<String> words = new ArrayList<>(WORDLIST_SIZE);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                words.add(line);
            }
        }
        return new PassphraseGenerator(words);
    }

    /**
     * Generates a passphrase with {@code words} randomly selected words joined by {@code '-'}.
     */
    public String generate(int words) {
        if (words <= 0) {
            throw new IllegalArgumentException("Word count must be positive");
        }

        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < words; i++) {
            if (i > 0) {
                builder.append(WORD_SEPARATOR);
            }
            int index = _random.nextInt(WORDLIST_SIZE);
            builder.append(_words.get(index));
        }
        return builder.toString();
    }

    /**
     * Generates {@code words} randomly selected words as separate {@code char[]} buffers.
     */
    public char[][] generateWords(int words) {
        if (words <= 0) {
            throw new IllegalArgumentException("Word count must be positive");
        }

        char[][] result = new char[words][];
        for (int i = 0; i < words; i++) {
            String word = _words.get(_random.nextInt(WORDLIST_SIZE));
            result[i] = word.toCharArray();
        }
        return result;
    }

    /**
     * Returns the Shannon entropy in bits for {@code words} uniformly chosen words.
     */
    public static double entropyBits(int words) {
        if (words < 0) {
            throw new IllegalArgumentException("Word count must not be negative");
        }
        return words * LOG2_WORDLIST_SIZE;
    }

    private static List<String> validateAndCopyWords(List<String> words) {
        if (words == null) {
            throw new IllegalArgumentException("Wordlist must not be null");
        }
        if (words.size() != WORDLIST_SIZE) {
            throw new IllegalArgumentException(
                    "Wordlist must contain exactly " + WORDLIST_SIZE + " words, got " + words.size()
            );
        }

        List<String> copy = new ArrayList<>(WORDLIST_SIZE);
        Set<String> seen = new HashSet<>(WORDLIST_SIZE);
        for (String word : words) {
            if (word == null) {
                throw new IllegalArgumentException("Wordlist must not contain null entries");
            }
            String trimmed = word.trim();
            if (trimmed.isEmpty() || !trimmed.equals(word)) {
                throw new IllegalArgumentException("Wordlist entries must be non-empty without surrounding whitespace");
            }
            if (!seen.add(word)) {
                throw new IllegalArgumentException("Wordlist contains duplicate entry");
            }
            copy.add(word);
        }

        return Collections.unmodifiableList(copy);
    }
}
