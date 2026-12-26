package app.glowhud;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.telephony.TelephonyManager;

import java.util.Locale;

/** Settings, and the few choices that depend on the country. */
final class Prefs {
    static final String[] LAYOUTS = {"Runway", "Classic", "Sport", "Street"};
    static final int[] COLORS = {0xFF55FF8C, 0xFF3DEBFF, 0xFFFFC533, 0xFFFF5CB6, 0xFFF4F7FF, 0xFFFF7A38};
    final SharedPreferences p;
    private final Context c;

    Prefs(Context c) { this.c = c; p = c.getSharedPreferences("hud", Context.MODE_PRIVATE); }

    boolean on(String k, boolean def) { return p.getBoolean(k, def); }
    void set(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    int num(String k, int def) { return p.getInt(k, def); }
    void set(String k, int v) { p.edit().putInt(k, v).apply(); }

    boolean mirror() { return on("mirror", true); }
    int layout() { return num("layout", 0); }

    /** Colour index 6 is the user's own hue. */
    int color() {
        int i = num("color", 0);
        return i < COLORS.length ? COLORS[i] : Color.HSVToColor(new float[]{num("hue", 280), 0.72f, 1});
    }

    String country() {
        TelephonyManager t = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
        String s = t == null ? "" : t.getNetworkCountryIso();
        if (s == null || s.isEmpty()) s = t == null ? "" : t.getSimCountryIso();
        if (s == null || s.isEmpty()) s = Locale.getDefault().getCountry();
        return s.toUpperCase(Locale.ROOT);
    }

    /** 0 follows the country, 1 is km/h, 2 is mph. */
    boolean miles() {
        int u = num("units", 0);
        return u == 2 || u == 0 && "US GB LR MM PR".contains(country()) && !country().isEmpty();
    }

    boolean yards() { return country().equals("GB"); }

    /** The choice made where drivers may not use camera warnings is kept apart, so it never comes from another country. */
    boolean cameras() {
        int rule = Cameras.rule(country());
        return rule == Cameras.ON ? on("cams", true) : rule == Cameras.ASK && on("camsAsk", false);
    }
}
