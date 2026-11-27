/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/** JVM tests for DocInABox Sugar's pairing and upload settings logic (no Android device needed). */
public class SugarPairingLogicTest {

    // ---------------------------------------------------------------- pairing codes

    @Test
    public void qrCodeGivesServerAndCode() {
        PairingCode p = PairingCode.fromQr("docinabox-pair:https://api.docinabox.com.gh|abcd-efgh-jkmn");
        assertEquals("https://api.docinabox.com.gh", p.server);
        assertEquals("ABCDEFGHJKMN", p.code);
        assertEquals("ABCD-EFGH-JKMN", p.formatted());
        assertEquals("http://localhost:8000", PairingCode.fromQr("docinabox-pair:http://localhost:8000/|ABCD EFGH JKMN").server);
    }

    @Test
    public void typedCodeHasNoServer() {
        PairingCode p = PairingCode.typed(" abcd efgh-jkmn ");
        assertNull(p.server);
        assertEquals("ABCDEFGHJKMN", p.code);
    }

    @Test
    public void badCodesAreRefused() {
        for (String bad : new String[]{"docinabox-pair:http://192.168.1.5:8000|ABCD-EFGH-JKMN",   // plain http on Wi-Fi
                "https://example.com|ABCD-EFGH-JKMN",                                                 // not a pairing code
                "docinabox-pair:https://user:pw@x.org|ABCD-EFGH-JKMN",                                // credentials in URL
                "docinabox-pair:https://x.org|ABCD-EFGH-JKM0"}) {                                     // 0 is not in the alphabet
            assertThrows(bad, IllegalArgumentException.class, () -> PairingCode.fromQr(bad));
        }
        assertThrows(IllegalArgumentException.class, () -> PairingCode.typed("ABCD-EFGH"));
        assertThrows(IllegalArgumentException.class, () -> PairingCode.typed("IIII-OOOO-1111"));
    }

    // ---------------------------------------------------------------- redeem

    @Test
    public void requestSaysItIsTheGlucoseApp() throws Exception {
        JSONObject o = new JSONObject(Redeem.requestBody("ABCDEFGHJKMN", "6db0f320-3571-507a-99c4-1c6230fd02ac", "DocInABox Sugar", "12.0.4"));
        assertEquals("cgm", o.getString("device_type"));
        assertEquals("ABCDEFGHJKMN", o.getString("code"));
        assertEquals("DocInABox Sugar", o.getString("model"));
    }

    @Test
    public void createdGivesTokenNameAndNightscoutAddress() {
        Redeem.Result r = Redeem.classify(201, "{\"device_token\":\"dbx_d_abc\",\"patient_name\":\"Ama\",\"display_name\":\"DocInABox Sugar\","
                + "\"device_type\":\"cgm\",\"nightscout\":{\"base_url\":\"https://api.docinabox.com.gh/ns/d-abcdefghjk\"}}");
        assertTrue(r instanceof Redeem.Ok);
        Redeem.Ok ok = (Redeem.Ok) r;
        assertEquals("dbx_d_abc", ok.token);
        assertEquals("Ama", ok.patientName);
        assertEquals("https://api.docinabox.com.gh/ns/d-abcdefghjk", ok.nightscoutUrl);
        Redeem.Ok noName = (Redeem.Ok) Redeem.classify(201, "{\"device_token\":\"dbx_d_abc\",\"patient_name\":null,\"device_type\":\"cgm\","
                + "\"nightscout\":{\"base_url\":\"http://localhost:8000/ns/d-abcdefghjk\"}}");
        assertNull(noName.patientName);
    }

    @Test
    public void aRingAnswerOrAnInsecureAddressIsNotAccepted() {
        assertTrue(Redeem.classify(201, "{\"device_token\":\"dbx_d_abc\",\"device_type\":\"ring\"}") instanceof Redeem.Refused);
        assertTrue(Redeem.classify(201, "{\"device_token\":\"dbx_d_abc\",\"device_type\":\"cgm\","
                + "\"nightscout\":{\"base_url\":\"http://10.0.0.2/ns/d-abcdefghjk\"}}") instanceof Redeem.Refused);
        assertTrue(Redeem.classify(201, "{\"device_token\":\"dbx_p_abc\",\"device_type\":\"cgm\","
                + "\"nightscout\":{\"base_url\":\"https://x.org/ns/d-abcdefghjk\"}}") instanceof Redeem.Refused);
    }

    @Test
    public void refusalsKeepTheServersWords() {
        Redeem.Result wrongApp = Redeem.classify(409, "{\"detail\":\"This code is for DocInABox Pulse. Open it in that app, or make a new code.\"}");
        assertEquals("This code is for DocInABox Pulse. Open it in that app, or make a new code.", ((Redeem.Refused) wrongApp).message);
        assertTrue(((Redeem.Refused) Redeem.classify(404, "")).message.startsWith("This pairing code is not valid"));
        assertTrue(((Redeem.Refused) Redeem.classify(429, "")).message.startsWith("Too many attempts"));
        assertTrue(Redeem.classify(503, "") instanceof Redeem.TryLater);
        assertTrue(Redeem.classify(201, "not json") instanceof Redeem.TryLater);
    }

    // ---------------------------------------------------------------- status and upload identity

    @Test
    public void statusLines() {
        assertTrue(SugarPairing.statusText(false, false, null, 0).startsWith("Not paired."));
        assertEquals("This phone was unpaired. Pair again to continue.", SugarPairing.statusText(true, true, "Ama", 0));
        assertEquals("Paired with Ama. Readings will be sent as they arrive.", SugarPairing.statusText(true, false, "Ama", 0));
        assertTrue(SugarPairing.statusText(true, false, null, 1_764_057_600_000L).startsWith("Paired with DocInABox. Last sent "));
    }

    @Test
    public void userAgentCarriesTheVersion() {
        assertEquals("DocInABox-Sugar/12.0.4-docinabox", Sugar.userAgent("12.0.4-docinabox"));
    }
}
