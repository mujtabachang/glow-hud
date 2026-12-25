package app.glowhud;

/** Compares version names such as "v1.10" and "1.9". */
final class Version {
    static boolean newer(String a, String b) {
        int[] x = parts(a), y = parts(b);
        for (int i = 0; i < x.length; i++) if (x[i] != y[i]) return x[i] > y[i];
        return false;
    }

    /** "v1.4.2-beta" gives 1, 4, 2, 0. Anything that is not a version gives zeros, so it is never newer. */
    private static int[] parts(String s) {
        int[] r = new int[4];
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*[vV]?(\\d{1,8})(?!\\d)(?:\\.(\\d{1,8})(?!\\d))?(?:\\.(\\d{1,8})(?!\\d))?(?:\\.(\\d{1,8})(?!\\d))?").matcher(s == null ? "" : s);
        if (m.find()) for (int i = 0; i < 4; i++) if (m.group(i + 1) != null) r[i] = Integer.parseInt(m.group(i + 1));
        return r;
    }
}
