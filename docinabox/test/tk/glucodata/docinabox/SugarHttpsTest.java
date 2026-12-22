/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.json.JSONObject;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Sugar sends its token and readings only over https (SUGAR.md, "HTTPS only"): the pairing QR code,
 * a typed code's remembered server, the Nightscout address the server returns and the one typed in
 * Juggluco's Nightscout settings. Plain http to this phone or the emulator's host is for debug builds only.
 */
public class SugarHttpsTest {

    static final String NOT_SECURE = "This address is not secure. Use the QR code on your DocInABox page.";

    @Test
    public void releaseTakesOnlyHttps() {
        assertEquals("https://api.docinabox.com.gh", PairingCode.serverOrNull("https://api.docinabox.com.gh/", false));
        assertEquals("https://10.0.2.2:8443", PairingCode.serverOrNull("https://10.0.2.2:8443", false));
        for (String bad : new String[]{"http://api.docinabox.com.gh", "http://localhost:8000", "http://127.0.0.1:8000",
                "http://10.0.2.2:8000", "ftp://api.docinabox.com.gh", "api.docinabox.com.gh", "", null}) {
            assertNull(bad, PairingCode.serverOrNull(bad, false));
        }
    }

    @Test
    public void debugAlsoTakesHttpToThisPhoneOrTheEmulatorHost() {
        for (String ok : new String[]{"http://localhost:8000", "http://127.0.0.1:8000", "http://10.0.2.2:8000"}) {
            assertEquals(ok, PairingCode.serverOrNull(ok, true));
        }
        for (String bad : new String[]{"http://api.docinabox.com.gh", "http://localhost.evil.example", "http://10.0.2.3",
                "http://192.168.1.10:8000"}) {
            assertNull(bad, PairingCode.serverOrNull(bad, true));
        }
    }

    @Test
    public void anHttpQrCodeIsRefusedInPlainWords() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> PairingCode.fromQr("docinabox-pair:http://api.docinabox.com.gh|ABCD-EFGH-JKMN"));
        assertEquals(NOT_SECURE, e.getMessage());
        assertEquals(NOT_SECURE, PairingCode.NOT_SECURE);
    }

    @Test
    public void redeemNeverSendsACodeOverHttp() {
        // Refused before any connection: a remembered http server (older version) gets the same message.
        Redeem.Result r = Redeem.redeem("http://api.docinabox.com.gh", "ABCDEFGHJKMN", "id", "m", "f");
        assertTrue(r instanceof Redeem.Refused);
        assertEquals(NOT_SECURE, ((Redeem.Refused) r).message);
    }

    @Test
    public void anHttpNightscoutAddressFromTheServerIsRefused() throws Exception {
        String body = new JSONObject().put("device_token", "dbx_d_x").put("device_type", "cgm")
                .put("nightscout", new JSONObject().put("base_url", "http://api.docinabox.com.gh/ns/abc")).toString();
        assertTrue(Redeem.classify(201, body) instanceof Redeem.Refused);
    }

    static final String PAIRED = "https://api.docinabox.com.gh/ns/d-abc";

    @Test
    public void nightscoutSendsOnlyToThePairedAddress() {
        assertTrue(Sugar.nightscoutUploadOk(PAIRED, PAIRED, true, false));
        assertTrue(Sugar.nightscoutUploadOk(PAIRED + "/", PAIRED, true, false));
        assertTrue(Sugar.nightscoutUploadOk(PAIRED + "/api/v1/entries", PAIRED, true, false));
        assertTrue(Sugar.nightscoutUploadOk(PAIRED + "/api/v3/entries?x=1", PAIRED, true, false));
        assertFalse("another Nightscout", Sugar.nightscoutUploadOk("https://my.nightscout.example/api/v1/entries", PAIRED, true, false));
        assertFalse("another phone's address", Sugar.nightscoutUploadOk("https://api.docinabox.com.gh/ns/d-xyz", PAIRED, true, false));
        assertFalse("a look-alike path", Sugar.nightscoutUploadOk(PAIRED + "evil/api/v1/entries", PAIRED, true, false));
        assertFalse("a look-alike host", Sugar.nightscoutUploadOk("https://api.docinabox.com.gh.evil.example/ns/d-abc", PAIRED, true, false));
        assertFalse("http", Sugar.nightscoutUploadOk("http://api.docinabox.com.gh/ns/d-abc", "http://api.docinabox.com.gh/ns/d-abc", true, false));
        assertFalse("not paired", Sugar.nightscoutUploadOk(PAIRED, null, true, false));
        assertFalse("empty address", Sugar.nightscoutUploadOk("", PAIRED, true, false));
        assertTrue("debug test server", Sugar.nightscoutUploadOk("http://localhost:8000/ns/d-abc/api/v1/entries",
                "http://localhost:8000/ns/d-abc", true, true));
        assertTrue("upstream Juggluco is unchanged", Sugar.nightscoutUploadOk("http://my.nightscout.example", null, false, false));
    }

    @Test
    public void anEmptyAddressCanBeSavedToSwitchTheUploaderOff() {
        assertTrue(Sugar.nightscoutUrlAllowed(null, ""));
        assertTrue(Sugar.nightscoutUrlAllowed(null, "  "));
    }

    @Test
    public void settingsMessagesFollowTheVoiceRules() {
        assertEquals("This address is set when you pair. To change it, pair again on the Sugar pairing screen.",
                Sugar.SET_BY_PAIRING);
    }

    @Test
    public void juggluco_NightscoutSettingsAndUploadAskSugar() throws Exception {
        String night = read("Common/src/main/java/tk/glucodata/NightPost.java");
        assertTrue("Save refuses an http address",
                night.contains("if(!tk.glucodata.docinabox.Sugar.nightscoutUrlAllowed(act, url.getText().toString())) return;"));
        assertTrue("upload sends nothing to an address pairing did not set, and says so",
                night.contains("if(!tk.glucodata.docinabox.Sugar.uploadStart(httpurl)) { uploadstatus=tk.glucodata.docinabox.Sugar.NOT_SENT; return -1; }"));
        assertTrue("uploadStart asks uploadAllowed", read("docinabox/java/tk/glucodata/docinabox/Sugar.java").contains("        return uploadAllowed(url);\n    }"));
        assertTrue("delete asks first",
                night.contains("if(!tk.glucodata.docinabox.Sugar.uploadAllowed(urlstring)) { uploadstatus=tk.glucodata.docinabox.Sugar.NOT_SENT; return false; }"));
        assertTrue("the v3 token request asks first",
                night.contains("if(!tk.glucodata.docinabox.Sugar.uploadAllowed(authstr)) { uploadstatus=tk.glucodata.docinabox.Sugar.NOT_SENT; return \"\"; }"));
        // Each hook comes before its request is made.
        assertTrue(night.indexOf("uploadAllowed(urlstring)") < night.indexOf("url.openConnection()"));
        assertTrue(night.indexOf("uploadAllowed(authstr)") < night.indexOf("new URL(authstr)"));
        assertTrue("the address and secret are read-only",
                night.contains("tk.glucodata.docinabox.Sugar.lockNightscout(url, editsecret, visible, v3box);"));
        assertTrue("the web server's page upload is hidden",
                read("Common/src/mobile/java/tk/glucodata/Nightscout.java").contains("tk.glucodata.docinabox.Sugar.hide(UploadWeb);"));
        assertTrue("the web server answers this phone only",
                read("Common/src/mobile/java/tk/glucodata/Nightscout.java").contains("tk.glucodata.docinabox.Sugar.webServerLocalOnly(local);"));
        assertTrue("the https server is off and its controls hidden",
                read("Common/src/mobile/java/tk/glucodata/Nightscout.java").contains(
                        "tk.glucodata.docinabox.Sugar.httpsServerOff(sslbox, privkey, chain, labport, portview);"));
        assertTrue("and off at start", read("docinabox/java/tk/glucodata/docinabox/Sugar.java").contains("        httpsServerOff();"));
    }

    @Test
    public void refusedSendsShowAStatusLine() {
        assertEquals("Readings are not being sent because the address is not the one set at pairing. Pair again on the Sugar pairing screen.",
                Sugar.NOT_SENT);
        assertEquals("Paired with Ama.\n" + Sugar.NOT_SENT, SugarPairing.withNotSent("Paired with Ama.", true));
        assertEquals("Paired with Ama.", SugarPairing.withNotSent("Paired with Ama.", false));
    }

    @Test
    public void releaseNetworkConfigAllowsNoCleartext() throws Exception {
        Document d = xml("docinabox/res-release/xml/network_security_config.xml");
        assertEquals("false", only(d, "base-config").getAttribute("cleartextTrafficPermitted"));
        assertEquals(0, d.getElementsByTagName("domain-config").getLength());
    }

    @Test
    public void debugNetworkConfigAllowsCleartextOnlyToLocalTestServers() throws Exception {
        Document d = xml("docinabox/res-debug/xml/network_security_config.xml");
        assertEquals("false", only(d, "base-config").getAttribute("cleartextTrafficPermitted"));
        List<String> hosts = new ArrayList<>();
        NodeList domains = d.getElementsByTagName("domain");
        for (int i = 0; i < domains.getLength(); i++) hosts.add(domains.item(i).getTextContent().trim());
        assertEquals(List.of("localhost", "127.0.0.1", "10.0.2.2"), hosts);
    }

    @Test
    public void sugarManifestTurnsCleartextOff() throws Exception {
        Element app = only(xml("docinabox/AndroidManifest.xml"), "application");
        assertEquals("false", app.getAttribute("android:usesCleartextTraffic"));
        assertEquals("@xml/network_security_config", app.getAttribute("android:networkSecurityConfig"));
    }

    // Unit tests run in Common/; the repository root is the first parent with a docinabox/ folder.
    private static File root() {
        for (File f = new File(System.getProperty("user.dir")).getAbsoluteFile(); f != null; f = f.getParentFile()) {
            if (new File(f, "docinabox/sugar.gradle").isFile()) return f;
        }
        throw new IllegalStateException("repository root not found");
    }

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(new File(root(), path).toPath()), StandardCharsets.UTF_8);
    }

    private static Document xml(String path) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File(root(), path));
    }

    private static Element only(Document d, String tag) {
        NodeList n = d.getElementsByTagName(tag);
        assertEquals(tag, 1, n.getLength());
        return (Element) n.item(0);
    }
}
