package app.openring.core.analysis;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Blood pressure from a cuff, typed in by hand. One reading says little, so the 7 day average carries the
 * message. The same rules as Healthbase's pressure.py. Entries are {unix seconds, upper, lower, pulse or NaN}.
 */
public final class BloodPressure {
    private BloodPressure() {}

    /** Days with a reading before the average is compared with the limits. */
    public static final int DAYS = 3;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    public static final String URGENT = "Your newest reading is very high. Sit quietly for five minutes and measure again. If it stays at 180/110 or more, see a doctor today. "
            + "With chest pain, trouble breathing, weakness, or trouble seeing or speaking, call 000 now.";

    private static int whole(String text, int low, int high) {
        int v = Integer.parseInt(text.trim());
        if (v < low || v > high) throw new NumberFormatException(text);
        return v;
    }

    /** {upper, lower, pulse or NaN}, or null when these cannot be a reading. The pulse may be empty. */
    public static double[] parse(String upper, String lower, String pulse) {
        try {
            int s = whole(upper, 60, 260), d = whole(lower, 30, 160);
            return s <= d ? null : new double[] {s, d, pulse.trim().isEmpty() ? Double.NaN : whole(pulse, 30, 220)};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static final List<String> UNITS = Arrays.asList("one two three four five six seven eight nine".split(" ")),
            TEENS = Arrays.asList("ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(" ")),
            TENS = Arrays.asList("twenty thirty forty fifty sixty seventy eighty ninety".split(" "));
    private static final Pattern TOKEN = Pattern.compile("[a-z]+|\\d+|[^a-z\\d\\s]"),
            HALF = Pattern.compile("\\b(\\d{1,2}?)(?: ?[:.]? ?(\\d{2}))? ?([ap]) ?\\.? ?m\\b"), FULL = Pattern.compile("\\bat (\\d{1,2}) ?: ?(\\d{2})\\b()"),
            BEAT = Pattern.compile("\\b(?:pulse|heart ?rate|heart beat|heartbeat)\\D{0,12}(\\d{2,3})\\b|\\b(\\d{2,3}) ?(?:bpm|beats)"), NUMBER = Pattern.compile("\\b\\d{2,3}\\b");

    /** Number words as digits, the way people say them: "one twenty over eighty" is "120 over 80". */
    static String digits(String text) {
        List<String> out = new ArrayList<String>();
        int n = 0;
        String stage = ""; // what may follow the number so far
        Matcher m = TOKEN.matcher(text.toLowerCase(Locale.ENGLISH).replaceAll("(?<=[a-z])-(?=[a-z])", " "));
        while (m.find()) {
            String w = m.group();
            boolean unit = UNITS.contains(w), ten = TENS.contains(w);
            int value = unit ? UNITS.indexOf(w) + 1 : ten ? TENS.indexOf(w) * 10 + 20 : TEENS.contains(w) ? TEENS.indexOf(w) + 10 : 0;
            if (w.equals("and") && stage.equals("hundred")) continue;
            if (w.equals("hundred") || (w.equals("oh") || w.equals("zero")) && stage.equals("unit")) {
                n = (stage.equals("unit") ? n : 1) * 100;
                stage = "hundred";
            } else if (value > 0 && (stage.equals("hundred") || stage.equals("unit") && !unit || stage.equals("ten") && unit)) {
                n = (stage.equals("unit") ? n * 100 : n) + value;
                stage = ten ? "ten" : "done";
            } else {
                if (!stage.isEmpty()) out.add(String.valueOf(n));
                n = value;
                stage = value == 0 ? "" : unit ? "unit" : ten ? "ten" : "done";
                if (value == 0) out.add(w);
            }
        }
        if (!stage.isEmpty()) out.add(String.valueOf(n));
        return String.join(" ", out);
    }

    /** A reading as it is said or typed, "120 over 80, pulse 62, at 7 am": {upper, lower, pulse or NaN, unix seconds or 0 for now}; null without a reading. */
    public static double[] inWords(String said, java.time.ZonedDateTime now) {
        String text = digits(said);
        int minute = -1;
        Matcher clock = HALF.matcher(text);
        boolean timed = clock.find();
        if (!timed) timed = (clock = FULL.matcher(text)).find();
        if (timed) {
            int h = Integer.parseInt(clock.group(1)), m = clock.group(2) == null ? 0 : Integer.parseInt(clock.group(2));
            String half = clock.group(3);
            if (m < 60 && (half.isEmpty() ? h < 24 : h >= 1 && h <= 12)) minute = (half.isEmpty() ? h : h % 12 + (half.equals("p") ? 12 : 0)) * 60 + m;
            text = text.substring(0, clock.start()) + " " + text.substring(clock.end());
        }
        Matcher beat = BEAT.matcher(text);
        String pulse = null;
        if (beat.find()) {
            pulse = beat.group(1) == null ? beat.group(2) : beat.group(1);
            text = text.substring(0, beat.start()) + " " + text.substring(beat.end());
        }
        List<String> numbers = new ArrayList<String>();
        Matcher each = NUMBER.matcher(text.replaceAll("\\b(\\d{3})(\\d{2})\\b", "$1 $2"));
        while (each.find()) numbers.add(each.group());
        if (numbers.size() < 2 || numbers.size() > (pulse == null ? 3 : 2)) return null;
        double[] r = parse(numbers.get(0), numbers.get(1), pulse != null ? pulse : numbers.size() > 2 ? numbers.get(2) : "");
        if (r == null) return null;
        boolean before = text.contains("yesterday");
        double at = 0;
        if (minute >= 0 || before) {
            java.time.ZonedDateTime t = minute < 0 ? now : now.toLocalDate().atTime(minute / 60, minute % 60).atZone(now.getZone());
            if (before || t.isAfter(now)) t = t.minusDays(1); // a time still to come was last night
            at = t.withSecond(0).toEpochSecond();
        }
        return new double[] {r[0], r[1], r[2], at};
    }

    public static String toCsv(List<double[]> log, ZoneId z) {
        StringBuilder sb = new StringBuilder("ts,sys,dia,pulse\n");
        for (double[] e : log) {
            sb.append(STAMP.format(LocalDateTime.ofInstant(Instant.ofEpochSecond((long) e[0]), z))).append(',').append((int) e[1]).append(',').append((int) e[2]).append(',')
                    .append(Double.isNaN(e[3]) ? "" : String.valueOf((int) e[3])).append('\n');
        }
        return sb.toString();
    }

    /** Damaged rows are left out. */
    public static List<double[]> fromCsv(String csv, ZoneId z) {
        List<double[]> out = new ArrayList<double[]>();
        if (csv == null) return out;
        for (String line : csv.split("\r?\n")) {
            String[] p = line.split(",", -1);
            double[] v = p.length == 4 ? parse(p[1], p[2], p[3]) : null;
            if (v == null) continue;
            try {
                out.add(new double[] {LocalDateTime.parse(p[0]).atZone(z).toEpochSecond(), v[0], v[1], v[2]});
            } catch (java.time.DateTimeException e) {
                // a damaged time: leave the row out
            }
        }
        return out;
    }

    /** The first second from {@code at} on without an entry, so two readings in one minute both stay. */
    public static double free(List<double[]> log, double at) {
        Set<Double> taken = new HashSet<Double>();
        for (double[] e : log) taken.add(e[0]);
        while (taken.contains(at)) at++;
        return at;
    }

    /** {upper, lower, pulse or NaN, readings, days measured} of the week that ends with this day, rounded as shown; null without a reading. */
    public static double[] week(List<double[]> log, LocalDate day, ZoneId z) {
        double from = day.minusDays(6).atStartOfDay(z).toEpochSecond(), to = day.plusDays(1).atStartOfDay(z).toEpochSecond(), s = 0, d = 0, p = 0;
        int n = 0, beats = 0;
        Set<LocalDate> days = new HashSet<LocalDate>();
        for (double[] e : log) {
            if (e[0] < from || e[0] >= to) continue;
            s += e[1];
            d += e[2];
            n++;
            days.add(Instant.ofEpochSecond((long) e[0]).atZone(z).toLocalDate());
            if (Double.isNaN(e[3])) continue;
            p += e[3];
            beats++;
        }
        return n == 0 ? null : new double[] {Math.floor(s / n + 0.5), Math.floor(d / n + 0.5), beats == 0 ? Double.NaN : Math.floor(p / beats + 0.5), n, days.size()};
    }

    /** One reading that is worth measuring again right away. */
    public static boolean urgent(double upper, double lower) {
        return upper >= 180 || lower >= 110;
    }

    /** True when the average of enough days counts as high for readings at home. */
    public static boolean high(double[] week) {
        return week != null && week[4] >= DAYS && (week[0] >= 135 || week[1] >= 85);
    }

    public static String advice(double[] week) {
        if (week == null) return "No reading in the last 7 days.";
        if (week[4] < DAYS) return "Measure on at least " + DAYS + " days in a week before you read much into the average.";
        if (high(week)) return "Your average is at or above 135/85, which counts as high for readings at home. Show these numbers to your GP.";
        if (week[0] < 90 || week[1] < 60) return "Your average is on the low side. That is normal for some people. If you feel dizzy or faint, talk to your GP.";
        return "Your average is below 135/85, the level that counts as high for readings at home.";
    }
}
