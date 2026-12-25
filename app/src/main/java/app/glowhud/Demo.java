package app.glowhud;

/** A made-up drive, for the preview and for trying the display at home. Uses no location and no network. */
final class Demo implements HudData.Source {
    private final HudData d = new HudData();
    private final Line route = new Line();
    private final double[] turnAt;
    private static final int[] TURNS = {Turn.LEFT, Turn.RIGHT, Turn.SLIGHT_RIGHT, Turn.LEFT};
    private static final String[] ROADS = {"Harbour Road", "Mill Lane", "Station Road", "Park Avenue", "Hill Street"};
    private long last;
    private double s, v = 9;

    private final java.text.DateFormat clock;

    private final boolean adapter;      // without one, show what the gauge does without one

    Demo(android.content.Context c, boolean miles) {
        adapter = !new Prefs(c).p.getString("obd", "").isEmpty();
        clock = android.text.format.DateFormat.getTimeFormat(c);
        d.miles = miles;
        route.add(0, -20);
        route.go(0, 260);
        double h = 0;
        for (int i = 0; i < 12; i++) route.go(h += 4, 14);
        for (int i = 0; i < 12; i++) route.go(h -= 5, 14);
        route.go(h, 60);
        turnAt = new double[TURNS.length];
        double[] legs = {420, 380, 460, 500};
        java.util.List<RoadMap.Way> side = new java.util.ArrayList<>();
        for (int i = 0; i < TURNS.length; i++) {
            turnAt[i] = route.len();
            double x = route.x[route.n - 1], y = route.y[route.n - 1];
            for (double a : new double[]{0, 90, -90}) side.add(street(x, y, h + a, 260));
            h += Turn.angle(TURNS[i]);
            for (int k = 1; k * 70 < legs[i]; k++) {
                route.go(h + Math.sin(k * 0.9 + i) * 4, 70);
                if (k % 2 == 0) side.add(street(route.x[route.n - 1], route.y[route.n - 1], h + 90, 160));
                if (k % 3 == 0) side.add(street(route.x[route.n - 1], route.y[route.n - 1], h - 85, 220));
            }
        }
        d.path = route;
        d.streets = new RoadMap(side).near(0, 0, 1e6);
        d.bumps = new double[][]{on(turnAt[0] + 190), on(turnAt[2] + 210)};
        d.cams = new double[][]{on(330), on(turnAt[1] + 250)};
        d.song = "Night Drive"; d.artist = "Demo";
    }

    private double[] on(double at) { return new double[]{route.xAt(at), route.yAt(at), 50, at}; }

    private static RoadMap.Way street(double x, double y, double h, double len) {
        RoadMap.Way w = new RoadMap.Way();
        double r = Math.toRadians(h);
        w.x = new double[]{x, x + Math.sin(r) * len};
        w.y = new double[]{y, y + Math.cos(r) * len};
        return w;
    }

    /** Pretend splits, one for each flyover and underpass sign. */
    private static final double[] FORKS = {200, 760, 1290, 1790};

    /** Jumps to a point of the drive, for screenshots. */
    void seek(double metres) { s = metres; }

    @Override public HudData frame(long now) {
        double dt = last == 0 ? 0 : Math.min(0.1, (now - last) / 1000.0);
        last = now;
        int next = 0;
        while (next < turnAt.length && turnAt[next] < s) next++;
        double end = next < turnAt.length ? turnAt[next] : route.len() - 30;
        double want = Math.min(13.3 + Math.sin(s / 90) * 1.4, 4.5 + Math.sqrt(Math.max(0, end - s)) * 1.15);
        v += (want - v) * Math.min(1, dt * 0.9);
        s += v * dt;
        d.travelled = s;
        if (s > route.len() - 320) { s = 0; next = 0; end = turnAt[0]; }

        d.speed = v;
        d.limit = next == 2 ? 48 : 50;
        if (d.miles) d.limit = 48;
        d.here = ROADS[next];
        d.ex = route.xAt(s); d.ey = route.yAt(s);
        double look = Geo.heading(route.xAt(s + 9) - route.xAt(s - 4), route.yAt(s + 9) - route.yAt(s - 4));
        d.eh = look;
        d.turnAt = next < turnAt.length ? turnAt[next] : -1;
        d.turnIn = end - s;

        Nav n = new Nav();
        n.source = Nav.OWN;
        n.turn = next < TURNS.length ? TURNS[next] : Turn.ARRIVE;
        n.then = next + 1 < TURNS.length ? TURNS[next + 1] : Turn.ARRIVE;
        n.metres = d.turnIn;
        n.dist = Fmt.dist(d.turnIn, d.miles, false);
        n.road = ROADS[Math.min(next + 1, ROADS.length - 1)];
        double left = route.len() - s;
        n.remain = Fmt.dist(left, d.miles, false);
        n.eta = clock.format(System.currentTimeMillis() + (long) (left / 11 * 1000));
        n.duration = Math.max(1, Math.round(left / 11 / 60)) + " min";
        boolean goLeft = Turn.angle(n.turn) < 0;
        if (d.turnIn < 300) n.lanes = goLeft
                ? new int[]{Turn.LEFT | Nav.LANE_OK, Turn.STRAIGHT, Turn.STRAIGHT, Turn.RIGHT}
                : new int[]{Turn.STRAIGHT, Turn.STRAIGHT, Turn.RIGHT | Nav.LANE_OK};
        d.nav = n;

        d.alert = 0;
        for (double[] c : d.cams) if (c[3] > s && c[3] - s < 260) { d.alert = HudData.CAMERA; d.alertIn = c[3] - s; d.alertFrom = 260; d.alertLimit = d.limit; }
        for (double[] b : d.bumps) if (b[3] > s && b[3] - s < 90) { d.alert = HudData.BUMP; d.alertIn = b[3] - s; d.alertFrom = 90; d.alertLimit = 0; }
        for (int i = 0; i < FORKS.length; i++) if (FORKS[i] > s && FORKS[i] - s < 170) { d.alert = Levels.UP + i; d.alertIn = FORKS[i] - s; d.alertFrom = 170; d.alertLimit = 0; }
        d.songAt = (float) (s / route.len());
        d.temp = 88; d.volts = 14.3;
        d.rpm = 900 + (v * 260) % 2600;
        if (adapter) d.throttle = Math.max(4, Math.min(100, 28 + (want - v) * 14));
        d.accel = Math.abs(want - v) < 0.2 ? 0 : (want - v) * 0.9;
        return d;
    }
}
