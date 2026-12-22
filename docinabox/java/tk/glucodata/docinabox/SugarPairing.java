/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * This phone's pairing with DocInABox. Pairing fills in Juggluco's own Nightscout uploader with
 * this phone's address and its device token as the secret, so the patient never types a URL or
 * secret. The token lives only in Juggluco's private settings (its native uploader reads it there).
 */
public final class SugarPairing {
    private SugarPairing() {}

    static final String PREFS = "docinabox_sugar";
    static final String KEY_DEVICE_ID = "device_id";
    static final String KEY_SERVER = "server";
    static final String KEY_PAIRED = "paired";
    static final String KEY_NAME = "patient_name";
    static final String KEY_UNPAIRED_BY_SERVER = "unpaired_by_server";
    /** With KEY_UNPAIRED_BY_SERVER: the server's 401 said the patient has left the study (or pressed Stop). */
    static final String KEY_LEFT_STUDY = "left_study";
    static final String KEY_LAST_OK = "last_ok";
    /** The Nightscout address pairing set: the only one Juggluco's uploader may send to. */
    static final String KEY_NIGHTSCOUT = "nightscout_url";
    /** A Nightscout request was refused because its address is not the paired one (cleared by a sent upload or pairing). */
    static final String KEY_NOT_SENT = "not_sent_wrong_address";
    /** The running count of readings from before pairing that were not saved (X-Rejected-Before-Pairing, items 37 and 46). */
    static final String KEY_BEFORE_PAIRING = "before_pairing";
    /** How many mirrors Sugar switched off because they need a password and the home network (a count, no addresses). */
    static final String KEY_MIRRORS_OFF = "mirrors_switched_off";

    /** The paired account's marker (32 lowercase hex), or none. Never logged. */
    static final String KEY_MARKER = "account_marker";
    /** The last pairing, kept after unpairing to tell whether the next pairing is another account. */
    static final String KEY_LAST_SERVER = "last_server";
    static final String KEY_LAST_NAME = "last_patient_name";
    static final String KEY_LAST_MARKER = "last_account_marker";
    static final String KEY_LAST_UNPAIRED_AT = "last_unpaired_at";
    /** Readings of the earlier pairing that were never sent to this account (a count). */
    static final String KEY_EARLIER_SKIPPED = "earlier_pairing_skipped";
    /** Set while the pairing changes: Juggluco's uploader sends nothing then. */
    static final String KEY_SWITCHING = "switching";

    /** The last pairing is forgotten this long after unpairing (at once when nothing was left unsent). */
    static final long KEEP_LAST_MILLIS = 14L * 24 * 60 * 60 * 1000;
    /** Longest wait for Juggluco's uploader to stop (its connect and read timeouts are 10 s and 60 s). */
    static final long STOP_WAIT_MILLIS = 90_000L;

    public static final String EARLIER_NOT_SENT =
            "Readings from the earlier pairing will not be sent to this account. They stay on this phone. "
            + "To remove them, ask your care team how to clear the app's data.";

    /** Who a pairing is with: the server, the first name shown, the account marker. */
    static final class Identity {
        final String server, name, marker;
        Identity(String server, String name, String marker) {
            this.server = server;
            this.name = name;
            this.marker = marker;
        }
    }

    /**
     * True when [next] is another account than [earlier]: another server; or, when both have a
     * marker, different markers; else different first names, and no name on either side counts as
     * another account. No earlier pairing (null) is not another account.
     */
    static boolean anotherAccount(Identity earlier, Identity next) {
        if (earlier == null) return false;
        if (earlier.server == null || !earlier.server.equals(next.server)) return true;
        if (earlier.marker != null && next.marker != null) return !earlier.marker.equals(next.marker);
        if (blank(earlier.name) || blank(next.name)) return true;
        return !earlier.name.trim().equalsIgnoreCase(next.name.trim());
    }

    private static boolean blank(String s) { return s == null || s.trim().isEmpty(); }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** A random ID for this installation (the server's device_id); made once, kept across re-pairing. */
    public static String deviceId(Context c) {
        SharedPreferences p = prefs(c);
        String id = p.getString(KEY_DEVICE_ID, null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            p.edit().putString(KEY_DEVICE_ID, id).apply();
        }
        return id;
    }

    public static boolean isPaired(Context c) { return prefs(c).getBoolean(KEY_PAIRED, false); }

    /** The Nightscout address pairing set, or null (not paired, or paired by a version before it was kept). */
    public static String nightscoutUrl(Context c) {
        SharedPreferences p = prefs(c);
        return p.getBoolean(KEY_PAIRED, false) ? p.getString(KEY_NIGHTSCOUT, null) : null;
    }

    /** Pairings from before this version: keep the https address they set, once. */
    static void adoptNightscoutUrl(Context c, String url) {
        prefs(c).edit().putString(KEY_NIGHTSCOUT, url).apply();
    }

    public static boolean unpairedByServer(Context c) { return prefs(c).getBoolean(KEY_UNPAIRED_BY_SERVER, false); }

    /** The server remembered from the last scanned QR code, or null. */
    public static String server(Context c) { return prefs(c).getString(KEY_SERVER, null); }

    public static void rememberServer(Context c, String server) { prefs(c).edit().putString(KEY_SERVER, server).apply(); }

    /** Juggluco's native Nightscout uploader; tests put a fake in its place. */
    interface Uploader {
        void set(String url, String secret, boolean on);
        boolean running();
        /** Unsent backlog of glucose readings (a count); with skip, marks it all as sent. */
        int backlog(boolean skip);
    }

    static Uploader uploader = new Uploader() {
        @Override public void set(String url, String secret, boolean on) { tk.glucodata.Natives.setNightUploader(url, secret, on, false); }
        @Override public boolean running() { return tk.glucodata.Natives.docinaboxUploaderRunning(); }
        @Override public int backlog(boolean skip) { return tk.glucodata.Natives.docinaboxNightBacklog(skip); }
    };

    static boolean switching(Context c) { return prefs(c).getBoolean(KEY_SWITCHING, false); }

    /**
     * Changes each time the pairing changes (pair, unpair). An upload's answer counts only when it
     * belongs to the pairing it was sent for: an answer that comes after the pairing changed (an
     * old token's 401, or the old server's 200) is ignored (uploadResult).
     */
    static final AtomicLong generation = new AtomicLong();

    /**
     * Pairs this phone. Blocking (it waits for Juggluco's uploader to stop): run it off the main
     * thread. When this is another account than the earlier pairing, the earlier pairing's unsent
     * Nightscout backlog is skipped: marked as sent, so it never goes to this account. It is not
     * deleted: those readings stay on the phone.
     */
    public static void save(Context c, String server, Redeem.Ok ok) { save(prefs(c), server, ok); }

    static void save(SharedPreferences p, String server, Redeem.Ok ok) {
        generation.incrementAndGet();
        Identity earlier = earlier(p, System.currentTimeMillis());
        p.edit().putBoolean(KEY_SWITCHING, true).commit();
        int skipped = 0;
        try {
            uploader.set("", "", false);
            waitForUploaderToStop();
            generation.incrementAndGet();   // after a 90 s timeout: an upload noted while waiting does not count
            if (anotherAccount(earlier, new Identity(server, ok.patientName, ok.accountMarker))) {
                skipped = Math.max(0, uploader.backlog(true));
            }
        } finally {
            SharedPreferences.Editor e = p.edit()
                    .putString(KEY_SERVER, server)
                    .putString(KEY_NIGHTSCOUT, ok.nightscoutUrl)
                    .putBoolean(KEY_PAIRED, true)
                    .putString(KEY_NAME, ok.patientName)
                    .putBoolean(KEY_UNPAIRED_BY_SERVER, false)
                    .remove(KEY_LEFT_STUDY)
                    .remove(KEY_NOT_SENT)
                    .remove(KEY_LAST_OK)
                    .remove(KEY_BEFORE_PAIRING)
                    .putInt(KEY_EARLIER_SKIPPED, skipped)
                    .putBoolean(KEY_SWITCHING, false);
            if (ok.accountMarker != null) e.putString(KEY_MARKER, ok.accountMarker); else e.remove(KEY_MARKER);
            forgetLast(e).commit();
        }
        uploader.set(ok.nightscoutUrl, ok.token, true);
        generation.incrementAndGet();   // and once more: nothing sent before the new uploader was set counts
    }

    private static void waitForUploaderToStop() {
        long end = System.currentTimeMillis() + STOP_WAIT_MILLIS;
        try {
            while (uploader.running() && System.currentTimeMillis() < end) Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Unpair on this phone: forget the address and token and stop uploading. */
    public static void forget(Context c) { forget(prefs(c), System.currentTimeMillis()); }

    static void forget(SharedPreferences p, long now) {
        generation.incrementAndGet();
        uploader.set("", "", false);
        SharedPreferences.Editor e = p.edit();
        if (p.getBoolean(KEY_PAIRED, false) && !p.getBoolean(KEY_UNPAIRED_BY_SERVER, false)) keepLast(p, e, now);
        e.putBoolean(KEY_PAIRED, false).remove(KEY_NAME).remove(KEY_MARKER).putBoolean(KEY_UNPAIRED_BY_SERVER, false)
                .remove(KEY_LEFT_STUDY).remove(KEY_LAST_OK).remove(KEY_NIGHTSCOUT).remove(KEY_NOT_SENT).remove(KEY_BEFORE_PAIRING)
                .remove(KEY_EARLIER_SKIPPED).commit();
        forgetLastIfNothingUnsent(p);
    }

    /** A 401's body, read only when asked (only for a 401 for the current pairing). */
    interface Body { String read(); }

    static int uploadResult(Context c, long requestGeneration, String url, int httpCode, int rejectedBeforePairing, Body body) {
        return uploadResult(prefs(c), requestGeneration, url, httpCode, rejectedBeforePairing, body, System.currentTimeMillis());
    }

    static int uploadResult(SharedPreferences p, long requestGeneration, String url, int httpCode,
                            int rejectedBeforePairing, long now) {
        return uploadResult(p, requestGeneration, url, httpCode, rejectedBeforePairing, null, now);
    }

    /**
     * An upload's answer: httpCode, recorded, when it is for the current pairing (sent since the
     * pairing last changed, to the address pairing set); else -1 and nothing recorded. Juggluco
     * then does not move its send position, so a late answer for an earlier pairing changes nothing.
     */
    static int uploadResult(SharedPreferences p, long requestGeneration, String url, int httpCode,
                            int rejectedBeforePairing, Body body, long now) {
        String paired = p.getBoolean(KEY_PAIRED, false) ? p.getString(KEY_NIGHTSCOUT, null) : null;
        if (requestGeneration != generation.get()
                || !Sugar.nightscoutUploadOk(url, paired, true, Sugar.LOCAL_HTTP_ALLOWED)) return -1;
        boolean leftStudy = httpCode == 401 && body != null && !p.getBoolean(KEY_UNPAIRED_BY_SERVER, false)
                && leftStudy(body.read());
        recordUploadResult(p, httpCode, rejectedBeforePairing, leftStudy, now);
        return httpCode;
    }

    /**
     * True only for a JSON body whose detail.code is "left_study" (the server's 401 once the patient
     * has left the study or pressed Stop). Anything else, or an unreadable body, is false: a plain 401.
     */
    static boolean leftStudy(String body) {
        if (body == null) return false;
        try {
            org.json.JSONObject detail = new org.json.JSONObject(body).optJSONObject("detail");
            return detail != null && "left_study".equals(detail.opt("code"));
        } catch (Exception e) {
            return false;
        }
    }

    static void recordUploadResult(SharedPreferences p, int httpCode, int rejectedBeforePairing, long now) {
        recordUploadResult(p, httpCode, rejectedBeforePairing, false, now);
    }

    static void recordUploadResult(SharedPreferences p, int httpCode, int rejectedBeforePairing, boolean leftStudy, long now) {
        if (!p.getBoolean(KEY_PAIRED, false)) return;
        if (httpCode == 401) {
            if (!p.getBoolean(KEY_UNPAIRED_BY_SERVER, false)) {
                // Unpaired on the website, or left the study: stop sending. Juggluco's history stays on
                // the phone (decision 20); the last pairing is kept as for any unpairing.
                uploader.set("", "", false);
                SharedPreferences.Editor e = p.edit();
                keepLast(p, e, now);
                e.putBoolean(KEY_UNPAIRED_BY_SERVER, true);
                if (leftStudy) e.putBoolean(KEY_LEFT_STUDY, true); else e.remove(KEY_LEFT_STUDY);
                e.commit();
            }
        } else if (httpCode == 200 || httpCode == 201) {
            SharedPreferences.Editor e = p.edit().putLong(KEY_LAST_OK, now).remove(KEY_NOT_SENT);
            if (rejectedBeforePairing > 0) {
                long total = (long) p.getInt(KEY_BEFORE_PAIRING, 0) + rejectedBeforePairing;
                e.putInt(KEY_BEFORE_PAIRING, (int) Math.min(total, Integer.MAX_VALUE));
            }
            e.apply();
        }
    }

    /** At start: forget a last pairing that is past its time. */
    static void atStart(Context c) { atStart(prefs(c), System.currentTimeMillis()); }

    static void atStart(SharedPreferences p, long now) {
        if (lastExpired(p, now)) forgetLast(p.edit()).commit();
        if (p.getBoolean(KEY_SWITCHING, false)) p.edit().putBoolean(KEY_SWITCHING, false).commit();   // stopped mid-pairing
    }

    /** The pairing to compare the next one with: the current one while paired, else the last one kept. */
    static Identity earlier(SharedPreferences p, long now) {
        if (p.getBoolean(KEY_PAIRED, false) && !p.getBoolean(KEY_UNPAIRED_BY_SERVER, false)) {
            return new Identity(p.getString(KEY_SERVER, null), p.getString(KEY_NAME, null), p.getString(KEY_MARKER, null));
        }
        if (!p.contains(KEY_LAST_UNPAIRED_AT) || lastExpired(p, now)) return null;
        return new Identity(p.getString(KEY_LAST_SERVER, null), p.getString(KEY_LAST_NAME, null), p.getString(KEY_LAST_MARKER, null));
    }

    static boolean lastExpired(SharedPreferences p, long now) {
        return p.contains(KEY_LAST_UNPAIRED_AT) && keepLastUntil(p.getLong(KEY_LAST_UNPAIRED_AT, 0L)) <= now;
    }

    static long keepLastUntil(long unpairedAt) { return unpairedAt + KEEP_LAST_MILLIS; }

    private static void keepLast(SharedPreferences p, SharedPreferences.Editor e, long now) {
        putOrRemove(e, KEY_LAST_SERVER, p.getString(KEY_SERVER, null));
        putOrRemove(e, KEY_LAST_NAME, p.getString(KEY_NAME, null));
        putOrRemove(e, KEY_LAST_MARKER, p.getString(KEY_MARKER, null));
        e.putLong(KEY_LAST_UNPAIRED_AT, now);
    }

    private static SharedPreferences.Editor forgetLast(SharedPreferences.Editor e) {
        return e.remove(KEY_LAST_SERVER).remove(KEY_LAST_NAME).remove(KEY_LAST_MARKER).remove(KEY_LAST_UNPAIRED_AT);
    }

    /** Nothing left unsent: the next pairing cannot receive the earlier one's readings, so the last pairing is not needed. */
    private static void forgetLastIfNothingUnsent(SharedPreferences p) {
        int unsent;
        try {
            unsent = uploader.backlog(false);
        } catch (Throwable t) {
            return;   // natives not loaded: keep it
        }
        if (unsent == 0) forgetLast(p.edit()).commit();
    }

    private static void putOrRemove(SharedPreferences.Editor e, String key, String value) {
        if (value != null) e.putString(key, value); else e.remove(key);
    }

    static void recordMirrorsOff(Context c, int switchedNow, int stillOffAndFailing) {
        SharedPreferences p = prefs(c);
        int n = SugarMirror.switchedOffCount(p.getInt(KEY_MIRRORS_OFF, 0), switchedNow, stillOffAndFailing);
        if (n != p.getInt(KEY_MIRRORS_OFF, 0)) p.edit().putInt(KEY_MIRRORS_OFF, n).apply();
    }

    static void mirrorTurnedOn(Context c) {
        SharedPreferences p = prefs(c);
        int n = p.getInt(KEY_MIRRORS_OFF, 0);
        if (n > 0) p.edit().putInt(KEY_MIRRORS_OFF, n - 1).apply();
    }

    static void recordNotSent(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean(KEY_PAIRED, false) && !p.getBoolean(KEY_NOT_SENT, false)) p.edit().putBoolean(KEY_NOT_SENT, true).apply();
    }

    /** One line for the pairing screen. */
    public static String status(Context c) { return status(prefs(c)); }

    static String status(SharedPreferences p) {
        boolean paired = p.getBoolean(KEY_PAIRED, false);
        String s = paired && p.getBoolean(KEY_UNPAIRED_BY_SERVER, false) && p.getBoolean(KEY_LEFT_STUDY, false)
                ? withMirrorOn(LEFT_STUDY, mirrorOn.getAsBoolean())
                : statusText(paired, p.getBoolean(KEY_UNPAIRED_BY_SERVER, false),
                        p.getString(KEY_NAME, null), p.getLong(KEY_LAST_OK, 0L));
        boolean pairedNow = paired && !p.getBoolean(KEY_UNPAIRED_BY_SERVER, false);
        s = withEarlierNotSent(s, pairedNow ? p.getInt(KEY_EARLIER_SKIPPED, 0) : 0);
        s = withBeforePairing(s, paired ? p.getInt(KEY_BEFORE_PAIRING, 0) : 0);
        s = withNotSent(s, pairedNow && p.getBoolean(KEY_NOT_SENT, false));
        return withMirrorsOff(s, p.getInt(KEY_MIRRORS_OFF, 0));
    }

    /** Adds the line for readings of the earlier pairing that were not sent to this account. */
    static String withEarlierNotSent(String status, int n) {
        return n > 0 ? status + "\n" + EARLIER_NOT_SENT + " (" + readings(n) + ")" : status;
    }

    static String readings(int n) { return n == 1 ? "1 reading" : n + " readings"; }

    /** Adds the line about mirrors Sugar switched off, whether paired or not. */
    static String withMirrorsOff(String status, int n) {
        return n > 0 ? status + "\n" + SugarMirror.SWITCHED_OFF : status;
    }

    /** Adds the line for readings from before pairing (not a fault), when there were any. */
    static String withBeforePairing(String status, int n) {
        return n > 0 ? status + "\n" + Sugar.beforePairingText(n) : status;
    }

    /** Adds the "not being sent" line when a request went nowhere because of its address. */
    static String withNotSent(String status, boolean notSent) {
        return notSent ? status + "\n" + Sugar.NOT_SENT : status;
    }

    /**
     * In place of "This phone was unpaired" when the server said left_study: after Stop, or once the
     * patient has left the study (voice rules, ethics wording). Only the uploader is turned off, so the
     * sensor and its alarms go on (SUGAR.md, "Left the study").
     */
    static final String LEFT_STUDY = "You stopped taking part in the study, so this phone no longer sends your readings to DocInABox. "
            + "Your sensor still shows your glucose on this phone. "
            + "DocInABox Sugar keeps its own history of your readings on this phone until you clear the app's data. "
            + "Ask your care team how.";

    /**
     * After the left-the-study notice while a mirror is on: Juggluco's mirroring still sends readings
     * to the patient's other device. "Mirror" is the name of Juggluco's button in Settings (R.string.mirror).
     */
    static final String MIRROR_STILL_ON = "A mirror to another device still gets your readings. You can turn it off under Mirror in Settings.";

    /** Whether any saved mirror is on (item 27's mirror state); tests put their own in its place. */
    static java.util.function.BooleanSupplier mirrorOn = SugarMirror::anyOn;

    static String withMirrorOn(String status, boolean on) {
        return on ? status + " " + MIRROR_STILL_ON : status;
    }

    static String statusText(boolean paired, boolean unpairedByServer, String name, long lastOkMillis) {
        if (!paired) return "Not paired. On your DocInABox page choose Pair a glucose sensor, then scan the code or type it here.";
        if (unpairedByServer) return "This phone was unpaired. Pair again to continue.";
        String who = name == null || name.isEmpty() ? "Paired with DocInABox." : "Paired with " + name + ".";
        if (lastOkMillis <= 0) return who + " Readings will be sent as they arrive.";
        java.text.DateFormat f = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT);
        return who + " Last sent " + f.format(new java.util.Date(lastOkMillis)) + ".";
    }
}
