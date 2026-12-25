package app.glowhud;

/** Reads replies from an ELM327 adapter. */
final class ObdParser {
    /** The value of a mode 01 reply, or NaN when the car did not answer. */
    static double value(String reply, int pid) {
        String s = reply.replaceAll("[^0-9A-Fa-f]", " ").replace(" ", "").toUpperCase(java.util.Locale.ROOT);
        String tag = String.format("41%02X", pid);
        int i = s.indexOf(tag), need = pid == 0x0C ? 4 : 2;
        if (i < 0 || s.length() < i + 4 + need) return Double.NaN;
        int a = Integer.parseInt(s.substring(i + 4, i + 6), 16);
        switch (pid) {
            case 0x0C: return (a * 256 + Integer.parseInt(s.substring(i + 6, i + 8), 16)) / 4.0;
            case 0x05: return a - 40;
            case 0x11: return Math.round(a * 1000 / 255.0) / 10.0;
            default: return a;
        }
    }

    static double volts(String reply) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2}\\.\\d)\\s*V").matcher(reply);
        return m.find() ? Double.parseDouble(m.group(1)) : Double.NaN;
    }
}
