/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see docinabox/java/tk/glucodata/docinabox/Sugar.java). */
package tk.glucodata;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import org.junit.Assume;
import org.junit.Test;

/**
 * DocInABox Sugar leaves out Juggluco's Sibionics GS3 cloud login ("Retrieve from server": the patient's
 * Sibionics email and password go to cgm.sibionics.io). The Sugar variant must compile only the stand-ins
 * from docinabox/app-java: GS3ID without any method (no network code) and GetGS3ID with only the screen
 * where the patient types the account ID. docinabox/build/check-apk-clouds.sh checks the built APK itself.
 */
public class SugarNoSibionicsCloudTest {

    private static Class<?> load(String name) throws ClassNotFoundException {
        return Class.forName(name, false, SugarNoSibionicsCloudTest.class.getClassLoader());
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
    public void gs3idHasNoNetworkCode() throws Exception {
        Assume.assumeTrue("upstream Juggluco keeps its Sibionics login", BuildConfig.DOCINABOX);
        Class<?> gs3id = load("tk.glucodata.GS3ID");
        assertEquals("Sibionics login code compiled in: " + methods(gs3id), 0, methods(gs3id).size());
        assertEquals(0, gs3id.getDeclaredClasses().length);
    }

    @Test
    public void gs3ScreenOnlyTakesATypedAccountId() throws Exception {
        Assume.assumeTrue("upstream Juggluco keeps its Sibionics login", BuildConfig.DOCINABOX);
        Class<?> screen = load("tk.glucodata.GetGS3ID");
        List<String> names = methods(screen);
        assertEquals("Sibionics login screen compiled in: " + names, List.of("gs3Number"), names);
        assertEquals(0, screen.getDeclaredClasses().length);
    }
}
