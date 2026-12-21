/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;

/**
 * Readings from before the sensor was paired with the patient (item 37): the server stores the rest and
 * counts these in X-Rejected. Sugar shows them as such, not as a fault, and counts them on their own.
 */
public class SugarBeforePairingTest {

    static final String ENTRIES = "https://api.docinabox.com.gh/ns/d-abc/api/v1/entries";
    static final long PAIRED = 1_765_000_000_000L;

    /** Glucose entries as Juggluco's uploader writes them, at these times (ms). */
    private static byte[] entries(long... dates) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < dates.length; i++) {
            if (i > 0) b.append(',');
            b.append("{\"type\":\"sgv\",\"device\":\"Libre3\",\"date\":").append(dates[i]).append(",\"sgv\":110}");
        }
        return b.append(']').toString().getBytes(StandardCharsets.UTF_8);
    }

    @Test
    public void countsRefusedReadingsFromBeforePairing() {
        byte[] three = entries(PAIRED - 120_000, PAIRED - 60_000, PAIRED + 60_000);
        assertEquals(2, Sugar.beforePairing(ENTRIES, "2", three, PAIRED));
        assertEquals("never more than were refused", 1, Sugar.beforePairing(ENTRIES, "1", three, PAIRED));
        assertEquals("never more than were sent from before pairing", 2, Sugar.beforePairing(ENTRIES, "3", three, PAIRED));
        assertEquals("a refusal of a reading after pairing is not counted", 0,
                Sugar.beforePairing(ENTRIES, "1", entries(PAIRED + 60_000), PAIRED));
        assertEquals(0, Sugar.beforePairing(ENTRIES, "0", three, PAIRED));
        assertEquals(0, Sugar.beforePairing(ENTRIES, null, three, PAIRED));
        assertEquals(0, Sugar.beforePairing(ENTRIES, "x", three, PAIRED));
        assertEquals("pairing time not known", 0, Sugar.beforePairing(ENTRIES, "2", three, 0));
        assertEquals("other requests", 0, Sugar.beforePairing(ENTRIES.replace("entries", "treatments"), "2", three, PAIRED));
        assertEquals("not JSON", 0, Sugar.beforePairing(ENTRIES, "2", "nope".getBytes(StandardCharsets.UTF_8), PAIRED));
        assertEquals(2, Sugar.beforePairing(ENTRIES + "?x=1", "2", three, PAIRED));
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
                "tk.glucodata.docinabox.Sugar.uploadResult(code, httpurl, urlConnection.getHeaderField(\"X-Rejected\"), postdata);"));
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
