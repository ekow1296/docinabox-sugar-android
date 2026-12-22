/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * Pairing with another account (items 46 and 44): the account marker, the last pairing kept after
 * unpairing, the earlier pairing's unsent backlog never sent to another account, the before-pairing
 * count and X-Device-Time (SUGAR.md, "Pairing with another account").
 */
public class SugarAccountTest {
    private static final String S1 = "https://api.docinabox.com.gh";
    private static final String S2 = "https://other.example.org";
    private static final String M1 = "0123456789abcdef0123456789abcdef";
    private static final String M2 = "fedcba9876543210fedcba9876543210";
    private static final long T0 = 1_800_000_000_000L;
    private static final long DAY = 24L * 60 * 60 * 1000;

    /** Juggluco's uploader: an unsent backlog of [backlog] readings; records what is asked of it. */
    private static class FakeUploader implements SugarPairing.Uploader {
        int backlog;
        int skipped = -1;
        final List<String> calls = new ArrayList<>();
        @Override public void set(String url, String secret, boolean on) { calls.add((on ? "on " : "off ") + url); }
        @Override public boolean running() { return false; }
        @Override public int backlog(boolean skip) {
            int n = backlog;
            if (skip) { skipped = n; backlog = 0; calls.add("skip"); }
            return n;
        }
    }

    private final FakeUploader uploader = new FakeUploader();
    private final SugarPairing.Uploader real = SugarPairing.uploader;
    { SugarPairing.uploader = uploader; }

    private final java.util.function.BooleanSupplier realMirrorOn = SugarPairing.mirrorOn;
    { SugarPairing.mirrorOn = () -> false; }

    @After
    public void restore() { SugarPairing.uploader = real; SugarPairing.mirrorOn = realMirrorOn; }

    private static Redeem.Ok ok(String name, String marker) {
        return new Redeem.Ok("dbx_d_x", name, "https://api.docinabox.com.gh/v1/ns/x", marker);
    }

    private static SugarPairing.Identity id(String server, String name, String marker) {
        return new SugarPairing.Identity(server, name, marker);
    }

    // ---------------------------------------------------------------- the account marker

    @Test
    public void theMarkerIsKeptOnlyWhenItIs32LowercaseHex() throws Exception {
        JSONObject body = new JSONObject().put("device_token", "dbx_d_x").put("device_type", "cgm")
                .put("nightscout", new JSONObject().put("base_url", "https://api.docinabox.com.gh/v1/ns/x"));
        assertNull("no marker", ((Redeem.Ok) Redeem.classify(201, body.toString())).accountMarker);
        assertEquals(M1, ((Redeem.Ok) Redeem.classify(201, body.put("account_marker", M1).toString())).accountMarker);
        for (Object bad : new Object[]{M1.toUpperCase(), M1.substring(1), M1 + "0", M1.substring(1) + "g", M1 + "\n", "", 42, JSONObject.NULL}) {
            assertNull(String.valueOf(bad), ((Redeem.Ok) Redeem.classify(201, body.put("account_marker", bad).toString())).accountMarker);
        }
    }

    // ---------------------------------------------------------------- same account or another

    @Test
    public void anotherAccountRules() {
        assertFalse("no earlier pairing", SugarPairing.anotherAccount(null, id(S1, "Ama", M1)));
        assertTrue("another server", SugarPairing.anotherAccount(id(S1, "Ama", M1), id(S2, "Ama", M1)));
        assertFalse("same markers", SugarPairing.anotherAccount(id(S1, "Ama", M1), id(S1, "Kofi", M1)));
        assertTrue("different markers", SugarPairing.anotherAccount(id(S1, "Ama", M1), id(S1, "Ama", M2)));
        assertFalse("one marker missing: same first name", SugarPairing.anotherAccount(id(S1, "Ama", null), id(S1, " ama ", M1)));
        assertTrue("one marker missing: another first name", SugarPairing.anotherAccount(id(S1, "Ama", M1), id(S1, "Kofi", null)));
        assertTrue("no name on one side", SugarPairing.anotherAccount(id(S1, null, null), id(S1, "Ama", null)));
        assertTrue("no name on either side", SugarPairing.anotherAccount(id(S1, null, null), id(S1, null, null)));
    }

    // ---------------------------------------------------------------- the backlog on pairing

    @Test
    public void pairingAnotherAccountNeverSendsTheEarlierBacklog() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        uploader.backlog = 37;
        SugarPairing.forget(p, T0);
        assertNotNull("kept: readings are unsent", SugarPairing.earlier(p, T0));

        uploader.calls.clear();
        SugarPairing.save(p, S1, ok("Kofi", M2));
        assertEquals("skipped while the uploader is off, before the new address is set",
                java.util.Arrays.asList("off ", "skip", "on https://api.docinabox.com.gh/v1/ns/x"), uploader.calls);
        assertEquals(37, uploader.skipped);
        assertEquals("Paired with Kofi. Readings will be sent as they arrive.\n"
                + "Readings from the earlier pairing will not be sent to this account. They stay on this phone. "
                + "To remove them, ask your care team how to clear the app's data. (37 readings)",
                SugarPairing.status(p));
        assertFalse("never while paired: the last pairing is gone", p.contains(SugarPairing.KEY_LAST_UNPAIRED_AT));
        assertFalse(p.getBoolean(SugarPairing.KEY_SWITCHING, true));
    }

    @Test
    public void repairingTheSameAccountKeepsTheBacklog() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        uploader.backlog = 5;
        SugarPairing.forget(p, T0);
        SugarPairing.save(p, S1, ok("Ama", M1));
        assertEquals("not skipped", -1, uploader.skipped);
        assertFalse(SugarPairing.status(p).contains("earlier pairing"));

        SugarPairing.save(p, S1, ok("Ama", M1));   // a new code while paired, same account
        assertEquals(-1, uploader.skipped);
    }

    @Test
    public void pairingAnotherAccountWhilePairedSkipsTheBacklog() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        uploader.backlog = 1;
        SugarPairing.save(p, S2, ok("Ama", M1));
        assertEquals(1, uploader.skipped);
        assertTrue(SugarPairing.status(p).endsWith("They stay on this phone. To remove them, ask your care team how to clear the app's data. (1 reading)"));
    }

    @Test
    public void theLastPairingIsForgottenAtOnceWhenNothingIsUnsent() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        uploader.backlog = 0;
        SugarPairing.forget(p, T0);
        assertNull(SugarPairing.earlier(p, T0));
        assertFalse(p.contains(SugarPairing.KEY_LAST_MARKER));
    }

    @Test
    public void theLastPairingIsForgotten14DaysAfterUnpairing() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        uploader.backlog = 3;
        SugarPairing.forget(p, T0);
        assertNotNull(SugarPairing.earlier(p, T0 + 14 * DAY - 1));
        assertNull(SugarPairing.earlier(p, T0 + 14 * DAY));
        SugarPairing.atStart(p, T0 + 14 * DAY);
        assertFalse("removed at start", p.contains(SugarPairing.KEY_LAST_SERVER));
        assertFalse(p.contains(SugarPairing.KEY_LAST_MARKER));

        SugarPairing.save(p, S2, ok("Kofi", M2));
        assertEquals("forgotten: nothing to compare with", -1, uploader.skipped);
    }

    @Test
    public void unpairedOnTheWebsiteKeepsTheLastPairingToo() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        uploader.backlog = 9;
        SugarPairing.recordUploadResult(p, 401, 0, T0);
        assertEquals("This phone was unpaired. Pair again to continue.", SugarPairing.status(p));
        SugarPairing.save(p, S1, ok("Ama", M2));
        assertEquals(9, uploader.skipped);
    }

    // ---------------------------------------------------------------- late answers for an earlier pairing

    private static final String NS1 = "https://api.docinabox.com.gh/v1/ns/x";
    private static final String NS2 = "https://other.example.org/v1/ns/y";

    @Test
    public void aLate401FromTheOldTokenAfterRepairingTheSameAccountIsIgnored() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        long sentFor = SugarPairing.generation.get();          // an upload starts with the old token
        SugarPairing.save(p, S1, ok("Ama", M1));               // re-paired (same account, same address)
        uploader.calls.clear();
        assertEquals("ignored: Juggluco does not move past it", -1,
                SugarPairing.uploadResult(p, sentFor, NS1 + "/api/v1/entries", 401, 0, T0));
        assertFalse(p.getBoolean(SugarPairing.KEY_UNPAIRED_BY_SERVER, false));
        assertTrue("the uploader is left on", uploader.calls.isEmpty());
        assertFalse(SugarPairing.status(p).contains("unpaired"));

        long now = SugarPairing.generation.get();              // the new token's 401 still unpairs
        assertEquals(401, SugarPairing.uploadResult(p, now, NS1 + "/api/v1/entries", 401, 0, T0));
        assertTrue(p.getBoolean(SugarPairing.KEY_UNPAIRED_BY_SERVER, false));
        assertEquals("This phone was unpaired. Pair again to continue.", SugarPairing.status(p));
    }

    @Test
    public void aLate200FromTheOldServerIsIgnored() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        long sentFor = SugarPairing.generation.get();
        SugarPairing.save(p, S2, new Redeem.Ok("dbx_d_y", "Kofi", NS2, M2));
        assertEquals("-1: the send position is not moved back from the skip", -1,
                SugarPairing.uploadResult(p, sentFor, NS1 + "/api/v1/entries", 200, 4, T0));
        assertFalse("nothing recorded", p.contains(SugarPairing.KEY_LAST_OK));
        assertFalse(p.contains(SugarPairing.KEY_BEFORE_PAIRING));

        long now = SugarPairing.generation.get();
        assertEquals("the old address is refused even when sent since", -1,
                SugarPairing.uploadResult(p, now, NS1 + "/api/v1/entries", 200, 4, T0));
        assertFalse(p.contains(SugarPairing.KEY_LAST_OK));
        assertEquals("the new server's answer counts", 200,
                SugarPairing.uploadResult(p, now, NS2 + "/api/v1/entries", 200, 4, T0));
        assertEquals(T0, p.getLong(SugarPairing.KEY_LAST_OK, 0));
        assertEquals(4, p.getInt(SugarPairing.KEY_BEFORE_PAIRING, 0));
    }

    // ---------------------------------------------------------------- left the study (401 left_study)

    private static final String LEFT = "{\"detail\":{\"code\":\"left_study\"}}";

    /** A 401 body that counts how often it is read. */
    private static final class CountingBody implements SugarPairing.Body {
        final String body;
        int reads;
        CountingBody(String body) { this.body = body; }
        @Override public String read() { reads++; return body; }
    }

    @Test
    public void onlyDetailCodeLeftStudyIsLeftStudy() {
        assertTrue(SugarPairing.leftStudy(LEFT));
        assertTrue(SugarPairing.leftStudy("{\"detail\":{\"code\":\"left_study\",\"message\":\"x\"},\"other\":1}"));
        for (String other : new String[]{null, "", "not json", "[]", "{}", "{\"detail\":\"left_study\"}",
                "{\"detail\":{\"code\":\"LEFT_STUDY\"}}", "{\"detail\":{\"code\":\"unpaired\"}}",
                "{\"detail\":{\"code\":1}}", "{\"detail\":{\"code\":null}}", "{\"code\":\"left_study\"}",
                "{\"detail\":[{\"code\":\"left_study\"}]}", "{\"detail\":{\"code\":\"left_study\"}"}) {
            assertFalse(String.valueOf(other), SugarPairing.leftStudy(other));
        }
    }

    @Test
    public void leftStudyStopsSendingAndSaysSo() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        uploader.calls.clear();
        CountingBody body = new CountingBody(LEFT);
        assertEquals(401, SugarPairing.uploadResult(p, SugarPairing.generation.get(), NS1 + "/api/v1/entries", 401, 0, body, T0));
        assertEquals(1, body.reads);
        assertEquals("the uploader is turned off", java.util.Arrays.asList("off "), uploader.calls);
        assertEquals("You stopped taking part in the study, so this phone no longer sends your readings to DocInABox. "
                + "Your sensor still shows your glucose on this phone. DocInABox Sugar keeps its own "
                + "history of your readings on this phone until you clear the app's data. Ask your care team how.",
                SugarPairing.status(p).split("\n")[0]);
        assertFalse(SugarPairing.status(p).contains("unpaired"));
        assertEquals("the last pairing is kept as for unpairing", S1, p.getString(SugarPairing.KEY_LAST_SERVER, null));

        // Pairing again (same account, so the backlog is kept) clears it.
        uploader.backlog = 5;
        SugarPairing.save(p, S1, ok("Ama", M1));
        assertEquals(-1, uploader.skipped);
        assertFalse(p.contains(SugarPairing.KEY_LEFT_STUDY));
        assertTrue(SugarPairing.status(p).startsWith("Paired with Ama."));
    }

    @Test
    public void anyOther401IsThePlainUnpairing() {
        for (String other : new String[]{null, "", "{\"detail\":\"Not authenticated\"}", "<html>", "{\"detail\":{\"code\":\"x\"}}"}) {
            FakePrefs p = new FakePrefs();
            SugarPairing.save(p, S1, ok("Ama", M1));
            assertEquals(401, SugarPairing.uploadResult(p, SugarPairing.generation.get(), NS1 + "/api/v1/entries", 401, 0,
                    new CountingBody(other), T0));
            assertEquals(String.valueOf(other), "This phone was unpaired. Pair again to continue.", SugarPairing.status(p));
            assertFalse(p.contains(SugarPairing.KEY_LEFT_STUDY));
        }
    }

    @Test
    public void theBodyIsReadOnlyForA401ForThisPairingFromThePairedAddress() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        long now = SugarPairing.generation.get();
        CountingBody body = new CountingBody(LEFT);
        assertEquals(200, SugarPairing.uploadResult(p, now, NS1 + "/api/v1/entries", 200, 0, body, T0));
        assertEquals(500, SugarPairing.uploadResult(p, now, NS1 + "/api/v1/entries", 500, 0, body, T0));
        assertEquals("another address", -1, SugarPairing.uploadResult(p, now, NS2 + "/api/v1/entries", 401, 0, body, T0));
        assertEquals("an earlier pairing", -1, SugarPairing.uploadResult(p, now - 1, NS1 + "/api/v1/entries", 401, 0, body, T0));
        assertEquals("not read", 0, body.reads);
        assertTrue(SugarPairing.status(p).startsWith("Paired with Ama."));

        SugarPairing.uploadResult(p, now, NS1 + "/api/v1/entries", 401, 0, new CountingBody(null), T0);   // plain unpairing
        assertEquals("not read once unpaired", 401, SugarPairing.uploadResult(p, now, NS1 + "/api/v1/entries", 401, 0, body, T0));
        assertEquals(0, body.reads);
    }

    @Test
    public void leftStudyStopsOnlyTheUploaderNotTheSensorOrAlarms() throws Exception {
        // In Sugar, the 401 path only turns Juggluco's Nightscout uploader off (leftStudyStopsSendingAndSaysSo:
        // the one call is "off"), and Sugar touches nothing else of Juggluco's sensor or alarm code.
        for (String f : new String[]{"Sugar", "SugarPairing"}) {
            String src = read("docinabox/java/tk/glucodata/docinabox/" + f + ".java");
            for (String no : new String[]{"SensorBluetooth", "Notify", "SuperGattCallback", "Natives.setalarm", "Natives.stop"}) {
                assertFalse(f + " uses " + no, src.contains(no));
            }
        }
        // That uploader switch sets only the Nightscout settings and ends the uploader thread...
        String cpp = read("Common/src/main/cpp/settings/javasettings.cpp");
        int start = cpp.indexOf("fromjava(setNightUploader)");
        String set = cpp.substring(start, cpp.indexOf("fromjava(", start + 10));
        assertTrue(set.contains("settings->data()->nightuploadon=active;") && set.contains("enduploaderthread();"));
        // ...and the sensor's Bluetooth reading and the glucose alarms never ask for it.
        for (String f : new String[]{"SensorBluetooth", "SuperGattCallback", "Notify"}) {
            String src = read("Common/src/main/java/tk/glucodata/" + f + ".java");
            for (String no : new String[]{"NightPost", "setNightUploader", "getuseuploader"}) {
                assertFalse(f + " uses " + no, src.contains(no));
            }
        }
        assertTrue("only the uploader reads the switch",
                read("Common/src/main/cpp/net/watchserver/uploader.cpp").contains("if(!settings->data()->nightuploadon)"));
    }

    @Test
    public void theLeftStudyLineIsPlainLargeText() throws Exception {
        String pair = read("docinabox/app-java/tk/glucodata/docinabox/PairActivity.java");
        assertTrue("17 sp, dark, a plain TextView (TalkBack reads it)", pair.contains("status = text(\"\", 17, DARK);"));
        assertTrue(pair.contains("t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);"));
        assertTrue(pair.contains("status.setText(SugarPairing.status(this));"));
        for (String no : new String[]{"setCompoundDrawables", "setError(", "Color.RED", "ic_dialog_alert", "setImportantForAccessibility"}) {
            assertFalse(no, pair.contains(no));
        }
        for (String no : new String[]{"date", "Date", "choose", "choice", "decide"}) {
            assertFalse(no, SugarPairing.LEFT_STUDY.contains(no));
        }
    }

    @Test
    public void leftStudyWithAMirrorOnSaysTheMirrorStillGetsReadings() throws Exception {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        SugarPairing.uploadResult(p, SugarPairing.generation.get(), NS1 + "/api/v1/entries", 401, 0, new CountingBody(LEFT), T0);
        assertEquals("no mirror on: no mirror line", SugarPairing.LEFT_STUDY, SugarPairing.status(p));
        SugarPairing.mirrorOn = () -> true;
        assertEquals(SugarPairing.LEFT_STUDY + " A mirror to another device still gets your readings. "
                + "You can turn it off under Mirror in Settings.", SugarPairing.status(p));
        assertTrue("after the Sugar sentence", SugarPairing.status(p).indexOf("Mirror") > SugarPairing.status(p).indexOf("DocInABox Sugar keeps"));

        // Only with left_study: a plain unpairing or a pairing has no mirror line.
        FakePrefs q = new FakePrefs();
        SugarPairing.save(q, S1, ok("Ama", M1));
        assertFalse(SugarPairing.status(q).contains(SugarPairing.MIRROR_STILL_ON));
        SugarPairing.recordUploadResult(q, 401, 0, T0);
        assertFalse(SugarPairing.status(q).contains(SugarPairing.MIRROR_STILL_ON));

        // "Mirror" is the real name: Juggluco's Settings button for the mirror screen is R.string.mirror = "Mirror".
        assertTrue(read("Common/src/main/res/values/strings.xml").contains("<string name=\"mirror\">Mirror</string>"));
        assertTrue(read("Common/src/main/java/tk/glucodata/settings/Settings.java").contains(
                "var mirrorview=getbutton(context,R.string.mirror);"));
        // The mirror state: a saved mirror is on unless its "Off" box is set (item 27).
        assertTrue(read("docinabox/java/tk/glucodata/docinabox/SugarMirror.java").contains(
                "if (!tk.glucodata.Natives.getHostDeactivated(pos)) return true;"));
    }

    @Test
    public void unpairingOnThePhoneClearsLeftStudy() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        SugarPairing.uploadResult(p, SugarPairing.generation.get(), NS1 + "/api/v1/entries", 401, 0, new CountingBody(LEFT), T0);
        SugarPairing.forget(p, T0);
        assertFalse(p.contains(SugarPairing.KEY_LEFT_STUDY));
        assertTrue(SugarPairing.status(p).startsWith("Not paired."));
    }

    @Test
    public void theErrorBodyIsReadUpTo4KBAndNeverThrows() throws Exception {
        final byte[][] stream = {LEFT.getBytes(StandardCharsets.UTF_8)};
        java.net.HttpURLConnection con = new java.net.HttpURLConnection(new java.net.URL("https://api.docinabox.com.gh/")) {
            @Override public java.io.InputStream getErrorStream() {
                return stream[0] == null ? null : new java.io.ByteArrayInputStream(stream[0]);
            }
            @Override public void disconnect() {}
            @Override public boolean usingProxy() { return false; }
            @Override public void connect() {}
        };
        assertEquals(LEFT, Sugar.errorBody(con));
        byte[] big = new byte[10_000];
        java.util.Arrays.fill(big, (byte) 'a');
        stream[0] = big;
        assertEquals(Sugar.ERROR_BODY_MAX, Sugar.errorBody(con).length());
        stream[0] = null;
        assertNull(Sugar.errorBody(con));
        java.net.HttpURLConnection broken = new java.net.HttpURLConnection(new java.net.URL("https://api.docinabox.com.gh/")) {
            @Override public java.io.InputStream getErrorStream() {
                return new java.io.InputStream() { @Override public int read() throws java.io.IOException { throw new java.io.IOException("reset"); } };
            }
            @Override public void disconnect() {}
            @Override public boolean usingProxy() { return false; }
            @Override public void connect() {}
        };
        assertNull(Sugar.errorBody(broken));
    }

    @Test
    public void anUploadNotedWhileWaitingForTheUploaderDoesNotCount() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        final long[] seen = {-1, -1};
        SugarPairing.uploader = new FakeUploader() {
            @Override public boolean running() { seen[0] = SugarPairing.generation.get(); return false; }
            @Override public int backlog(boolean skip) { seen[1] = SugarPairing.generation.get(); return super.backlog(skip); }
        };
        SugarPairing.save(p, S2, new Redeem.Ok("dbx_d_y", "Kofi", NS2, M2));
        assertTrue("the backlog is skipped", seen[1] != -1);
        assertTrue("the pairing changed again once the wait ended", seen[1] != seen[0]);
        assertEquals("an answer for an upload noted while waiting is ignored", -1,
                SugarPairing.uploadResult(p, seen[0], NS2 + "/api/v1/entries", 200, 0, T0));
    }

    @Test
    public void anAnswerAfterUnpairingIsIgnored() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        long sentFor = SugarPairing.generation.get();
        SugarPairing.forget(p, T0);
        assertEquals(-1, SugarPairing.uploadResult(p, sentFor, NS1 + "/api/v1/entries", 200, 0, T0));
        assertEquals("no start noted (-1)", -1, SugarPairing.uploadResult(p, -1, NS1 + "/api/v1/entries", 200, 0, T0));
    }

    @Test
    public void aMarkerIsNeverStoredUnlessValid() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", null));
        assertFalse(p.contains(SugarPairing.KEY_MARKER));
        SugarPairing.save(p, S1, ok("Ama", M1));
        assertEquals(M1, p.getString(SugarPairing.KEY_MARKER, null));
    }

    // ---------------------------------------------------------------- before pairing, device time

    @Test
    public void readingsFromBeforePairingAreCountedAsANumber() {
        FakePrefs p = new FakePrefs();
        SugarPairing.save(p, S1, ok("Ama", M1));
        SugarPairing.recordUploadResult(p, 200, Sugar.count("3"), T0);
        SugarPairing.recordUploadResult(p, 200, Sugar.count(" 2 "), T0);
        SugarPairing.recordUploadResult(p, 200, Sugar.count(null), T0);
        SugarPairing.recordUploadResult(p, 500, Sugar.count("7"), T0);   // not stored: not counted
        assertTrue(SugarPairing.status(p), SugarPairing.status(p).endsWith("\n" + Sugar.beforePairingText(5)));
        for (String bad : new String[]{"-1", "1.5", "x", "", "1234567890"}) assertEquals(bad, 0, Sugar.count(bad));
        SugarPairing.save(p, S1, ok("Ama", M1));
        assertFalse("a new pairing starts from zero", SugarPairing.status(p).contains(Sugar.BEFORE_PAIRING));
    }

    @Test
    public void deviceTimeIsUtcWithMillisecondsAndZ() {
        assertEquals("2027-01-15T08:00:00.000Z", Sugar.deviceTime(1_800_000_000_000L));
        assertEquals("1970-01-01T00:00:00.007Z", Sugar.deviceTime(7L));
        assertTrue(Sugar.deviceTime(System.currentTimeMillis()).matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d\\.\\d{3}Z"));
    }

    // ---------------------------------------------------------------- hooks in Juggluco's files

    @Test
    public void juggluco_HooksAreInPlace() throws Exception {
        String night = read("Common/src/main/java/tk/glucodata/NightPost.java");
        assertTrue("X-Device-Time on every upload, made per request", night.contains(
                "{ String dt=tk.glucodata.docinabox.Sugar.deviceTimeOrNull(); if(dt!=null) urlConnection.setRequestProperty(\"X-Device-Time\", dt); }"));
        assertTrue("the answer goes through Sugar, with its address, and Juggluco uses what Sugar returns", night.contains(
                "final int code=tk.glucodata.docinabox.Sugar.uploadResult(urlConnection, httpurl);"));
        assertTrue("each upload notes the pairing it is sent for",
                night.contains("if(!tk.glucodata.docinabox.Sugar.uploadStart(httpurl)) {"));
        assertTrue(read("docinabox/java/tk/glucodata/docinabox/Sugar.java").contains(
                "if (ON) REQUEST_GENERATION.set(SugarPairing.generation.get());\n        return uploadAllowed(url);"));
        assertTrue("nothing is sent while the pairing changes (every request asks uploadAllowed first)",
                read("docinabox/java/tk/glucodata/docinabox/Sugar.java").contains(
                        "if (c != null && SugarPairing.switching(c)) return false;"));
        String natives = read("Common/src/main/java/tk/glucodata/Natives.java");
        assertTrue(natives.contains("public static native int docinaboxNightBacklog(boolean skip);"));
        assertTrue(natives.contains("public static native boolean docinaboxUploaderRunning();"));
        String cpp = read("Common/src/main/cpp/net/watchserver/uploader.cpp");
        assertTrue(cpp.contains("fromjava(docinaboxNightBacklog)") && cpp.contains("sens->getinfo()->nightiter=len;"));
        assertTrue(cpp.contains("fromjava(docinaboxUploaderRunning)"));
        String pair = read("docinabox/app-java/tk/glucodata/docinabox/PairActivity.java");
        assertTrue("saved off the main thread", pair.indexOf("SugarPairing.save(") < pair.indexOf("main.post("));
        for (String f : new String[]{"Sugar", "SugarPairing", "Redeem"}) {
            String src = read("docinabox/java/tk/glucodata/docinabox/" + f + ".java");
            assertFalse(f + ": the marker is never logged", src.contains("Log.") || src.contains("LOGGER"));
        }
    }

    private static File root() {
        for (File f = new File(System.getProperty("user.dir")).getAbsoluteFile(); f != null; f = f.getParentFile()) {
            if (new File(f, "docinabox/sugar.gradle").isFile()) return f;
        }
        throw new IllegalStateException("repository root not found");
    }

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(new File(root(), path).toPath()), StandardCharsets.UTF_8);
    }

    /** SharedPreferences in memory. */
    static final class FakePrefs implements SharedPreferences {
        final Map<String, Object> m = new HashMap<>();
        @Override public Map<String, ?> getAll() { return m; }
        @Override public String getString(String k, String d) { return m.containsKey(k) ? (String) m.get(k) : d; }
        @SuppressWarnings("unchecked")
        @Override public Set<String> getStringSet(String k, Set<String> d) { return m.containsKey(k) ? (Set<String>) m.get(k) : d; }
        @Override public int getInt(String k, int d) { return m.containsKey(k) ? (Integer) m.get(k) : d; }
        @Override public long getLong(String k, long d) { return m.containsKey(k) ? (Long) m.get(k) : d; }
        @Override public float getFloat(String k, float d) { return m.containsKey(k) ? (Float) m.get(k) : d; }
        @Override public boolean getBoolean(String k, boolean d) { return m.containsKey(k) ? (Boolean) m.get(k) : d; }
        @Override public boolean contains(String k) { return m.containsKey(k); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public Editor edit() {
            Map<String, Object> put = new HashMap<>();
            List<String> removed = new ArrayList<>();
            return new Editor() {
                @Override public Editor putString(String k, String v) { put.put(k, v); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { put.put(k, v); return this; }
                @Override public Editor putInt(String k, int v) { put.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { put.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { put.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { put.put(k, v); return this; }
                @Override public Editor remove(String k) { removed.add(k); return this; }
                @Override public Editor clear() { removed.addAll(m.keySet()); return this; }
                @Override public boolean commit() {
                    for (String k : removed) m.remove(k);
                    for (Map.Entry<String, Object> e : put.entrySet()) {
                        if (e.getValue() == null) m.remove(e.getKey()); else m.put(e.getKey(), e.getValue());
                    }
                    return true;
                }
                @Override public void apply() { commit(); }
            };
        }
    }
}
