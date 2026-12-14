/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

/** Wi-Fi mirroring in Sugar: home network addresses only, and a password (SUGAR.md, "Mirroring"). */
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

    /** A resolver with fixed answers; any other name is unknown. */
    private static SugarMirror.Resolver fake(Map<String, String[]> answers) {
        return name -> {
            String[] a = answers.get(name);
            if (a == null) throw new UnknownHostException(name);
            InetAddress[] out = new InetAddress[a.length];
            for (int i = 0; i < a.length; i++) out[i] = InetAddress.getByName(a[i]);
            return out;
        };
    }

    @Test
    public void namesAreResolvedBeforeTheCheck() {
        Map<String, String[]> dns = new HashMap<>();
        dns.put("tablet.home", new String[]{"192.168.1.30"});
        dns.put("myserver.example", new String[]{"203.0.113.7"});
        dns.put("mixed.example", new String[]{"192.168.1.30", "203.0.113.7"});
        SugarMirror.Resolver r = fake(dns);
        assertTrue(SugarMirror.addressesOk(new String[]{"tablet.home", "", null}, 3, r));
        assertFalse("an internet address", SugarMirror.addressesOk(new String[]{"myserver.example"}, 1, r));
        assertFalse("any internet address a name gives", SugarMirror.addressesOk(new String[]{"mixed.example"}, 1, r));
        assertFalse("a name that cannot be checked", SugarMirror.addressesOk(new String[]{"unknown.example"}, 1, r));
        assertTrue("only the first n names are used", SugarMirror.addressesOk(new String[]{"tablet.home", "myserver.example"}, 1, r));
        assertTrue("no addresses (found on the network)", SugarMirror.addressesOk(null, 0, r));
    }

    @Test
    public void networkMirrorsNeedAPasswordAndHomeAddresses() {
        Map<String, String[]> dns = new HashMap<>();
        dns.put("192.168.1.30", new String[]{"192.168.1.30"});
        dns.put("203.0.113.7", new String[]{"203.0.113.7"});
        SugarMirror.Resolver r = fake(dns);
        String[] home = {"192.168.1.30"};
        String[] internet = {"203.0.113.7"};
        for (int transport : new int[]{0, 1}) {   // automatic, TCP
            assertTrue(SugarMirror.mirrorOk(transport, "secret", home, 1, r));
            assertFalse("no password", SugarMirror.mirrorOk(transport, null, home, 1, r));
            assertFalse("empty password", SugarMirror.mirrorOk(transport, "", home, 1, r));
            assertFalse("internet address", SugarMirror.mirrorOk(transport, "secret", internet, 1, r));
        }
        assertTrue("Bluetooth is not a network mirror", SugarMirror.mirrorOk(3, null, internet, 1, r));
        assertTrue("watch messages are not a network mirror", SugarMirror.mirrorOk(2, null, internet, 1, r));
    }

    @Test
    public void slowChecksCountAsNo() {
        assertTrue(SugarMirror.checkInBackground(() -> true));
        assertFalse(SugarMirror.checkInBackground(() -> false));
        assertFalse(SugarMirror.checkInBackground(() -> { throw new RuntimeException("x"); }));
        assertFalse(SugarMirror.checkInBackground(() -> { Thread.sleep(10_000); return true; }));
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
