package com.superdtv.app;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Why an IPTV stream failed, in words for the viewer. The text of an exception may carry the
 * stream address, so none of it is ever passed on: only a status code is read from it.
 */
public final class IptvError {
    /** No status code is known. */
    public static final int NO_CODE = -1;
    /** As thrown for a 407, which is not reported as an HTTP response. */
    private static final Pattern STATUS = Pattern.compile("Received HTTP_[A-Z_]+ \\((\\d{3})\\)");

    private IptvError() {
    }

    /** The status code named anywhere in the causes of an error, or NO_CODE. */
    public static int code(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            String message = t.getMessage();
            if (message == null) continue;
            Matcher matcher = STATUS.matcher(message);
            if (matcher.find()) return Integer.parseInt(matcher.group(1));
        }
        return NO_CODE;
    }

    /** code is the HTTP status if known; error may be null. */
    public static String reason(int code, Throwable error, boolean online) {
        if (!online) return "Brak połączenia z internetem";
        if (code == 401 || code == 403 || code == 407 || code == 884) {
            return "Dostawca odrzucił połączenie (błąd " + code + ")";
        }
        if (code == 404) return "Nie ma takiego programu u dostawcy (błąd 404)";
        if (code > 0) return "Serwer dostawcy zgłosił błąd " + code;
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof UnknownHostException) return "Nie można znaleźć serwera dostawcy";
            if (t instanceof SocketTimeoutException) return "Serwer dostawcy nie odpowiada";
        }
        return "Program z internetu chwilowo nie działa";
    }

    /** The reason with the time left to the next attempt, rounded up to whole seconds. */
    public static String countdown(String reason, long leftMs) {
        long seconds = (Math.max(0, leftMs) + 999) / 1000;
        return reason + ".\n" + (seconds > 0 ? "Ponowna próba za " + seconds + " s" : "Ponawiam próbę…");
    }
}
