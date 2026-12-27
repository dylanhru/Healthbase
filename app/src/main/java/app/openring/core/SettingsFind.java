package app.openring.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The search on the Settings page: which cards fit what was typed. The same rules as web/settings.js in Healthbase. */
public final class SettingsFind {
    private SettingsFind() {}

    static String plain(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("[\\u0300-\\u036f]", "");
    }

    /** One answer per card: every typed word is in it. Only when no card has them all, one wrong letter per longer word is let through. */
    public static boolean[] match(String typed, List<String> cards) {
        List<String> words = new ArrayList<String>();
        for (String w : plain(typed).trim().split("\\s+")) if (!w.isEmpty()) words.add(w);
        boolean[] out = new boolean[cards.size()];
        boolean any = false;
        for (int pass = 0; pass < 2 && !any; pass++) {
            for (int i = 0; i < out.length; i++) {
                String all = plain(cards.get(i));
                out[i] = true;
                for (String w : words) out[i] &= all.contains(w) || pass == 1 && close(w, all);
                any |= out[i];
            }
        }
        return out;
    }

    private static boolean close(String word, String all) {
        if (word.length() < 4) return false;
        for (String w : all.split("[^a-z0-9]+")) if (w.length() > 3 && near(word, w)) return true;
        return false;
    }

    /** One letter wrong, missing or too many, or two swapped. */
    static boolean near(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 1) return false;
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) i++;
        String x = a.substring(i), y = b.substring(i), xs = x.isEmpty() ? x : x.substring(1), ys = y.isEmpty() ? y : y.substring(1);
        return xs.equals(ys) || xs.equals(y) || x.equals(ys)
                || x.length() > 1 && y.length() > 1 && x.charAt(0) == y.charAt(1) && x.charAt(1) == y.charAt(0) && x.substring(2).equals(y.substring(2));
    }
}
