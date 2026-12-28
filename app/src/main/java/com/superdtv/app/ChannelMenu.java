package com.superdtv.app;

import java.util.List;

/** The state of the channel list menu: which row is selected and which rows are on screen. */
public final class ChannelMenu {
    /** What the caller should do after a key. */
    public enum Result {
        /** Handled; the menu stays open. */
        STAY,
        /** Close without changing channel. */
        CLOSE,
        /** Close and tune to selected(). */
        TUNE,
        /** Switch the playing channel to the previous audio track; the menu stays open. */
        AUDIO_PREVIOUS,
        /** Switch to the next audio track; the menu stays open. */
        AUDIO_NEXT,
        /** Close, then treat the key as if the menu had not been open. */
        PASS,
        /** Not a menu key: leave the menu open and let the system have it. */
        IGNORE
    }

    private static final int KEY_DPAD_UP = 19;
    private static final int KEY_DPAD_DOWN = 20;

    private final List<Channel> channels;
    private final int rows;
    private int selected;
    private int top;

    /** channels must not be empty and is in number order. */
    public ChannelMenu(List<Channel> channels, int currentNumber, int rows) {
        this.channels = channels;
        this.rows = rows;
        for (int i = 0; i < channels.size(); i++) {
            if (channels.get(i).number == currentNumber) selected = i;
        }
        // Start with the current channel in the middle.
        top = selected - rows / 2;
        scroll();
    }

    /** action is the KeyMap action of keyCode. */
    public Result key(int keyCode, int action, boolean repeat) {
        // Up/down move, channel +/- page with the channel numbers, left/right pick the sound.
        if (keyCode == KEY_DPAD_UP) {
            move(-1);
        } else if (keyCode == KEY_DPAD_DOWN) {
            move(1);
        } else if (action == KeyMap.CHANNEL_UP) {
            page(1);
        } else if (action == KeyMap.CHANNEL_DOWN) {
            page(-1);
        } else if (action == KeyMap.VOLUME_DOWN) { // left
            return repeat ? Result.STAY : Result.AUDIO_PREVIOUS;
        } else if (action == KeyMap.VOLUME_UP) { // right
            return repeat ? Result.STAY : Result.AUDIO_NEXT;
        } else if (action == KeyMap.OK) {
            return repeat ? Result.STAY : Result.TUNE;
        } else if (action == KeyMap.BACK) {
            return repeat ? Result.STAY : Result.CLOSE;
        } else if (action == KeyMap.NONE) {
            return Result.IGNORE;
        } else {
            return Result.PASS;
        }
        return Result.STAY;
    }

    private void move(int step) {
        selected = Math.floorMod(selected + step, channels.size());
        scroll();
    }

    /** A screenful up or down, stopping at the ends; from an end it goes round to the other. */
    private void page(int direction) {
        int last = channels.size() - 1;
        if (direction > 0) {
            selected = selected == last ? 0 : Math.min(last, selected + rows);
        } else {
            selected = selected == 0 ? last : Math.max(0, selected - rows);
        }
        scroll();
    }

    private void scroll() {
        if (selected < top) top = selected;
        if (selected >= top + rows) top = selected - rows + 1;
        top = Math.max(0, Math.min(top, channels.size() - rows));
    }

    public Channel selected() {
        return channels.get(selected);
    }

    public int selectedIndex() {
        return selected;
    }

    /** Index of the first visible row. */
    public int top() {
        return top;
    }

    public int size() {
        return channels.size();
    }

    public Channel get(int index) {
        return channels.get(index);
    }
}
