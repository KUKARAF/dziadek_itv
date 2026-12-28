package com.superdtv.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import com.superdtv.R;
import java.util.List;
import java.util.TimeZone;

/** The strip at the bottom saying what is on. It hides by itself and never takes focus. */
public class InfoBarView extends LinearLayout {
    private static final long SHOWN_MS = 8000;
    private static final long REFRESH_MS = 1000;
    private static final int PANEL = 0xF2000000;
    private static final int ACCENT = 0xFFFFD600;

    private final TextView name;
    private final TextView clock;
    private final TextView title;
    private final LinearLayout timing;
    private final TextView times;
    private final ProgressBar progress;
    private final TextView left;
    private final TextView next;
    private final Runnable hide = this::hide;
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            update();
            postDelayed(this, REFRESH_MS);
        }
    };
    private GuideCache guide;
    private Channel channel;

    public InfoBarView(Context context, AttributeSet attributes) {
        super(context, attributes);
        setOrientation(VERTICAL);
        setBackgroundColor(PANEL);
        setPadding(dp(32), dp(12), dp(32), dp(16));

        LinearLayout top = row();
        name = text(top, 34, ACCENT, 1);
        clock = text(top, 34, Color.WHITE, 0);
        title = text(row(), 44, Color.WHITE, 1);
        timing = row();
        times = text(timing, 32, Color.WHITE, 0);
        progress = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(ACCENT));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF888888));
        LayoutParams bar = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        bar.setMargins(dp(24), 0, dp(24), 0);
        timing.addView(progress, bar);
        left = text(timing, 32, Color.WHITE, 0);
        next = text(row(), 30, 0xFFCCCCCC, 1);
        setVisibility(GONE);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return row;
    }

    private TextView text(LinearLayout row, int sp, int colour, int weight) {
        TextView view = new TextView(getContext());
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(colour);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setSingleLine();
        view.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(view, new LayoutParams(weight > 0 ? 0 : LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT, weight));
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Shows the bar for this channel for a while. */
    public void show(GuideCache guide, Channel channel) {
        this.guide = guide;
        this.channel = channel;
        removeCallbacks(hide);
        removeCallbacks(refresh);
        setVisibility(VISIBLE);
        refresh.run();
        postDelayed(hide, SHOWN_MS);
    }

    public boolean isShown() {
        return channel != null;
    }

    public void hide() {
        removeCallbacks(hide);
        removeCallbacks(refresh);
        channel = null;
        setVisibility(GONE);
    }

    /** Draws again from what the guide knows now. */
    public void update() {
        if (channel == null) return;
        List<Programme> programmes = guide.get(channel, false);
        long now = guide.now();
        TimeZone zone = TimeZone.getDefault();
        name.setText(channel.number + "  " + channel.name);
        clock.setText(Schedule.clock(now, zone));
        Programme current = programmes == null ? null : Schedule.current(programmes, now);
        Programme following = programmes == null ? null : Schedule.next(programmes, now);
        title.setText(current != null ? current.title : getResources().getString(
                programmes == null ? R.string.guide_loading : R.string.no_guide));
        timing.setVisibility(current != null ? View.VISIBLE : View.INVISIBLE);
        if (current != null) {
            times.setText(Schedule.clock(current.start, zone) + " – " + Schedule.clock(current.end, zone));
            progress.setProgress(Schedule.percent(current, now));
            int minutes = Schedule.minutesLeft(current, now);
            left.setText(minutes < 60 ? getResources().getString(R.string.left_minutes, minutes)
                    : getResources().getString(R.string.left_hours, minutes / 60, minutes % 60));
        }
        next.setText(following == null ? "" : getResources().getString(R.string.guide_next,
                Schedule.clock(following.start, zone), following.title));
    }
}
