/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see docinabox/java/tk/glucodata/docinabox/Sugar.java). */
package tk.glucodata;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.Assume;
import org.junit.Test;

/**
 * DocInABox Sugar leaves out Juggluco's ChatGPT chat (it signs in to OpenAI and sends glucose, food and
 * activity data to chatgpt.com). The Sugar variant must compile only the empty JugglucoChat from
 * docinabox/app-java: no native calls into the chat client, no file provider, nothing but show().
 * docinabox/build/check-apk-clouds.sh checks the built APK itself (dex, native libraries, manifest).
 */
public class SugarNoChatTest {

    private static Class<?> chat() throws ClassNotFoundException {
        // Not initialised: Juggluco's real class would load its native library.
        return Class.forName("tk.glucodata.JugglucoChat", false, SugarNoChatTest.class.getClassLoader());
    }

    @Test
    public void chatIsOnlyAnEmptyStandIn() throws Exception {
        Assume.assumeTrue("upstream Juggluco keeps its chat", BuildConfig.DOCINABOX);
        Class<?> chat = chat();
        for (Method m : chat.getDeclaredMethods()) {
            assertFalse("native chat call compiled in: " + m, Modifier.isNative(m.getModifiers()));
        }
        assertEquals("the chat's nested classes (screens, file provider) are compiled in",
                0, chat.getDeclaredClasses().length);
        Method[] methods = chat.getDeclaredMethods();
        assertEquals(1, methods.length);
        assertEquals("show", methods[0].getName());
    }
}
