package app.glowhud;

import java.util.ArrayDeque;

/**
 * Works out which way a turn arrow points from its pixels. Google Maps usually sends the street name without
 * "left" or "right", so the picture is the only place the direction appears.
 *
 * The arrow starts at the bottom of its stem. Walking through the shape from there, the point farthest away is
 * the arrow head, and the angle from stem to head gives the turn.
 */
final class ArrowReader {
    private static final int N = 40;

    static int read(int[] argb, int w, int h) {
        boolean[] on = mask(argb, w, h);
        int x0 = N, x1 = -1, y0 = N, y1 = -1, count = 0;
        for (int i = 0; i < N * N; i++) if (on[i]) {
            int x = i % N, y = i / N;
            x0 = Math.min(x0, x); x1 = Math.max(x1, x);
            y0 = Math.min(y0, y); y1 = Math.max(y1, y);
            count++;
        }
        if (count < 20) return Turn.NONE;

        double[] mid = new double[2];
        int hole = holes(on, mid);
        boolean ring = hole > 12;
        // A map pin is a ring too, but its hole sits high up and nothing rises above the ring.
        if (ring && (x1 - x0) < 0.85 * (y1 - y0) && mid[1] < y0 + 0.44 * (y1 - y0) && rowWidth(on, y1) <= 4)
            return Turn.ARRIVE;
        if (ring) return roundabout(on, mid[0], mid[1]) | Turn.ROUNDABOUT;

        double bx = 0; int bn = 0;
        for (int y = Math.max(y0, y1 - 2); y <= y1; y++) for (int x = x0; x <= x1; x++) if (on[y * N + x]) { bx += x; bn++; }
        bx /= bn;

        // Widen by one cell so dashed stems stay connected.
        boolean[] wide = new boolean[N * N];
        for (int i = 0; i < N * N; i++) if (on[i]) for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            int x = i % N + dx, y = i / N + dy;
            if (x >= 0 && y >= 0 && x < N && y < N) wide[y * N + x] = true;
        }
        int[] far = new int[N * N];
        java.util.Arrays.fill(far, -1);
        ArrayDeque<Integer> q = new ArrayDeque<>();
        int start = y1 * N + (int) Math.round(bx);
        q.add(start); far[start] = 0;
        int max = 0;
        while (!q.isEmpty()) {
            int i = q.poll(), x = i % N, y = i / N;
            max = Math.max(max, far[i]);
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                int nx = x + dx, ny = y + dy, j = ny * N + nx;
                if (nx < 0 || ny < 0 || nx >= N || ny >= N || far[j] >= 0 || !wide[j]) continue;
                far[j] = far[i] + 1;
                q.add(j);
            }
        }
        double ex = 0, ey = 0; int en = 0;
        for (int i = 0; i < N * N; i++) if (on[i] && far[i] >= max * 0.9) { ex += i % N; ey += i / N; en++; }
        if (en == 0) return Turn.NONE;
        double dx = ex / en - bx, up = y1 - ey / en;
        double a = Math.toDegrees(Math.atan2(dx, up));
        boolean left = a < 0;
        a = Math.abs(a);
        if (a < 13) return Turn.STRAIGHT;
        // The head of a U-turn hangs down again, well below the top of the arrow.
        if (a > 25 && ey / en - y0 > 0.5 * (y1 - y0)) return left ? Turn.UTURN_LEFT : Turn.UTURN_RIGHT;
        return a < 43 ? (left ? Turn.SLIGHT_LEFT : Turn.SLIGHT_RIGHT) : (left ? Turn.LEFT : Turn.RIGHT);
    }

    /** On a roundabout the exit is whatever sticks out of the ring farthest, apart from the way in at the bottom. */
    private static int roundabout(boolean[] on, double cx, double cy) {
        double far = 0;
        for (int pass = 0; ; pass++) {
            double ex = 0, ey = 0;
            for (int i = 0; i < N * N; i++) if (on[i]) {
                double dx = i % N - cx, dy = i / N - cy, d = Math.hypot(dx, dy);
                if (dy > 0 && Math.abs(dx) < dy * 0.7) continue;
                if (pass == 0) far = Math.max(far, d);
                else if (d > far * 0.85) { ex += dx; ey += dy; }
            }
            if (pass == 0) continue;
            double a = Math.toDegrees(Math.atan2(ex, -ey));
            boolean left = a < 0;
            a = Math.abs(a);
            return a < 22 ? Turn.STRAIGHT : a < 62 ? (left ? Turn.SLIGHT_LEFT : Turn.SLIGHT_RIGHT)
                    : a < 125 ? (left ? Turn.LEFT : Turn.RIGHT) : (left ? Turn.UTURN_LEFT : Turn.UTURN_RIGHT);
        }
    }

    /** The picture as an N by N grid of "part of the arrow". Handles a filled badge behind the arrow. */
    private static boolean[] mask(int[] argb, int w, int h) {
        argb = strongest(argb);
        int solid = 0;
        for (int p : argb) if ((p >>> 24) >= 128) solid++;
        int back = 0;
        boolean badge = solid > 0.6 * argb.length;
        if (badge) {
            java.util.HashMap<Integer, Integer> seen = new java.util.HashMap<>();
            int best = 0;
            for (int p : argb) if ((p >>> 24) >= 128) {
                int k = p & 0xF0F0F0, c = seen.merge(k, 1, Integer::sum);
                if (c > best) { best = c; back = p; }
            }
        }
        int[] hit = new int[N * N], all = new int[N * N];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = argb[y * w + x], c = (y * N / h) * N + x * N / w;
            all[c]++;
            if ((p >>> 24) >= 128 && (!badge || diff(p, back) > 120)) hit[c]++;
        }
        boolean[] on = new boolean[N * N];
        for (int i = 0; i < on.length; i++) on[i] = all[i] > 0 && hit[i] * 5 >= all[i] * 2;
        return on;
    }

    /**
     * At a fork or a ramp, Maps shows the way to take in a strong colour and the other way faintly.
     * Leaves only the colour that stands out most from the background.
     */
    private static int[] strongest(int[] argb) {
        java.util.HashMap<Integer, Integer> seen = new java.util.HashMap<>();
        for (int p : argb) seen.merge((p >>> 24) < 40 ? 0 : p & 0xF0F0F0F0, 1, Integer::sum);
        int back = 0, most = 0;
        for (java.util.Map.Entry<Integer, Integer> e : seen.entrySet()) if (e.getValue() > most) { most = e.getValue(); back = e.getKey(); }
        boolean clear = (back >>> 24) < 40;
        // On a clear background, how solid a colour is counts first, then how far it is from mid grey.
        int top = 0;
        for (java.util.Map.Entry<Integer, Integer> e : seen.entrySet())
            if (e.getValue() * 250 >= argb.length) top = Math.max(top, strength(e.getKey(), back, clear));
        int[] r = argb.clone();
        for (int i = 0; i < r.length; i++) if (strength(r[i], back, clear) < top * 0.78) r[i] = clear ? 0 : back | 0xFF000000;
        return r;
    }

    private static int strength(int p, int back, boolean clear) {
        int a = p >>> 24;
        if (!clear) return a < 128 ? 0 : diff(p, back);
        return a * (260 + diff(p, 0x808080)) / 255;
    }

    private static int diff(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255))
                + Math.abs((a & 255) - (b & 255));
    }

    private static int rowWidth(boolean[] on, int y) {
        int a = N, b = -1;
        for (int x = 0; x < N; x++) if (on[y * N + x]) { a = Math.min(a, x); b = x; }
        return b < 0 ? 0 : b - a + 1;
    }

    /** Number of empty cells that the shape closes in completely, and their centre. */
    private static int holes(boolean[] on, double[] mid) {
        boolean[] out = new boolean[N * N];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int i = 0; i < N; i++) for (int j : new int[]{i, (N - 1) * N + i, i * N, i * N + N - 1})
            if (!on[j] && !out[j]) { out[j] = true; q.add(j); }
        while (!q.isEmpty()) {
            int i = q.poll(), x = i % N, y = i / N;
            int[][] near = {{x - 1, y}, {x + 1, y}, {x, y - 1}, {x, y + 1}};
            for (int[] p : near) {
                int j = p[1] * N + p[0];
                if (p[0] < 0 || p[1] < 0 || p[0] >= N || p[1] >= N || on[j] || out[j]) continue;
                out[j] = true;
                q.add(j);
            }
        }
        int c = 0;
        for (int i = 0; i < N * N; i++) if (!on[i] && !out[i]) { c++; mid[0] += i % N; mid[1] += i / N; }
        mid[0] /= Math.max(1, c); mid[1] /= Math.max(1, c);
        return c;
    }
}
