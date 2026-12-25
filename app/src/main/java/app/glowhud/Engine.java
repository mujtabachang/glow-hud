package app.glowhud;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.DateFormat;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Turns GPS, the street map, Google Maps' instructions and the car's data into HudData. Main thread only. */
final class Engine implements LocationListener, SensorEventListener, HudData.Source {
    /** The built-in route. It outlives the HUD screen so the HUD can be closed and opened again. */
    static Route route;
    static double lastLat, lastLon;
    /**
     * With Google Maps in charge, this is the way to the same destination. Maps only tells other apps its next step,
     * so the road beyond that step is drawn from here. Maps' own step always wins when the two differ.
     */
    static Route guide;
    static Net.Place guideTo;
    private static long guideSet;

    static void follow(Net.Place p) { guideTo = p; guide = null; route = null; guideSet = SystemClock.elapsedRealtime(); }

    /** Maps stopped navigating. Its notification also goes away for a moment when it changes destination. */
    static void mapsEnded() {
        if (SystemClock.elapsedRealtime() - guideSet > 30000) { guideTo = null; guide = null; }
    }

    private final Context c;
    private final Prefs prefs;
    private final HudData d = new HudData();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final LocationManager gps;
    private Voice voice;
    private Obd obd;

    private Geo geo;
    private RoadMap map;
    private RoadMap.Match match;
    private boolean loading, routing;
    private long nextLoad, nextRoute, fixAt, lastFrame, songCheck, overAt;
    private int offCount;
    private double fx, fy, heading = Double.NaN, speed, shown;   // last fix
    private double ax, ay;                                        // where the direction was last measured from
    private double pathFrom;                                      // place on d.path at the last fix
    private Nav seen;
    private boolean guiding;
    private long nextGuide;
    private int guideMiss, extraTurn, extraThen;
    private int[] extraLanes;
    private double[] warned;
    private boolean guideOk;
    private Line plan;                                            // the road up to and past Maps' last turn
    private final SensorManager sensors;
    private double height = Double.NaN, driven;                   // from air pressure; only differences mean anything
    private final ArrayDeque<double[]> climb = new ArrayDeque<>();  // {metres driven, height} over the last 150 m
    private double levelX, levelY;
    private final Accel accel = new Accel();
    private int levelSaid;
    private boolean closed;

    Engine(Context c, Prefs p) {
        this.c = c;
        prefs = p;
        gps = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        sensors = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
    }

    @SuppressLint("MissingPermission")
    void start() {
        d.miles = prefs.miles();
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            d.note = "Allow precise location to show your speed";
        } else {
            d.note = "Waiting for GPS";
            try { gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, this, Looper.getMainLooper()); }
            catch (IllegalArgumentException e) { d.note = "This phone has no GPS"; }
        }
        Sensor air = sensors.getDefaultSensor(Sensor.TYPE_PRESSURE);
        if (air != null) sensors.registerListener(this, air, SensorManager.SENSOR_DELAY_NORMAL);
        for (int type : new int[]{Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION}) {
            Sensor s = sensors.getDefaultSensor(type);
            if (s != null) sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
        }
        if (prefs.on("voice", true)) voice = new Voice(c);
        String addr = prefs.p.getString("obd", "");
        BluetoothManager b = (BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE);
        if (!addr.isEmpty() && b != null && b.getAdapter() != null) { obd = new Obd(b.getAdapter(), addr); obd.start(); }
    }

    void stop() {
        closed = true;
        gps.removeUpdates(this);
        sensors.unregisterListener(this);
        io.shutdownNow();
        if (voice != null) voice.close();
        if (obd != null) obd.quit();
    }

    @Override public void onAccuracyChanged(Sensor s, int accuracy) { }
    @Override public void onSensorChanged(SensorEvent e) {
        int type = e.sensor.getType();
        if (type == Sensor.TYPE_GRAVITY) { accel.gravity(e.values[0], e.values[1], e.values[2]); return; }
        if (type == Sensor.TYPE_LINEAR_ACCELERATION) { accel.motion(e.values[0], e.values[1], e.values[2], SystemClock.elapsedRealtime()); return; }
        double h = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, e.values[0]);
        height = Double.isNaN(height) ? h : height + (h - height) * 0.25;
    }

    /** Metres climbed over the last 150 m of road, or NaN without a pressure sensor. */
    private double rise(double moved) {
        if (Double.isNaN(height)) return Double.NaN;
        driven += moved;
        climb.add(new double[]{driven, height});
        while (climb.size() > 1 && driven - climb.peek()[0] > 150) climb.poll();
        return height - climb.peek()[1];
    }

    @Override public void onProviderDisabled(String p) { d.note = "Turn on location"; d.speed = -1; }
    @Override public void onProviderEnabled(String p) { d.note = "Waiting for GPS"; }
    @Override public void onStatusChanged(String p, int s, Bundle b) { }

    @Override public void onLocationChanged(Location l) {
        long now = SystemClock.elapsedRealtime();
        if (l.hasAccuracy() && l.getAccuracy() > 80) return;
        lastLat = l.getLatitude();
        lastLon = l.getLongitude();
        if (geo == null || Math.abs(geo.y(lastLat)) > 60000 || Math.abs(geo.x(lastLon)) > 60000) {
            geo = new Geo(lastLat, lastLon);
            map = null; match = null; nextLoad = 0; fixAt = 0; plan = null; climb.clear();
        }
        double x = geo.x(lastLon), y = geo.y(lastLat);
        double v = l.hasSpeed() ? l.getSpeed() : fixAt == 0 ? 0 : Math.hypot(x - fx, y - fy) * 1000 / Math.max(300, now - fixAt);
        speed = v < 0.7 ? 0 : v;
        if (l.hasSpeed()) accel.speed(v, l.getElapsedRealtimeNanos() / 1000000);
        // Some receivers report a bearing they are not sure of; the direction actually travelled is better then.
        boolean sure = l.hasBearing() && (!l.hasBearingAccuracy() || l.getBearingAccuracyDegrees() < 25);
        if (sure && speed > 1.5) heading = l.getBearing();
        double moved = Math.hypot(x - ax, y - ay);
        if (fixAt == 0 || moved > 8) {
            if (!sure && fixAt != 0 && moved < 200) heading = Geo.heading(x - ax, y - ay);
            ax = x; ay = y;
        }
        double rise = rise(fixAt == 0 || speed == 0 ? 0 : Math.hypot(x - fx, y - fy));
        fx = x; fy = y;
        fixAt = now;
        d.note = null;

        loadMap(now);
        // Before the car has moved there is no direction yet, but Maps says "Head southwest".
        double look = Double.isNaN(heading) && NavListener.nav != null ? Geo.compass(NavListener.nav.road) : heading;
        match = map == null ? null : map.match(x, y, look, match, plan(), rise);
        d.limit = match == null ? 0 : map.limit(match);
        d.here = match == null ? "" : map.ways[match.way].name;
        chooseNav(now);
        layPath(now);
        warn();
        if (d.over() && prefs.on("beep", true) && now - overAt > 20000) { overAt = now; Voice.beep(); }
        else if (!d.over() && overAt != 0 && now - overAt > 5000) overAt = 0;
    }

    private void loadMap(long now) {
        if (loading || now < nextLoad || !prefs.on("net", true)) return;
        boolean fast = speed > 24;
        if (map != null && Math.hypot(fx - map.cx, fy - map.cy) < map.radius * 0.5) return;
        loading = true;
        final Geo g = geo;
        final double lat = lastLat, lon = lastLon;
        io.execute(() -> {
            RoadMap m = null;
            try { m = Net.roads(g, lat, lon, fast); } catch (Exception ignored) { }
            final RoadMap got = m;
            main.post(() -> {
                loading = false;
                nextLoad = SystemClock.elapsedRealtime() + (got == null ? 15000 : 3000);
                if (got != null && g == geo) { match = got.carry(map, match); map = got; }
            });
        });
    }

    /** Whichever navigation was started last wins. */
    private void chooseNav(long now) {
        Nav m = NavListener.nav;
        if (m != null && seen == null && route != null) route = null;
        seen = m;
        if (route == null) { d.nav = m; return; }
        route.move(geo, fx, fy);
        if (route.left() < 25) {
            say("You have arrived");
            route = null; d.nav = null;
            return;
        }
        offCount = route.off > 45 ? offCount + 1 : 0;
        if (offCount > 4 && !routing && now > nextRoute) reroute(now);

        int i = route.next();
        Route.Step s = route.steps[i];
        Nav n = new Nav();
        n.source = Nav.OWN;
        n.turn = s.turn;
        n.road = s.turn == Turn.ARRIVE ? route.to.name : s.road;
        n.metres = Math.max(0, s.at - route.along);
        n.dist = Fmt.dist(n.metres, d.miles, prefs.yards());
        if (i + 1 < route.steps.length && route.steps[i + 1].at - s.at < 250 && route.notable(i + 1)) n.then = route.steps[i + 1].turn;
        if (n.metres < 500) n.lanes = s.lanes;
        n.remain = Fmt.dist(route.left(), d.miles, prefs.yards());
        double sec = route.secondsLeft();
        n.duration = Math.max(1, Math.round(sec / 60)) + " min";
        n.eta = DateFormat.getTimeFormat(c).format(System.currentTimeMillis() + (long) (sec * 1000));
        n.at = now;
        d.nav = n;

        // Early, near, now. A bit is set once each has been spoken, so none repeats.
        double near = Math.max(120, speed * 12), at = Math.max(25, speed * 3.5);
        int stage = n.metres < at ? 4 : n.metres < near ? 2 : n.metres < near * 3.5 && n.metres > near * 2 ? 1 : 0;
        if (stage > 0 && (s.said & stage) == 0) {
            s.said |= stage | (stage - 1);
            String what = Turn.say(s.turn, s.exit);
            if (s.turn != Turn.ARRIVE && !s.road.isEmpty()) what += (s.turn & Turn.ROUNDABOUT) != 0 ? ", onto " + s.road : " onto " + s.road;
            say(stage == 4 ? what : "In " + spoken(n.dist) + ", " + what.substring(0, 1).toLowerCase() + what.substring(1));
        }
    }

    static String spoken(String dist) {
        return dist.replace(" km", " kilometers").replace(" mi", " miles").replace(" ft", " feet").replace(" yd", " yards").replaceAll(" m$", " meters");
    }

    private void reroute(long now) {
        routing = true;
        nextRoute = now + 12000;
        final Net.Place to = route.to;
        final double lat = lastLat, lon = lastLon, h = heading;
        io.execute(() -> {
            Route r = null;
            try { r = Net.route(lat, lon, h, to, null); } catch (Exception ignored) { }
            final Route got = r;
            main.post(() -> {
                routing = false;
                if (got != null && route != null && route.to == to) { route = got; offCount = 0; say("New route"); }
            });
        });
    }

    /** The road the driver is expected to take, or null. */
    private Line plan() {
        if (route != null) return route.off < 45 ? route.line : null;
        if (guideOk && guide != null) return guide.line;
        if (plan != null) { double[] p = plan.project(fx, fy); if (p[1] > 30 || p[0] > plan.len() - 10) plan = null; }
        return plan;
    }

    /** Builds the road that the display draws in front of the car. */
    private void layPath(long now) {
        double[] at = {-1};
        pathFrom = RoadMap.BACK;
        double want = d.nav == null ? 0 : Turn.angle(d.nav.turn), in = turnIn(now);
        if (route != null && route.off < 45) {
            d.path = route.ahead(900);
            if (d.nav != null && d.nav.metres < 900) at[0] = RoadMap.BACK + d.nav.metres;
        } else if (guideOk = guided(now, in, at)) {
            d.path = guide.ahead(900);
        } else if (match != null) {
            d.path = map.ahead(match, 900, d.nav == null ? 0 : d.nav.turn, in, at);
            if (at[0] > 0 && at[0] < RoadMap.BACK + 150) plan = d.path;
        } else if (!Double.isNaN(heading)) {
            Line l = new Line();
            l.add(fx - Math.sin(Math.toRadians(heading)) * RoadMap.BACK, fy - Math.cos(Math.toRadians(heading)) * RoadMap.BACK);
            l.go(heading, RoadMap.BACK + 900);
            if (want != 0 && in >= 0 && in < 900) RoadMap.bend(l, RoadMap.BACK + in, want, at);
            d.path = l;
        } else d.path = null;
        d.turnAt = at[0];
        d.streets = map == null ? new float[0] : map.near(fx, fy, 450);
        d.bumps = onPath(map == null || !prefs.on("bumps", true) ? null : map.bumps, 3);    // bumps are mapped on the street itself
        d.cams = onPath(map == null || !prefs.cameras() ? null : map.cams, 22);
    }

    /** Only the signs beside the road in front matter. */
    private double[][] onPath(double[][] all, double beside) {
        java.util.ArrayList<double[]> r = new java.util.ArrayList<>();
        if (all != null && d.path != null) for (double[] p : all)
            if (Math.hypot(p[0] - fx, p[1] - fy) < 900 && d.path.project(p[0], p[1])[1] <= beside) r.add(p);
        return r.toArray(new double[0][]);
    }

    /** True when the route to Maps' destination fits Maps' next step. Fetches a better one when it does not. */
    private boolean guided(long now, double in, double[] at) {
        extraLanes = null;
        extraThen = extraTurn = Turn.NONE;
        if (d.nav == null || guideTo == null) return false;
        int k = -1;
        if (guide != null) {
            guide.move(geo, fx, fy);
            if (guide.off < 45) k = guide.same(d.nav.turn, in);
        }
        guideMiss = k < 0 ? guideMiss + 1 : 0;
        if (k < 0) {
            if (!guiding && now > nextGuide && (guide == null || guideMiss > 3)) fetchGuide(now, in);
            return false;
        }
        if (k > 0) {
            Route.Step s = guide.steps[k];
            if (s.at - guide.along < 900) at[0] = RoadMap.BACK + s.at - guide.along;
            extraTurn = d.nav.turn;
            if (s.at - guide.along < 500) extraLanes = s.lanes;
            if (k + 1 < guide.steps.length && guide.steps[k + 1].at - s.at < 250 && guide.notable(k + 1)) extraThen = guide.steps[k + 1].turn;
        }
        return true;
    }

    private void fetchGuide(long now, double in) {
        guiding = true;
        nextGuide = now + 15000;
        final Net.Place to = guideTo;
        final double lat = lastLat, lon = lastLon, h = speed > 1.5 ? heading : Double.NaN;
        // Make the route take Maps' next turn: pass a point just behind it.
        double[] via = null;
        if (match != null && Turn.bends(d.nav.turn) && in >= 0 && in < 900) {
            double[] t = {-1};
            Line l = map.ahead(match, 900, d.nav.turn, in, t);
            if (t[0] > 0) via = new double[]{geo.lat(l.yAt(t[0] + 40)), geo.lon(l.xAt(t[0] + 40))};
        }
        final double[] pass = via;
        io.execute(() -> {
            Route r = null;
            try { r = Net.route(lat, lon, h, to, pass); } catch (Exception ignored) { }
            final Route got = r;
            main.post(() -> {
                guiding = false;
                if (got != null && guideTo == to) { guide = got; guideMiss = 0; }
            });
        });
    }

    /** Maps updates its distance in steps, so the time since the last update is filled in from the speed. */
    private double turnIn(long now) {
        Nav n = d.nav;
        if (n == null || n.metres < 0) return -1;
        return Math.max(0, n.metres - speed * Math.min(20, (now - n.at) / 1000.0));
    }

    /** Up onto the flyover or not? Only answered where the way is known: on a route, or right at Maps' next turn. */
    private boolean level() {
        if (map == null || d.path == null || !prefs.on("levels", true)) return false;
        double reach = Math.max(250, speed * 18);
        Levels.Next n = map.levels.next(d.path, RoadMap.BACK - 8, RoadMap.BACK + reach);
        if (n == null) return false;
        boolean known = route != null ? route.off < 45 : guideOk;
        if (!known && (d.turnAt <= 0 || Math.abs(n.at - d.turnAt) > 40)) return false;
        double x = d.path.xAt(n.at), y = d.path.yAt(n.at), in = Math.max(0, n.at - RoadMap.BACK);
        if (Math.hypot(x - levelX, y - levelY) > 5) { levelX = x; levelY = y; levelSaid = 0; d.alertFrom = Math.max(1, in); }
        else if (d.alert == 0 && d.alertFrom < in) d.alertFrom = in;
        d.alert = n.kind;
        d.alertIn = in;
        d.alertLimit = 0;
        int stage = in < Math.max(60, speed * 5) ? 2 : 1;
        if (levelSaid < stage && speed > 1) {
            String what = Levels.say(n.kind);
            say(stage == 2 ? what : "In " + spoken(Fmt.dist(in, d.miles, prefs.yards())) + ", " + what.substring(0, 1).toLowerCase() + what.substring(1));
            levelSaid = stage;
        }
        return true;
    }

    private void warn() {
        d.alert = 0;
        if (level()) return;
        if (d.path == null || speed < 2) return;
        double[] best = null;
        double left = 1e9;
        for (int kind = HudData.CAMERA; kind <= HudData.BUMP; kind++) {
            boolean cam = kind == HudData.CAMERA;
            double reach = cam ? Math.min(850, Math.max(300, speed * 25)) : Math.max(70, speed * 8);
            for (double[] p : cam ? d.cams : d.bumps) {
                if (Math.hypot(p[0] - fx, p[1] - fy) > reach) continue;
                double[] on = d.path.project(p[0], p[1]);
                double in = on[0] - RoadMap.BACK;
                if (in < 5 || in > reach || in >= left) continue;
                if (cam || d.alert != HudData.CAMERA) { best = p; left = in; d.alert = kind; }
            }
        }
        if (best == null) return;
        d.alertLimit = (int) best[2];
        if (best != warned) {
            warned = best;
            d.alertFrom = left;
            Voice.beep();
            say(d.alert == HudData.CAMERA ? "Speed camera in " + spoken(Fmt.dist(left, d.miles, prefs.yards())) : "Speed bump ahead");
        }
        d.alertIn = left;
    }

    private void say(String s) { if (voice != null) voice.say(s); }

    @Override public HudData frame(long now) {
        double dt = lastFrame == 0 ? 0 : Math.min(0.25, (now - lastFrame) / 1000.0);
        lastFrame = now;
        double age = (now - fixAt) / 1000.0;
        if (fixAt != 0 && age > 5) { d.speed = -1; if (d.note == null) d.note = "Waiting for GPS"; }
        else if (fixAt != 0) {
            shown += (speed - shown) * (1 - Math.exp(-dt / 0.35));
            d.speed = shown;
            d.travelled += shown * dt;
        }
        if (route == null) {
            d.nav = NavListener.nav;
            if (d.nav != null && extraTurn != Turn.NONE && d.nav.turn == extraTurn) { d.nav.lanes = extraLanes; d.nav.then = extraThen; }
        }
        d.turnIn = turnIn(now);

        if (fixAt != 0) {
            double go = speed * Math.min(age, 3), tx, ty, th;
            if (d.path != null) {
                double s = pathFrom + go;
                tx = d.path.xAt(s); ty = d.path.yAt(s);
                th = Geo.heading(d.path.xAt(s + 9) - d.path.xAt(s - 5), d.path.yAt(s + 9) - d.path.yAt(s - 5));
            } else { tx = fx; ty = fy; th = Double.isNaN(heading) ? 0 : heading; }
            double k = Math.hypot(tx - d.ex, ty - d.ey) > 60 ? 1 : 1 - Math.exp(-dt / 0.4);
            d.ex += (tx - d.ex) * k;
            d.ey += (ty - d.ey) * k;
            d.eh = Geo.wrap(d.eh + Geo.wrap(th - d.eh) * k);
            if (d.alert != 0 && d.alertIn > 0) d.alertIn = Math.max(0, d.alertIn - shown * dt);
        }
        d.accel = accel.value(now);
        if (obd != null) { d.rpm = obd.rpm; d.temp = obd.temp; d.throttle = obd.throttle; d.volts = obd.volts; }
        if (now > songCheck) { songCheck = now + 1500; music(); }
        return d;
    }

    /** What is playing. Android allows this through the same permission that reads Google Maps. */
    private void music() {
        d.song = null;
        if (!NavListener.connected || !prefs.on("music", true)) return;
        try {
            MediaSessionManager m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> all = m.getActiveSessions(new ComponentName(c, NavListener.class));
            for (MediaController s : all) {
                PlaybackState st = s.getPlaybackState();
                MediaMetadata md = s.getMetadata();
                if (st == null || md == null || st.getState() != PlaybackState.STATE_PLAYING) continue;
                d.song = md.getString(MediaMetadata.METADATA_KEY_TITLE);
                d.artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                long len = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
                double pos = st.getPosition() + (SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed();
                d.songAt = len > 0 ? (float) Math.max(0, Math.min(1, pos / len)) : -1;
                return;
            }
        } catch (SecurityException ignored) { }
    }
}
