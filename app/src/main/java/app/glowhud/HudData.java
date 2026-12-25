package app.glowhud;

/** Everything the display needs for one frame. Filled by Engine on the road and by Demo at home. */
final class HudData {
    static final int CAMERA = 1, BUMP = 2;

    boolean miles;
    double speed = -1;                  // metres per second, or -1 without a GPS fix
    int limit;                          // km/h, 0 when unknown
    String here = "";                   // street the car is on
    String note;                        // a short status line, such as "Waiting for GPS"
    Nav nav;
    double turnIn = -1;                 // metres to the turn, moving smoothly between updates

    // The road, in metres. The car is at ex, ey looking towards eh degrees.
    double ex, ey, eh, travelled;
    Line path;                          // road or route in front
    double turnAt = -1;                 // where on the path the turn is
    float[] streets = {};
    double[][] bumps = {}, cams = {};

    int alert;                          // CAMERA, BUMP, one of the Levels kinds, or 0
    double alertIn, alertFrom = 1;      // metres left, and metres when the alert began
    int alertLimit;

    String song, artist;
    float songAt = -1;                  // 0 to 1

    double rpm = Double.NaN, temp = Double.NaN, throttle = Double.NaN, volts = Double.NaN;
    double accel = Double.NaN;          // m/s², negative when braking

    boolean over() { return limit > 0 && speed * 3.6 > limit + 3; }

    interface Source { HudData frame(long now); }
}
