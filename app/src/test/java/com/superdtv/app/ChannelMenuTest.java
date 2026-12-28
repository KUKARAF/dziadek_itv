package com.superdtv.app;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class ChannelMenuTest {
    private static final KeyMap KEYS = new KeyMap();

    /** Channels numbered 10, 20, 30... */
    private static ChannelMenu menu(int count, int current, int rows) {
        List<Channel> channels = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            channels.add(new Channel(i * 10, "C" + i, Channel.Type.DVB, "C" + i, null));
        }
        return new ChannelMenu(channels, current, rows);
    }

    private static ChannelMenu.Result press(ChannelMenu menu, int keyCode) {
        return menu.key(keyCode, KEYS.action(keyCode), false);
    }

    @Test
    public void opensOnCurrentChannel() {
        ChannelMenu menu = menu(30, 150, 9);
        assertEquals(150, menu.selected().number);
        assertEquals(10, menu.top());
        assertEquals(0, menu(30, 10, 9).top());
        assertEquals(21, menu(30, 300, 9).top());
        assertEquals(0, menu(3, 30, 9).top());
    }

    @Test
    public void arrowsFollowTheList() {
        ChannelMenu menu = menu(5, 30, 9);
        press(menu, 19);
        assertEquals(20, menu.selected().number);
        press(menu, 20);
        press(menu, 20);
        assertEquals(40, menu.selected().number);
    }

    @Test
    public void movingWrapsAndScrolls() {
        ChannelMenu menu = menu(30, 10, 9);
        press(menu, 19);
        assertEquals(300, menu.selected().number);
        assertEquals(21, menu.top());
        press(menu, 20);
        assertEquals(10, menu.selected().number);
        assertEquals(0, menu.top());
        for (int i = 0; i < 9; i++) press(menu, 20);
        assertEquals(100, menu.selected().number);
        assertEquals(1, menu.top());
    }

    @Test
    public void channelKeysPage() {
        ChannelMenu menu = menu(20, 10, 9);
        press(menu, 166);
        assertEquals(100, menu.selected().number);
        press(menu, 166);
        press(menu, 166);
        assertEquals(200, menu.selected().number);
        press(menu, 166);
        assertEquals(10, menu.selected().number);
        press(menu, 167);
        assertEquals(200, menu.selected().number);
        press(menu, 167);
        assertEquals(110, menu.selected().number);
    }

    @Test
    public void leftAndRightSwitchAudioWithoutMoving() {
        ChannelMenu menu = menu(5, 30, 9);
        assertEquals(ChannelMenu.Result.AUDIO_PREVIOUS, press(menu, 21));
        assertEquals(ChannelMenu.Result.AUDIO_NEXT, press(menu, 22));
        assertEquals(ChannelMenu.Result.STAY, menu.key(22, KeyMap.VOLUME_UP, true));
        assertEquals(30, menu.selected().number);
    }

    @Test
    public void heldArrowRepeatsButOkAndBackDoNot() {
        ChannelMenu menu = menu(5, 10, 9);
        assertEquals(ChannelMenu.Result.STAY, menu.key(20, KeyMap.CHANNEL_DOWN, true));
        assertEquals(20, menu.selected().number);
        assertEquals(ChannelMenu.Result.STAY, menu.key(23, KeyMap.OK, true));
        assertEquals(ChannelMenu.Result.STAY, menu.key(4, KeyMap.BACK, true));
    }

    @Test
    public void otherKeys() {
        ChannelMenu menu = menu(5, 10, 9);
        for (int ok : new int[] {23, 66, 160}) {
            assertEquals(ChannelMenu.Result.TUNE, press(menu, ok));
        }
        assertEquals(ChannelMenu.Result.CLOSE, press(menu, 4));
        assertEquals(ChannelMenu.Result.PASS, press(menu, 8)); // digit 1
        assertEquals(ChannelMenu.Result.PASS, press(menu, 165)); // info
        assertEquals(ChannelMenu.Result.IGNORE, press(menu, 24)); // volume
    }
}
