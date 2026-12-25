package app.glowhud;

import java.net.URLDecoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds the destination in what Google Maps shares: a name, an address and a web link. */
final class Links {
    private static final String NUM = "(-?\\d{1,3}\\.\\d+)";
    private static final Pattern PLACE = Pattern.compile("!3d" + NUM + "!4d" + NUM);
    private static final Pattern STOP = Pattern.compile("!1d" + NUM + "!2d" + NUM);          // longitude first
    private static final Pattern QUERY = Pattern.compile("[?&](?:q|ll|query|destination|daddr)=(?:loc:)?" + NUM + "(?:,|%2C)\\+?" + NUM);
    private static final Pattern PATH = Pattern.compile("/(?:place|search)/" + NUM + ",\\+?" + NUM);
    private static final Pattern VIEW = Pattern.compile("/@" + NUM + "," + NUM);
    private static final Pattern NAME = Pattern.compile("(?:/maps/place/|[?&](?:q|query|destination|daddr)=)([^/?&]+)");

    static String url(String text) {
        Matcher m = Pattern.compile("https?://\\S+").matcher(text);
        return m.find() ? m.group() : null;
    }

    /** {latitude, longitude} of the destination, or null when the link only names it. */
    static double[] point(String url) {
        double[] last = null;
        if (url.contains("/dir/")) {                    // the last stop of a route is where it ends
            Matcher m = STOP.matcher(url);
            while (m.find()) last = pair(m.group(2), m.group(1));
            return last;
        }
        for (Pattern p : new Pattern[]{PLACE, QUERY, PATH, VIEW}) {
            Matcher m = p.matcher(url);
            if (m.find()) return pair(m.group(1), m.group(2));
        }
        return null;
    }

    private static double[] pair(String lat, String lon) { return new double[]{Double.parseDouble(lat), Double.parseDouble(lon)}; }

    /** The name and address inside the link, or null. */
    static String name(String url) {
        String part = null;
        int dir = url.indexOf("/maps/dir/");
        if (dir >= 0) {
            for (String s : url.substring(dir + 10).split("[?]")[0].split("/")) {
                if (s.startsWith("@") || s.startsWith("data=") || s.startsWith("am=")) break;
                if (!s.isEmpty()) part = s;
            }
        } else {
            Matcher m = NAME.matcher(url);
            if (m.find()) part = m.group(1);
        }
        if (part == null) return null;
        try { return URLDecoder.decode(part, "UTF-8").trim(); } catch (Exception e) { return part; }
    }

    /** The first line of the shared text that is not a link. */
    static String title(String text) {
        for (String s : text.split("\n")) {
            s = s.replaceAll("https?://\\S+", "").trim();
            if (!s.isEmpty()) return s;
        }
        return null;
    }
}
