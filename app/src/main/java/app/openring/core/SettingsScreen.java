package app.openring.core;

import java.util.List;

/** Picks the main settings screen of another app from the names of its screens. */
public final class SettingsScreen {
    private SettingsScreen() {}

    /** A name ending in SettingsActivity first, then MainActivity; null when neither is there, so nothing is guessed. */
    public static String pick(List<String> names) {
        for (String end : new String[] {"SettingsActivity", "SettingActivity", "MainActivity"}) {
            String best = null;
            for (String n : names) if (n.endsWith(end) && (best == null || n.length() < best.length())) best = n;
            if (best != null) return best;
        }
        return null;
    }
}
