/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see docinabox/java/tk/glucodata/docinabox/Sugar.java). */
package tk.glucodata;

import android.view.View;

/**
 * DocInABox Sugar: stands in for Juggluco's LibreView client (Common/src/mobile/java/tk/glucodata/Libreview.java
 * and LibreReceiverApi.java), which signs in to Abbott's LibreView and uploads readings there
 * (fsll.freestyleserver.com, fsll3.freestyleserver.com, libreapi-c-nl.libreview.io). The Sugar build leaves
 * it out (docinabox/sugar.gradle), and its native side (docinabox/cpp/no-libreview.cpp). This class only
 * keeps Juggluco's Settings compiling; its LibreView row is hidden (Sugar.hide). It has no network code.
 */
public final class Libreview {
    private Libreview() {}

    public static void config(MainActivity act, View settingsview, CheckDirectionBox sendto, boolean[] donothing) {
        donothing[0] = false;
    }
}
