package app.glowhud;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** The streets around the car, from OpenStreetMap, and what can be worked out from them. */
final class RoadMap {
    static final class Way {
        double[] x, y;
        String name = "";
        int fwd, back;          // speed limit in km/h by direction of travel, 0 when unknown
        boolean oneway;
        int level;              // 1 on a flyover, -1 in an underpass
        long id;
        private double x0, x1, y0, y1;

        private boolean near(double px, double py, double r) { return px > x0 - r && px < x1 + r && py > y0 - r && py < y1 + r; }
    }

    static final class Match {
        int way, seg;
        double x, y, off;
        boolean forward;
        private double cost, turn, gx, gy, on;      // on: metres since this flyover or underpass began
        private double left = 1e9;                  // metres since the last flyover or underpass ended
        private double rose, fell;                  // the most the car climbed and dropped lately, fading out
        private boolean strayed;                    // off the planned road
        private Match[] all;                        // every street still possible, this one included
    }

    /** Lines handed to the display start this far behind the car. */
    static final double BACK = 15;
    /** How fast GPS and height evidence adds up, and the price of a jump. Tuned on simulated drives over and under city flyovers. */
    static final double WEIGHT = 0.35, JUMP = 7, HEIGHT = 1.5;

    final Way[] ways;
    Levels levels;
    double[][] cams = {}, bumps = {};   // {x, y, limit}
    double cx, cy, radius;
    private final HashMap<Long, int[]> nodes = new HashMap<>();

    RoadMap(List<Way> list) {
        ways = list.toArray(new Way[0]);
        for (Way w : ways) {
            w.x0 = w.x1 = w.x[0]; w.y0 = w.y1 = w.y[0];
            for (double v : w.x) { w.x0 = Math.min(w.x0, v); w.x1 = Math.max(w.x1, v); }
            for (double v : w.y) { w.y0 = Math.min(w.y0, v); w.y1 = Math.max(w.y1, v); }
        }
        for (int w = 0; w < ways.length; w++) for (int i = 0; i < ways[w].x.length; i++) {
            long k = key(ways[w].x[i], ways[w].y[i]);
            int[] a = nodes.get(k), b = new int[a == null ? 2 : a.length + 2];
            if (a != null) System.arraycopy(a, 0, b, 0, a.length);
            b[b.length - 2] = w; b[b.length - 1] = i;
            nodes.put(k, b);
        }
        levels = new Levels(this);
    }

    /** Points where streets meet. */
    List<double[]> junctions() {
        List<double[]> r = new ArrayList<>();
        for (int[] a : nodes.values()) if (a.length > 2) r.add(new double[]{ways[a[0]].x[a[1]], ways[a[0]].y[a[1]]});
        return r;
    }

    /** True when some street leads into this point so that both headings are more or less straight on. */
    boolean entered(double x, double y, double h1, double h2) {
        int[] at = nodes.get(key(x, y));
        for (int k = 0; k < at.length; k += 2) {
            Way a = ways[at[k]];
            int i = at[k + 1];
            for (int d = -1; d <= 1; d += 2) {
                if (i + d < 0 || i + d >= a.x.length || d > 0 && a.oneway) continue;
                double in = Geo.heading(a.x[i] - a.x[i + d], a.y[i] - a.y[i + d]);
                if (Math.abs(Geo.wrap(h1 - in)) < 60 && Math.abs(Geo.wrap(h2 - in)) < 60) return true;
            }
        }
        return false;
    }

    /** The road from an exit on. parts receives {metres, level, way} for each piece of street. */
    Line follow(int[] e, double metres, List<double[]> parts) {
        Line l = new Line();
        l.add(ways[e[0]].x[e[1]], ways[e[0]].y[e[1]]);
        walk(l, e[0], e[1] + e[2], e[2], metres, null, parts);
        return l;
    }

    String levelName(List<double[]> parts) {
        for (double[] p : parts) if (p[1] != 0) return ways[(int) p[2]].name;
        return "";
    }

    private static long key(double x, double y) { return Math.round(x * 10) * 10_000_019L + Math.round(y * 10); }

    /**
     * The street the car is on. heading is NaN when standing still.
     *
     * A flyover and the road below it can be closer together than GPS is exact, so the nearest street is not enough.
     * This keeps every street the car may be on and adds up over the drive how badly each one fits. Moving to another
     * street costs nothing where the two connect and a lot where they do not, so the car cannot hop between levels.
     *
     * plan is the road the driver is expected to take, or null. rise is how many metres the car climbed over the last
     * 150 m, or NaN when the phone cannot tell.
     */
    Match match(double x, double y, double heading, Match prev, Line plan, double rise) {
        double moved = prev == null ? 0 : Math.hypot(x - prev.gx, y - prev.gy);
        if (moved > 250) prev = null;
        List<Match> now = new ArrayList<>();
        boolean up = false, down = false;
        for (int w = 0; w < ways.length; w++) {
            Way a = ways[w];
            if (!a.near(x, y, 40)) continue;
            Match c = null;
            for (int i = 0; i + 1 < a.x.length; i++) {
                double dx = a.x[i + 1] - a.x[i], dy = a.y[i + 1] - a.y[i], l2 = dx * dx + dy * dy;
                if (l2 < 1e-6) continue;
                double t = Math.max(0, Math.min(1, ((x - a.x[i]) * dx + (y - a.y[i]) * dy) / l2));
                double px = a.x[i] + dx * t, py = a.y[i] + dy * t, d = Math.hypot(x - px, y - py);
                if (d > 40) continue;
                double turn = 0;
                boolean fwd = true;
                if (!Double.isNaN(heading)) {
                    double off = Math.abs(Geo.wrap(Geo.heading(dx, dy) - heading));
                    fwd = a.oneway || off <= 90;
                    turn = a.oneway ? off : Math.min(off, 180 - off);
                } else if (prev != null && prev.way == w) fwd = prev.forward;
                if (d + turn * 0.35 >= 60) continue;
                double cost = Math.min(9, d * d / 50 + turn * turn / 900);
                if (c != null && cost >= c.cost) continue;
                if (c == null) c = new Match();
                c.way = w; c.seg = i; c.x = px; c.y = py; c.off = d; c.forward = fwd; c.cost = cost; c.turn = turn;
            }
            if (c == null) continue;
            c.gx = x; c.gy = y;
            now.add(c);
            if (c.off < 30 && c.turn < 30) { up |= a.level > 0; down |= a.level < 0; }
        }
        if (now.isEmpty()) return null;
        double rose = Double.isNaN(rise) ? 0 : Math.max(rise, prev == null ? 0 : prev.rose - moved / 70);
        double fell = Double.isNaN(rise) ? 0 : Math.min(rise, prev == null ? 0 : prev.fell + moved / 70);
        double weight = prev == null ? 1 : WEIGHT * Math.min(1, moved / 14);
        List<boolean[]> reach = new ArrayList<>();
        if (prev != null) for (Match h : prev.all) reach.add(reach(h, moved * 1.3 + 25));
        Match best = null;
        for (Match c : now) {
            c.cost *= weight;
            int level = ways[c.way].level;
            boolean planned = plan == null || plan.project(c.x, c.y)[1] < 2;
            c.strayed = !planned;
            if (prev == null) { if (!planned) c.cost += 2.5; }
            else {
                double from = 1e9;
                for (int k = 0; k < prev.all.length; k++) {
                    Match h = prev.all[k];
                    boolean same = h.way == c.way;
                    double cost = h.cost + (same ? 0 : !reach.get(k)[c.way] ? JUMP : 0.1) + (planned || h.strayed ? 0 : 2.5);
                    if (cost >= from) continue;
                    from = cost;
                    c.on = level != 0 && ways[h.way].level == level ? h.on + moved : 0;
                    c.left = level != 0 ? 1e9 : ways[h.way].level != 0 ? 0 : h.left + moved;
                }
                c.cost += from;
                if (!Double.isNaN(rise)) {
                    boolean flat = level > 0 && c.on > 90 && c.on < 220 && rose < 1.5 || level < 0 && c.on > 60 && c.on < 150 && fell > -1.5;
                    boolean climbs = level == 0 && c.left > 250 && (up && rise > 3.5 || down && rise < -3.5);
                    if (flat || climbs) c.cost += weight * HEIGHT;
                }
            }
            if (best == null || c.cost < best.cost) best = c;
        }
        double low = best.cost;
        List<Match> keep = new ArrayList<>();
        for (Match c : now) if ((c.cost -= low) < 12) keep.add(c);
        best.all = keep.toArray(new Match[0]);
        best.rose = rose; best.fell = fell;
        return best;
    }

    /** The streets that can be driven to from here within some metres. */
    private boolean[] reach(Match m, double metres) {
        boolean[] r = new boolean[ways.length];
        r[m.way] = true;
        ArrayDeque<double[]> q = new ArrayDeque<>();
        Way a = ways[m.way];
        int i = m.forward ? m.seg + 1 : m.seg;
        q.add(new double[]{m.way, i, m.forward ? 1 : -1, metres - Math.hypot(a.x[i] - m.x, a.y[i] - m.y)});
        for (int guard = 0; !q.isEmpty() && guard < 200; guard++) {
            double[] p = q.poll();
            int w = (int) p[0], dir = (int) p[2];
            double left = p[3];
            for (int k = (int) p[1]; left >= 0; k += dir) {
                for (int[] e : exits(ways[w].x[k], ways[w].y[k])) if (!r[e[0]]) {
                    r[e[0]] = true;
                    q.add(new double[]{e[0], e[1], e[2], left});
                    if (!ways[e[0]].oneway) q.add(new double[]{e[0], e[1], -e[2], left});
                }
                if (k + dir < 0 || k + dir >= ways[w].x.length) break;
                left -= Math.hypot(ways[w].x[k + dir] - ways[w].x[k], ways[w].y[k + dir] - ways[w].y[k]);
            }
        }
        return r;
    }

    /** Takes what is known about the car's street over to a newly loaded map. */
    Match carry(RoadMap old, Match m) {
        if (old == null || m == null) return null;
        HashMap<Long, Integer> ids = new HashMap<>();
        for (int w = 0; w < ways.length; w++) if (ways[w].id != 0) ids.put(ways[w].id, w);
        List<Match> all = new ArrayList<>();
        Match best = null;
        for (Match h : m.all) {
            Integer w = ids.get(old.ways[h.way].id);
            if (w == null || ways[w].x.length != old.ways[h.way].x.length) continue;
            boolean top = h == m;
            h.way = w;
            all.add(h);
            if (top) best = h;
        }
        if (best == null) return null;
        best.all = all.toArray(new Match[0]);
        return best;
    }

    int limit(Match m) { return m.forward ? ways[m.way].fwd : ways[m.way].back; }

    /**
     * The road in front of the car. With a turn, the line follows the streets for about turnIn metres and then
     * takes the side street that fits the turn best. turnAt[0] receives where on the line the turn is.
     */
    Line ahead(Match m, double length, int turn, double turnIn, double[] turnAt) {
        Way a = ways[m.way];
        double dx = a.x[m.seg + 1] - a.x[m.seg], dy = a.y[m.seg + 1] - a.y[m.seg];
        double h = Geo.heading(dx, dy) + (m.forward ? 0 : 180);
        Line l = new Line();
        l.add(m.x - Math.sin(Math.toRadians(h)) * BACK, m.y - Math.cos(Math.toRadians(h)) * BACK);
        l.add(m.x, m.y);
        List<double[]> junctions = new ArrayList<>();
        walk(l, m.way, m.forward ? m.seg + 1 : m.seg, m.forward ? 1 : -1, BACK + length, junctions, null);
        turnAt[0] = -1;
        if (!Turn.bends(turn) || turnIn < 0 || turnIn > length) return l;

        double want = Turn.angle(turn), aim = BACK + turnIn, best = 1e9;
        double[] at = null;
        int[] out = null;
        if (Math.abs(want) < 170) for (double[] j : junctions) {
            double miss = Math.abs(j[0] - aim);
            if (miss > Math.max(35, turnIn * 0.25)) continue;
            List<int[]> all = exits(j[1], j[2]);
            for (int[] e : all) {
                // "Keep right" or "take the ramp": ramps often leave at only a few degrees, so compare with the other way on.
                if (Math.abs(want) < 60 && parts(all, e, j[3], Math.signum(want))) {
                    if (miss < best) { best = miss; at = j; out = e; }
                    continue;
                }
                double bend = Geo.wrap(exitHeading(e) - j[3]), err = Math.abs(bend - want);
                if (err > 55 || Math.abs(bend) < 12 || bend * want < 0) continue;
                double cost = miss + err * 0.4;
                if (cost < best) { best = cost; at = j; out = e; }
            }
        }
        if (out != null) {
            l.cut(at[0]);
            turnAt[0] = at[0];
            walk(l, out[0], out[1] + out[2], out[2], at[0] + 300, null, null);
        } else bend(l, aim, want, turnAt);
        return l;
    }

    /** True when the road splits here and e is the outermost way on, on the given side. */
    private boolean parts(List<int[]> all, int[] e, double in, double side) {
        double mine = Geo.wrap(exitHeading(e, 40) - in) * side, next = -1e9;
        if (Math.abs(mine) > 60) return false;
        for (int[] o : all) {
            double h = Geo.wrap(exitHeading(o, 40) - in) * side;
            if (o != e && Math.abs(h) <= 60) next = Math.max(next, h);
        }
        return next > -1e9 && mine - next > 2;
    }

    /** A plain drawn bend, for when the map has no fitting side street or there is no map. */
    static void bend(Line l, double aim, double want, double[] turnAt) {
        if (l.len() < aim) l.go(l.headingAt(l.len()), aim - l.len());
        l.cut(aim);
        turnAt[0] = l.len();
        double h = l.headingAt(l.len() - 0.5);
        int steps = Math.abs(want) > 100 ? 8 : 3;
        for (int i = 1; i <= steps; i++) l.go(h + want * i / steps, 3);
        l.go(h + want, 250);
    }

    /** Follows a street, and at its end the straightest way on. */
    private void walk(Line l, int w, int i, int dir, double until, List<double[]> junctions, List<double[]> parts) {
        if (parts != null) parts.add(new double[]{l.len(), ways[w].level, w});
        for (int guard = 0; guard < 3000; guard++) {
            Way a = ways[w];
            if (i < 0 || i >= a.x.length) return;
            double before = l.len();
            l.add(a.x[i], a.y[i]);
            if (l.len() >= until) { l.cut(until); return; }
            double in = l.headingAt(l.len() - 0.01);
            int[] here = nodes.get(key(a.x[i], a.y[i]));
            if (junctions != null && here != null && here.length > 2 && l.len() > before)
                junctions.add(new double[]{l.len(), a.x[i], a.y[i], in});
            if (i + dir >= 0 && i + dir < a.x.length) { i += dir; continue; }
            int[] next = null;
            double best = 75;
            for (int[] e : exits(a.x[i], a.y[i])) {
                double cost = Math.abs(Geo.wrap(exitHeading(e) - in));
                if (cost > 75) continue;
                if (!a.name.isEmpty() && a.name.equals(ways[e[0]].name)) cost -= 25;
                if (cost < best) { best = cost; next = e; }
            }
            if (next == null) return;
            w = next[0]; dir = next[2]; i = next[1] + dir;
            if (parts != null) parts.add(new double[]{l.len(), ways[w].level, w});
        }
    }

    /** Every legal way out of a junction, as {way, point, direction}. */
    List<int[]> exits(double x, double y) {
        List<int[]> r = new ArrayList<>();
        int[] at = nodes.get(key(x, y));
        if (at == null) return r;
        for (int k = 0; k < at.length; k += 2) {
            Way a = ways[at[k]];
            if (at[k + 1] + 1 < a.x.length) r.add(new int[]{at[k], at[k + 1], 1});
            if (at[k + 1] > 0 && !a.oneway) r.add(new int[]{at[k], at[k + 1], -1});
        }
        return r;
    }

    private double exitHeading(int[] e) { return exitHeading(e, 12); }

    /** The heading of a way out, measured over its first metres. */
    double exitHeading(int[] e, double over) {
        Way a = ways[e[0]];
        int i = e[1] + e[2];
        while (i + e[2] >= 0 && i + e[2] < a.x.length && Math.hypot(a.x[i] - a.x[e[1]], a.y[i] - a.y[e[1]]) < over) i += e[2];
        return Geo.heading(a.x[i] - a.x[e[1]], a.y[i] - a.y[e[1]]);
    }

    /** Street pieces near a point, as x1,y1,x2,y2 groups, for drawing. */
    float[] near(double x, double y, double r) {
        float[] out = new float[1024];
        int n = 0;
        for (Way a : ways) for (int i = 0; i + 1 < a.x.length; i++) {
            if (Math.min(Math.hypot(a.x[i] - x, a.y[i] - y), Math.hypot(a.x[i + 1] - x, a.y[i + 1] - y)) > r) continue;
            if (n == out.length) out = java.util.Arrays.copyOf(out, n * 2);
            out[n++] = (float) a.x[i]; out[n++] = (float) a.y[i];
            out[n++] = (float) a.x[i + 1]; out[n++] = (float) a.y[i + 1];
        }
        return java.util.Arrays.copyOf(out, n);
    }

    /** An OpenStreetMap maxspeed value in km/h, or 0 when it gives no number. */
    static int maxspeed(String v) {
        if (v == null) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*(\\d+)\\s*(mph)?").matcher(v);
        if (!m.find()) return 0;
        int n = Integer.parseInt(m.group(1));
        return m.group(2) != null ? (int) Math.round(n * 1.609344) : n;
    }
}
