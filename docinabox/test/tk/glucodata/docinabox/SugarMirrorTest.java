/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;

/** Wi-Fi mirroring in Sugar: typed home network IP addresses only, and a password (SUGAR.md, "Mirroring"). */
public class SugarMirrorTest {

    private static boolean home(String literal) throws Exception {
        return SugarMirror.homeAddress(InetAddress.getByName(literal).getAddress());
    }

    @Test
    public void homeRangesOnly() throws Exception {
        for (String ok : new String[]{"10.0.0.1", "10.255.255.254", "172.16.0.1", "172.31.255.1", "192.168.1.20",
                "127.0.0.1", "127.8.8.8", "::1", "fc00::1", "fd12:3456::1", "fe80::1", "febf::1"}) {
            assertTrue(ok, home(ok));
        }
        for (String bad : new String[]{"8.8.8.8", "172.15.0.1", "172.32.0.1", "192.169.1.1", "11.0.0.1", "169.254.1.1",
                "100.64.0.1", "0.0.0.0", "255.255.255.255", "2001:4860:4860::8888", "fec0::1", "::", "::2"}) {
            assertFalse(bad, home(bad));
        }
        assertTrue("IPv4-mapped home address", SugarMirror.homeAddress(mapped(192, 168, 1, 2)));
        assertFalse("IPv4-mapped internet address", SugarMirror.homeAddress(mapped(8, 8, 8, 8)));
        assertFalse(SugarMirror.homeAddress(null));
        assertFalse(SugarMirror.homeAddress(new byte[5]));
    }

    private static byte[] mapped(int a, int b, int c, int d) {
        byte[] x = new byte[16];
        x[10] = (byte) 0xff; x[11] = (byte) 0xff;
        x[12] = (byte) a; x[13] = (byte) b; x[14] = (byte) c; x[15] = (byte) d;
        return x;
    }

    @Test
    public void onlyTypedIpAddressesAreRead() {
        assertEquals("192.168.1.30", SugarMirror.literal(" 192.168.1.30 ").getHostAddress());
        assertNotNull(SugarMirror.literal("fe80::1%wlan0"));
        assertNotNull(SugarMirror.literal("::1"));
        for (String notLiteral : new String[]{"tablet.home", "localhost", "myserver.example", "999.1.1.1", "1.2.3",
                "1.2.3.4.5", "192.168.1.30.nip.io", "", null}) {
            assertNull(notLiteral, SugarMirror.literal(notLiteral));
        }
    }

    @Test
    public void namesAreRefusedEvenOnTheHomeNetwork() {
        assertTrue(SugarMirror.addressesOk(new String[]{"192.168.1.30", "", null}, 3));
        assertTrue(SugarMirror.addressesOk(new String[]{"fd12:3456::1"}, 1));
        assertFalse("a name could later point to the internet", SugarMirror.addressesOk(new String[]{"tablet.home"}, 1));
        assertFalse("localhost is a name", SugarMirror.addressesOk(new String[]{"localhost"}, 1));
        assertFalse("an internet address", SugarMirror.addressesOk(new String[]{"203.0.113.7"}, 1));
        assertTrue("only the first n are used", SugarMirror.addressesOk(new String[]{"192.168.1.30", "203.0.113.7"}, 1));
        assertTrue("no addresses (found on the network)", SugarMirror.addressesOk(null, 0));
    }

    @Test
    public void networkMirrorsNeedAPasswordAndHomeAddresses() {
        String[] home = {"192.168.1.30"};
        String[] internet = {"203.0.113.7"};
        for (int transport : new int[]{0, 1}) {   // automatic, TCP
            assertTrue(SugarMirror.mirrorOk(transport, "secret", home, 1));
            assertFalse("no password", SugarMirror.mirrorOk(transport, null, home, 1));
            assertFalse("empty password", SugarMirror.mirrorOk(transport, "", home, 1));
            assertFalse("internet address", SugarMirror.mirrorOk(transport, "secret", internet, 1));
            assertFalse("a name", SugarMirror.mirrorOk(transport, "secret", new String[]{"tablet.home"}, 1));
        }
        assertTrue("Bluetooth is not a network mirror", SugarMirror.mirrorOk(3, null, internet, 1));
        assertTrue("watch messages are not a network mirror", SugarMirror.mirrorOk(2, null, internet, 1));
    }

    @Test
    public void mirrorsSwitchedOffAreNotSilent() throws Exception {
        // "Mirror in Settings" is the real place: Juggluco's Settings button R.string.mirror = "Mirror".
        assertTrue(read("Common/src/main/res/values/strings.xml").contains("<string name=\"mirror\">Mirror</string>"));
        assertTrue(read("Common/src/main/java/tk/glucodata/settings/Settings.java").contains("var mirrorview=getbutton(context,R.string.mirror);"));
        assertEquals("A mirror to another device was switched off because it needs a password and your home network. "
                + "Open Mirror in Settings and set a password to turn it on again.", SugarMirror.SWITCHED_OFF);
        assertEquals("Paired with Ama.\n" + SugarMirror.SWITCHED_OFF, SugarPairing.withMirrorsOff("Paired with Ama.", 2));
        assertEquals("Paired with Ama.", SugarPairing.withMirrorsOff("Paired with Ama.", 0));
        assertEquals("two switched off now", 2, SugarMirror.switchedOffCount(0, 2, 2));
        assertEquals("kept at the next start", 2, SugarMirror.switchedOffCount(2, 0, 2));
        assertEquals("one deleted or fixed", 1, SugarMirror.switchedOffCount(2, 0, 1));
        assertEquals("none left", 0, SugarMirror.switchedOffCount(3, 0, 0));
        assertEquals("a mirror the patient switched off is not counted", 0, SugarMirror.switchedOffCount(0, 0, 1));
    }

    @Test
    public void patientWording() {
        assertEquals("Mirroring works only on your home network and needs a password.", SugarMirror.HOME_ONLY);
    }

    @Test
    public void juggluco_MirrorSaveAndSwitchOnAskSugar() throws Exception {
        String backup = read("Common/src/main/java/tk/glucodata/Backup.java");
        String save = "if(!tk.glucodata.docinabox.SugarMirror.saveAllowed(act,selectedTransport,Password.isChecked()?editpass.getText().toString():null,names,struse)) return -15;";
        assertTrue("Save asks first", backup.contains(save));
        assertTrue("before the mirror is stored", backup.indexOf(save) < backup.indexOf("int pos=Natives.changebackuphost(hostindex,"));
        assertTrue("switching a mirror on asks first", backup.contains(
                "if(!isChecked&&!tk.glucodata.docinabox.SugarMirror.switchOnAllowed(act,pos)) { buttonView.setChecked(true); return; }"));
        assertTrue("checked at start", read("docinabox/java/tk/glucodata/docinabox/Sugar.java").contains("SugarMirror.enforce();"));
        assertTrue("the count reaches the pairing screen",
                read("docinabox/java/tk/glucodata/docinabox/SugarPairing.java").contains("return withMirrorsOff(s, p.getInt(KEY_MIRRORS_OFF, 0));"));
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
}
