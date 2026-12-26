package app.glowhud;

/** Where speed camera warnings are allowed. Drivers may not use them in the countries named here. */
final class Cameras {
    static final int ON = 0, ASK = 1, OFF = 2;

    /** ASK: off until the user decides otherwise. OFF: the law there can also reach those who hand out such an app. */
    static int rule(String country) {
        switch (country == null ? "" : country) {
            case "DE": return ASK;
            case "CH": case "FR": return OFF;
            default: return ON;
        }
    }
}
