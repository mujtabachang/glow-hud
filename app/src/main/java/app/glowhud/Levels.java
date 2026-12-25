package app.glowhud;

import java.util.ArrayList;
import java.util.List;

/** Places where a road splits into one that goes onto a flyover or into an underpass and one that stays on the ground. */
final class Levels {
    static final int UP = 3, DOWN = 4, UNDER = 5, OVER = 6;     // continues the numbers of HudData.CAMERA and BUMP

    static final double AHEAD = 400;

    private static final class Fork { double x, y, split; Line a, b; int la, lb; String name; }

    private final List<Fork> forks = new ArrayList<>();

    Levels(RoadMap m) {
        List<double[]> ends = new ArrayList<>();
        for (RoadMap.Way w : m.ways) if (w.level != 0) {
            int n = w.x.length - 1;
            ends.add(new double[]{w.x[0], w.y[0]});
            ends.add(new double[]{w.x[n], w.y[n]});
        }
        if (!ends.isEmpty()) for (double[] p : m.junctions()) {
            boolean near = false;
            for (double[] e : ends) if (Math.hypot(e[0] - p[0], e[1] - p[1]) < AHEAD + 20) { near = true; break; }
            if (near) at(m, p[0], p[1]);
        }
    }

    private void at(RoadMap m, double x, double y) {
        List<int[]> out = m.exits(x, y);
        for (int i = 0; i < out.size(); i++) for (int j = i + 1; j < out.size(); j++) {
            double hi = m.exitHeading(out.get(i), 40), hj = m.exitHeading(out.get(j), 40);
            if (Math.abs(Geo.wrap(hi - hj)) > 50 || !m.entered(x, y, hi, hj)) continue;
            Fork f = new Fork();
            List<double[]> li = new ArrayList<>(), lj = new ArrayList<>();
            f.a = m.follow(out.get(i), AHEAD + 150, li);
            f.b = m.follow(out.get(j), AHEAD + 150, lj);
            f.la = level(f.a, li);
            f.lb = level(f.b, lj);
            if (f.la == f.lb) continue;
            // Both have to run side by side for a while. Otherwise this is an ordinary turn, which has its own arrow.
            int beside = 0;
            for (int s = 60; s <= 200; s += 20) if (f.a.len() >= s && f.b.project(f.a.xAt(s), f.a.yAt(s))[1] < 40) beside++;
            for (double s = 10; f.split == 0 && s <= 260 && s < f.a.len(); s += 5) if (f.b.project(f.a.xAt(s), f.a.yAt(s))[1] > 3.5) f.split = s;
            if (beside < 5 || f.split == 0) continue;
            f.x = x; f.y = y;
            f.name = m.levelName(f.la != 0 ? li : lj);
            forks.add(f);
        }
    }

    /** 1 when the road goes up within AHEAD metres and stays up for a while, -1 when it goes down. */
    private static int level(Line l, List<double[]> parts) {
        double run = 0;
        int is = 0;
        for (int i = 0; i < parts.size(); i++) {
            double[] p = parts.get(i);
            double end = i + 1 < parts.size() ? parts.get(i + 1)[0] : l.len();
            if (p[1] == 0) { if (is != 0) break; continue; }
            if (is == 0) { if (p[0] > AHEAD) return 0; is = (int) p[1]; }
            else if (is != (int) p[1]) break;
            run += end - p[0];
        }
        // A short bridge crosses a drain, not a junction. Underpasses are often mapped only where they are covered.
        return run >= (is > 0 ? 80 : 20) ? is : 0;
    }

    static final class Next { double at; int kind; String name; }

    /** The next split on the path between two distances along it, or null. */
    Next next(Line path, double from, double to) {
        Next r = null;
        for (Fork f : forks) {
            double[] p = path.project(f.x, f.y);
            if (p[1] > 3 || p[0] < from || p[0] > to || r != null && p[0] >= r.at) continue;
            double s = p[0] + f.split;
            if (s > path.len()) continue;                       // the path ends before the two roads part
            double px = path.xAt(s), py = path.yAt(s), da = f.a.project(px, py)[1], db = f.b.project(px, py)[1];
            if (Math.min(da, db) > 2.5 || Math.abs(da - db) < 2) continue;
            int mine = da < db ? f.la : f.lb, other = da < db ? f.lb : f.la;
            r = new Next();
            r.at = p[0];
            r.kind = mine > 0 ? UP : mine < 0 ? DOWN : other > 0 ? UNDER : OVER;
            r.name = f.name;
        }
        return r;
    }

    int count() { return forks.size(); }

    /** Two short lines for the display. */
    static String[] sign(int kind) {
        return kind == UP ? new String[]{"GO UP", "FLYOVER"} : kind == DOWN ? new String[]{"GO DOWN", "UNDERPASS"}
                : kind == UNDER ? new String[]{"STAY DOWN", "NOT FLYOVER"} : new String[]{"STAY UP", "NOT UNDERPASS"};
    }

    static String say(int kind) {
        return kind == UP ? "Take the flyover" : kind == DOWN ? "Take the underpass"
                : kind == UNDER ? "Stay down, do not take the flyover" : "Stay up, do not take the underpass";
    }
}
