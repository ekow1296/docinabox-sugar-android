/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see docinabox/java/tk/glucodata/docinabox/Sugar.java). */
package tk.glucodata;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import org.junit.Assume;
import org.junit.Test;

/**
 * DocInABox Sugar leaves out Juggluco's LibreView client (Abbott: fsll*.freestyleserver.com,
 * libreapi-c-nl.libreview.io) and Dexcom Clarity's screens and sign-in page (dexcom.com, dexcom.eu).
 * The Sugar variant must compile only the stand-ins from docinabox/app-java, each with the one method
 * Juggluco's Settings calls and no network code, and none of the other classes.
 * docinabox/build/check-hosts.sh and check-apk-clouds.sh check the sources and the built APK.
 */
public class SugarNoMakerCloudTest {

    private static Class<?> load(String name) throws ClassNotFoundException {
        return Class.forName(name, false, SugarNoMakerCloudTest.class.getClassLoader());
    }

    /** Declared methods that are not compiler-made (lambdas, bridges). */
    private static List<String> methods(Class<?> c) {
        List<String> names = new ArrayList<>();
        for (Method m : c.getDeclaredMethods()) {
            assertFalse("native method compiled in: " + m, Modifier.isNative(m.getModifiers()));
            if (!m.isSynthetic()) names.add(m.getName());
        }
        return names;
    }

    @Test
    public void libreviewIsOnlyTheStandIn() throws Exception {
        Assume.assumeTrue("upstream Juggluco keeps LibreView", BuildConfig.DOCINABOX);
        Class<?> c = load("tk.glucodata.Libreview");
        assertEquals("LibreView client compiled in: " + methods(c), List.of("config"), methods(c));
        assertEquals(0, c.getDeclaredFields().length);
        assertEquals(0, c.getDeclaredClasses().length);
    }

    @Test
    public void clarityIsOnlyTheStandIn() throws Exception {
        Assume.assumeTrue("upstream Juggluco keeps Dexcom Clarity", BuildConfig.DOCINABOX);
        Class<?> c = load("tk.glucodata.Clarity");
        assertEquals("Clarity screens compiled in: " + methods(c), List.of("show"), methods(c));
        assertEquals(0, c.getDeclaredFields().length);
        assertEquals(0, c.getDeclaredClasses().length);
    }

    @Test
    public void removedClassesAreNotCompiled() {
        Assume.assumeTrue("upstream Juggluco keeps them", BuildConfig.DOCINABOX);
        for (String name : List.of("tk.glucodata.LibreReceiverApi", "tk.glucodata.LibreReceiverPss",
                                   "tk.glucodata.ClarityLogin", "tk.glucodata.ClarityAmounts")) {
            try {
                load(name);
                fail(name + " is compiled into Sugar");
            } catch (ClassNotFoundException expected) {
                // left out by docinabox/sugar.gradle
            }
        }
    }
}
