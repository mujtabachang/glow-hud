package app.glowhud;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the text of a navigation notification into fields.
 *
 * Google Maps currently sends title "100 yd", text "High St towards Leeds" and sub-text
 * "13 min · 4.6 mi · 11:55 ETA"; older versions used "200 m - Turn left onto High St" as the title.
 * The order has changed before, so nothing here depends on which field a value arrives in: a line that
 * holds a duration or a clock time is the trip summary, and a distance anywhere else is the next turn.
 */
final class MapsParser {
    String dist, road, eta, remain, duration;
    double metres = -1;
    int turn;

    private static final String KM = "km|Km|KM|км|كم|کلومیٹر|कि॰मी॰|कि\\.मी\\.|किमी|公里|キロ|킬로미터|กม\\.";
    private static final String M = "m|м|م|متر|میٹر|मी॰|मी\\.|मी|मीटर|米|公尺|メートル|미터|ม\\.";
    private static final String MI = "miles|mile|mi|миль|мили|миля|मील|میل|ميل";
    private static final String FT = "feet|ft|футов|फ़ुट|फुट|فٹ|قدم";
    private static final String YD = "yards|yard|yds|yd|गज|گز|ياردة";
    private static final String NUM = "(\\d+(?:[.,]\\d+)*)\\s?";
    private static final Pattern DIST = Pattern.compile("(?<![\\p{L}\\d:.,])" + NUM
            + "(?:(" + KM + ")|(" + MI + ")|(" + FT + ")|(" + YD + ")|(" + M + "))(?![\\p{L}\\p{M}\\d])");
    private static final Pattern CLOCK = Pattern.compile(
            "(?<!\\d)\\d{1,2}[:.]\\d{2}(?!\\d)(?:\\s?[AaPp]\\.?\\s?[Mm]\\b\\.?)?");
    private static final Pattern SPAN = Pattern.compile("^(?:\\d+\\s?(?:d|days?|h|hr|hrs|hours?|ч|min|mins|minutes?|мин|Std|Min"
            + "|घं॰|घंटे|घंटा|मि॰|मिनट|گھنٹے|گھنٹہ|منٹ|د|س|دقيقة|ساعة|分钟|小时|分|時間|분|시간|นาที|ชม)\\.?,?\\s*)+$");
    private static final Pattern SPLIT = Pattern.compile("\\s*[·•∙⋅\\n]\\s*|\\s+[-–—|]\\s+");

    boolean valid() { return dist != null || eta != null; }

    static MapsParser parse(String... fields) {
        MapsParser r = new MapsParser();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (String f : fields) {
            String c = clean(f);
            if (!c.isEmpty()) seen.add(c);
        }
        for (String s : seen) r.line(s);
        return r;
    }

    private void line(String s) {
        String[] parts = SPLIT.split(s);
        boolean trip = false;
        for (String p : parts) if (isClock(p) || SPAN.matcher(p).matches()) trip = true;
        List<String> words = new ArrayList<>();
        for (String p : parts) {
            Matcher d = DIST.matcher(p);
            boolean hasDist = d.find();
            if (trip) {
                if (SPAN.matcher(p).matches()) { if (duration == null) duration = p; }
                else if (isClock(p)) { if (eta == null) eta = clock(p); }
                else if (hasDist) { if (remain == null) remain = d.group(); }
            } else if (hasDist && dist == null) {
                dist = d.group();
                metres = metres(d);
                String rest = (p.substring(0, d.start()) + " " + p.substring(d.end())).trim();
                rest = rest.replaceAll("(?i)^(in|after|for)$|\\s+(in|after|for)$|^[,:]\\s*", "").trim();
                if (rest.length() > 2) words.add(rest);
            } else if (!p.isEmpty()) words.add(p);
        }
        if (words.isEmpty() || trip) return;
        String text = String.join(" - ", words);
        if (turn == Turn.NONE) turn = Turn.fromWords(text);
        if (road == null) road = street(text);
    }

    /** "Turn left onto High St" becomes "High St"; a plain street name is kept. */
    private static String street(String text) {
        Matcher m = Pattern.compile("(?i)\\b(?:onto|on to)\\s+(.+)$").matcher(text);
        return m.find() ? m.group(1) : text;
    }

    private static boolean isClock(String p) {
        return p.length() < 28 && !DIST.matcher(p).find() && CLOCK.matcher(p).find();
    }

    private static String clock(String p) {
        Matcher m = CLOCK.matcher(p);
        return m.find() ? m.group().trim() : p;
    }

    private static double metres(Matcher d) {
        String n = d.group(1);
        boolean small = d.group(4) != null || d.group(5) != null || d.group(6) != null;
        if (small && n.matches("\\d{1,3}([.,]\\d{3})+")) n = n.replaceAll("[.,]", "");   // 1,200 ft
        n = n.replace(',', '.');
        int last = n.lastIndexOf('.');
        if (last > 0) n = n.substring(0, last).replace(".", "") + n.substring(last);
        double v = Double.parseDouble(n);
        if (d.group(2) != null) return v * 1000;
        if (d.group(3) != null) return v * 1609.344;
        if (d.group(4) != null) return v * 0.3048;
        if (d.group(5) != null) return v * 0.9144;
        return v;
    }

    /** Plain spaces, no direction marks, ASCII digits. */
    static String clean(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x200B && c <= 0x200F || c >= 0x202A && c <= 0x202E || c >= 0x2066 && c <= 0x2069 || c == 0xFEFF) continue;
            if (c == '٫') b.append('.');
            else if (c == '\n') b.append(c);
            else if (Character.isDigit(c)) b.append((char) ('0' + Character.digit(c, 10)));
            else if (Character.isWhitespace(c) || Character.isSpaceChar(c)) b.append(' ');
            else b.append(c);
        }
        return b.toString().trim();
    }
}
