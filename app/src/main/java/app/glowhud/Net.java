package app.glowhud;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The three free OpenStreetMap services the app talks to. Call from a background thread. */
final class Net {
    private static final String[] OVERPASS = {"https://overpass-api.de/api/interpreter",
            "https://overpass.private.coffee/api/interpreter"};
    private static int server;

    static final class Place { String name, detail; double lat, lon; }

    private static String http(String url, String post) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "GlowHUD/1.0");
        try {
            if (post != null) {
                c.setDoOutput(true);
                try (OutputStream o = c.getOutputStream()) { o.write(post.getBytes("UTF-8")); }
            }
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream(1 << 16);
                byte[] buf = new byte[1 << 14];
                for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
                return b.toString("UTF-8");
            }
        } finally { c.disconnect(); }
    }

    /** Streets, speed limits, cameras and bumps. The position sent is rounded to about 100 m. */
    static RoadMap roads(Geo g, double lat, double lon, boolean fast) throws Exception {
        int r = fast ? 2500 : 1000;
        String kinds = "motorway|trunk|primary|secondary|tertiary" + (fast ? "" : "|unclassified|residential|living_street");
        String at = String.format(Locale.US, "%.3f,%.3f", lat, lon);
        String q = "[out:json][timeout:15];way(around:" + r + "," + at + ")[highway~\"^(" + kinds + ")(_link)?$\"];out tags geom;"
                + "node(around:" + Math.max(r, 1800) + "," + at + ")[highway=speed_camera];out;"
                + "node(around:" + r + "," + at + ")[traffic_calming~\"^(bump|hump|table|cushion|mini_bumps|rumble_strip|yes)$\"];out;";
        String body;
        try { body = http(OVERPASS[server], "data=" + URLEncoder.encode(q, "UTF-8")); }
        catch (IOException e) { server = (server + 1) % OVERPASS.length; throw e; }

        List<RoadMap.Way> ways = new ArrayList<>();
        List<double[]> cams = new ArrayList<>(), bumps = new ArrayList<>();
        JSONArray all = new JSONObject(body).getJSONArray("elements");
        for (int i = 0; i < all.length(); i++) {
            JSONObject e = all.getJSONObject(i), t = e.optJSONObject("tags");
            if (t == null) continue;
            if ("node".equals(e.optString("type"))) {
                double[] p = {g.x(e.getDouble("lon")), g.y(e.getDouble("lat")), RoadMap.maxspeed(t.optString("maxspeed"))};
                ("speed_camera".equals(t.optString("highway")) ? cams : bumps).add(p);
                continue;
            }
            JSONArray geo = e.optJSONArray("geometry");
            if (geo == null || geo.length() < 2) continue;
            RoadMap.Way w = new RoadMap.Way();
            String one = t.optString("oneway"), kind = t.optString("highway"), j = t.optString("junction");
            boolean reverse = one.equals("-1");
            w.oneway = reverse || one.equals("yes") || one.equals("1") || (one.isEmpty() && (kind.equals("motorway") || j.equals("roundabout")));
            w.name = t.optString("name", t.optString("ref"));
            w.id = e.optLong("id");
            w.level = !t.optString("bridge", "no").equals("no") ? 1 : t.optString("tunnel", "no").matches("no|building_passage") ? 0 : -1;
            int both = RoadMap.maxspeed(t.optString("maxspeed"));
            int f = RoadMap.maxspeed(t.optString("maxspeed:forward")), b = RoadMap.maxspeed(t.optString("maxspeed:backward"));
            w.fwd = f > 0 ? f : both;
            w.back = b > 0 ? b : both;
            int n = geo.length();
            w.x = new double[n]; w.y = new double[n];
            for (int k = 0; k < n; k++) {
                JSONObject p = geo.getJSONObject(reverse ? n - 1 - k : k);
                w.x[k] = g.x(p.getDouble("lon")); w.y[k] = g.y(p.getDouble("lat"));
            }
            ways.add(w);
        }
        RoadMap m = new RoadMap(ways);
        m.cams = cams.toArray(new double[0][]);
        m.bumps = bumps.toArray(new double[0][]);
        m.cx = g.x(lon); m.cy = g.y(lat); m.radius = r;
        return m;
    }

    /** The place in a text shared from Google Maps, or null. */
    static Place shared(Context c, String text, double lat, double lon) throws Exception {
        String url = Links.url(text), title = Links.title(text), name = null;
        double[] at = null;
        for (int hop = 0; url != null && hop < 5; hop++) {
            String cont = url.contains("consent.google") ? Uri.parse(url).getQueryParameter("continue") : null;
            if (cont != null) url = cont;
            at = Links.point(url);
            name = Links.name(url);
            if (at != null || name != null) break;
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(8000);
            h.setReadTimeout(8000);
            h.setRequestProperty("User-Agent", "GlowHUD/1.0");
            try { url = h.getHeaderField("Location"); } finally { h.disconnect(); }
        }
        Place p = new Place();
        p.detail = "";
        p.name = title != null ? title : name != null ? name.split(",")[0] : "Shared place";
        if (at != null) { p.lat = at[0]; p.lon = at[1]; return p; }
        String ask = name != null ? name : title;
        if (ask == null) return null;
        if (Geocoder.isPresent()) try {
            List<Address> a = new Geocoder(c).getFromLocationName(ask, 1);
            if (a != null && !a.isEmpty()) { p.lat = a.get(0).getLatitude(); p.lon = a.get(0).getLongitude(); return p; }
        } catch (IOException | IllegalArgumentException ignored) { }     // the search below may still know it
        List<Place> found = search(ask, lat, lon);
        if (found.isEmpty()) return null;
        p.lat = found.get(0).lat; p.lon = found.get(0).lon;
        return p;
    }

    static List<Place> search(String text, double lat, double lon) throws Exception {
        String u = "https://photon.komoot.io/api/?limit=6&q=" + URLEncoder.encode(text, "UTF-8");
        if (lat != 0 || lon != 0) u += String.format(Locale.US, "&lat=%.2f&lon=%.2f", lat, lon);
        JSONArray a = new JSONObject(http(u, null)).getJSONArray("features");
        List<Place> r = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject f = a.getJSONObject(i), p = f.getJSONObject("properties");
            JSONArray c = f.getJSONObject("geometry").getJSONArray("coordinates");
            Place x = new Place();
            x.lon = c.getDouble(0); x.lat = c.getDouble(1);
            String street = (p.optString("street") + " " + p.optString("housenumber")).trim();
            x.name = p.optString("name", street);
            StringBuilder d = new StringBuilder();
            for (String s : new String[]{street, p.optString("city"), p.optString("state"), p.optString("country")})
                if (!s.isEmpty() && !s.equals(x.name)) d.append(d.length() > 0 ? ", " : "").append(s);
            x.detail = d.toString();
            r.add(x);
        }
        return r;
    }

    /** via, when given as {latitude, longitude}, is a point the route has to pass. */
    static Route route(double lat, double lon, double heading, Place to, double[] via) throws Exception {
        String u = String.format(Locale.US, "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;", lon, lat);
        if (via != null) u += String.format(Locale.US, "%.6f,%.6f;", via[1], via[0]);
        u += String.format(Locale.US, "%.6f,%.6f?overview=full&geometries=polyline&steps=true", to.lon, to.lat);
        if (via != null) u += "&waypoints=0;2";
        if (!Double.isNaN(heading)) u += "&continue_straight=true&bearings=" + (((int) heading % 360 + 360) % 360) + ",60;" + (via != null ? ";" : "");
        JSONObject o = new JSONObject(http(u, null));
        return new Route(o.getJSONArray("routes").getJSONObject(0), to);
    }
}
