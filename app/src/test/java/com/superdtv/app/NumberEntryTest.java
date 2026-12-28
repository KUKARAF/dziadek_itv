package com.superdtv.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NumberEntryTest {
    @Test
    public void collectsDigitsUntilFull() {
        NumberEntry entry = new NumberEntry();
        entry.setMaxDigits(3);
        assertFalse(entry.add(1));
        assertFalse(entry.add(0));
        assertTrue(entry.add(5));
        assertEquals("105", entry.text());
        assertEquals(105, entry.take());
        assertTrue(entry.isEmpty());
        assertEquals(-1, entry.take());
    }

    @Test
    public void singleDigitListCommitsAtOnce() {
        NumberEntry entry = new NumberEntry();
        entry.setMaxDigits(1);
        assertTrue(entry.add(7));
        assertEquals(7, entry.take());
    }

    @Test
    public void leadingZeroAndOverflow() {
        NumberEntry entry = new NumberEntry();
        entry.setMaxDigits(2);
        entry.add(0);
        entry.add(5);
        assertEquals(5, entry.take());
        entry.add(1);
        entry.add(2);
        entry.add(3);
        assertEquals("3", entry.text());
    }
}
