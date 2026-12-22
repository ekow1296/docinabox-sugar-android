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

import java.net.InetAddress;
import java.util.regex.Pattern;

/**
 * Juggluco's Wi-Fi mirroring sends readings over raw TCP to the addresses the patient types, and
 * encrypts them only when a password is set. In Sugar a network mirror needs a password, and every
 * address must be a typed IP address on the home network: loopback or a private range (10/8,
 * 172.16/12, 192.168/16, 127/8, fc00::/7, fe80::/10). Host names are refused, so nothing can later
 * resolve to an internet address, and no lookup is needed. Bluetooth and watch-message mirrors are
 * not network mirrors and are left as they are. Mirrors that break the rules are switched off at
 * start, and the pairing screen says so ([SWITCHED_OFF]).
 */
public final class SugarMirror {
    private SugarMirror() {}

    /** Patient text (voice rules). */
    public static final String HOME_ONLY = "Mirroring works only on your home network and needs a password.";

    /** Patient text when mirrors were switched off at start (agreed wording). */
    public static final String SWITCHED_OFF = "A mirror to another device was switched off because it needs a password "
            + "and your home network. Open Mirror in Settings and set a password to turn it on again.";

    /** Juggluco's transports that use the network (BleMirror.TRANSPORT_AUTOMATIC and TRANSPORT_TCP). */
    static boolean usesNetwork(int transport) { return transport == 0 || transport == 1; }

    private static final Pattern IPV4 = Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})");
    private static final Pattern IPV6 = Pattern.compile("[0-9A-Fa-f:.]*:[0-9A-Fa-f:.]*(%[0-9A-Za-z_.-]+)?");

    /** The address a typed IP literal stands for, or null for anything else (a host name included). Never looks anything up. */
    static InetAddress literal(String text) {
        if (text == null) return null;
        String t = text.trim();
        java.util.regex.Matcher m = IPV4.matcher(t);
        if (m.matches()) {
            for (int i = 1; i <= 4; i++) if (Integer.parseInt(m.group(i)) > 255) return null;
        } else if (!IPV6.matcher(t).matches()) {
            return null;
        }
        int scope = t.indexOf('%');   // an IPv6 zone (fe80::1%wlan0) names this phone's interface, not the address
        try {
            return InetAddress.getByName(scope < 0 ? t : t.substring(0, scope));   // a literal: parsed, not looked up
        } catch (Exception e) {
            return null;
        }
    }

    /** True for loopback and the private and link-local ranges above (raw address bytes, IPv4 or IPv6). */
    static boolean homeAddress(byte[] a) {
        if (a == null) return false;
        if (a.length == 4) {
            int b0 = a[0] & 0xff, b1 = a[1] & 0xff;
            return b0 == 10 || b0 == 127 || (b0 == 172 && b1 >= 16 && b1 <= 31) || (b0 == 192 && b1 == 168);
        }
        if (a.length == 16) {
            int b0 = a[0] & 0xff, b1 = a[1] & 0xff;
            boolean loopback = true;
            for (int i = 0; i < 15; i++) if (a[i] != 0) { loopback = false; break; }
            if (loopback && a[15] == 1) return true;                    // ::1
            if ((b0 & 0xfe) == 0xfc) return true;                       // fc00::/7
            if (b0 == 0xfe && (b1 & 0xc0) == 0x80) return true;         // fe80::/10
            boolean mapped = true;                                      // ::ffff:a.b.c.d
            for (int i = 0; i < 10; i++) if (a[i] != 0) { mapped = false; break; }
            if (mapped && (a[10] & 0xff) == 0xff && (a[11] & 0xff) == 0xff)
                return homeAddress(new byte[]{a[12], a[13], a[14], a[15]});
        }
        return false;
    }

    /** True when each of the first [n] addresses is a typed IP address on the home network. Blank entries are skipped. */
    static boolean addressesOk(String[] names, int n) {
        if (names == null) return true;
        for (int i = 0; i < n && i < names.length; i++) {
            String name = names[i] == null ? "" : names[i].trim();
            if (name.isEmpty()) continue;
            InetAddress a = literal(name);
            if (a == null || !homeAddress(a.getAddress())) return false;
        }
        return true;
    }

    /** The rule for one mirror: not a network mirror, or a password and only home addresses. */
    static boolean mirrorOk(int transport, String password, String[] names, int n) {
        if (!usesNetwork(transport)) return true;
        if (password == null || password.isEmpty()) return false;
        return addressesOk(names, n);
    }

    /** Mirror settings, Save: refuses (with a message) a network mirror without a password or with an address off the home network. */
    public static boolean saveAllowed(Context context, int transport, String password, String[] names, int n) {
        if (!Sugar.ON || mirrorOk(transport, password, names, n)) return true;
        if (context != null) android.widget.Toast.makeText(context, HOME_ONLY, android.widget.Toast.LENGTH_LONG).show();
        return false;
    }

    /** Whether the saved mirror at [pos] may run. */
    static boolean hostOk(int pos) {
        String[] ips = tk.glucodata.Natives.getbackupIPs(pos);
        return mirrorOk(tk.glucodata.Natives.getbackuptransport(pos), tk.glucodata.Natives.getbackuppassword(pos),
                ips, ips == null ? 0 : ips.length);
    }

    /** The mirror list's "Off" box: switching a mirror on is refused (with a message) unless it passes. */
    public static boolean switchOnAllowed(Context context, int pos) {
        if (!Sugar.ON) return true;
        if (hostOk(pos)) {
            if (context != null) SugarPairing.mirrorTurnedOn(context);
            return true;
        }
        if (context != null) android.widget.Toast.makeText(context, HOME_ONLY, android.widget.Toast.LENGTH_LONG).show();
        return false;
    }

    /**
     * The count the pairing screen shows: what was recorded plus what was switched off now, never more
     * than the mirrors still off that break the rules (a deleted or fixed mirror no longer counts).
     */
    static int switchedOffCount(int recorded, int switchedNow, int stillOffAndFailing) {
        return Math.max(0, Math.min(recorded + switchedNow, stillOffAndFailing));
    }

    /** Whether any saved mirror is switched on (not "Off" in the mirror list); false if the natives are not loaded. */
    static boolean anyOn() {
        try {
            int nr = tk.glucodata.Natives.backuphostNr();
            for (int pos = 0; pos < nr; pos++) if (!tk.glucodata.Natives.getHostDeactivated(pos)) return true;
        } catch (Throwable ignored) {
            // natives not loaded: no mirror runs either
        }
        return false;
    }

    /** At start: switch off every saved network mirror that does not pass (set by an older version), and record how many (no addresses). */
    static void enforce() {
        if (!Sugar.ON) return;
        try {
            int nr = tk.glucodata.Natives.backuphostNr();
            int switched = 0, offAndFailing = 0;
            for (int pos = 0; pos < nr; pos++) {
                if (hostOk(pos)) continue;
                if (!tk.glucodata.Natives.getHostDeactivated(pos)) {
                    tk.glucodata.Natives.setHostDeactivated(pos, true);
                    switched++;
                }
                offAndFailing++;
            }
            if (switched > 0) tk.glucodata.BleMirror.configurationChanged();
            Context c = tk.glucodata.Applic.app;
            if (c != null) SugarPairing.recordMirrorsOff(c, switched, offAndFailing);
        } catch (Throwable ignored) {
            // natives not loaded: no mirror runs either
        }
    }
}
