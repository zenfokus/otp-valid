package com.beemdevelopment.aegis.ui;

import static org.junit.Assert.assertEquals;

import com.beemdevelopment.aegis.ui.views.EntryHolder;

import org.junit.Test;

public class BigCodeFormatTest {
    @Test
    public void testFormatBigCode() {
        assertEquals("482 913", BigCodeActivity.formatBigCode("482913"));
        assertEquals("4829 1302", BigCodeActivity.formatBigCode("48291302"));
        assertEquals("123 45", BigCodeActivity.formatBigCode("12345"));
        assertEquals("123 456 7", BigCodeActivity.formatBigCode("1234567"));
        assertEquals("12 34", BigCodeActivity.formatBigCode("1234"));
    }

    @Test
    public void testHiddenCode() {
        assertEquals("* * * * * *", EntryHolder.getHiddenCode("482 913"));
        assertEquals("* * * * * *", EntryHolder.getHiddenCode("48 29 13"));
        assertEquals("* * * * *", EntryHolder.getHiddenCode("2BC4F"));
        assertEquals("", EntryHolder.getHiddenCode(""));
    }
}
