/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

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
    static final String KEY_LAST_OK = "last_ok";
    /** The Nightscout address pairing set: the only one Juggluco's uploader may send to. */
    static final String KEY_NIGHTSCOUT = "nightscout_url";
    /** A Nightscout request was refused because its address is not the paired one (cleared by a sent upload or pairing). */
    static final String KEY_NOT_SENT = "not_sent_wrong_address";
    /** When this phone was paired (ms), and the running count of readings from before then that were not saved (item 37). */
    static final String KEY_PAIRED_AT = "paired_at";
    static final String KEY_BEFORE_PAIRING = "before_pairing";
    /** How many mirrors Sugar switched off because they need a password and the home network (a count, no addresses). */
    static final String KEY_MIRRORS_OFF = "mirrors_switched_off";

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

    public static void save(Context c, String server, Redeem.Ok ok) {
        tk.glucodata.Natives.setNightUploader(ok.nightscoutUrl, ok.token, true, false);
        prefs(c).edit()
                .putString(KEY_SERVER, server)
                .putString(KEY_NIGHTSCOUT, ok.nightscoutUrl)
                .putBoolean(KEY_PAIRED, true)
                .putString(KEY_NAME, ok.patientName)
                .putBoolean(KEY_UNPAIRED_BY_SERVER, false)
                .remove(KEY_NOT_SENT)
                .remove(KEY_LAST_OK)
                .putLong(KEY_PAIRED_AT, System.currentTimeMillis())
                .remove(KEY_BEFORE_PAIRING)
                .apply();
    }

    /** Unpair on this phone: forget the address and token and stop uploading. */
    public static void forget(Context c) {
        tk.glucodata.Natives.setNightUploader("", "", false, false);
        prefs(c).edit().putBoolean(KEY_PAIRED, false).remove(KEY_NAME).putBoolean(KEY_UNPAIRED_BY_SERVER, false)
                .remove(KEY_LAST_OK).remove(KEY_NIGHTSCOUT).remove(KEY_NOT_SENT)
                .remove(KEY_PAIRED_AT).remove(KEY_BEFORE_PAIRING).apply();
    }

    static void recordUploadResult(Context c, int httpCode) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean(KEY_PAIRED, false)) return;
        if (httpCode == 401) {
            if (!p.getBoolean(KEY_UNPAIRED_BY_SERVER, false)) {
                // Unpaired on the website: stop sending, keep the readings on the phone.
                tk.glucodata.Natives.setNightUploader("", "", false, false);
                p.edit().putBoolean(KEY_UNPAIRED_BY_SERVER, true).apply();
            }
        } else if (httpCode == 200 || httpCode == 201) {
            p.edit().putLong(KEY_LAST_OK, System.currentTimeMillis()).remove(KEY_NOT_SENT).apply();
        }
    }

    /** When this phone was paired, or 0 (not paired, or paired by a version before it was kept). */
    static long pairedAt(Context c) {
        SharedPreferences p = prefs(c);
        return p.getBoolean(KEY_PAIRED, false) ? p.getLong(KEY_PAIRED_AT, 0L) : 0L;
    }

    static void addBeforePairing(Context c, int n) {
        if (n <= 0) return;
        SharedPreferences p = prefs(c);
        long total = (long) p.getInt(KEY_BEFORE_PAIRING, 0) + n;
        p.edit().putInt(KEY_BEFORE_PAIRING, (int) Math.min(total, Integer.MAX_VALUE)).apply();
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
    public static String status(Context c) {
        SharedPreferences p = prefs(c);
        String s = statusText(p.getBoolean(KEY_PAIRED, false), p.getBoolean(KEY_UNPAIRED_BY_SERVER, false),
                p.getString(KEY_NAME, null), p.getLong(KEY_LAST_OK, 0L));
        boolean paired = p.getBoolean(KEY_PAIRED, false);
        s = withBeforePairing(s, paired ? p.getInt(KEY_BEFORE_PAIRING, 0) : 0);
        s = withNotSent(s, paired && !p.getBoolean(KEY_UNPAIRED_BY_SERVER, false)
                && p.getBoolean(KEY_NOT_SENT, false));
        return withMirrorsOff(s, p.getInt(KEY_MIRRORS_OFF, 0));
    }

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

    static String statusText(boolean paired, boolean unpairedByServer, String name, long lastOkMillis) {
        if (!paired) return "Not paired. On your DocInABox page choose Pair a glucose sensor, then scan the code or type it here.";
        if (unpairedByServer) return "This phone was unpaired. Pair again to continue.";
        String who = name == null || name.isEmpty() ? "Paired with DocInABox." : "Paired with " + name + ".";
        if (lastOkMillis <= 0) return who + " Readings will be sent as they arrive.";
        java.text.DateFormat f = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT);
        return who + " Last sent " + f.format(new java.util.Date(lastOkMillis)) + ".";
    }
}
