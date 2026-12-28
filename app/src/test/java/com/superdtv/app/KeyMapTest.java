package com.superdtv.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class KeyMapTest {
    @Test
    public void standardKeys() {
        KeyMap keys = new KeyMap();
        assertEquals(0, keys.action(7));
        assertEquals(9, keys.action(16));
        assertEquals(KeyMap.CHANNEL_UP, keys.action(166));
        assertEquals(KeyMap.CHANNEL_DOWN, keys.action(167));
        assertEquals(KeyMap.NONE, keys.action(24));
        assertEquals(KeyMap.OK, keys.action(160));
        assertEquals(KeyMap.INFO, keys.action(165));
        assertEquals(KeyMap.GUIDE, keys.action(172));
    }

    @Test
    public void vendorConfigAddsCodes() {
        KeyMap keys = new KeyMap();
        keys.addVendorConfig("<!-- <#A>#B</#A> --><info><KEYCODE_1>300</KEYCODE_1>"
                + "<KEYCODE_CHANNEL_UP> 301 </KEYCODE_CHANNEL_UP><KEYCODE_GOTO>0</KEYCODE_GOTO></info>");
        assertEquals(1, keys.action(300));
        assertEquals(KeyMap.CHANNEL_UP, keys.action(301));
        assertEquals(KeyMap.NONE, keys.action(0));
    }
}
