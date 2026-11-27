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
import android.view.View;

import tk.glucodata.BuildConfig;

/**
 * DocInABox Sugar switches, called from small hooks in Juggluco's own files. Everything here
 * does nothing in the upstream Juggluco build (BuildConfig.DOCINABOX is false there).
 */
public final class Sugar {
    private Sugar() {}

    public static final boolean ON = BuildConfig.DOCINABOX;
    static final String UA_PREFIX = "DocInABox-Sugar/";

    /** User-Agent for Nightscout uploads, so the server records source_app docinabox-sugar/<version>; null upstream. */
    public static String userAgentOrNull() {
        return ON ? userAgent(BuildConfig.VERSION_NAME) : null;
    }

    static String userAgent(String version) {
        return UA_PREFIX + version;
    }

    /** Hides the controls of maker or third-party cloud features (LibreView, Dexcom Clarity, internet relays). */
    public static void hide(View... views) {
        if (!ON) return;
        for (View v : views) if (v != null) v.setVisibility(View.GONE);
    }

    /** At start-up: switch off cloud uploads that could have been switched on before. */
    public static void enforce() {
        if (!ON) return;
        try {
            if (tk.glucodata.Natives.getuselibreview()) tk.glucodata.Natives.setuselibreview(false);
        } catch (Throwable ignored) {
            // natives not loaded (start-up stopped early): nothing can upload either
        }
    }

    /** Every Nightscout upload's HTTP status; a 401 means this phone was unpaired on the website. */
    public static void uploadResult(int httpCode) {
        if (!ON) return;
        Context context = tk.glucodata.Applic.app;
        if (context != null) SugarPairing.recordUploadResult(context, httpCode);
    }
}
