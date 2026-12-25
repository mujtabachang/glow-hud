package app.glowhud;

/** A flat, metre-based frame around one origin. x is east, y is north. */
final class Geo {
    private static final double D = Math.PI / 180, R = 6371008.8;
    final double lat0, lon0, k;

    Geo(double lat, double lon) { lat0 = lat; lon0 = lon; k = Math.cos(lat * D); }

    double x(double lon) { return (lon - lon0) * D * R * k; }
    double y(double lat) { return (lat - lat0) * D * R; }
    double lon(double x) { return lon0 + x / (D * R * k); }
    double lat(double y) { return lat0 + y / (D * R); }

    /** Wraps an angle into (-180, 180]. */
    static double wrap(double deg) {
        deg %= 360;
        if (deg > 180) deg -= 360;
        if (deg <= -180) deg += 360;
        return deg;
    }

    /** The heading in an instruction like "Head southwest", or NaN. */
    static double compass(String text) {
        if (text == null || !text.toLowerCase(java.util.Locale.ROOT).startsWith("head ")) return Double.NaN;
        String w = text.toLowerCase(java.util.Locale.ROOT).split("[ ,]+")[1];
        String[] all = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};
        for (int i = 0; i < 8; i++) if (all[i].equals(w)) return i * 45;
        return Double.NaN;
    }

    /** Compass heading in degrees of a vector: 0 is north, 90 is east. */
    static double heading(double dx, double dy) { return Math.toDegrees(Math.atan2(dx, dy)); }
}
