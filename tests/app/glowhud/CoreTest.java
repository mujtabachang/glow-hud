package app.glowhud;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

/** Plain checks for the parts that need no phone. Run with tests/run.sh */
public class CoreTest {
    static int bad, good;

    static void eq(String what, Object want, Object got) {
        if (Objects.equals(String.valueOf(want), String.valueOf(got))) good++;
        else { bad++; System.out.println("FAIL " + what + ": wanted <" + want + "> got <" + got + ">"); }
    }
    static void near(String what, double want, double got, double tol) {
        if (Math.abs(want - got) <= tol) good++;
        else { bad++; System.out.println("FAIL " + what + ": wanted " + want + " got " + got); }
    }

    static void maps(String name, String[] in, String dist, double m, String road, String eta, String remain, String dur, int turn) {
        MapsParser p = MapsParser.parse(in);
        eq(name + " dist", dist, p.dist); near(name + " metres", m, p.metres, Math.max(0.5, m * 0.001));
        eq(name + " road", road, p.road); eq(name + " eta", eta, p.eta);
        eq(name + " remain", remain, p.remain); eq(name + " duration", dur, p.duration); eq(name + " turn", turn, p.turn);
    }
    static String[] f(String... s) { return s; }

    static BufferedImage canvas;
    static Graphics2D g(int size) {
        canvas = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.scale(size / 24.0, size / 24.0);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
        return g;
    }
    static void head(Graphics2D g, double x, double y, double deg) {
        AffineTransform o = g.getTransform();
        g.translate(x, y); g.rotate(Math.toRadians(deg));
        Path2D p = new Path2D.Double();
        p.moveTo(0, -5); p.lineTo(4.4, 1); p.lineTo(-4.4, 1); p.closePath();
        g.fill(p); g.setTransform(o);
    }
    static int read() {
        int s = canvas.getWidth();
        return ArrowReader.read(canvas.getRGB(0, 0, s, s, null, 0, s), s, s);
    }
    /** stem from the bottom to (12,14), then a leg at an angle, then a head */
    static void arrow(Graphics2D g, double x, double deg, double leg) {
        double a = Math.toRadians(deg), ex = x + Math.sin(a) * leg, ey = 12 - Math.cos(a) * leg;
        Path2D p = new Path2D.Double();
        p.moveTo(x, 22); p.lineTo(x, 14); p.quadTo(x, 12, x + Math.sin(a) * 2, 12 - Math.cos(a) * 2); p.lineTo(ex, ey);
        g.draw(p); head(g, ex, ey, deg);
    }

    static RoadMap.Way way(String name, boolean oneway, int limit, double... xy) {
        RoadMap.Way w = new RoadMap.Way();
        w.name = name; w.oneway = oneway; w.fwd = w.back = limit;
        w.x = new double[xy.length / 2]; w.y = new double[xy.length / 2];
        for (int i = 0; i < w.x.length; i++) { w.x[i] = xy[2 * i]; w.y[i] = xy[2 * i + 1]; }
        return w;
    }

    public static void main(String[] args) {
        maps("current uk", f("100 yd", "High St towards Leeds", "13 min · 4.6 mi · 11:55 ETA"),
                "100 yd", 91.4, "High St towards Leeds", "11:55", "4.6 mi", "13 min", 0);
        maps("current us, nbsp", f("0.5\u00a0mi", "Fairfax Ave", "4\u00a0min\u00a0·\u00a00.9\u00a0mi\u00a0·\u00a03:28\u202fPM ETA"),
                "0.5 mi", 804.7, "Fairfax Ave", "3:28 PM", "0.9 mi", "4 min", 0);
        maps("title with street", f("200 m - Turn left onto Main Street", null, "1 hr 5 min · 62 km · 18:40"),
                "200 m", 200, "Main Street", "18:40", "62 km", "1 hr 5 min", Turn.LEFT);
        maps("words first", f("Turn right in 1,200 ft", "Oak Road", "9 min • 3.1 mi • 8:05 am"),
                "1,200 ft", 365.8, "Turn right", "8:05 am", "3.1 mi", "9 min", Turn.RIGHT);
        maps("decimal comma", f("1,2 km", "Hauptstraße", "12 Min. · 8,4 km · 14:05"),
                "1,2 km", 1200, "Hauptstraße", "14:05", "8,4 km", "12 Min.", 0);
        maps("urdu", f("۳۰۰ میٹر", "مرکزی سڑک", "۱۲ منٹ · ۵٫۲ کلومیٹر · ۴:۱۵"),
                "300 میٹر", 300, "مرکزی سڑک", "4:15", "5.2 کلومیٹر", "12 منٹ", 0);
        maps("arabic", f("\u200f٢٠٠ م", "شارع الملك", "٧ د · ٣٫١ كم · ١٠:٢٠"),
                "200 م", 200, "شارع الملك", "10:20", "3.1 كم", "7 د", 0);
        maps("trip on two lines", f("350 m", "Slight right onto M4", null, "25 min\n31 km\n09:12"),
                "350 m", 350, "M4", "09:12", "31 km", "25 min", Turn.SLIGHT_RIGHT);
        maps("roundabout", f("400 m", "At the roundabout, take the 2nd exit onto A40", "3 min · 2 km · 17:01"),
                "400 m", 400, "A40", "17:01", "2 km", "3 min", Turn.STRAIGHT | Turn.ROUNDABOUT);
        maps("street with number and M", f("80 ft", "25 M St", "3 min · 0.4 mi · 5:01 PM"),
                "80 ft", 24.4, "25 M St", "5:01 PM", "0.4 mi", "3 min", 0);
        eq("rerouting is not a turn", false, MapsParser.parse("Rerouting...", null).valid());
        eq("timeline notice ignored", false, MapsParser.parse("Your Timeline is ready", "See your week").valid());
        eq("words keep left", Turn.SLIGHT_LEFT, Turn.fromWords("Keep left at the fork"));
        eq("words uturn", Turn.UTURN_RIGHT, Turn.fromWords("Make a U-turn to the right "));
        eq("street with Left in name", 0, Turn.fromWords("Leftwich Road"));

        for (int size : new int[]{48, 96, 168, 256}) {
            Graphics2D g = g(size); g.draw(new Line2D.Double(12, 22, 12, 8)); head(g, 12, 7, 0);
            eq("arrow straight " + size, Turn.STRAIGHT, read());
            g = g(size); g.setStroke(new BasicStroke(2.4f, 0, 0, 1, new float[]{2.6f, 1.2f}, 0)); g.draw(new Line2D.Double(12, 22, 12, 8)); head(g, 12, 7, 0);
            eq("arrow dashed " + size, Turn.STRAIGHT, read());
            g = g(size); arrow(g, 17, -90, 9); eq("arrow left " + size, Turn.LEFT, read());
            g = g(size); arrow(g, 7, 90, 9); eq("arrow right " + size, Turn.RIGHT, read());
            g = g(size); arrow(g, 15, -45, 6); eq("arrow slight left " + size, Turn.SLIGHT_LEFT, read());
            g = g(size); arrow(g, 9, 45, 6); eq("arrow slight right " + size, Turn.SLIGHT_RIGHT, read());
            g = g(size); g.draw(new Arc2D.Double(7, 4, 10, 10, 0, 180, Arc2D.OPEN)); g.draw(new Line2D.Double(17, 9, 17, 22)); g.draw(new Line2D.Double(7, 9, 7, 14)); head(g, 7, 15, 180);
            eq("arrow uturn left " + size, Turn.UTURN_LEFT, read());
            g = g(size); g.draw(new Ellipse2D.Double(8, 8, 8, 8)); g.draw(new Line2D.Double(12, 22, 12, 16)); g.draw(new Line2D.Double(16, 12, 18, 12)); head(g, 18, 12, 90);
            eq("arrow roundabout right " + size, Turn.RIGHT | Turn.ROUNDABOUT, read());
            g = g(size); g.draw(new Arc2D.Double(7, 4, 10, 10, 0, 180, Arc2D.OPEN)); g.draw(new Line2D.Double(7, 9, 7, 22)); g.draw(new Line2D.Double(17, 9, 17, 14)); head(g, 17, 15, 180);
            eq("arrow uturn right " + size, Turn.UTURN_RIGHT, read());
            g = g(size); g.draw(new Ellipse2D.Double(8, 9, 8, 8)); g.draw(new Line2D.Double(12, 23, 12, 17)); g.draw(new Line2D.Double(12, 9, 12, 7)); head(g, 12, 7, 0);
            eq("arrow roundabout straight " + size, Turn.STRAIGHT | Turn.ROUNDABOUT, read());
            g = g(size); g.draw(new Ellipse2D.Double(8, 8, 8, 8)); g.draw(new Line2D.Double(12, 22, 12, 16)); g.draw(new Line2D.Double(8, 12, 6, 12)); head(g, 6, 12, -90);
            eq("arrow roundabout left " + size, Turn.LEFT | Turn.ROUNDABOUT, read());
            g = g(size); g.setColor(new Color(0x0F9D58)); g.fill(new Ellipse2D.Double(0, 0, 24, 24)); g.setColor(Color.WHITE);
            g.translate(4, 4); g.scale(16 / 24.0, 16 / 24.0); arrow(g, 17, -90, 9);
            eq("arrow left on badge " + size, Turn.LEFT, read());
            g = g(size); Path2D pin = new Path2D.Double(); pin.moveTo(12, 22); pin.curveTo(5, 13, 5, 11, 5, 9); pin.curveTo(5, 0, 19, 0, 19, 9); pin.curveTo(19, 11, 19, 13, 12, 22); pin.closePath();
            Area a = new Area(pin); a.subtract(new Area(new Ellipse2D.Double(9.2, 6.2, 5.6, 5.6))); g.fill(a);
            eq("arrow pin " + size, Turn.ARRIVE, read());
        }
        eq("empty picture", 0, ArrowReader.read(new int[96 * 96], 96, 96));

        // Main Street runs north, split in two pieces at y=200. Oak crosses at 200, Elm goes right at 320.
        List<RoadMap.Way> ways = List.of(
                way("Main Street", false, 50, 0, -100, 0, 0, 0, 200), way("Main Street", false, 30, 0, 200, 0, 320, 0, 900),
                way("Oak", false, 40, -300, 200, 0, 200, 300, 200), way("Elm", false, 0, 0, 320, 300, 330),
                way("Wrong Way", true, 0, -200, 330, 0, 320));
        RoadMap map = new RoadMap(ways);
        RoadMap.Match m = map.match(4, 50, 3, null, null, Double.NaN);
        eq("matched street", "Main Street", map.ways[m.way].name); eq("limit", 50, map.limit(m));
        double[] at = {0};
        Line l = map.ahead(m, 600, 0, -1, at);
        near("straight road goes on through the split", 600 + RoadMap.BACK, l.len(), 1); near("stays on Main", 0, l.xAt(l.len()), 0.5);
        l = map.ahead(m, 600, Turn.LEFT, 160, at);
        near("left turn at Oak", RoadMap.BACK + 150, at[0], 1); near("left goes west", -90, l.headingAt(at[0] + 50), 3);
        l = map.ahead(m, 600, Turn.RIGHT, 262, at);
        near("right turn at Elm", RoadMap.BACK + 270, at[0], 1); near("right goes east", 88, l.headingAt(at[0] + 50), 4);
        l = map.ahead(m, 600, Turn.LEFT, 268, at);
        near("no left into a one-way street: drawn bend instead", RoadMap.BACK + 268, at[0], 1);
        l = map.ahead(m, 600, Turn.LEFT, 450, at);
        near("no street there: drawn bend", RoadMap.BACK + 450, at[0], 1); near("drawn bend heads west", -90, l.headingAt(at[0] + 60), 3);
        m = map.match(3, 100, 181, null, null, Double.NaN);
        near("southbound looks south", 180, Math.abs(map.ahead(m, 60, 0, -1, at).headingAt(30)), 1);
        eq("far from any street", null, map.match(500, 700, 0, null, null, Double.NaN));
        eq("maxspeed mph", 48, RoadMap.maxspeed("30 mph")); eq("maxspeed none", 0, RoadMap.maxspeed("none"));
        eq("maxspeed zone", 0, RoadMap.maxspeed("RU:urban")); eq("maxspeed km/h", 50, RoadMap.maxspeed("50"));

        eq("compass", 225.0, Geo.compass("Head southwest")); eq("compass toward", 0.0, Geo.compass("Head north on Mill Rd")); eq("no compass", Double.NaN, Geo.compass("Headley Road"));
        String base = "https://www.google.com/maps/";
        eq("link place", "[1.2345822, 2.3456203]", Arrays.toString(Links.point(base + "place/Blue+Cafe+Men's/@1.234587,2.3430454,718m/data=!3m2!1e3!4b1!4m6!3m5!1s0x3e2:0xba!8m2!3d1.2345822!4d2.3456203!16s%2Fg?entry=tts")));
        eq("link south and west", "[-1.5398231, -2.774047]", Arrays.toString(Links.point(base + "place/Shop/@-1.1,-2.1,17z/data=!8m2!3d-1.5398231!4d-2.774047")));
        String dir = base + "dir/Pantheon/Vatican+City/@41.9104795,12.4867194,14.25z/am=t/data=!3m1!5s0x1:0x5!4m14!2m2!1d12.4768729!2d41.8986108!1m5!2m2!1d12.4536007!2d41.9021788!3e2?coh=277533";
        eq("link route ends at last stop", "[41.9021788, 12.4536007]", Arrays.toString(Links.point(dir))); eq("link route name", "Vatican City", Links.name(dir));
        String and = base + "place/Example+Motor+Club,+Via+Esempio,+62,+00100+Esempio+EX/data=!4m2!3m1!1s0x1234567890abcdef:0xfedcba0987654321!17m2!4m1!1e3?entry=gps";
        eq("android link has no point", "null", Arrays.toString(Links.point(and))); eq("android link address", "Example Motor Club, Via Esempio, 62, 00100 Esempio EX", Links.name(and));
        eq("old link address", "Corner Noodle House, 4 Chome-8-5 Example", Links.name("https://maps.google.com/?q=Corner+Noodle+House,+4+Chome-8-5+Example&ftid=0x6:0x7"));
        eq("dropped pin", "[1.25, 2.5]", Arrays.toString(Links.point("https://maps.google.com/?q=1.25,2.5&entry=gps")));
        eq("short link needs opening", "null null", Links.point("https://maps.app.goo.gl/abc") + " " + Links.name("https://maps.app.goo.gl/abc"));
        eq("shared title", "Blue Cafe", Links.title("Blue Cafe\nMain Road\n\nhttps://maps.app.goo.gl/abc?g_st=ac")); eq("shared url", "https://maps.app.goo.gl/abc?g_st=ac", Links.url("Blue Cafe\nhttps://maps.app.goo.gl/abc?g_st=ac"));

        for (String[] v : new String[][]{{"v1.4", "1.3"}, {"1.10", "1.9"}, {"1.2.1", "1.2"}, {"2", "1.9.9"}, {"v1.4.1-beta", "1.4"}})
            { check(v[0] + " is newer than " + v[1], Version.newer(v[0], v[1])); check(v[1] + " is not newer than " + v[0], !Version.newer(v[1], v[0])); }
        for (String v : new String[]{"1.4", "v1.4", "1.4.0", "", "latest", null, "99999999999"}) check("not an update: " + v, !Version.newer(v, "1.4"));
        eq("cameras in Germany: the user decides", Cameras.ASK, Cameras.rule("DE"));
        for (String c : new String[]{"CH", "FR"}) eq("cameras off in " + c, Cameras.OFF, Cameras.rule(c));
        for (String c : new String[]{"AT", "GB", "EC", "", null}) eq("cameras allowed: " + c, Cameras.ON, Cameras.rule(c));
        flyovers();
        accel();
        ramps();

        double[] rpm = {0};
        eq("obd rpm", 1726.0, ObdParser.value("41 0C 1A F8 \r\r>", 0x0C)); eq("obd coolant", 83.0, ObdParser.value("41057B>", 0x05));
        eq("obd throttle", 100.0, ObdParser.value("SEARCHING...\r4111FF\r>", 0x11)); eq("obd none", Double.NaN, ObdParser.value("NO DATA\r>", 0x0C));
        eq("obd volts", 14.3, ObdParser.volts("14.3V\r\r>")); eq("obd volts bad", Double.NaN, ObdParser.volts("?\r>"));

        double[][] pl = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@");
        near("polyline lat", 43.252, pl[0][2], 1e-6); near("polyline lon", -126.453, pl[1][2], 1e-6);
        eq("km/h far", "1.2 km", Fmt.dist(1234, false, false)); eq("m rounded", "350 m", Fmt.dist(362, false, false));
        eq("feet", "800 ft", Fmt.dist(246, true, false)); eq("yards", "250 yd", Fmt.dist(246, true, true)); eq("miles", "1.1 mi", Fmt.dist(1770, true, false));

        System.out.println(good + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }

    static RoadMap.Way way(long id, String name, int level, double... xy) {
        RoadMap.Way w = new RoadMap.Way();
        w.id = id; w.name = name; w.level = level; w.oneway = true;
        w.x = new double[xy.length / 2]; w.y = new double[xy.length / 2];
        for (int i = 0; i < w.x.length; i++) { w.x[i] = xy[2 * i]; w.y[i] = xy[2 * i + 1]; }
        return w;
    }

    static RoadMap split(int level, boolean swap) {
        java.util.List<RoadMap.Way> l = new java.util.ArrayList<>(Arrays.asList(way(1, "Main", 0, 0, -500, 0, 0), way(2, "High", level, 0, 0, 3, 60, 6, 120, 6, 600), way(3, "Low", 0, 0, 0, -1, 60, 0, 120, 0, 600)));
        if (swap) java.util.Collections.reverse(l);
        return new RoadMap(l);
    }

    /** Drives up the middle between two roads 6 m apart, so only the other evidence can tell them apart. */
    static String drive(RoadMap m, Line plan, double top, RoadMap reload) {
        RoadMap.Match k = null;
        for (double y = -200; y < 400; y += 14) {
            double h = Math.max(0, Math.min(1, y / 130)) * top, was = Math.max(0, Math.min(1, (y - 150) / 130)) * top;
            k = m.match(y < 0 ? 0 : Math.min(3, y / 40), y, 0, k, plan, Double.isNaN(top) ? Double.NaN : h - was);
            if (reload != null && y > 250) { k = reload.carry(m, k); m = reload; reload = null; }
        }
        return m.ways[k.way].name;
    }

    static void flyovers() {
        RoadMap up = split(1, false), dn = split(-1, false);
        Line high = new Line(), low = new Line();
        for (double[] p : new double[][]{{0, -300}, {0, 0}, {3, 60}, {6, 120}, {6, 600}}) high.add(p[0], p[1]);
        for (double[] p : new double[][]{{0, -300}, {0, 0}, {-1, 60}, {0, 120}, {0, 600}}) low.add(p[0], p[1]);
        eq("splits found", 1, up.levels.count());
        eq("sign up", Levels.UP, up.levels.next(high, 0, 600).kind); eq("sign stay down", Levels.UNDER, up.levels.next(low, 0, 600).kind);
        eq("sign underpass", Levels.DOWN, dn.levels.next(high, 0, 600).kind); eq("sign stay up", Levels.OVER, dn.levels.next(low, 0, 600).kind);
        eq("sign place", 300L, Math.round(up.levels.next(high, 0, 600).at)); eq("sign name", "High", up.levels.next(low, 0, 600).name);
        eq("sign out of reach", null, up.levels.next(high, 0, 200)); eq("sign passed", null, up.levels.next(high, 310, 600));
        eq("no sign on flat roads", 0, split(0, false).levels.count());
        eq("height says up", "High", drive(up, null, 6.5, null)); eq("height says flat", "Low", drive(up, null, 0, null));
        eq("height says down", "High", drive(dn, null, -5, null));
        eq("route decides up", "High", drive(up, high, Double.NaN, null)); eq("route decides down", "Low", drive(up, low, Double.NaN, null));
        eq("height beats route", "Low", drive(up, high, 0, null));
        eq("level kept on new map", "High", drive(up, null, 6.5, split(1, true))); eq("ground kept on new map", "Low", drive(up, null, 0, split(1, true)));
        RoadMap.Match m = up.match(0, -100, 0, null, null, Double.NaN);
        double[] at = {0};
        eq("shallow ramp right", 6L, Math.round(up.ahead(m, 900, Turn.SLIGHT_RIGHT, 100, at).xAt(400))); eq("ramp place", 115L, Math.round(at[0]));
        eq("shallow keep left", 0L, Math.round(up.ahead(m, 900, Turn.SLIGHT_LEFT, 90, at).xAt(400)));
    }

    /** A made-up drive: town speeds, bends, bumps, noise, with the phone turned and tilted on the dash. */
    static void accel() {
        for (int yaw = 0; yaw < 360; yaw += 60) {
            Random r = new Random(yaw);
            Accel m = new Accel();
            double tilt = Math.toRadians(12), v = 0, err = 0, late = 0; int n = 0, sign = 0, big = 0; long learned = -1;
            double turned = Math.toRadians(yaw);
            double[] hist = new double[12];
            for (int i = 0; i < 20 * 180; i++) {                       // 20 a second for three minutes
                long ms = 100000 + i * 50L; double t = i / 20.0;
                if (i == 20 * 110) turned += Math.PI;                   // the phone is put back the other way round
                double a = t % 40 < 8 ? 1.6 : t % 40 < 20 ? 0.4 * Math.sin(t) : t % 40 < 26 ? -2.1 : 0;
                if (v + a * 0.05 < 0) a = -v / 0.05;
                v += a * 0.05;
                double side = v > 3 ? 1.5 * Math.sin(t / 3) : 0, f = a + r.nextGaussian() * 0.5, s = side + r.nextGaussian() * 0.5, up = r.nextGaussian() * 1.2;
                // car directions to phone directions: turn around the vertical, then tilt
                double x = f * Math.sin(turned) + s * Math.cos(turned), y = f * Math.cos(turned) - s * Math.sin(turned);
                m.gravity(0, 9.81 * Math.sin(tilt), 9.81 * Math.cos(tilt));
                m.motion(x, y * Math.cos(tilt) + up * Math.sin(tilt), -y * Math.sin(tilt) + up * Math.cos(tilt), ms);
                hist[i % 12] = v;
                if (i % 20 == 0) m.speed(Math.max(0, hist[(i + 6) % 12] + r.nextGaussian() * 0.12), ms);     // GPS is 0.3 s late
                if (m.ready() && learned < 0) learned = i / 20;
                boolean settled = t > 45 && t < 110 || t > 150;
                if (!settled) continue;
                double e = m.value(ms) - a; err += e * e; n++;
                if (Math.abs(a) > 1.5 && t % 40 % 20 > 1) { big++; if (m.value(ms) * a > 0) sign++; }
            }
            check("accel learned, phone turned " + yaw + " (" + learned + " s)", learned >= 0 && learned < 45);
            check("accel error, phone turned " + yaw + " (" + Math.sqrt(err / n) + ")", Math.sqrt(err / n) < 0.45);
            check("accel or brake, phone turned " + yaw + " (" + sign + " of " + big + ")", sign > big * 0.98);
        }
        Accel g = new Accel();
        eq("accel unknown without GPS", Double.NaN, g.value(5000));
        for (int i = 0; i < 6; i++) g.speed(10 + i * 2, 1000 + i * 1000);
        check("accel from GPS alone", Math.abs(g.value(6100) - 2) < 0.2);
        eq("accel too old", Double.NaN, g.value(20000));
        for (int i = 0; i < 6; i++) g.speed(0, 30000 + i * 1000);
        eq("accel at a stop", 0.0, g.value(35100));
    }

    static void check(String what, boolean ok) { eq(what, true, ok); }

    /** Fork and ramp pictures: the way to take is strong, the other one faint. */
    static void ramps() {
        for (int size : new int[]{96, 120}) for (int badge = 0; badge < 2; badge++) for (int faint : new int[]{0, 77, 128, 160}) for (int k = 0; k < 6; k++) {
            int side = k % 2 == 0 ? 1 : -1;
            Graphics2D g = g(size);
            if (badge == 1) { g.setColor(new Color(1, 95, 97)); g.fillRect(0, 0, 24, 24); }
            if (faint > 0) { g.setColor(new Color(255, 255, 255, faint)); g.fill(ramp(k < 2 || k > 3 ? side : -side, k < 2)); }
            g.setColor(Color.WHITE); g.fill(ramp(side, k > 3));
            eq("ramp " + size + " " + badge + " " + faint + " " + k, k > 3 ? Turn.STRAIGHT : side > 0 ? Turn.SLIGHT_RIGHT : Turn.SLIGHT_LEFT, read());
        }
    }

    static Shape ramp(int side, boolean straight) {
        Path2D p = new Path2D.Double(), h = new Path2D.Double();
        double x = straight ? 12 : 12 + 6 * side;
        p.moveTo(12, 22);
        if (!straight) { p.lineTo(12, 17); p.lineTo(x, 10); }
        p.lineTo(x, 7);
        h.moveTo(x - 3.5, 8.5); h.lineTo(x, 3.5); h.lineTo(x + 3.5, 8.5); h.closePath();
        Area a = new Area(new BasicStroke(2.2f).createStrokedShape(p));
        a.add(new Area(h));
        return a;
    }
}
