package app.glowhud;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/** Notices the phone being laid flat, or being picked up again. Fires once, and only on a change. */
final class Tilt implements SensorEventListener {
    private final SensorManager sensors;
    private final boolean wantFlat;
    private final Runnable then;
    private boolean armed;
    private long since;

    Tilt(Context c, boolean wantFlat, Runnable then) {
        sensors = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        this.wantFlat = wantFlat;
        this.then = then;
    }

    void start() {
        armed = false;
        since = 0;
        Sensor s = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (s != null) sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
    }

    void stop() { sensors.unregisterListener(this); }

    @Override public void onSensorChanged(SensorEvent e) {
        double x = e.values[0], y = e.values[1], z = e.values[2], g = Math.sqrt(x * x + y * y + z * z);
        if (g < 7 || g > 13) return;                    // being moved or shaken
        double lean = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, z / g))));
        boolean flat = lean < 14, up = lean > 42;       // a sloping dashboard still counts as lying down
        if (wantFlat ? up : flat) armed = true;
        if (!armed || !(wantFlat ? flat : up)) { since = 0; return; }
        long now = e.timestamp / 1_000_000;
        if (since == 0) since = now;
        else if (now - since > 900) { stop(); then.run(); }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }
}
