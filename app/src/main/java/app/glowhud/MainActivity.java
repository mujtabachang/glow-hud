package app.glowhud;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** The start screen: setup, destination, style and settings. */
public final class MainActivity extends Activity {
    private static final int CARD = 0xFF14171A, EDGE = 0xFF262B30, TEXT = 0xFFF2F5F3, DIM = 0xFF9AA5A0;
    private static final String HOW = "Google Maps only tells other apps its next step. To see the whole route ahead, search here, "
            + "or in Google Maps tap a place, then Share, and choose Glow HUD.";
    private Prefs prefs;
    private HudView preview;
    private Tilt tilt;
    private TextView mapsState, mapsRaw, mapsButton, mapsHelp, start, routeState, routeStop, obdState, updateTitle, updateNotes, updateState, updateNow, versionState;
    private LinearLayout update;
    private LinearLayout results, styles, colors, units;
    private SeekBar hue;
    private EditText search;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::refresh;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(12), dp(16), dp(32));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(col);
        scroll.setClipToPadding(false);
        setContentView(scroll);

        text(col, "Glow HUD", 26, TEXT, true);
        text(col, "Lay the phone flat under the windshield. Your speed and next turn appear in the glass.", 14, DIM, false);

        update = card(col, "Update");
        updateTitle = (TextView) update.getChildAt(0);
        updateNotes = text(update, "", 14, DIM, false);
        updateNow = button(update, "Update", true, v -> Updater.install(this));
        updateState = text(update, "", 14, TEXT, false);
        link(update, "Open the download page", v -> open(new Intent(Intent.ACTION_VIEW, Uri.parse(Updater.PAGE))));

        preview = new HudView(this);
        preview.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(14)); }
        });
        preview.setClipToOutline(true);
        FrameLayout hold = new FrameLayout(this) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w) * 10 / 21, MeasureSpec.EXACTLY));
            }
        };
        hold.setBackground(shape(Color.BLACK, EDGE, 14));
        hold.setPadding(dp(1), dp(1), dp(1), dp(1));
        hold.addView(preview);
        add(col, hold, 14);

        start = button(col, "Start HUD", true, v -> startHud());
        button(col, "Try a demo drive", false, v -> startActivity(new Intent(this, HudActivity.class).putExtra("demo", true)));

        LinearLayout maps = card(col, "Google Maps");
        mapsState = text(maps, "", 15, TEXT, false);
        mapsRaw = text(maps, "", 13, DIM, false);
        mapsButton = button(maps, "", false, v -> mapsAction());
        mapsHelp = text(maps, "If the switch is greyed out: open App info below, tap the three dots at the top, choose \"Allow restricted settings\", then come back and try again.", 13, DIM, false);
        link(maps, "App info", v -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        link(maps, "Turn off Maps' floating window (it can cover the HUD)", v -> {
            Intent i = new Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS", Uri.parse("package:" + NavListener.MAPS));
            if (!open(i)) open(new Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS"));
        });

        LinearLayout go = card(col, "Where to?");
        routeState = text(go, HOW, 14, DIM, false);
        routeStop = button(go, "Stop this route", false, v -> { Engine.route = null; Engine.follow(null); routeState.setText(HOW); refresh(); });
        search = new EditText(this);
        search.setHint("Search for a place");
        search.setTextColor(TEXT);
        search.setHintTextColor(DIM);
        search.setSingleLine();
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setBackground(shape(0xFF0B0D0F, EDGE, 10));
        search.setPadding(dp(14), dp(12), dp(14), dp(12));
        search.setOnEditorActionListener((v, a, e) -> { find(); return true; });
        add(go, search, 10);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        go.addView(results);

        LinearLayout style = card(col, "Style");
        styles = row(style);
        for (int i = 0; i < Prefs.LAYOUTS.length; i++) { final int k = i; chip(styles, Prefs.LAYOUTS[i], v -> pick("layout", k)); }
        colors = row(style);
        for (int i = 0; i <= Prefs.COLORS.length; i++) {
            final int k = i;
            View dot = new View(this);
            dot.setContentDescription(new String[]{"Green", "Cyan", "Amber", "Pink", "White", "Orange", "Your own colour"}[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            dot.setOnClickListener(v -> pick("color", k));
            colors.addView(dot, lp);
        }
        hue = new SeekBar(this);
        hue.setMax(359);
        hue.setProgress(prefs.num("hue", 280));
        hue.setContentDescription("Your own colour");
        hue.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { if (user) { prefs.set("hue", v); style(); } }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        add(style, hue, 12);

        LinearLayout set = card(col, "Settings");
        text(set, "Speed in", 15, TEXT, false);
        units = row(set);
        String[] u = {"Automatic", "km/h", "mph"};
        for (int i = 0; i < 3; i++) { final int k = i; chip(units, u[i], v -> pick("units", k)); }
        toggle(set, "Mirror for the windshield", "mirror", true, true);
        toggle(set, "Turn the picture around (charging cable on the other side)", "flip", false, true);
        toggle(set, "Open when laid flat, close when picked up", "auto", true, true);
        toggle(set, "Full brightness", "bright", true, true);
        cameraToggle(set);
        toggle(set, "Speed bump warnings", "bumps", true, true);
        toggle(set, "Flyover and underpass signs", "levels", true, true);
        toggle(set, "Beep when over the limit", "beep", true, true);
        toggle(set, "Voice", "voice", true, true);
        toggle(set, "Show what is playing", "music", true, true);
        toggle(set, "Load streets, limits and cameras from the internet", "net", true, true);

        LinearLayout car = card(col, "Car data (OBD-II)");
        obdState = text(car, "", 14, DIM, false);
        button(car, "Choose adapter", false, v -> chooseObd());

        LinearLayout about = card(col, "Version " + BuildConfig.VERSION_NAME);
        toggle(about, "Look for updates on GitHub", "updates", true, true);
        versionState = text(about, "", 14, DIM, false);
        button(about, "Check now", false, v -> Updater.check(this, true));

        text(col, "Map data © OpenStreetMap contributors. To load it, the app sends your position, rounded to about 100 m, to Overpass servers. "
                + "Searching uses Photon, and drawing the whole route uses OSRM, which receives your exact position and destination. A shared place may be looked up with Google. Looking for updates asks GitHub for the newest version. "
                + "What Google Maps shows stays on this phone.", 12, DIM, false);
        shared(getIntent());
    }

    @Override protected void onStart() { super.onStart(); preview.source = new Demo(this, prefs.miles()); style(); Updater.changed = this::updates; Updater.check(this, false); updates(); }
    @Override protected void onStop() { super.onStop(); preview.source = null; Updater.changed = null; }

    private void updates() {
        Updater.Release r = Updater.found;
        update.setVisibility(r == null ? View.GONE : View.VISIBLE);
        versionState.setText(r == null ? Updater.note : "Version " + r.version + " is ready, at the top of this screen.");
        versionState.setVisibility(r == null && Updater.note.isEmpty() ? View.GONE : View.VISIBLE);
        if (r == null) return;
        updateTitle.setText("Version " + r.version + " is available");
        updateNotes.setText(r.notes);
        updateNotes.setVisibility(r.notes.isEmpty() ? View.GONE : View.VISIBLE);
        updateNow.setEnabled(!Updater.busy);
        updateNow.setAlpha(Updater.busy ? 0.5f : 1);
        updateState.setText(Updater.note);
        updateState.setVisibility(Updater.note.isEmpty() ? View.GONE : View.VISIBLE);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        Updater.resume(this);
        if (prefs.on("auto", true)) { tilt = new Tilt(this, true, this::startHud); tilt.start(); }
    }

    @Override protected void onPause() {
        super.onPause();
        main.removeCallbacks(poll);
        if (tilt != null) tilt.stop();
        tilt = null;
    }

    // ---- actions ----

    private void startHud() {
        List<String> ask = new ArrayList<>();
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) { ask.add(Manifest.permission.ACCESS_FINE_LOCATION); ask.add(Manifest.permission.ACCESS_COARSE_LOCATION); }
        if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS) && !prefs.on("asked", false)) ask.add(Manifest.permission.POST_NOTIFICATIONS);
        prefs.set("asked", true);
        if (ask.isEmpty()) startActivity(new Intent(this, HudActivity.class));
        else requestPermissions(ask.toArray(new String[0]), 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code == 2) { if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) chooseObd(); return; }
        if (p.length == 0) return;
        if (has(Manifest.permission.ACCESS_FINE_LOCATION)) startActivity(new Intent(this, HudActivity.class));
        else toast("The HUD needs precise location to measure your speed");
    }

    private boolean has(String perm) { return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }

    private boolean allowed() {
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(getPackageName() + "/");
    }

    private void mapsAction() {
        if (allowed()) {
            Intent i = getPackageManager().getLaunchIntentForPackage(NavListener.MAPS);
            if (i == null || !open(i)) toast("Google Maps is not installed");
            return;
        }
        Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        if (Build.VERSION.SDK_INT >= 30) {
            Intent one = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, new ComponentName(this, NavListener.class).flattenToString());
            if (open(one)) return;
        }
        open(i);
    }

    private void refresh() {
        main.removeCallbacks(poll);
        boolean ok = allowed();
        Nav n = NavListener.nav;
        mapsState.setText(!ok ? "Allow notification access, so the HUD can show the turns that Google Maps gives you."
                : n != null ? "Connected. Reading your directions now:"
                : "Connected. Start navigation in Google Maps, then come back here and start the HUD.");
        mapsState.setTextColor(ok ? prefs.color() : TEXT);
        String raw = NavListener.raw;
        mapsRaw.setVisibility(ok && n != null && raw != null ? View.VISIBLE : View.GONE);
        mapsRaw.setText(raw);
        mapsButton.setText(ok ? "Open Google Maps" : "Allow notification access");
        mapsHelp.setVisibility(ok || Build.VERSION.SDK_INT < 33 ? View.GONE : View.VISIBLE);
        routeStop.setVisibility(Engine.route != null || Engine.guideTo != null ? View.VISIBLE : View.GONE);
        if (Engine.guideTo != null) routeState.setText("The HUD draws the whole route to " + Engine.guideTo.name + ", with Google Maps' turns.");
        if (Engine.route != null) routeState.setText("Going to " + Engine.route.to.name + ". Start the HUD to follow it.");
        String obd = prefs.p.getString("obdName", "");
        obdState.setText(obd.isEmpty() ? "Optional. With a Bluetooth ELM327 adapter in the car, the HUD also shows revs, throttle, coolant temperature and battery voltage."
                : "Using " + obd + " when the HUD is open.");
        main.postDelayed(poll, 1500);
    }

    private void find() {
        String q = search.getText().toString().trim();
        if (q.isEmpty()) return;
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
        routeState.setText("Searching…");
        results.removeAllViews();
        double[] at = here();
        new Thread(() -> {
            List<Net.Place> r = null;
            try { r = Net.search(q, at[0], at[1]); } catch (Exception ignored) { }
            final List<Net.Place> got = r;
            main.post(() -> {
                if (isDestroyed()) return;
                routeState.setText(got == null ? "Search did not work. Check the internet connection." : got.isEmpty() ? "Nothing found." : "Choose a place:");
                if (got != null) for (Net.Place p : got) {
                    TextView t = text(results, p.detail.isEmpty() ? p.name : p.name + "\n" + p.detail, 15, TEXT, false);
                    t.setPadding(dp(12), dp(10), dp(12), dp(10));
                    t.setBackground(press(shape(0xFF1C2125, EDGE, 10)));
                    t.setOnClickListener(v -> choose(p));
                }
            });
        }).start();
    }

    @SuppressLint("MissingPermission")
    private double[] here() {
        if (Engine.lastLat != 0) return new double[]{Engine.lastLat, Engine.lastLon};
        if (has(Manifest.permission.ACCESS_FINE_LOCATION)) {
            android.location.LocationManager m = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
            android.location.Location best = null;
            for (String p : m.getProviders(true)) {
                android.location.Location l = m.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
            if (best != null) return new double[]{best.getLatitude(), best.getLongitude()};
        }
        return new double[]{0, 0};
    }

    private void choose(Net.Place p) {
        if (!allowed() || getPackageManager().getLaunchIntentForPackage(NavListener.MAPS) == null) { routeTo(p); return; }
        new AlertDialog.Builder(this).setTitle(p.name)
                .setPositiveButton("With Google Maps", (d, w) -> withMaps(p))
                .setNegativeButton("Without", (d, w) -> routeTo(p)).show();
    }

    /** Google Maps navigates, and the HUD knows the destination too. */
    private void withMaps(Net.Place p) {
        Engine.follow(p);
        results.removeAllViews();
        search.setText("");
        refresh();
        String to = String.format(java.util.Locale.US, "google.navigation:q=%.6f,%.6f&mode=d", p.lat, p.lon);
        if (!open(new Intent(Intent.ACTION_VIEW, Uri.parse(to)).setPackage(NavListener.MAPS))) toast("Google Maps did not open");
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); shared(i); }

    /** A place shared from Google Maps. */
    private void shared(Intent i) {
        String t = Intent.ACTION_SEND.equals(i.getAction()) ? i.getStringExtra(Intent.EXTRA_TEXT) : null;
        if (t == null) return;
        i.setAction(null);      // so that turning the phone does not start it again
        routeState.setText("Reading the shared place…");
        double[] at = here();
        new Thread(() -> {
            Net.Place p = null;
            try { p = Net.shared(this, t, at[0], at[1]); } catch (Exception ignored) { }
            final Net.Place got = p;
            main.post(() -> {
                if (isDestroyed()) return;
                if (got == null) routeState.setText("Could not find that place. Search for it here instead.");
                else choose(got);
            });
        }).start();
    }

    private void routeTo(Net.Place p) {
        double[] at = here();
        if (at[0] == 0 && at[1] == 0) { toast("No position yet. Start the HUD once outside, then try again."); startHud(); return; }
        results.removeAllViews();
        routeState.setText("Finding a route…");
        new Thread(() -> {
            Route r = null;
            try { r = Net.route(at[0], at[1], Double.NaN, p, null); } catch (Exception ignored) { }
            final Route got = r;
            main.post(() -> {
                if (isDestroyed()) return;
                if (got == null) { routeState.setText("No route found. Check the internet connection."); return; }
                Engine.follow(null);
                Engine.route = got;
                search.setText("");
                startHud();
            });
        }).start();
    }

    @SuppressLint("MissingPermission")
    private void chooseObd() {
        if (Build.VERSION.SDK_INT >= 31 && !has(Manifest.permission.BLUETOOTH_CONNECT)) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 2);
            return;
        }
        BluetoothManager b = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        if (b == null || b.getAdapter() == null) { toast("This phone has no Bluetooth"); return; }
        List<BluetoothDevice> all = new ArrayList<>(b.getAdapter().getBondedDevices());
        String[] names = new String[all.size() + 1];
        for (int i = 0; i < all.size(); i++) names[i] = all.get(i).getName();
        names[all.size()] = "None";
        new AlertDialog.Builder(this).setTitle(all.isEmpty() ? "Pair the adapter in Android's Bluetooth settings first" : "Which one is the adapter?")
                .setItems(names, (d, i) -> {
                    boolean none = i == all.size();
                    prefs.p.edit().putString("obd", none ? "" : all.get(i).getAddress()).putString("obdName", none ? "" : names[i]).apply();
                    refresh();
                }).show();
    }

    private boolean open(Intent i) {
        try { startActivity(i); return true; } catch (RuntimeException e) { return false; }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private void pick(String key, int v) {
        prefs.set(key, v);
        if (key.equals("units")) preview.source = new Demo(this, prefs.miles());
        style();
        refresh();
    }

    // ---- building blocks ----

    private void style() {
        int c = prefs.color();
        preview.layout = prefs.layout();
        preview.color = c;
        start.setBackground(press(shape(c, c, 12)));
        updateNow.setBackground(press(shape(c, c, 12)));
        mark(styles, prefs.layout(), c);
        mark(units, prefs.num("units", 0), c);
        for (int i = 0; i < colors.getChildCount(); i++) {
            int own = Color.HSVToColor(new float[]{prefs.num("hue", 280), 0.72f, 1});
            GradientDrawable g = shape(i < Prefs.COLORS.length ? Prefs.COLORS[i] : own, prefs.num("color", 0) == i ? Color.WHITE : Color.BLACK, 20);
            g.setStroke(dp(3), prefs.num("color", 0) == i ? Color.WHITE : CARD);
            colors.getChildAt(i).setBackground(g);
        }
        hue.setVisibility(prefs.num("color", 0) == Prefs.COLORS.length ? View.VISIBLE : View.GONE);
    }

    private void mark(LinearLayout row, int on, int c) {
        for (int i = 0; i < row.getChildCount(); i++) {
            TextView t = (TextView) row.getChildAt(i);
            t.setSelected(i == on);
            t.setTextColor(i == on ? Color.BLACK : TEXT);
            t.setBackground(press(shape(i == on ? c : 0xFF1C2125, i == on ? c : EDGE, 10)));
        }
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable shape(int fill, int edge, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(r));
        g.setStroke(dp(1), edge);
        return g;
    }

    private RippleDrawable press(GradientDrawable g) { return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), g, null); }

    private void add(LinearLayout to, View v, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        to.addView(v, lp);
    }

    private TextView text(LinearLayout to, String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.15f);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        add(to, t, 8);
        return t;
    }

    private TextView button(LinearLayout to, String s, boolean main, View.OnClickListener l) {
        TextView t = text(to, s, 16, main ? Color.BLACK : TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(13), dp(16), dp(13));
        t.setMinHeight(dp(48));
        t.setBackground(press(shape(main ? prefs.color() : 0xFF1C2125, EDGE, 12)));
        t.setOnClickListener(l);
        ((LinearLayout.LayoutParams) t.getLayoutParams()).topMargin = dp(12);
        return t;
    }

    private void link(LinearLayout to, String s, View.OnClickListener l) {
        TextView t = text(to, s + "  ›", 14, TEXT, false);
        t.setMinHeight(dp(44));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setOnClickListener(l);
    }

    private LinearLayout card(LinearLayout to, String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(8), dp(16), dp(16));
        c.setBackground(shape(CARD, EDGE, 16));
        add(to, c, 18);
        text(c, title, 17, TEXT, true);
        return c;
    }

    private LinearLayout row(LinearLayout to) {
        LinearLayout r = new LinearLayout(this);
        add(to, r, 12);
        return r;
    }

    private void chip(LinearLayout row, String s, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine();
        t.setMinHeight(dp(44));     // after setSingleLine, which resets it
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(dp(3), 0, dp(3), 0);
        row.addView(t, lp);
    }

    /** In Germany the switch starts off, and turning it on says first what the law is. */
    private void cameraToggle(LinearLayout to) {
        int rule = Cameras.rule(prefs.country());
        if (rule == Cameras.ON) { toggle(to, "Speed camera warnings", "cams", true, true); return; }
        if (rule == Cameras.OFF) { toggle(to, "Speed camera warnings (not allowed in your country)", "cams", true, false); return; }
        toggle(to, "Speed camera warnings (drivers may not use them in Germany)", "camsAsk", false, true).setOnCheckedChangeListener((v, on) -> {
            if (!on || prefs.on("camsAsk", false)) { prefs.set("camsAsk", on); return; }
            v.setChecked(false);
            new AlertDialog.Builder(this).setTitle("Speed camera warnings")
                    .setMessage("In Germany, drivers may not use speed camera warnings. You can be fined, also when a passenger uses them for you.\n\nThe decision is yours.")
                    .setNegativeButton("Keep off", null)
                    .setPositiveButton("Turn on", (d, i) -> { prefs.set("camsAsk", true); v.setChecked(true); }).show();
        });
    }

    private Switch toggle(LinearLayout to, String s, String key, boolean def, boolean enabled) {
        Switch w = new Switch(this);
        w.setText(s);
        w.setTextSize(15);
        w.setTextColor(enabled ? TEXT : DIM);
        w.setChecked(enabled && prefs.on(key, def));
        w.setEnabled(enabled);
        w.setMinHeight(dp(48));
        w.setSwitchPadding(dp(12));
        w.setOnCheckedChangeListener((v, on) -> prefs.set(key, on));
        add(to, w, 2);
        return w;
    }
}
