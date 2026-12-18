package com.beemdevelopment.aegis.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class TtsCodeFormatterTest {
    @Test
    public void formatGroups_nullOrBlank_returnsEmpty() {
        assertTrue(TtsCodeFormatter.formatGroups(null).isEmpty());
        assertTrue(TtsCodeFormatter.formatGroups("").isEmpty());
        assertTrue(TtsCodeFormatter.formatGroups("   \t\n ").isEmpty());
        assertEquals("", TtsCodeFormatter.format(null));
        assertEquals("", TtsCodeFormatter.format("   "));
    }

    @Test
    public void formatGroups_groupedSixDigitCode_separatesDigitsAndPreservesGroups() {
        assertEquals(
                Arrays.asList("1, 2, 3", "4, 5, 6"),
                TtsCodeFormatter.formatGroups("123 456")
        );
        assertEquals("1, 2, 3. 4, 5, 6", TtsCodeFormatter.format("123 456"));
    }

    @Test
    public void formatGroups_ungroupedCode_separatesAllDigits() {
        assertEquals(
                Collections.singletonList("0, 1, 2, 3, 4, 5"),
                TtsCodeFormatter.formatGroups("012345")
        );
    }

    @Test
    public void formatGroups_eightDigitPairsAndExtraWhitespace_normalizesSpacing() {
        assertEquals(
                Arrays.asList("1, 2", "3, 4", "5, 6", "7, 8"),
                TtsCodeFormatter.formatGroups("  12   34 56  78 ")
        );
    }

    @Test
    public void formatGroups_alphanumericSteamCode_separatesCharacters() {
        assertEquals(
                Collections.singletonList("A, 2, B, 4, C"),
                TtsCodeFormatter.formatGroups("A2B4C")
        );
    }
}
