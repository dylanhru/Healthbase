package app.openring.core.analysis;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Body weight logged by hand. It moves by a kilo or two from day to day with water, salt and food, so the 7
 * day average carries the message. The same rules as Healthbase's weight.py. Entries are {unix seconds, kg}.
 */
public final class BodyWeight {
    private BodyWeight() {}

    public static final int LOW = 30, HIGH = 250;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    /** NaN when it is not a weight from 30 to 250 kg. */
    public static double parse(String text) {
        try {
            double v = Double.parseDouble(text.trim().replace(',', '.'));
            return v >= LOW && v <= HIGH ? Math.round(v * 10) / 10.0 : Double.NaN;
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    public static String toCsv(List<double[]> log, ZoneId z) {
        StringBuilder sb = new StringBuilder("ts,kg\n");
        for (double[] e : log) sb.append(STAMP.format(LocalDateTime.ofInstant(Instant.ofEpochSecond((long) e[0]), z))).append(',').append(String.format(Locale.US, "%.1f", e[1])).append('\n');
        return sb.toString();
    }

    /** Damaged rows are left out. */
    public static List<double[]> fromCsv(String csv, ZoneId z) {
        List<double[]> out = new ArrayList<double[]>();
        if (csv == null) return out;
        for (String line : csv.split("\r?\n")) {
            String[] p = line.split(",", -1);
            double kg = p.length == 2 ? parse(p[1]) : Double.NaN;
            if (Double.isNaN(kg)) continue;
            try {
                out.add(new double[] {LocalDateTime.parse(p[0]).atZone(z).toEpochSecond(), kg});
            } catch (java.time.DateTimeException e) {
                // a damaged time: leave the row out
            }
        }
        return out;
    }

    /** Mean of the week that ends with this day, NaN without an entry. */
    public static double average(List<double[]> log, LocalDate day, ZoneId z) {
        double from = day.minusDays(6).atStartOfDay(z).toEpochSecond(), to = day.plusDays(1).atStartOfDay(z).toEpochSecond(), sum = 0;
        int n = 0;
        for (double[] e : log) {
            if (e[0] < from || e[0] >= to) continue;
            sum += e[1];
            n++;
        }
        return n == 0 ? Double.NaN : sum / n;
    }

    /** Difference of the 7 day averages now and that many days ago, NaN when one is missing. */
    public static double change(List<double[]> log, LocalDate today, int days, ZoneId z) {
        return average(log, today, z) - average(log, today.minusDays(days), z);
    }
}
