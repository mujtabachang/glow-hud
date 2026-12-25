package app.glowhud;

import java.util.Arrays;

/** Google's encoded polyline format, precision 5, as sent by OSRM. */
final class Polyline {
    static double[][] decode(String s) {
        double[] la = new double[256], lo = new double[256];
        int n = 0, i = 0, lat = 0, lon = 0;
        while (i < s.length()) {
            int[] d = new int[2];
            for (int k = 0; k < 2; k++) {
                int shift = 0, v = 0, b;
                do { b = s.charAt(i++) - 63; v |= (b & 31) << shift; shift += 5; } while (b >= 32);
                d[k] = (v & 1) != 0 ? ~(v >> 1) : v >> 1;
            }
            lat += d[0]; lon += d[1];
            if (n == la.length) { la = Arrays.copyOf(la, n * 2); lo = Arrays.copyOf(lo, n * 2); }
            la[n] = lat / 1e5; lo[n++] = lon / 1e5;
        }
        return new double[][]{Arrays.copyOf(la, n), Arrays.copyOf(lo, n)};
    }
}
