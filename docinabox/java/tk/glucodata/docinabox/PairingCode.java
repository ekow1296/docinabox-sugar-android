/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import java.net.URI;
import java.util.Locale;

/**
 * A DocInABox pairing code: the QR code on the patient's page holds
 * {@code docinabox-pair:<server URL>|XXXX-XXXX-XXXX}; typed in, it is just the code.
 * Same format as the ring app, DocInABox Pulse.
 */
public final class PairingCode {
    public static final String QR_PREFIX = "docinabox-pair:";
    /** For a server address that is not https (patient wording, voice rules). */
    public static final String NOT_SECURE = "This address is not secure. Use the QR code on your DocInABox page.";
    private static final String ALPHABET_RE = "[A-HJ-NP-Z2-9]{12}";

    /** The server from the QR code, or null when the code was typed. */
    public final String server;
    /** The 12 letters, without dashes. */
    public final String code;

    private PairingCode(String server, String code) {
        this.server = server;
        this.code = code;
    }

    public String formatted() {
        return code.substring(0, 4) + "-" + code.substring(4, 8) + "-" + code.substring(8);
    }

    /** Parses a scanned QR payload. Throws IllegalArgumentException with a message for the person. */
    public static PairingCode fromQr(String payload) {
        if (payload == null || !payload.startsWith(QR_PREFIX)) {
            throw new IllegalArgumentException("This is not a DocInABox pairing code.");
        }
        String rest = payload.substring(QR_PREFIX.length());
        int bar = rest.lastIndexOf('|');
        if (bar <= 0) throw new IllegalArgumentException("This is not a DocInABox pairing code.");
        String server = serverOrNull(rest.substring(0, bar));
        if (server == null) {
            throw new IllegalArgumentException(NOT_SECURE);
        }
        return new PairingCode(server, normalise(rest.substring(bar + 1)));
    }

    /** Parses a typed code (dashes, spaces and lower case are fine). */
    public static PairingCode typed(String text) {
        return new PairingCode(null, normalise(text));
    }

    static String normalise(String text) {
        String c = text == null ? "" : text.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (!c.matches(ALPHABET_RE)) {
            throw new IllegalArgumentException("The code has 12 letters and numbers, for example ABCD-EFGH-JKMN.");
        }
        return c;
    }

    /**
     * https://host[:port][/path], without a trailing slash; null for anything else. Debug builds also
     * take http to this phone or the emulator's host (localhost, 127.0.0.1, 10.0.2.2) for testing;
     * a release build never sends a token or readings over plain http.
     */
    public static String serverOrNull(String url) {
        return serverOrNull(url, Sugar.LOCAL_HTTP_ALLOWED);
    }

    static String serverOrNull(String url, boolean localHttp) {
        if (url == null) return null;
        try {
            URI u = new URI(url.trim());
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            String host = u.getHost();
            if (host == null || u.getUserInfo() != null || u.getQuery() != null || u.getFragment() != null) return null;
            boolean local = localHttp && (host.equals("localhost") || host.equals("127.0.0.1") || host.equals("10.0.2.2"));
            if (!scheme.equals("https") && !(scheme.equals("http") && local)) return null;
            String s = u.toString();
            while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
            return s;
        } catch (Exception e) {
            return null;
        }
    }
}
