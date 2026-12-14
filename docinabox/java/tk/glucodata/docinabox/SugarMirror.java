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
import java.util.concurrent.TimeUnit;

/**
 * Juggluco's Wi-Fi mirroring sends readings over raw TCP to the addresses the patient types, and
 * encrypts them only when a password is set. In Sugar a network mirror needs a password, and every
 * address must be on the home network: loopback or a private range (10/8, 172.16/12, 192.168/16,
 * 127/8, fc00::/7, fe80::/10). Names are resolved first, and every address a name gives must pass.
 * Bluetooth and watch-message mirrors are not network mirrors and are left as they are.
 */
public final class SugarMirror {
    private SugarMirror() {}

    /** Patient text (voice rules). */
    public static final String HOME_ONLY = "Mirroring works only on your home network and needs a password.";

    /** Juggluco's transports that use the network (BleMirror.TRANSPORT_AUTOMATIC and TRANSPORT_TCP). */
    static boolean usesNetwork(int transport) { return transport == 0 || transport == 1; }

    /** Looks up every address of a name; throws when it cannot. */
    interface Resolver { InetAddress[] all(String name) throws Exception; }

    static final Resolver DNS = InetAddress::getAllByName;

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

    /** True when each of the first [n] names resolves, and only to home addresses. Blank names are skipped. */
    static boolean addressesOk(String[] names, int n, Resolver resolver) {
        if (names == null) return true;
        for (int i = 0; i < n && i < names.length; i++) {
            String name = names[i] == null ? "" : names[i].trim();
            if (name.isEmpty()) continue;
            InetAddress[] all;
            try {
                all = resolver.all(name);
            } catch (Exception e) {
                return false;   // cannot check it, so it is not allowed
            }
            if (all == null || all.length == 0) return false;
            for (InetAddress a : all) if (!homeAddress(a.getAddress())) return false;
        }
        return true;
    }

    /** The rule for one mirror: not a network mirror, or a password and only home addresses. */
    static boolean mirrorOk(int transport, String password, String[] names, int n, Resolver resolver) {
        if (!usesNetwork(transport)) return true;
        if (password == null || password.isEmpty()) return false;
        return addressesOk(names, n, resolver);
    }

    /** Runs the check off the main thread (names may need DNS); no answer in time means no. */
    static boolean checkInBackground(java.util.concurrent.Callable<Boolean> check) {
        java.util.concurrent.FutureTask<Boolean> task = new java.util.concurrent.FutureTask<>(check);
        Thread t = new Thread(task, "SugarMirror");
        t.setDaemon(true);
        t.start();
        try {
            return Boolean.TRUE.equals(task.get(3, TimeUnit.SECONDS));
        } catch (Exception e) {
            task.cancel(true);
            return false;
        }
    }

    /** Mirror settings, Save: refuses (with a message) a network mirror without a password or with an address off the home network. */
    public static boolean saveAllowed(Context context, int transport, String password, String[] names, int n) {
        if (!Sugar.ON) return true;
        if (checkInBackground(() -> mirrorOk(transport, password, names, n, DNS))) return true;
        if (context != null) android.widget.Toast.makeText(context, HOME_ONLY, android.widget.Toast.LENGTH_LONG).show();
        return false;
    }

    /** Whether the saved mirror at [pos] may run (Natives; call off the main thread). */
    static boolean hostOk(int pos) {
        String[] ips = tk.glucodata.Natives.getbackupIPs(pos);
        return mirrorOk(tk.glucodata.Natives.getbackuptransport(pos), tk.glucodata.Natives.getbackuppassword(pos),
                ips, ips == null ? 0 : ips.length, DNS);
    }

    /** The mirror list's "Off" box: switching a mirror on is refused (with a message) unless it passes. */
    public static boolean switchOnAllowed(Context context, int pos) {
        if (!Sugar.ON) return true;
        if (checkInBackground(() -> hostOk(pos))) return true;
        if (context != null) android.widget.Toast.makeText(context, HOME_ONLY, android.widget.Toast.LENGTH_LONG).show();
        return false;
    }

    /** At start: switch off every saved network mirror that does not pass (set by an older version). */
    static void enforce() {
        if (!Sugar.ON) return;
        Thread t = new Thread(() -> {
            try {
                int nr = tk.glucodata.Natives.backuphostNr();
                boolean changed = false;
                for (int pos = 0; pos < nr; pos++) {
                    if (tk.glucodata.Natives.getHostDeactivated(pos)) continue;
                    if (!hostOk(pos)) {
                        tk.glucodata.Natives.setHostDeactivated(pos, true);
                        changed = true;
                    }
                }
                if (changed) tk.glucodata.BleMirror.configurationChanged();
            } catch (Throwable ignored) {
                // natives not loaded: no mirror runs either
            }
        }, "SugarMirror");
        t.setDaemon(true);
        t.start();
    }
}
