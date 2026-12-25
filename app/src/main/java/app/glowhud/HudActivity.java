package app.glowhud;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/** The full-screen display. */
public final class HudActivity extends Activity {
    static boolean showing;
    private Prefs prefs;
    private HudView view;
    private Engine engine;
    private Tilt tilt;
    private GestureDetector touch;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams a = getWindow().getAttributes();
        if (prefs.on("bright", true)) a.screenBrightness = 1;
        if (android.os.Build.VERSION.SDK_INT >= 28) a.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(a);
        setRequestedOrientation(prefs.on("flip", false) ? ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        view = new HudView(this);
        apply();
        setContentView(view);
        tip("Swipe sideways: style", "Swipe up or down: colour", "Double tap: mirror on or off", "Back: close");
        touch = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (view.hint != null) view.hint = null;
                else tip("Swipe sideways: style", "Swipe up or down: colour", "Double tap: mirror on or off", "Back: close");
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                prefs.set("mirror", !prefs.mirror());
                apply();
                tip(prefs.mirror() ? "Mirrored for the windshield" : "Normal, for looking at the phone");
                return true;
            }
            @Override public boolean onFling(MotionEvent a, MotionEvent e, float vx, float vy) {
                if (Math.abs(vx) > Math.abs(vy)) {
                    int n = Prefs.LAYOUTS.length;
                    prefs.set("layout", (prefs.layout() + (vx < 0 ? 1 : n - 1)) % n);
                    apply();
                    tip(Prefs.LAYOUTS[prefs.layout()]);
                } else {
                    int n = Prefs.COLORS.length + 1;
                    prefs.set("color", (prefs.num("color", 0) + (vy < 0 ? 1 : n - 1)) % n);
                    apply();
                }
                return true;
            }
        });
        view.setOnTouchListener((v, e) -> touch.onTouchEvent(e));
        if (prefs.on("auto", true)) tilt = new Tilt(this, false, this::finish);
    }

    private void apply() {
        view.layout = prefs.layout();
        view.color = prefs.color();
        view.mirror = prefs.mirror();
    }

    private void tip(String... lines) {
        view.hint = lines;
        view.postDelayed(() -> { if (view.hint == lines) view.hint = null; }, lines.length > 1 ? 4500 : 1300);
    }

    @Override protected void onStart() {
        super.onStart();
        showing = true;
        if (getIntent().getBooleanExtra("demo", false)) {
            Demo d = new Demo(this, prefs.miles());
            d.seek(getIntent().getIntExtra("at", 0));
            view.source = d;
        } else {
            engine = new Engine(this, prefs);
            engine.start();
            view.source = engine;
        }
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); }

    @Override protected void onResume() {
        super.onResume();
        if (tilt != null) tilt.start();
    }

    @Override protected void onPause() {
        if (tilt != null) tilt.stop();
        super.onPause();
    }

    @Override protected void onStop() {
        super.onStop();
        showing = false;
        if (engine != null) engine.stop();
        engine = null;
        view.source = null;
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }
}
