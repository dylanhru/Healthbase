package app.openring.core.analysis;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Finds the foods of the library in a note, word for word. The same rules as Healthbase's food_words.py. */
public final class FoodWords {
    private FoodWords() {}

    private static final Set<String> FILLER = new HashSet<String>(Arrays.asList("a", "an", "the", "some", "of", "my", "i", "had", "ate", "just", "have", "having", "eating"));
    private static final Map<String, Double> NUMBERS = new HashMap<String, Double>();
    private static final Set<String> UNITS = new HashSet<String>(Arrays.asList("g", "gram", "kg", "ml", "l", "litre", "liter", "oz", "lb", "cup", "slice", "piece", "tbsp", "tsp", "spoon",
            "tablespoon", "teaspoon", "handful", "bowl", "plate", "glass", "can", "bottle", "pack", "packet", "inch", "cm", "percent", "%"));
    private static final Pattern MEAL = Pattern.compile("\\bfor (?:my |a )?(?:breakfast|brunch|lunch|dinner|tea|supper|dessert|snack)\\b");

    static {
        String[] words = {"half", "one", "two", "couple", "three", "four", "five", "six"};
        double[] n = {0.5, 1, 2, 2, 3, 4, 5, 6};
        for (int i = 0; i < words.length; i++) NUMBERS.put(words[i], n[i]);
    }

    /** A food and how many portions of it. */
    public static final class Part {
        public final double qty;
        public final String key;

        Part(double qty, String key) {
            this.qty = qty;
            this.key = key;
        }
    }

    private static String single(String w) {
        int n = w.length();
        if (n > 4 && w.endsWith("ies")) return w.substring(0, n - 3) + "y";
        if (n > 4 && w.endsWith("oes")) return w.substring(0, n - 2);
        return n > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") ? w.substring(0, n - 1) : w;
    }

    /** "Two chicken burgers" gives 2 and "chicken burger". */
    public static Part key(String text) {
        String t = MEAL.matcher(text.toLowerCase(Locale.ROOT).replace("\u2019", "").replace("'", "")).replaceAll(" ");
        List<String> words = new ArrayList<String>();
        for (String w : t.split("[^\\p{L}\\p{N}_.%]+")) {
            w = w.replaceAll("^\\.+|\\.+$", "");
            if (!w.isEmpty() && !FILLER.contains(w)) words.add(single(w));
        }
        if (words.size() > 1 && !UNITS.contains(words.get(1))) {
            String first = words.get(0);
            double n = NUMBERS.containsKey(first) ? NUMBERS.get(first) : first.matches("\\d{1,2}(\\.\\d)?") ? Double.parseDouble(first) : 0;
            if (n > 0) return new Part(n, String.join(" ", words.subList(1, words.size())));
        }
        return new Part(1, String.join(" ", words));
    }

    /** The note as foods of the library, or null when any part of it is not in there. */
    public static List<Part> match(String text, Set<String> known) {
        List<String> p = new ArrayList<String>();
        for (String s : text.toLowerCase(Locale.ROOT).split("\\s*(?:[,;+&]|\\band\\b|\\bplus\\b)\\s*")) if (!s.trim().isEmpty()) p.add(s);
        List<Part> out = new ArrayList<Part>();
        int i = 0;
        while (i < p.size()) {
            int from = i;
            for (int j = p.size(); j > i; j--) { // the longest first: "mac and cheese" is one food
                Part k = key(String.join(" and ", p.subList(i, j)));
                if (known.contains(k.key)) {
                    out.add(k);
                    i = j;
                    break;
                }
            }
            if (i == from) return null;
        }
        return out.isEmpty() ? null : out;
    }
}
