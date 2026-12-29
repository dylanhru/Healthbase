package app.openring.core;

/** Is the watch app as new as the phone app? Both carry the same version number, and the watch has no internet, so it asks the phone. */
public final class WatchUpdate {
    private WatchUpdate() {}

    /** Below zero when a is older than b, zero when they are the same, above zero when a is newer. Parts that are not numbers count as 0. */
    public static int compare(String a, String b) {
        String[] x = parts(a), y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long m = part(x, i), n = part(y, i);
            if (m != n) return m < n ? -1 : 1;
        }
        return 0;
    }

    private static String[] parts(String v) {
        return v == null ? new String[0] : v.trim().split("\\.");
    }

    private static long part(String[] p, int i) {
        if (i >= p.length) return 0;
        String digits = p[i].replaceAll("[^0-9].*$", "");
        return digits.isEmpty() || digits.length() > 9 ? 0 : Long.parseLong(digits);
    }

    /** True when the watch app is older than the phone app. */
    public static boolean behind(String watch, String phone) {
        return known(watch) && known(phone) && compare(watch, phone) < 0;
    }

    private static boolean known(String v) {
        return v != null && !v.trim().isEmpty();
    }

    /** Two lines for the watch: what is the case, and what to do. The phone's version is empty until it has said it. */
    public static String[] text(String watch, String phone) {
        if (!known(watch)) watch = "?";
        if (!known(phone)) return new String[] {"Check for updates", "Version " + watch + ". Tap to ask your phone."};
        int c = compare(watch, phone);
        if (c < 0) return new String[] {"Update your watch", "Watch " + watch + ", phone " + phone.trim() + ". Install it from your computer."};
        if (c > 0) return new String[] {"Update your phone", "Watch " + watch + ", phone " + phone.trim() + ". Update the phone app."};
        return new String[] {"Up to date", "Version " + watch + ", like your phone."};
    }
}
