package com.superdtv.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.io.IOException;
import java.net.ProtocolException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import org.junit.Test;

public class IptvErrorTest {
    @Test
    public void readsTheCodeOfAProxyAuthFailureFromTheCause() {
        Throwable error = new RuntimeException("Source error", new IOException(
                new ProtocolException("Received HTTP_PROXY_AUTH (407) code while not using proxy")));
        assertEquals(407, IptvError.code(error));
    }

    @Test
    public void hasNoCodeForOtherErrors() {
        assertEquals(IptvError.NO_CODE, IptvError.code(null));
        assertEquals(IptvError.NO_CODE, IptvError.code(new IOException()));
        assertEquals(IptvError.NO_CODE, IptvError.code(new IOException("port (8080)")));
    }

    @Test
    public void saysTheProviderRefused() {
        for (int code : new int[] {401, 403, 407, 884}) {
            assertEquals("Dostawca odrzucił połączenie (błąd " + code + ")",
                    IptvError.reason(code, null, true));
        }
    }

    @Test
    public void namesOtherFailures() {
        assertEquals("Nie ma takiego programu u dostawcy (błąd 404)", IptvError.reason(404, null, true));
        assertEquals("Serwer dostawcy zgłosił błąd 500", IptvError.reason(500, null, true));
        assertEquals("Brak połączenia z internetem",
                IptvError.reason(IptvError.NO_CODE, new UnknownHostException(), false));
        assertEquals("Nie można znaleźć serwera dostawcy",
                IptvError.reason(IptvError.NO_CODE, new IOException(new UnknownHostException()), true));
        assertEquals("Serwer dostawcy nie odpowiada",
                IptvError.reason(IptvError.NO_CODE, new SocketTimeoutException(), true));
        assertEquals("Program z internetu chwilowo nie działa",
                IptvError.reason(IptvError.NO_CODE, null, true));
    }

    @Test
    public void neverRepeatsTheExceptionText() {
        Throwable error = new IOException("http://user:secret@example.com/stream");
        assertFalse(IptvError.reason(IptvError.code(error), error, true).contains("secret"));
    }

    @Test
    public void countsDown() {
        assertEquals("Błąd.\nPonowna próba za 5 s", IptvError.countdown("Błąd", 5000));
        assertEquals("Błąd.\nPonowna próba za 1 s", IptvError.countdown("Błąd", 1));
        assertEquals("Błąd.\nPonawiam próbę…", IptvError.countdown("Błąd", -20));
    }
}
