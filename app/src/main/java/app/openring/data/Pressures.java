package app.openring.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import app.openring.core.analysis.BloodPressure;

/**
 * Blood pressure typed in from a cuff. What is entered here stays in a private preferences file and goes to the
 * sync folder as open-ring-pressure.csv; entries made in Healthbase are read from healthbase-pressure.csv.
 */
public final class Pressures {
    private Pressures() {}

    public static final String CSV = "open-ring-pressure.csv", MAC = "healthbase-pressure.csv";
    private static final String KEY = "log";

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("openring_pressure", Context.MODE_PRIVATE);
    }

    /** In the order they were entered. */
    private static List<double[]> own(Context c) {
        return BloodPressure.fromCsv(sp(c).getString(KEY, ""), ZoneId.systemDefault());
    }

    private static void keep(Context c, List<double[]> log) {
        sp(c).edit().putString(KEY, BloodPressure.toCsv(log, ZoneId.systemDefault())).apply();
    }

    /** @param reading upper, lower, pulse or NaN */
    public static synchronized void add(Context c, long at, double[] reading) {
        List<double[]> log = own(c);
        log.add(new double[] {BloodPressure.free(log, at), reading[0], reading[1], reading[2]});
        keep(c, log);
    }

    /** Adds a reading and returns the time it is stored under. */
    static synchronized long addAt(Context c, long at, double[] reading) {
        List<double[]> log = own(c);
        double free = BloodPressure.free(log, at);
        add(c, at, reading);
        return (long) free;
    }

    static synchronized boolean remove(Context c, long at) {
        List<double[]> log = own(c);
        boolean any = false;
        for (int i = log.size() - 1; i >= 0; i--) if ((long) log.get(i)[0] == at) any |= log.remove(i) != null;
        if (any) keep(c, log);
        return any;
    }

    /** Takes back what was entered last on this phone. */
    public static synchronized void undo(Context c) {
        List<double[]> log = own(c);
        if (log.isEmpty()) return;
        log.remove(log.size() - 1);
        keep(c, log);
    }

    /** Phone and Mac together, oldest first. Reads the sync folder, so call it from a worker thread. */
    public static List<double[]> load(Context c) {
        boolean demo = Prefs.of(c).demo();
        List<double[]> log = demo ? demo(LocalDate.now(), ZoneId.systemDefault()) : own(c);
        if (!demo) log.addAll(BloodPressure.fromCsv(AutoExport.read(c, MAC), ZoneId.systemDefault()));
        Collections.sort(log, new Comparator<double[]>() {
            @Override
            public int compare(double[] a, double[] b) {
                return Double.compare(a[0], b[0]);
            }
        });
        return log;
    }

    public static void csv(Context c, OutputStream os) throws IOException {
        os.write(BloodPressure.toCsv(own(c), ZoneId.systemDefault()).getBytes(StandardCharsets.UTF_8));
    }

    /** Six made up weeks, measured every other morning. */
    private static List<double[]> demo(LocalDate today, ZoneId z) {
        List<double[]> log = new ArrayList<double[]>();
        for (int i = 42; i >= 0; i -= 2) {
            log.add(new double[] {today.minusDays(i).atTime(7, 0).atZone(z).toEpochSecond(), Math.round(121 + i * 0.1 + 4 * Math.sin(i * 1.7)),
                    Math.round(77 + i * 0.05 + 3 * Math.sin(i * 1.1)), Math.round(60 + 3 * Math.sin(i))});
        }
        return log;
    }
}
