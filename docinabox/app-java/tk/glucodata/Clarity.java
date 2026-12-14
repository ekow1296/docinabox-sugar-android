/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see docinabox/java/tk/glucodata/docinabox/Sugar.java). */
package tk.glucodata;

import android.view.View;

/**
 * DocInABox Sugar: stands in for Juggluco's Dexcom Clarity screens (Common/src/mobile/java/tk/glucodata/
 * Clarity.java, ClarityLogin.java, ClarityAmounts.java), whose sign-in page loads dexcom.com or dexcom.eu.
 * The Sugar build leaves them out (docinabox/sugar.gradle) and does not build the native uploader
 * (-DCLARITY=OFF). This class only keeps Juggluco's Settings compiling; its Clarity row is hidden
 * (Sugar.hide). It has no network code.
 */
public final class Clarity {
    private Clarity() {}

    public static void show(MainActivity act, View parent) {}
}
