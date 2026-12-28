package com.superdtv.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.superdtv.R;
import java.util.List;

/**
 * The channel list drawn over the picture. It never takes focus: the activity passes it the
 * keys. It closes by itself when no key has been pressed for a while.
 */
public class ChannelMenuView extends LinearLayout {
    private static final String TAG = "SuperDtv";
    private static final int ROWS = 9;
    private static final long IDLE_MS = 15000;
    private static final int PANEL = 0xF2000000;
    private static final int SELECTED = 0xFFFFD600;
    private static final int CURRENT = 0xFF1B5E20;

    private final TextView title;
    private final TextView audio;
    private final TextView[] rows = new TextView[ROWS];
    private final Runnable idle = this::close;
    private ChannelMenu menu;
    private int currentNumber;
    private View covered;

    public ChannelMenuView(Context context, AttributeSet attributes) {
        super(context, attributes);
        setOrientation(VERTICAL);
        setBackgroundColor(PANEL);
        setPadding(dp(24), dp(12), dp(24), dp(12));
        title = text(30, 48);
        title.setTextColor(SELECTED);
        audio = text(38, 54);
        for (int i = 0; i < ROWS; i++) rows[i] = text(38, 58);
        TextView hint = text(24, 40);
        hint.setText(R.string.menu_hint);
        hint.setTextColor(0xFFCCCCCC);
        setVisibility(GONE);
    }

    private TextView text(int sp, int heightDp) {
        TextView view = new TextView(getContext());
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(Color.WHITE);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setSingleLine();
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(dp(16), 0, dp(16), 0);
        addView(view, new LayoutParams(LayoutParams.MATCH_PARENT, dp(heightDp)));
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** A view to keep out of sight while the list is open, whatever its own visibility. */
    public void setCovered(View view) {
        covered = view;
    }

    public boolean isOpen() {
        return menu != null;
    }

    public void open(ChannelList channels, int currentNumber) {
        if (channels.isEmpty()) return;
        this.currentNumber = currentNumber;
        menu = new ChannelMenu(channels.all(), currentNumber, ROWS);
        render();
        setVisibility(VISIBLE);
        if (covered != null) covered.setAlpha(0);
        restartIdle();
        Log.i(TAG, "channel list opened on " + currentNumber);
    }

    public void close() {
        if (menu != null) Log.i(TAG, "channel list closed at " + menu.selected().number);
        removeCallbacks(idle);
        menu = null;
        setVisibility(GONE);
        if (covered != null) covered.setAlpha(1);
    }

    /** The channel to tune to after ChannelMenu.Result.TUNE; read before close(). */
    public Channel selected() {
        return menu.selected();
    }

    public ChannelMenu.Result key(int keyCode, int action, boolean repeat) {
        ChannelMenu.Result result = menu.key(keyCode, action, repeat);
        if (result == ChannelMenu.Result.STAY || result == ChannelMenu.Result.AUDIO_PREVIOUS
                || result == ChannelMenu.Result.AUDIO_NEXT) {
            render();
            restartIdle();
        }
        return result;
    }

    /** The sound of the playing channel: track index of languages, or -1 if not known. */
    public void showAudio(List<String> languages, int index) {
        audio.setText(index < 0 || index >= languages.size()
                ? getResources().getString(R.string.menu_audio_unknown)
                : getResources().getString(R.string.menu_audio,
                        AudioTracks.name(languages.get(index)), index + 1, languages.size()));
    }

    private void restartIdle() {
        removeCallbacks(idle);
        postDelayed(idle, IDLE_MS);
    }

    private void render() {
        title.setText(getResources().getString(R.string.menu_title,
                menu.selectedIndex() + 1, menu.size()));
        for (int i = 0; i < ROWS; i++) {
            int index = menu.top() + i;
            TextView row = rows[i];
            if (index >= menu.size()) {
                row.setText("");
                row.setBackgroundColor(Color.TRANSPARENT);
                continue;
            }
            Channel channel = menu.get(index);
            boolean selected = index == menu.selectedIndex();
            boolean current = channel.number == currentNumber;
            row.setText((current ? "\u25B6 " : "    ") + channel.number + "   " + channel.name);
            row.setTextColor(selected ? Color.BLACK : Color.WHITE);
            row.setBackgroundColor(selected ? SELECTED : current ? CURRENT : Color.TRANSPARENT);
        }
    }
}
