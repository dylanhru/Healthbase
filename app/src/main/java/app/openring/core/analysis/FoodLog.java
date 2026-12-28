package app.openring.core.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Food notes. The phone keeps lines "id|time|kcal|changed|words": kcal is a total typed in here, no words
 * means deleted. Lines "t|id|eaten|changed" move a note to another time, lines "a|id|time" say that a note
 * is a different meal although it looks like another one. Healthbase sends back every note with its calories, the notes deleted there, and the food library.
 */
public final class FoodLog {
    private FoodLog() {}

    public static final String HEAD = "healthbase food 1";
    static final int KEEP_DAYS = 90;
    /** The words of a note that is only a picture. The same in Healthbase's food.py. */
    public static final String PHOTO = "Photo";

    public static final class Entry {
        public String id, said, foods = "", problem = "";
        public long at;
        /** kcal, NaN until known. */
        public double low = Double.NaN, high = Double.NaN;
        /** Grams, NaN until known. */
        public double fibre = Double.NaN;
        long changed;

        public boolean known() {
            return !Double.isNaN(low);
        }
    }

    /** Characters of one note, the same as in Healthbase on the Mac. */
    static final int MAX_SAID = 2000;

    public static String clean(String said) {
        return clean(said, MAX_SAID);
    }

    static String clean(String said, int most) {
        String s = said == null ? "" : said.replace('|', ' ').replaceAll("\\s+", " ").trim();
        return s.length() > most ? s.substring(0, most) : s;
    }

    /** Adds a note; lines Healthbase has had for long are dropped here. */
    public static String add(String own, long millis, String said) {
        String s = clean(said);
        if (s.isEmpty()) return own;
        StringBuilder sb = new StringBuilder();
        long id = millis, oldest = millis / 1000 - KEEP_DAYS * 86400L;
        for (String[] t : moves(own)) if (number(t[3]) >= oldest) sb.append(String.join("|", t)).append('\n');
        for (String a : aparts(own)) if (number(a.split("\\|")[2]) >= oldest) sb.append(a).append('\n');
        for (String[] p : rows(own)) {
            if (p[0].equals("p" + id)) id++;
            if (number(p[1]) >= oldest) sb.append(String.join("|", p)).append('\n');
        }
        return sb.append('p').append(id).append('|').append(millis / 1000).append("||0|").append(s).toString();
    }

    /** Id of the note {@link #add} just put at the end. */
    public static String newest(String own) {
        String line = own.substring(own.lastIndexOf('\n') + 1);
        return line.substring(0, line.indexOf('|'));
    }

    /** Changes one note: its total, or with kcal null deletes it. */
    public static String change(String own, Entry e, Integer kcal, long now) {
        StringBuilder sb = new StringBuilder();
        for (String[] t : moves(own)) sb.append(String.join("|", t)).append('\n');
        for (String a : aparts(own)) sb.append(a).append('\n');
        long at = e.at;
        for (String[] p : rows(own)) {
            if (p[0].equals(e.id)) at = (long) number(p[1]);
            else sb.append(String.join("|", p)).append('\n');
        }
        return sb.append(e.id).append('|').append(at).append('|').append(kcal == null ? "" : kcal).append('|').append(now).append('|').append(kcal == null ? "" : e.said).toString();
    }

    /** Moves a note to the time it was eaten, both in epoch seconds; its words and calories stay. */
    public static String move(String own, Entry e, long eaten, long now) {
        StringBuilder sb = new StringBuilder("t|" + e.id + "|" + eaten + "|" + now);
        for (String line : own.split("\n")) if (!line.isEmpty() && !line.startsWith("t|" + e.id + "|")) sb.append('\n').append(line);
        return sb.toString();
    }

    /** Logs a deleted note again, at its old time. It is a new note, because Healthbase never takes a deleted one back. */
    public static String restore(String own, Entry e, long millis) {
        Entry n = new Entry();
        String s = add(own, millis, e.said);
        n.id = newest(s);
        n.at = millis / 1000;
        n.said = clean(e.said);
        if (e.known() && e.foods.isEmpty()) s = change(s, n, (int) Math.round(e.low), millis / 1000); // a number typed in
        return move(s, n, e.at, millis / 1000);
    }

    private static List<String> aparts(String own) {
        List<String> out = new ArrayList<String>();
        for (String line : own.split("\n")) if (line.matches("a\\|[pm]\\d+\\|\\d+")) out.add(line);
        return out;
    }

    /** These notes are different meals: they are not asked about again. */
    public static String apart(String own, List<Entry> notes, long now) {
        StringBuilder sb = new StringBuilder();
        for (Entry e : notes) sb.append("a|").append(e.id).append('|').append(now).append('\n');
        return sb.append(own).toString();
    }

    /** Notes that look like one meal logged more than once, as Healthbase found them, without those removed or settled here since. */
    public static List<List<Entry>> repeats(String own, String mac, List<Entry> entries) {
        List<List<Entry>> out = new ArrayList<List<Entry>>();
        if (mac == null || !mac.startsWith(HEAD)) return out;
        Set<String> fine = new HashSet<String>();
        for (String a : aparts(own)) fine.add(a.split("\\|")[1]);
        for (String line : mac.split("\\r?\\n")) {
            if (!line.startsWith("s|")) continue;
            Set<String> ids = new HashSet<String>(java.util.Arrays.asList(line.substring(2).split("\\|")));
            List<Entry> group = new ArrayList<Entry>();
            boolean open = false;
            for (int i = entries.size() - 1; i >= 0; i--) {
                Entry e = entries.get(i);
                if (!ids.contains(e.id)) continue;
                group.add(e);
                open |= !fine.contains(e.id);
            }
            if (open && group.size() > 1) out.add(group);
        }
        return out;
    }

    private static List<String[]> moves(String own) {
        List<String[]> out = new ArrayList<String[]>();
        for (String line : own.split("\n")) {
            String[] p = line.split("\\|", -1);
            if (p.length == 4 && p[0].equals("t") && p[1].matches("[pm]\\d+") && !Double.isNaN(number(p[2])) && !Double.isNaN(number(p[3]))) out.add(p);
        }
        return out;
    }

    private static List<String[]> rows(String own) {
        List<String[]> out = new ArrayList<String[]>();
        for (String line : own.split("\n")) {
            String[] p = line.split("\\|", 5);
            if (p.length == 5 && p[0].matches("[pm]\\d+") && !Double.isNaN(number(p[1]))) out.add(p);
        }
        return out;
    }

    private static double number(String s) {
        try {
            return s.isEmpty() ? Double.NaN : Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** What the phone sends to Healthbase. */
    public static String toCsv(String own) {
        StringBuilder sb = new StringBuilder("id,logged,kcal,kcal_at,said\n");
        for (String[] p : rows(own)) sb.append(String.join(",", p)).append('\n');
        for (String[] t : moves(own)) sb.append(String.join(",", t)).append(",\n");
        for (String a : aparts(own)) sb.append(a.replace('|', ',')).append(",,\n");
        return sb.toString();
    }

    /** Notes written on this phone that the Mac's answer does not list yet, with the time they were logged. */
    public static Map<String, Long> waiting(String own, String mac) {
        Set<String> there = new HashSet<String>();
        if (mac != null && mac.startsWith(HEAD)) for (String line : mac.split("\\r?\\n")) {
            String[] p = line.split("\\|", 3);
            if (p.length > 1 && (p[0].equals("e") || p[0].equals("g"))) there.add(p[1]);
        }
        Map<String, Long> out = new LinkedHashMap<String, Long>();
        for (String[] p : rows(own)) if (p[0].charAt(0) == 'p' && !p[4].isEmpty() && !there.contains(p[0])) out.put(p[0], (long) number(p[1]));
        return out;
    }

    /** Phone and Mac together, newest first. A note the Mac has not seen gets its calories from the library when it can. */
    public static List<Entry> entries(String own, String mac) {
        Map<String, Entry> all = new LinkedHashMap<String, Entry>();
        Set<String> gone = new HashSet<String>();
        Map<String, String[]> library = new HashMap<String, String[]>();
        Map<String, Long> moved = new HashMap<String, Long>();
        Map<String, Double> fibre = new HashMap<String, Double>();
        if (mac != null && mac.startsWith(HEAD)) {
            for (String line : mac.split("\\r?\\n")) {
                String[] p = line.split("\\|", -1);
                if (p[0].equals("g") && p.length == 2) gone.add(p[1]);
                else if (p[0].equals("f") && p.length == 3 && !Double.isNaN(number(p[2]))) fibre.put(p[1], number(p[2]));
                else if (p[0].equals("t") && p.length == 3 && !Double.isNaN(number(p[2]))) moved.put(p[1], (long) number(p[2]));
                else if (p[0].equals("l") && p.length == 5 && !Double.isNaN(number(p[2])) && !Double.isNaN(number(p[3]))) library.put(p[1], p);
                else if (p[0].equals("e") && p.length == 9 && !Double.isNaN(number(p[2]))) {
                    Entry e = new Entry();
                    e.id = p[1];
                    e.at = (long) number(p[2]);
                    e.low = number(p[3]);
                    e.high = number(p[4]);
                    if (Double.isNaN(e.high)) e.low = Double.NaN;
                    e.changed = Double.isNaN(number(p[5])) ? 0 : (long) number(p[5]);
                    e.foods = p[6];
                    e.problem = p[7];
                    e.said = p[8];
                    all.put(e.id, e);
                }
            }
        }
        for (String[] p : rows(own)) {
            if (gone.contains(p[0])) continue;
            if (p[4].isEmpty()) {
                all.remove(p[0]);
                continue;
            }
            Entry e = all.get(p[0]);
            if (e == null) {
                if (p[0].charAt(0) == 'm') continue; // a note of the Mac that is no longer sent
                e = new Entry();
                e.id = p[0];
                e.at = (long) number(p[1]);
                e.said = p[4];
                if (!e.said.equals(PHOTO)) fromLibrary(e, library);
                all.put(e.id, e);
            }
            double kcal = number(p[2]), changed = number(p[3]);
            if (!Double.isNaN(kcal) && changed > e.changed) e.low = e.high = kcal;
        }
        for (String[] t : moves(own)) {
            Entry e = all.get(t[1]);
            Long there = moved.get(t[1]);
            if (e != null && (there == null || number(t[3]) > there)) e.at = (long) number(t[2]);
        }
        for (Map.Entry<String, Double> f : fibre.entrySet()) if (all.containsKey(f.getKey())) all.get(f.getKey()).fibre = f.getValue();
        List<Entry> out = new ArrayList<Entry>(all.values());
        Collections.sort(out, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                return Long.compare(b.at, a.at);
            }
        });
        return out;
    }

    private static void fromLibrary(Entry e, Map<String, String[]> library) {
        List<FoodWords.Part> parts = FoodWords.match(e.said, library.keySet());
        if (parts == null) return;
        double low = 0, high = 0;
        StringBuilder names = new StringBuilder();
        for (FoodWords.Part p : parts) {
            String[] f = library.get(p.key);
            low += p.qty * number(f[2]);
            high += p.qty * number(f[3]);
            names.append(names.length() == 0 ? "" : ", ").append(p.qty == 1 ? "" : (p.qty == Math.rint(p.qty) ? String.valueOf((int) p.qty) : String.valueOf(p.qty)) + " x ").append(f[4]);
        }
        e.low = low;
        e.high = high;
        e.foods = names.toString();
    }

    /** Grams of fibre from {@code from} until {@code to}, in epoch seconds; NaN when nothing is known. */
    public static double fibre(List<Entry> entries, long from, long to) {
        double s = Double.NaN;
        for (Entry e : entries) if (e.at >= from && e.at < to && !Double.isNaN(e.fibre)) s = (Double.isNaN(s) ? 0 : s) + e.fibre;
        return s;
    }

    /** "500 to 700", rounded to tens, because an estimate is not more exact than that. */
    public static String span(double low, double high) {
        if (low == high) return String.valueOf(Math.round(low));
        long a = Math.round(low / 10) * 10, b = Math.round(high / 10) * 10;
        return a == b ? String.valueOf(a) : a + " to " + b;
    }

    /** {low, high} of what is known from {@code from} until {@code to}, in epoch seconds; null when nothing is. */
    public static double[] sum(List<Entry> entries, long from, long to) {
        double[] s = null;
        for (Entry e : entries) {
            if (e.at < from || e.at >= to || !e.known()) continue;
            if (s == null) s = new double[2];
            s[0] += e.low;
            s[1] += e.high;
        }
        return s;
    }
}
