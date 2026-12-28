package app.openring.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.openring.core.analysis.Combine;
import app.openring.core.analysis.Stress;

/**
 * The daily stress answer, kept in a private preferences file and copied to the sync folder as
 * open-ring-stress.csv; answers given in Healthbase come from healthbase-stress.csv.
 */
public final class StressLog {
    private StressLog() {}

    public static final String CSV = "open-ring-stress.csv", MAC = "healthbase-stress.csv";
    private static final String KEY = "log";
    public static final int DAYS = 28;

    /** The last 28 days, today last. */
    public static final class Info {
        public LocalDate today;
        public Map<LocalDate, Integer> felt = new HashMap<LocalDate, Integer>();
        /** Per day and signal how far the night was from the usual, positive for more load; NaN when unknown. */
        public final double[][] load = new double[DAYS][];
        /** Nights so far for each signal, from the device that has the most. */
        public final int[] nights = new int[Stress.FIELDS.length];
        public final Map<LocalDate, Double> sleep = new HashMap<LocalDate, Double>();
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("openring_stress", Context.MODE_PRIVATE);
    }

    private static List<long[]> own(Context c) {
        return Stress.fromCsv(sp(c).getString(KEY, ""), ZoneId.systemDefault());
    }

    public static synchronized void add(Context c, int level) {
        List<long[]> log = own(c);
        log.add(new long[] {System.currentTimeMillis() / 1000, level});
        sp(c).edit().putString(KEY, Stress.toCsv(log, ZoneId.systemDefault())).apply();
    }

    static synchronized void addAt(Context c, long at, int level) {
        List<long[]> log = own(c);
        log.add(new long[] {at, level});
        sp(c).edit().putString(KEY, Stress.toCsv(log, ZoneId.systemDefault())).commit();
    }

    static synchronized boolean remove(Context c, long at, int level) {
        List<long[]> log = own(c);
        for (int i = log.size() - 1; i >= 0; i--) {
            if (log.get(i)[0] != at || log.get(i)[1] != level) continue;
            log.remove(i);
            sp(c).edit().putString(KEY, Stress.toCsv(log, ZoneId.systemDefault())).commit();
            return true;
        }
        return false;
    }

    public static void csv(Context c, OutputStream os) throws IOException {
        os.write(Stress.toCsv(own(c), ZoneId.systemDefault()).getBytes(StandardCharsets.UTF_8));
    }

    /** Reads the database and the sync folder, so call it from a worker thread. */
    public static Info load(Context c, JSONObject watch) {
        Info in = new Info();
        ZoneId z = ZoneId.systemDefault();
        LocalDate today = in.today = LocalDate.now();
        boolean demo = Prefs.of(c).demo();
        List<long[]> log = demo ? demo(today, z) : own(c);
        if (!demo) log.addAll(Stress.fromCsv(AutoExport.read(c, MAC), z));
        Collections.sort(log, new Comparator<long[]>() {
            @Override
            public int compare(long[] a, long[] b) {
                return Long.compare(a[0], b[0]);
            }
        });
        in.felt = Stress.daily(log, z);

        int n = DAYS + Stress.WINDOW, fields = Stress.FIELDS.length;
        LocalDate first = today.minusDays(n - 1);
        double[][][] v = new double[fields][2][n];
        for (double[][] f : v) for (double[] s : f) java.util.Arrays.fill(s, Double.NaN);
        Map<String, JSONObject> days = new HashMap<String, JSONObject>();
        for (String[] r : Db.get(c).daysJson(first.toString(), today.toString())) {
            JSONObject o = Json.parse(r[1]);
            if (o != null) days.put(r[0], o);
        }
        for (int i = 0; i < n; i++) {
            LocalDate d = first.plusDays(i);
            JSONObject ring = days.get(d.toString()), w = watch == null ? null : watch.optJSONObject(d.toString());
            for (int f = 0; f < fields; f++) {
                v[f][0][i] = Json.d(ring, Stress.FIELDS[f]);
                v[f][1][i] = Json.d(w, Stress.FIELDS[f]);
            }
            // naps count too, from the device that recorded most of them
            in.sleep.put(d, Combine.average(Json.d(ring, "asleep_min"), Json.d(w, "asleep_min"))
                    + Math.max(ring == null ? 0 : ring.optDouble("extra_min", 0), w == null ? 0 : w.optDouble("extra_min", 0)));
        }
        for (int i = 0; i < DAYS; i++) {
            int at = Stress.WINDOW + i;
            in.load[i] = new double[fields];
            for (int f = 0; f < fields; f++) {
                // each device against its own usual, then together
                in.load[i][f] = Stress.load(f, Combine.average(Stress.distance(Stress.before(v[f][0], at), v[f][0][at]), Stress.distance(Stress.before(v[f][1], at), v[f][1][at])));
            }
        }
        for (int f = 0; f < fields; f++) {
            in.nights[f] = Math.max(app.openring.core.analysis.Stats.countFinite(Stress.before(v[f][0], n)), app.openring.core.analysis.Stats.countFinite(Stress.before(v[f][1], n)));
        }
        return in;
    }

    /** Four made up weeks with a busy stretch. */
    private static List<long[]> demo(LocalDate today, ZoneId z) {
        int[] felt = {2, 1, 2, 3, 3, 4, 2, 1, 2, 2, 3, 4, 4, 5, 3, 2, 2, 1, 2, 3, 2, 2, 4, 3, 2, 1, 2};
        List<long[]> out = new ArrayList<long[]>();
        for (int i = 0; i < felt.length; i++) out.add(new long[] {today.minusDays(felt.length - i).atTime(20, 0).atZone(z).toEpochSecond(), felt[i]});
        return out;
    }
}
