package app.glowhud;

import java.util.Arrays;

/** A polyline in metres with running length. */
final class Line {
    double[] x = new double[64], y = new double[64], s = new double[64];
    int n;

    void add(double px, double py) {
        double at = 0;
        if (n > 0) {
            double d = Math.hypot(px - x[n - 1], py - y[n - 1]);
            if (d < 0.05) return;
            at = s[n - 1] + d;
        }
        if (n == x.length) {
            x = Arrays.copyOf(x, n * 2);
            y = Arrays.copyOf(y, n * 2);
            s = Arrays.copyOf(s, n * 2);
        }
        x[n] = px; y[n] = py; s[n++] = at;
    }

    /** Continues from the last point for some metres on a compass heading. */
    void go(double heading, double metres) {
        double h = Math.toRadians(heading);
        add(x[n - 1] + Math.sin(h) * metres, y[n - 1] + Math.cos(h) * metres);
    }

    double len() { return n == 0 ? 0 : s[n - 1]; }

    private int seg(double at) {
        int lo = 0, hi = n - 2;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (s[mid] <= at) lo = mid; else hi = mid - 1;
        }
        return Math.max(lo, 0);
    }

    double xAt(double at) { return lerp(x, at); }
    double yAt(double at) { return lerp(y, at); }

    /** Linear along the line; carries on straight past either end. */
    private double lerp(double[] v, double at) {
        if (n < 2) return n == 0 ? 0 : v[0];
        int i = seg(at);
        return v[i] + (v[i + 1] - v[i]) * (at - s[i]) / (s[i + 1] - s[i]);
    }

    double headingAt(double at) {
        if (n < 2) return 0;
        int i = seg(at);
        return Geo.heading(x[i + 1] - x[i], y[i + 1] - y[i]);
    }

    /** Nearest point on the line: {distance along, distance away}. */
    double[] project(double px, double py) {
        double best = Double.MAX_VALUE, along = 0;
        for (int i = 0; i + 1 < n; i++) {
            double dx = x[i + 1] - x[i], dy = y[i + 1] - y[i], l2 = dx * dx + dy * dy;
            double t = Math.max(0, Math.min(1, ((px - x[i]) * dx + (py - y[i]) * dy) / l2));
            double d = Math.hypot(px - x[i] - dx * t, py - y[i] - dy * t);
            if (d < best) { best = d; along = s[i] + t * (s[i + 1] - s[i]); }
        }
        return new double[]{along, best};
    }

    /** Drops everything past a distance along the line. */
    void cut(double at) {
        if (n < 2 || at >= len()) return;
        double cx = xAt(at), cy = yAt(at);
        int i = seg(at);
        n = i + 1;
        add(cx, cy);
    }
}
