package com.superdtv.app;

/** One broadcast of the guide. Times are milliseconds since the epoch. */
public final class Programme {
    public final long start;
    public final long end;
    public final String title;

    public Programme(long start, long end, String title) {
        this.start = start;
        this.end = end;
        this.title = title;
    }
}
