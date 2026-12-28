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

import app.openring.core.analysis.BodyWeight;

/**
 * Body weight logged by hand. What is entered here stays in a private preferences file and goes to the
 * sync folder as open-ring-weight.csv; entries made in Healthbase are read from healthbase-weight.csv.
 */
public final class Weights {
    private Weights() {}

    public static final String CSV = "open-ring-weight.csv", MAC = "healthbase-weight.csv";
    private static final String KEY = "log";

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("openring_weight", Context.MODE_PRIVATE);
    }

    /** In the order they were entered. */
    private static List<double[]> own(Context c) {
        return BodyWeight.fromCsv(sp(c).getString(KEY, ""), ZoneId.systemDefault());
    }

    /** An entry for today is dated now, one for an earlier day at 7 am; a second one for that day replaces it. */
    public static synchronized void add(Context c, LocalDate day, double kg) {
        ZoneId z = ZoneId.systemDefault();
        double at = day.isBefore(LocalDate.now()) ? day.atTime(7, 0).atZone(z).toEpochSecond() : System.currentTimeMillis() / 1000;
        boolean newest = true;
        for (double[] e : load(c)) newest &= e[0] <= at;
        List<double[]> log = own(c);
        for (int i = log.size() - 1; i >= 0; i--) if (log.get(i)[0] == at) log.remove(i);
        log.add(new double[] {at, kg});
        sp(c).edit().putString(KEY, BodyWeight.toCsv(log, z)).apply();
        Prefs p = Prefs.of(c);
        if (newest) p.setProfile(p.age(), p.sex(), (int) Math.round(kg), p.heightCm(), p.targetKcal());
    }

    /** Adds a weight measured at this time and returns the time it is stored under. */
    static synchronized long addAt(Context c, long at, double kg) {
        List<double[]> log = own(c);
        double free = app.openring.core.analysis.BloodPressure.free(log, at);
        log.add(new double[] {free, kg});
        sp(c).edit().putString(KEY, BodyWeight.toCsv(log, ZoneId.systemDefault())).commit();
        load(c); // the newest one also goes into the profile
        return (long) free;
    }

    static synchronized boolean remove(Context c, long at) {
        List<double[]> log = own(c);
        boolean any = false;
        for (int i = log.size() - 1; i >= 0; i--) if ((long) log.get(i)[0] == at) any |= log.remove(i) != null;
        if (any) sp(c).edit().putString(KEY, BodyWeight.toCsv(log, ZoneId.systemDefault())).commit();
        return any;
    }

    /** Takes back what was entered last on this phone; false when there is nothing. */
    public static synchronized boolean undo(Context c) {
        List<double[]> log = own(c);
        if (log.isEmpty()) return false;
        log.remove(log.size() - 1);
        sp(c).edit().putString(KEY, BodyWeight.toCsv(log, ZoneId.systemDefault())).apply();
        return true;
    }

    /** Phone and Mac together, oldest first. Reads the sync folder, so call it from a worker thread. */
    public static List<double[]> load(Context c) {
        List<double[]> log = Prefs.of(c).demo() ? demo(LocalDate.now(), ZoneId.systemDefault()) : own(c);
        if (!Prefs.of(c).demo()) log.addAll(BodyWeight.fromCsv(AutoExport.read(c, MAC), ZoneId.systemDefault()));
        Collections.sort(log, new Comparator<double[]>() {
            @Override
            public int compare(double[] a, double[] b) {
                return Double.compare(a[0], b[0]);
            }
        });
        if (!Prefs.of(c).demo() && !log.isEmpty()) profile(c, log.get(log.size() - 1));
        return log;
    }

    /** The newest weight, also one from Healthbase, is the one calories are worked out with. Each counts once, so typing another one in Settings stays. */
    private static void profile(Context c, double[] newest) {
        if (newest[0] <= sp(c).getLong("applied", 0)) return;
        sp(c).edit().putLong("applied", (long) newest[0]).apply();
        Prefs p = Prefs.of(c);
        int kg = (int) Math.round(newest[1]);
        if (kg != p.weightKg()) p.setProfile(p.age(), p.sex(), kg, p.heightCm(), p.targetKcal());
    }

    public static void csv(Context c, OutputStream os) throws IOException {
        os.write(BodyWeight.toCsv(own(c), ZoneId.systemDefault()).getBytes(StandardCharsets.UTF_8));
    }

    /** Fourteen made up weeks, weighed every other day. */
    static List<double[]> demo(LocalDate today, ZoneId z) {
        List<double[]> log = new ArrayList<double[]>();
        for (int i = 98; i >= 0; i -= 2) {
            double kg = 74.2 + i * 0.018 + 0.5 * Math.sin(i * 1.7) + 0.3 * Math.sin(i / 9.0);
            log.add(new double[] {today.minusDays(i).atTime(7, 0).atZone(z).toEpochSecond(), Math.round(kg * 10) / 10.0});
        }
        return log;
    }
}
