/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;

/**
 * Readings from before the sensor was paired with the patient (items 37 and 46): the server stores the
 * rest and counts these in X-Rejected-Before-Pairing. Sugar shows them as such, not as a fault, and
 * counts them on their own.
 */
public class SugarBeforePairingTest {

    @Test
    public void countsTheServersBeforePairingHeader() {
        assertEquals(2, Sugar.count("2"));
        assertEquals(2, Sugar.count(" 2 "));
        for (String none : new String[]{null, "0", "", "x", "-1", "1.5", "1234567890"}) assertEquals(String.valueOf(none), 0, Sugar.count(none));
    }

    @Test
    public void patientWording() {
        assertEquals("These readings were from before this sensor was paired with you, so they were not saved. (2 readings)",
                Sugar.beforePairingText(2));
        assertEquals("These readings were from before this sensor was paired with you, so they were not saved. (1 reading)",
                Sugar.beforePairingText(1));
        assertEquals("Paired with Ama.\n" + Sugar.beforePairingText(3), SugarPairing.withBeforePairing("Paired with Ama.", 3));
        assertEquals("no line, and no fault, when there were none", "Paired with Ama.",
                SugarPairing.withBeforePairing("Paired with Ama.", 0));
    }

    @Test
    public void juggluco_UploadPassesTheAnswerToSugar() throws Exception {
        String night = read("Common/src/main/java/tk/glucodata/NightPost.java");
        assertTrue(night.contains(
                "tk.glucodata.docinabox.Sugar.uploadResult(urlConnection, httpurl);"));
        assertTrue("Sugar reads the header from the answer", read("docinabox/java/tk/glucodata/docinabox/Sugar.java").contains(
                "count(con.getHeaderField(\"X-Rejected-Before-Pairing\"))"));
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
