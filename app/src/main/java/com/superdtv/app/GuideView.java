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
import java.util.TimeZone;

/**
 * The programme guide over the whole picture: the channels with what is on and what follows,
 * and the selected channel's schedule. Like the channel list it never takes focus.
 */
public class GuideView extends LinearLayout {
    private static final String TAG = "SuperDtv";
    private static final int CHANNELS = 6;
    private static final int PROGRAMMES = 8;
    private static final long IDLE_MS = 60_000;
    private static final long REFRESH_MS = 2000;
    /** The whole schedule is asked for once the selection rests. */
    private static final long SETTLE_MS = 500;
    private static final int PANEL = 0xF8000000;
    private static final int SELECTED = 0xFFFFD600;
    private static final int ON_AIR = 0xFF1B5E20;
    private static final int DIM = 0xFFCCCCCC;

    private final TextView clock;
    private final TextView heading;
    private final TextView empty;
    private final LinearLayout[] channelRows = new LinearLayout[CHANNELS];
    private final TextView[][] channelLines = new TextView[CHANNELS][3];
    private final LinearLayout[] programmeRows = new LinearLayout[PROGRAMMES];
    private final TextView[][] programmeCells = new TextView[PROGRAMMES][2];
    private final Runnable idle = this::close;
    private final Runnable settle = () -> {
        settled = true;
        update();
    };
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            update();
            postDelayed(this, REFRESH_MS);
        }
    };
    private GuideCache guide;
    private ChannelMenu menu;
    private boolean settled;
    private View covered;

    public GuideView(Context context, AttributeSet attributes) {
        super(context, attributes);
        setOrientation(VERTICAL);
        setBackgroundColor(PANEL);
        setPadding(dp(32), dp(16), dp(32), dp(12));

        LinearLayout top = box(this, HORIZONTAL, LayoutParams.MATCH_PARENT, 56);
        text(top, 34, SELECTED, 0, 1).setText(R.string.guide_title);
        clock = text(top, 34, Color.WHITE, LayoutParams.WRAP_CONTENT, 0);

        LinearLayout body = new LinearLayout(context);
        addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout left = box(body, VERTICAL, 500, LayoutParams.MATCH_PARENT);
        for (int i = 0; i < CHANNELS; i++) {
            LinearLayout row = box(left, VERTICAL, LayoutParams.MATCH_PARENT, 96);
            row.setPadding(dp(12), dp(2), dp(12), dp(2));
            channelRows[i] = row;
            channelLines[i][0] = line(row, 30);
            channelLines[i][1] = line(row, 23);
            channelLines[i][2] = line(row, 21);
        }
        LinearLayout right = new LinearLayout(context);
        right.setOrientation(VERTICAL);
        right.setPadding(dp(32), 0, 0, 0);
        body.addView(right, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        heading = text(box(right, HORIZONTAL, LayoutParams.MATCH_PARENT, 52),
                34, SELECTED, 0, 1);
        empty = new TextView(context);
        empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        empty.setTextColor(Color.WHITE);
        right.addView(empty);
        for (int i = 0; i < PROGRAMMES; i++) {
            LinearLayout row = box(right, HORIZONTAL, LayoutParams.MATCH_PARENT, 65);
            row.setPadding(dp(12), 0, dp(12), 0);
            programmeRows[i] = row;
            programmeCells[i][0] = text(row, 28, Color.WHITE, 110, 0);
            TextView title = text(row, 26, Color.WHITE, 0, 1);
            title.setSingleLine(false);
            title.setMaxLines(2);
            programmeCells[i][1] = title;
        }

        TextView hint = text(box(this, HORIZONTAL, LayoutParams.MATCH_PARENT, 36),
                22, DIM, 0, 1);
        hint.setText(R.string.guide_hint);
        setVisibility(GONE);
    }

    private LinearLayout box(LinearLayout parent, int orientation, int width, int height) {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(orientation);
        box.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(box, new LayoutParams(width > 0 ? dp(width) : width,
                height > 0 ? dp(height) : height));
        return box;
    }

    private TextView line(LinearLayout row, int sp) {
        TextView view = text(row, sp, Color.WHITE, LayoutParams.MATCH_PARENT, 0);
        view.setIncludeFontPadding(false);
        view.setPadding(0, dp(2), 0, 0);
        return view;
    }

    private TextView text(LinearLayout parent, int sp, int colour, int width, int weight) {
        TextView view = new TextView(getContext());
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(colour);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setSingleLine();
        view.setEllipsize(TextUtils.TruncateAt.END);
        parent.addView(view, new LayoutParams(width > 0 ? dp(width) : width,
                LayoutParams.WRAP_CONTENT, weight));
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** A view to keep out of sight while the guide is open, whatever its own visibility. */
    public void setCovered(View view) {
        covered = view;
    }

    public boolean isOpen() {
        return menu != null;
    }

    public void open(GuideCache guide, ChannelList channels, int currentNumber) {
        if (channels.isEmpty()) return;
        this.guide = guide;
        menu = new ChannelMenu(channels.all(), currentNumber, CHANNELS);
        setVisibility(VISIBLE);
        if (covered != null) covered.setAlpha(0);
        moved();
        removeCallbacks(refresh);
        refresh.run();
        Log.i(TAG, "guide opened on " + currentNumber);
    }

    public void close() {
        if (menu != null) Log.i(TAG, "guide closed at " + menu.selected().number);
        removeCallbacks(idle);
        removeCallbacks(settle);
        removeCallbacks(refresh);
        menu = null;
        setVisibility(GONE);
        if (covered != null) covered.setAlpha(1);
    }

    /** The channel to tune to after ChannelMenu.Result.TUNE; read before close(). */
    public Channel selected() {
        return menu.selected();
    }

    /** Never returns an audio result. CLOSE also answers the guide key itself. */
    public ChannelMenu.Result key(int keyCode, int action, boolean repeat) {
        if (action == KeyMap.GUIDE) {
            return repeat ? ChannelMenu.Result.STAY : ChannelMenu.Result.CLOSE;
        }
        int before = menu.selectedIndex();
        ChannelMenu.Result result = menu.key(keyCode, action, repeat);
        if (result == ChannelMenu.Result.AUDIO_PREVIOUS || result == ChannelMenu.Result.AUDIO_NEXT) {
            result = ChannelMenu.Result.STAY;
        }
        if (result == ChannelMenu.Result.STAY) {
            if (menu.selectedIndex() != before) {
                moved();
                update();
            } else {
                restartIdle();
            }
        }
        return result;
    }

    private void moved() {
        settled = false;
        removeCallbacks(settle);
        postDelayed(settle, SETTLE_MS);
        restartIdle();
    }

    private void restartIdle() {
        removeCallbacks(idle);
        postDelayed(idle, IDLE_MS);
    }

    /** Draws again from what the guide knows now. */
    public void update() {
        if (menu == null) return;
        long now = guide.now();
        TimeZone zone = TimeZone.getDefault();
        clock.setText(Schedule.clock(now, zone));
        for (int i = 0; i < CHANNELS; i++) {
            int index = menu.top() + i;
            if (index >= menu.size()) {
                channelRows[i].setVisibility(INVISIBLE);
                continue;
            }
            channelRows[i].setVisibility(VISIBLE);
            Channel channel = menu.get(index);
            boolean selected = index == menu.selectedIndex();
            channelRows[i].setBackgroundColor(selected ? SELECTED : Color.TRANSPARENT);
            List<Programme> programmes = guide.get(channel, false);
            Programme current = programmes == null ? null : Schedule.current(programmes, now);
            Programme next = programmes == null ? null : Schedule.next(programmes, now);
            channelLines[i][0].setText(channel.number + "   " + channel.name);
            channelLines[i][1].setText(current != null ? current.title : getResources().getString(
                    programmes == null ? R.string.guide_loading : R.string.no_guide));
            channelLines[i][2].setText(next == null ? "" : getResources().getString(
                    R.string.guide_next, Schedule.clock(next.start, zone), next.title));
            channelLines[i][0].setTextColor(selected ? Color.BLACK : Color.WHITE);
            channelLines[i][1].setTextColor(selected ? Color.BLACK : Color.WHITE);
            channelLines[i][2].setTextColor(selected ? Color.BLACK : DIM);
        }

        Channel channel = menu.selected();
        heading.setText(channel.number + "  " + channel.name);
        List<Programme> programmes = guide.get(channel, settled);
        int count = programmes == null ? 0 : programmes.size();
        empty.setVisibility(count == 0 ? VISIBLE : GONE);
        empty.setText(programmes == null || !settled && count == 0
                ? R.string.guide_loading : R.string.no_guide);
        for (int i = 0; i < PROGRAMMES; i++) {
            if (i >= count) {
                programmeRows[i].setVisibility(GONE);
                continue;
            }
            programmeRows[i].setVisibility(VISIBLE);
            Programme p = programmes.get(i);
            boolean onAir = p.start <= now;
            programmeRows[i].setBackgroundColor(onAir ? ON_AIR : Color.TRANSPARENT);
            programmeCells[i][0].setText(Schedule.clock(p.start, zone));
            programmeCells[i][1].setText(p.title);
        }
    }
}
