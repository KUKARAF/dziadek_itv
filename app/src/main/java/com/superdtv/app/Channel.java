package com.superdtv.app;

/** One entry of channels.json. */
public final class Channel {
    public enum Type { DVB, IPTV }

    public final int number;
    public final String name;
    public final Type type;
    /** DVB: broadcast service name. */
    public final String match;
    /** IPTV: stream address. */
    public final String url;
    /** IPTV: the stream whose guide to show, if not this one's own; else null. */
    public final String epgStreamId;

    public Channel(int number, String name, Type type, String match, String url) {
        this(number, name, type, match, url, null);
    }

    public Channel(int number, String name, Type type, String match, String url, String epgStreamId) {
        this.epgStreamId = epgStreamId;
        this.number = number;
        this.name = name;
        this.type = type;
        this.match = match;
        this.url = url;
    }
}
