package app.glowhud;

import android.graphics.Bitmap;

/** One snapshot of the next instruction, from Google Maps, Waze or the built-in route. */
final class Nav {
    static final int MAPS = 1, WAZE = 2, OWN = 3;
    int source;
    int turn, then;
    Bitmap icon;            // Google Maps' own arrow, when it sent one
    String dist;            // as shown, for example "800 ft"
    double metres = -1;     // the same as a number, or -1
    String road, eta, remain, duration;
    int[] lanes;            // per lane: Turn kind, plus LANE_OK when it fits the route
    long at;                // elapsedRealtime of the update
    static final int LANE_OK = 64;
}
