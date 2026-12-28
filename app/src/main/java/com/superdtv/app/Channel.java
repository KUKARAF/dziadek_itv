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

    public Channel(int number, String name, Type type, String match, String url) {
        this.number = number;
        this.name = name;
        this.type = type;
        this.match = match;
        this.url = url;
    }
}
