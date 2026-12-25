package app.glowhud;

import org.json.JSONArray;
import org.json.JSONObject;

/** A route from the built-in navigation, and how far along it the car is. */
final class Route {
    static final class Step { double at, seconds; int turn, exit; String road; int[] lanes; int said; }

    final Net.Place to;
    final Step[] steps;
    private final double[] lat, lon;
    Line line;
    private Geo frame;
    double along, off;

    Route(JSONObject r, Net.Place to) throws Exception {
        this.to = to;
        double[][] p = Polyline.decode(r.getString("geometry"));
        lat = p[0]; lon = p[1];
        JSONArray a = r.getJSONArray("legs").getJSONObject(0).getJSONArray("steps");
        steps = new Step[a.length()];
        double at = 0;
        for (int i = 0; i < steps.length; i++) {
            JSONObject s = a.getJSONObject(i), m = s.getJSONObject("maneuver");
            Step x = steps[i] = new Step();
            x.at = at;
            at += s.getDouble("distance");
            x.seconds = s.getDouble("duration");
            x.road = s.optString("name");
            if (x.road.isEmpty()) x.road = s.optString("ref");
            String type = m.optString("type"), mod = m.optString("modifier");
            x.exit = m.optInt("exit");
            if (type.equals("arrive")) x.turn = Turn.ARRIVE;
            else if (type.equals("depart")) x.turn = Turn.STRAIGHT;
            else x.turn = Turn.fromWords(mod.isEmpty() ? "straight" : mod);
            if (type.contains("roundabout") || type.contains("rotary")) x.turn = Turn.kind(x.turn) | Turn.ROUNDABOUT;
            JSONArray cross = s.optJSONArray("intersections");
            JSONArray lanes = cross == null || cross.length() == 0 ? null : cross.getJSONObject(0).optJSONArray("lanes");
            if (lanes != null) {
                x.lanes = new int[lanes.length()];
                for (int k = 0; k < x.lanes.length; k++) {
                    JSONObject l = lanes.getJSONObject(k);
                    JSONArray d = l.optJSONArray("indications");
                    boolean ok = l.optBoolean("valid");
                    int t = Turn.STRAIGHT;
                    for (int q = 0; d != null && q < d.length(); q++) {
                        int one = Turn.fromWords(d.getString(q));
                        if (one == Turn.NONE) one = Turn.STRAIGHT;
                        if (q == 0 || (ok && one == Turn.kind(x.turn))) t = one;
                    }
                    x.lanes[k] = t | (ok ? Nav.LANE_OK : 0);
                }
            }
        }
    }

    /** Updates the position on the route. */
    void move(Geo g, double x, double y) {
        if (frame != g) {
            frame = g;
            line = new Line();
            for (int i = 0; i < lat.length; i++) line.add(g.x(lon[i]), g.y(lat[i]));
            // Step distances come from the server; stretch them to the drawn line so both agree.
            double total = steps[steps.length - 1].at, k = total > 0 ? line.len() / total : 1;
            for (Step s : steps) s.at *= k;
        }
        double[] p = line.project(x, y);
        along = p[0];
        off = p[1];
    }

    int next() {
        for (int i = 1; i < steps.length; i++) if (steps[i].at > along + 4 && notable(i)) return i;
        return steps.length - 1;
    }

    /** Skips name changes and "continue" steps that need no action. */
    boolean notable(int i) { return Turn.kind(steps[i].turn) != Turn.STRAIGHT || (steps[i].turn & Turn.ROUNDABOUT) != 0; }

    /**
     * Compares this route with the next turn that Google Maps gives. Returns the step that is the same turn,
     * 0 when there is nothing to compare yet, or -1 when the two go different ways.
     */
    int same(int turn, double in) {
        if (in < 0) return 0;
        double slack = Math.max(45, in * 0.15);
        boolean bends = Turn.bends(turn);
        int found = 0;
        double best = slack;
        for (int i = 1; i < steps.length; i++) {
            double at = steps[i].at - along;
            int a = Turn.angle(steps[i].turn);
            if (at < -10 || a == 0) continue;
            if (bends && a * Turn.angle(turn) > 0 && Math.abs(at - in) < best) { best = Math.abs(at - in); found = i; }
            // a real corner before Google's next turn means this route leaves too early
            if (Math.abs(a) >= 90 && (steps[i].turn & Turn.ROUNDABOUT) == 0 && at > 15 && at < in - slack) return -1;
        }
        return found > 0 ? found : bends && in < 900 ? -1 : 0;
    }

    double left() { return Math.max(0, line.len() - along); }

    double secondsLeft() {
        double t = 0;
        for (int i = 0; i + 1 < steps.length; i++) {
            double a = steps[i].at, b = steps[i + 1].at;
            if (along >= b) continue;
            t += steps[i].seconds * (along <= a || b <= a ? 1 : (b - along) / (b - a));
        }
        return t;
    }

    /** The part of the route in front of the car, starting a little behind it. */
    Line ahead(double metres) {
        Line l = new Line();
        double from = along - RoadMap.BACK;
        l.add(line.xAt(from), line.yAt(from));
        for (int i = 0; i < line.n; i++) if (line.s[i] > from && line.s[i] < along + metres) l.add(line.x[i], line.y[i]);
        double end = Math.min(line.len(), along + metres);
        l.add(line.xAt(end), line.yAt(end));
        return l;
    }
}
