/*  This file is part of DocInABox Sugar, a fork of Juggluco.

    DocInABox Sugar is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package tk.glucodata.docinabox;

import android.content.Context;
import android.view.View;

import tk.glucodata.BuildConfig;

/**
 * DocInABox Sugar switches, called from small hooks in Juggluco's own files. Everything here
 * does nothing in the upstream Juggluco build (BuildConfig.DOCINABOX is false there).
 */
public final class Sugar {
    private Sugar() {}

    public static final boolean ON = BuildConfig.DOCINABOX;
    static final String UA_PREFIX = "DocInABox-Sugar/";
    /** Plain http to this phone or the emulator's host, for testing: debug builds only. */
    static final boolean LOCAL_HTTP_ALLOWED = BuildConfig.DEBUG;

    /** User-Agent for Nightscout uploads, so the server records source_app docinabox-sugar/<version>; null upstream. */
    public static String userAgentOrNull() {
        return ON ? userAgent(BuildConfig.VERSION_NAME) : null;
    }

    static String userAgent(String version) {
        return UA_PREFIX + version;
    }

    /** Hides the controls of maker or third-party cloud features (LibreView, Dexcom Clarity, internet relays). */
    public static void hide(View... views) {
        if (!ON) return;
        for (View v : views) if (v != null) v.setVisibility(View.GONE);
    }

    /** At start-up: switch off cloud uploads that could have been switched on before. */
    public static void enforce() {
        if (!ON) return;
        try {
            if (tk.glucodata.Natives.getuselibreview()) tk.glucodata.Natives.setuselibreview(false);
            // Juggluco's Nightscout uploader may send only to the address pairing set (https). One set by
            // hand, or by a version before this one, is switched off; a pairing from before this version
            // keeps its address if it is https.
            Context c = tk.glucodata.Applic.app;
            String night = tk.glucodata.Natives.getnightuploadurl();
            String paired = c == null ? null : SugarPairing.nightscoutUrl(c);
            if (c != null && paired == null && SugarPairing.isPaired(c) && PairingCode.serverOrNull(night, LOCAL_HTTP_ALLOWED) != null) {
                SugarPairing.adoptNightscoutUrl(c, night);
                paired = night;
            }
            if (!isBlank(night) && !nightscoutUploadOk(night, paired, true, LOCAL_HTTP_ALLOWED)) {
                tk.glucodata.Natives.setNightUploader(night, tk.glucodata.Natives.getnightuploadsecret(), false,
                        tk.glucodata.Natives.getnightscoutV3());
            }
        } catch (Throwable ignored) {
            // natives not loaded (start-up stopped early): nothing can upload either
        }
        webServerLocalOnly(null);
        httpsServerOff();
        SugarMirror.enforce();
        Context context = tk.glucodata.Applic.app;
        if (context != null) SugarPairing.atStart(context);
    }

    /** Patient text when the Nightscout address is changed by hand (voice rules). */
    public static final String SET_BY_PAIRING =
            "This address is set when you pair. To change it, pair again on the Sugar pairing screen.";

    /**
     * Juggluco's Nightscout settings: the address and secret come from pairing only, so they are shown
     * read-only, the secret cannot be revealed, and the V3 test switch is off. "Active" stays (the
     * patient can pause sending).
     */
    public static void lockNightscout(android.widget.TextView url, android.widget.TextView secret, View reveal,
                                      android.widget.CompoundButton v3) {
        if (!ON) return;
        for (android.widget.TextView t : new android.widget.TextView[]{url, secret}) {
            if (t == null) continue;
            t.setEnabled(false);
            t.setFocusable(false);
            t.setKeyListener(null);
        }
        hide(reveal);
        if (v3 != null) v3.setEnabled(false);
    }

    /**
     * Nightscout settings, Save: only the address pairing set (https). Anything else is refused with a
     * message for the patient.
     */
    public static boolean nightscoutUrlAllowed(Context context, String url) {
        if (!ON || isBlank(url)) return true;   // empty: the patient switches the uploader off
        String paired = SugarPairing.nightscoutUrl(context);
        if (nightscoutUploadOk(url, paired, true, LOCAL_HTTP_ALLOWED)) return true;
        String why = PairingCode.serverOrNull(url, LOCAL_HTTP_ALLOWED) == null ? PairingCode.NOT_SECURE : SET_BY_PAIRING;
        android.widget.Toast.makeText(context, why, android.widget.Toast.LENGTH_LONG).show();
        return false;
    }

    /** Status line when a Nightscout request was not sent to an address pairing did not set (voice rules). */
    public static final String NOT_SENT =
            "Readings are not being sent because the address is not the one set at pairing. Pair again on the Sugar pairing screen.";

    /**
     * Each upload's start: notes the pairing it is sent for, so uploadResult can ignore an answer
     * that comes after the pairing changed; then asks uploadAllowed.
     */
    public static boolean uploadStart(String url) {
        if (ON) REQUEST_GENERATION.set(SugarPairing.generation.get());
        return uploadAllowed(url);
    }

    private static final ThreadLocal<Long> REQUEST_GENERATION = new ThreadLocal<>();

    /**
     * Every Nightscout request (upload, delete, v3 token): false (do not send) while the pairing
     * changes, or unless it goes to the address pairing set. A refusal is kept so the pairing screen says why nothing is sent.
     */
    public static boolean uploadAllowed(String url) {
        if (!ON) return true;
        Context c = tk.glucodata.Applic.app;
        if (c != null && SugarPairing.switching(c)) return false;   // the pairing is changing (SugarPairing.save)
        boolean ok = nightscoutUploadOk(url, c == null ? null : SugarPairing.nightscoutUrl(c), true, LOCAL_HTTP_ALLOWED);
        if (!ok && c != null) SugarPairing.recordNotSent(c);
        return ok;
    }

    /**
     * Juggluco's optional https web server listens on the local network whatever "Local only" says,
     * and its API secret is optional. In Sugar it is off, and its controls (the switch, port, private
     * key and certificate chain) are hidden.
     */
    public static void httpsServerOff(View... controls) {
        if (!ON) return;
        try {
            if (tk.glucodata.Natives.getuseSSL()) tk.glucodata.Natives.setuseSSL(false);
        } catch (Throwable ignored) {
            // natives not loaded: the server is not running either
        }
        if (controls != null) {
            for (View v : controls) {
                if (v instanceof android.widget.CompoundButton) ((android.widget.CompoundButton) v).setChecked(false);
            }
            hide(controls);
        }
    }

    /**
     * Juggluco's on-phone web server: in Sugar it answers only this phone (127.0.0.1 and the phone's
     * own address), never the local network over plain http. The "Local only" box is ticked and hidden.
     */
    public static void webServerLocalOnly(View localOnlyBox) {
        if (!ON) return;
        try {
            if (!tk.glucodata.Natives.getXdripServerLocal()) tk.glucodata.Natives.setXdripServerLocal(true);
        } catch (Throwable ignored) {
            // natives not loaded: the server is not running either
        }
        if (localOnlyBox instanceof android.widget.CompoundButton) ((android.widget.CompoundButton) localOnlyBox).setChecked(true);
        hide(localOnlyBox);
    }

    /** True when [url] is the paired Nightscout address or below it, and that address is https. */
    static boolean nightscoutUploadOk(String url, String paired, boolean on, boolean localHttp) {
        if (!on) return true;
        if (isBlank(url) || isBlank(paired)) return false;
        String base = PairingCode.serverOrNull(paired, localHttp);
        if (base == null) return false;
        String u = url.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        // base has no trailing slash, so "/" or "?" after it ends its host and path: no look-alike host.
        return u.equals(base) || u.startsWith(base + "/") || u.startsWith(base + "?");
    }

    private static boolean isBlank(String s) { return s == null || s.trim().isEmpty(); }

    /**
     * Every Nightscout upload's answer: a 401 means this phone was unpaired on the website, or, when
     * its body's detail.code is "left_study", that the patient has left the study. A stored
     * answer's X-Rejected-Before-Pairing header counts the readings in it from before this phone was
     * paired, which the server did not save (items 37 and 46). Juggluco moves past a stored batch, so
     * they are not sent again. An answer for an earlier pairing (the pairing changed while it was on
     * its way, or it went to another address) is ignored: -1, so Juggluco does not move past it.
     */
    public static int uploadResult(java.net.HttpURLConnection con, String url) throws java.io.IOException {
        int httpCode = con.getResponseCode();
        if (!ON) return httpCode;
        Long sentFor = REQUEST_GENERATION.get();
        REQUEST_GENERATION.remove();
        Context context = tk.glucodata.Applic.app;
        if (context == null) return -1;
        return SugarPairing.uploadResult(context, sentFor == null ? -1 : sentFor, url, httpCode,
                count(con.getHeaderField("X-Rejected-Before-Pairing")), () -> errorBody(con));
    }

    static final int ERROR_BODY_MAX = 4096;

    /** An error answer's body, at most ERROR_BODY_MAX bytes, or null. Never logged. */
    static String errorBody(java.net.HttpURLConnection con) {
        try (java.io.InputStream in = con.getErrorStream()) {
            if (in == null) return null;
            byte[] buf = new byte[ERROR_BODY_MAX];
            int n = 0;
            for (int r; n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0; ) n += r;
            return new String(buf, 0, n, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    /** A header's count: digits only (at most 9), anything else is 0. */
    static int count(String header) {
        if (header == null) return 0;
        String h = header.trim();
        return h.matches("[0-9]{1,9}") ? Integer.parseInt(h) : 0;
    }

    /** X-Device-Time for each Nightscout upload: this phone's clock when the request is made; null upstream. */
    public static String deviceTimeOrNull() {
        return ON ? deviceTime(System.currentTimeMillis()) : null;
    }

    /** UTC with milliseconds and Z, e.g. 2026-12-21T09:15:02.123Z. */
    static String deviceTime(long millis) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.ROOT);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(millis));
    }

    /** Patient text for readings from before the sensor was paired (agreed wording), then the count. */
    public static final String BEFORE_PAIRING =
            "These readings were from before this sensor was paired with you, so they were not saved.";

    static String beforePairingText(int n) {
        return BEFORE_PAIRING + " (" + (n == 1 ? "1 reading" : n + " readings") + ")";
    }
}
