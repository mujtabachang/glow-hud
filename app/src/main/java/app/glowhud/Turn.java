package app.glowhud;

/** Kinds of manoeuvre. ROUNDABOUT is a flag added to one of the others. */
final class Turn {
    static final int NONE = 0, STRAIGHT = 1, SLIGHT_LEFT = 2, LEFT = 3, SHARP_LEFT = 4, UTURN_LEFT = 5,
            SLIGHT_RIGHT = 6, RIGHT = 7, SHARP_RIGHT = 8, UTURN_RIGHT = 9, ARRIVE = 10, ROUNDABOUT = 32;
    private static final int[] ANGLE = {0, 0, -40, -90, -135, -180, 40, 90, 135, 180, 0};

    static int kind(int t) { return t & 31; }

    /** Change of heading in degrees, left negative. */
    static int angle(int t) { return ANGLE[kind(t)]; }

    /** True when the route leaves the straight line here. */
    static boolean bends(int t) { return angle(t) != 0; }

    /** From the words used by OSRM ("slight left") and by English instructions ("Turn left onto ..."). */
    static int fromWords(String text) {
        if (text == null) return NONE;
        String s = " " + text.toLowerCase(java.util.Locale.ROOT).replace('-', ' ') + " ";
        int t = NONE;
        boolean left = s.contains(" left "), right = s.contains(" right ");
        if (s.contains("u turn") || s.contains("uturn")) t = right ? UTURN_RIGHT : UTURN_LEFT;
        else if (left != right) {
            boolean slight = s.contains("slight") || s.contains(" keep ") || s.contains(" bear ");
            boolean sharp = s.contains("sharp");
            t = left ? (slight ? SLIGHT_LEFT : sharp ? SHARP_LEFT : LEFT)
                     : (slight ? SLIGHT_RIGHT : sharp ? SHARP_RIGHT : RIGHT);
        } else if (s.contains("straight") || s.contains(" head ") || s.contains(" continue ")) t = STRAIGHT;
        else if (s.contains("arrive") || s.contains("destination")) t = ARRIVE;
        if (s.contains("roundabout") || s.contains("rotary") || s.contains("traffic circle"))
            t = (t == NONE ? STRAIGHT : t) | ROUNDABOUT;
        return t;
    }

    static String say(int t, int exit) {
        if ((t & ROUNDABOUT) != 0) {
            if (exit <= 0) return "Enter the roundabout";
            String[] nth = {"first", "second", "third", "fourth", "fifth", "sixth"};
            return "At the roundabout, take the " + (exit <= 6 ? nth[exit - 1] : exit + "th") + " exit";
        }
        switch (kind(t)) {
            case SLIGHT_LEFT: return "Keep left";
            case LEFT: return "Turn left";
            case SHARP_LEFT: return "Sharp left";
            case SLIGHT_RIGHT: return "Keep right";
            case RIGHT: return "Turn right";
            case SHARP_RIGHT: return "Sharp right";
            case UTURN_LEFT: case UTURN_RIGHT: return "Make a U-turn";
            case ARRIVE: return "Arrive at your destination";
            default: return "Continue straight";
        }
    }
}
