package com.beemdevelopment.aegis.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.beemdevelopment.aegis.vault.RecoveryCode;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class RecoveryCodeParserTest {
    @Test
    public void splitsLinesCommasAndColumns() {
        assertEquals(Arrays.asList("abcd-efgh", "ijkl-mnop", "qrst-uvwx"),
                RecoveryCodeParser.parse("abcd-efgh\nijkl-mnop\r\n\nqrst-uvwx\n"));
        assertEquals(Arrays.asList("a1b2c3", "d4e5f6", "g7h8i9"),
                RecoveryCodeParser.parse("a1b2c3, d4e5f6;g7h8i9"));
        assertEquals(Arrays.asList("1111 2222", "3333 4444", "5555 6666"),
                RecoveryCodeParser.parse("1111 2222    3333 4444\t5555 6666"));
    }

    @Test
    public void removesNumberingBulletsAndHeadings() {
        assertEquals(Arrays.asList("abcd-efgh", "ijkl-mnop", "qrst-uvwx", "yz12-3456"),
                RecoveryCodeParser.parse("Backup codes:\n1. abcd-efgh\n2) ijkl-mnop\n- qrst-uvwx\n• yz12-3456"));
        // A code that starts with digits but has no numbering stays as it is
        assertEquals(Collections.singletonList("1234 5678"), RecoveryCodeParser.parse("1234 5678"));
    }

    @Test
    public void dropsDuplicatesAndEmptyParts() {
        assertEquals(Arrays.asList("abc123", "def456"),
                RecoveryCodeParser.parse(" abc123 \n\n  \nabc123\ndef456,,"));
        assertTrue(RecoveryCodeParser.parse("  \n ").isEmpty());
    }

    @Test
    public void mergeKeepsUsedState() {
        List<RecoveryCode> old = Arrays.asList(
                new RecoveryCode("aaaa-1111", true, 1797110289L),
                new RecoveryCode("bbbb-2222"));
        List<RecoveryCode> merged = RecoveryCodeParser.merge(old, Arrays.asList("bbbb-2222", "aaaa-1111", "cccc-3333"));
        assertEquals(Arrays.asList(
                new RecoveryCode("bbbb-2222"),
                new RecoveryCode("aaaa-1111", true, 1797110289L),
                new RecoveryCode("cccc-3333")), merged);
    }

    @Test
    public void formatsOneCodePerLine() {
        List<RecoveryCode> codes = Arrays.asList(new RecoveryCode("a1"), new RecoveryCode("b2", true, 0));
        assertEquals("a1\nb2", RecoveryCodeParser.format(codes));
        assertEquals(Arrays.asList("a1", "b2"), RecoveryCodeParser.parse(RecoveryCodeParser.format(codes)));
    }

    @Test
    public void recognizesNotesWithCodes() {
        assertTrue(RecoveryCodeParser.looksLikeCodes("Recovery codes:\n1. abcd-1234\n2. efgh-5678\n3. ijkl-9012"));
        assertTrue(RecoveryCodeParser.looksLikeCodes("1234 5678\n2345 6789\n3456 7890"));
        assertFalse(RecoveryCodeParser.looksLikeCodes("Main account"));
        assertFalse(RecoveryCodeParser.looksLikeCodes("Work\nPrivate\nOld phone"));
        assertFalse(RecoveryCodeParser.looksLikeCodes("abcd-1234\nefgh-5678"));
        assertFalse(RecoveryCodeParser.looksLikeCodes("Codes are in the drawer, see 2024 folder, ask Sam 1x"));
    }
}
