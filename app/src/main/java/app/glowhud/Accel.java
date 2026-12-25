package app.glowhud;

/**
 * How hard the car speeds up or brakes, in m/s². The phone's motion sensor is quick but does not know which way the car
 * points. GPS speed knows, but is late and coarse. So the motion that goes together with changes in GPS speed shows which
 * way is forward, however the phone lies, and until that is clear GPS speed alone is used.
 */
final class Accel {
    private final double[] down = new double[3], learnedDown = new double[3], sum = new double[3], now = new double[3], fwd = new double[3];
    private double gpsPower, ownPower, gps, lastSpeed = Double.NaN;
    private long lastFix, lastMotion;
    private int n, wrong;
    private boolean ready, still;

    void gravity(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        if (l < 1) return;
        down[0] = x / l; down[1] = y / l; down[2] = z / l;
        // The phone was picked up or turned over, so what was learned no longer holds.
        if (gpsPower > 0 && dot(down, learnedDown) < 0.87) reset();
    }

    /** Motion without gravity, in the phone's own directions. */
    void motion(double x, double y, double z, long ms) {
        double up = x * down[0] + y * down[1] + z * down[2];        // bumps go up and down; only level motion counts
        double[] v = {x - up * down[0], y - up * down[1], z - up * down[2]};
        double k = lastMotion == 0 ? 1 : 1 - Math.exp(-Math.min(1000, ms - lastMotion) / 300.0);
        for (int i = 0; i < 3; i++) { sum[i] += v[i]; now[i] += (v[i] - now[i]) * k; }
        n++;
        lastMotion = ms;
    }

    void speed(double v, long ms) {
        double dt = (ms - lastFix) / 1000.0;
        if (!Double.isNaN(lastSpeed) && dt > 0.3 && dt < 2.5) {
            double a = Math.max(-12, Math.min(12, (v - lastSpeed) / dt));
            gps += (a - gps) * 0.6;
            still = v < 0.4 && lastSpeed < 0.4;
            if (n > 0 && Math.abs(a) > 0.25) learn(a);
        } else if (dt < 0.3 && !Double.isNaN(lastSpeed)) return;
        else gps = 0;
        lastSpeed = v;
        lastFix = ms;
        n = 0;
        java.util.Arrays.fill(sum, 0);
    }

    private void learn(double a) {
        double own = 0, along = 0, l = Math.sqrt(dot(fwd, fwd));
        for (int i = 0; i < 3; i++) { double m = sum[i] / n; own += m * m; if (l > 0) along += m * fwd[i] / l; }
        // The phone was turned on the dash: it now says the opposite of GPS.
        wrong = ready && Math.abs(a) > 0.8 && along * a < 0 && Math.abs(along) > 0.4 ? wrong + 1 : 0;
        if (wrong >= 3) { reset(); return; }
        if (gpsPower == 0) System.arraycopy(down, 0, learnedDown, 0, 3);
        for (int i = 0; i < 3; i++) fwd[i] = fwd[i] * 0.97 + a * sum[i] / n;
        gpsPower = gpsPower * 0.97 + a * a;
        ownPower = ownPower * 0.97 + own;
        ready = gpsPower > 4 && dot(fwd, fwd) > 0.36 * gpsPower * ownPower;
    }

    private void reset() {
        java.util.Arrays.fill(fwd, 0);
        gpsPower = ownPower = 0;
        wrong = 0;
        ready = false;
    }

    boolean ready() { return ready; }

    /** Positive when speeding up, negative when braking, NaN when unknown. */
    double value(long ms) {
        if (lastFix == 0 || ms - lastFix > 5000) return Double.NaN;
        boolean quick = ready && ms - lastMotion < 1000;
        double a = quick ? dot(now, fwd) / Math.sqrt(dot(fwd, fwd)) : gps;
        // Standing still, only a clear push counts: the car pulls away before GPS notices.
        return Math.abs(a) < (still ? 0.6 : 0.2) || still && !quick ? 0 : a;
    }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
}
