package com.superdtv.app;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Time arithmetic on a channel's programmes. */
public final class Schedule {
    private static final long MINUTE = 60_000;

    private Schedule() {
    }

    /** Usable entries in start order, one for each start time: the first given wins. */
    public static List<Programme> normalise(List<Programme> programmes) {
        List<Programme> sorted = new ArrayList<>();
        for (Programme p : programmes) {
            if (p.end > p.start && !p.title.isEmpty()) sorted.add(p);
        }
        Collections.sort(sorted, (a, b) -> Long.compare(a.start, b.start)); // stable
        List<Programme> result = new ArrayList<>();
        for (Programme p : sorted) {
            if (result.isEmpty() || result.get(result.size() - 1).start != p.start) result.add(p);
        }
        return result;
    }

    /**
     * What is newly known, completed by those already known programmes that the news does not
     * cover. Ended ones are dropped. Both lists are normalised.
     */
    public static List<Programme> merge(List<Programme> known, List<Programme> news, long now) {
        List<Programme> result = new ArrayList<>(news);
        for (Programme old : known) {
            if (news.isEmpty() || old.start >= news.get(news.size() - 1).end
                    || old.end <= news.get(0).start) {
                result.add(old);
            }
        }
        return upcoming(normalise(result), now);
    }

    /** The programme on air and those after it. */
    public static List<Programme> upcoming(List<Programme> programmes, long now) {
        List<Programme> result = new ArrayList<>();
        for (Programme p : programmes) {
            if (p.end > now) result.add(p);
        }
        return result;
    }

    /** The programme on air, or null. */
    public static Programme current(List<Programme> programmes, long now) {
        Programme found = null;
        for (Programme p : programmes) {
            if (p.start <= now && now < p.end) found = p; // the latest start
        }
        return found;
    }

    /** The first programme that has not started yet, or null. */
    public static Programme next(List<Programme> programmes, long now) {
        for (Programme p : programmes) {
            if (p.start > now) return p;
        }
        return null;
    }

    /** How much of the programme has gone by, 0 to 100. */
    public static int percent(Programme p, long now) {
        if (p.end <= p.start) return 0;
        return (int) Math.max(0, Math.min(100, (now - p.start) * 100 / (p.end - p.start)));
    }

    /** Minutes to the end, a started minute counting as a whole one. */
    public static int minutesLeft(Programme p, long now) {
        return (int) Math.max(0, (p.end - now + MINUTE - 1) / MINUTE);
    }

    /** The time of day in this zone, as 24 hour HH:mm. */
    public static String clock(long time, TimeZone zone) {
        SimpleDateFormat format = new SimpleDateFormat("HH:mm", Locale.ROOT);
        format.setTimeZone(zone);
        return format.format(new Date(time));
    }

    /** A date and time written offsetMinutes east of UTC; month is 1 to 12. */
    public static long epoch(int year, int month, int day, int hour, int minute, int offsetMinutes) {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        calendar.clear();
        calendar.set(year, month - 1, day, hour, minute);
        return calendar.getTimeInMillis() - offsetMinutes * MINUTE;
    }
}
