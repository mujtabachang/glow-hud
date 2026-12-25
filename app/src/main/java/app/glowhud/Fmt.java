package app.glowhud;

import java.util.Locale;

final class Fmt {
    /** A distance rounded the way road signs and navigation apps do. */
    static String dist(double m, boolean miles, boolean yards) {
        m = Math.max(0, m);
        if (miles) {
            double small = yards ? m / 0.9144 : m / 0.3048;
            if (m < 0.19 * 1609.344) {
                int step = small < 100 ? 10 : 50;
                return Math.round(small / step) * step + (yards ? " yd" : " ft");
            }
            double mi = m / 1609.344;
            return mi < 10 ? String.format(Locale.US, "%.1f mi", mi) : Math.round(mi) + " mi";
        }
        if (m < 975) {
            int step = m < 100 ? 10 : 50;
            return Math.round(m / step) * step + " m";
        }
        return m < 9950 ? String.format(Locale.US, "%.1f km", m / 1000) : Math.round(m / 1000) + " km";
    }

    static int speed(double mps, boolean miles) { return (int) Math.round(mps * (miles ? 2.236936 : 3.6)); }

    /** A km/h limit in the unit on the display. Limits set in mph come back as the round number on the sign. */
    static int limit(int kmh, boolean miles) { return miles ? (int) Math.round(kmh / 1.609344) : kmh; }
}
