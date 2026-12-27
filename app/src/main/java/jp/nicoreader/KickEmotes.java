package jp.nicoreader;

import java.util.regex.Pattern;

/** Fallback for relays that predate Kick inline emote filtering. */
final class KickEmotes {
    private static final Pattern TOKEN = Pattern.compile(
        "\\[emote:[0-9]{1,24}:[^\\p{javaWhitespace}\\p{Z}\\x00-\\x1f\\x7f\\[\\]:]{1,128}\\]");
    private static final Pattern HORIZONTAL_EDGES = Pattern.compile("^[ \\t]+|[ \\t]+$");

    private KickEmotes() {}

    static String strip(String text) {
        if (!TOKEN.matcher(text).find()) return text;
        StringBuilder clean = new StringBuilder(text.length());
        for (String part : TOKEN.split(text, -1)) {
            String rest = HORIZONTAL_EDGES.matcher(part).replaceAll("");
            if (rest.isEmpty()) continue;
            if (clean.length() > 0) clean.append(' ');
            clean.append(rest);
        }
        return clean.toString();
    }
}
