/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see docinabox/java/tk/glucodata/docinabox/Sugar.java). */
package tk.glucodata;

/**
 * DocInABox Sugar: stands in for Juggluco's ChatGPT chat (Common/src/mobile/java/tk/glucodata/JugglucoChat.java),
 * which signs in to OpenAI and sends glucose, food and activity data to chatgpt.com. The Sugar build leaves
 * that class and its native client (jgchat) out (docinabox/sugar.gradle, CMakeLists.txt); this empty class
 * only keeps Juggluco's callers compiling. Its button is hidden and its graph menu label is blank.
 */
public final class JugglucoChat {
    private JugglucoChat() {}

    static void show(Object act) {
        // No chat in DocInABox Sugar.
    }
}
