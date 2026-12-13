/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see docinabox/java/tk/glucodata/docinabox/Sugar.java). */
package tk.glucodata;

/**
 * DocInABox Sugar: stands in for Juggluco's GS3ID (Common/src/mobile/java/tk/glucodata/GS3ID.java), which
 * sends the patient's Sibionics email and password to cgm.sibionics.io and reads the account ID from
 * Sibionics' servers. The Sugar build leaves it out (docinabox/sugar.gradle); this class only keeps the
 * import in Juggluco's PhotoScan compiling. It has no network code.
 */
final class GS3ID {
    private GS3ID() {}

    static String GS3IDstatus = "";
}
