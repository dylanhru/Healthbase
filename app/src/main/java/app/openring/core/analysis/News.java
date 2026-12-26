package app.openring.core.analysis;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** What came in while the app is open, as one short message {text, page}. The same rules as Healthbase's news.py. */
public final class News {
    private News() {}

    /** At most 60 characters, cut at a word. */
    public static String brief(String text) {
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() <= 60) return t;
        int cut = t.lastIndexOf(' ', 60);
        return t.substring(0, cut < 1 ? 60 : cut).replaceAll("[,.]+$", "") + "\u2026";
    }

    /** What {@code after} has that {@code before} had not, or null. Several at once become one message. */
    public static String[] fresh(Map<String, String[]> before, Map<String, String[]> after) {
        String[] one = null;
        int n = 0;
        for (Map.Entry<String, String[]> e : after.entrySet()) {
            if (before.containsKey(e.getKey())) continue;
            one = e.getValue();
            n++;
        }
        return n < 2 ? one : new String[] {n + " new entries came in from your Mac.", "overview"};
    }

    /** Food notes whose calories the Mac has found since, or null. A number typed in here is no news. */
    public static String[] estimated(List<FoodLog.Entry> before, List<FoodLog.Entry> after) {
        Map<String, FoodLog.Entry> was = new HashMap<String, FoodLog.Entry>();
        for (FoodLog.Entry e : before) was.put(e.id, e);
        FoodLog.Entry one = null;
        int n = 0;
        for (FoodLog.Entry e : after) {
            FoodLog.Entry old = was.get(e.id);
            if (old == null || old.known() || !e.known() || e.foods.isEmpty()) continue;
            one = e;
            n++;
        }
        if (n == 0) return null;
        String text = n > 1 ? String.format(Locale.US, "%d food notes have their calories now.", n)
                : brief(one.said.equals(FoodLog.PHOTO) ? one.foods : one.said) + ": " + FoodLog.span(one.low, one.high) + " kcal.";
        return new String[] {text, "food"};
    }
}
