import app.openring.core.*;
import app.openring.core.analysis.*;

import java.io.IOException;
import java.util.*;
import app.openring.core.training.Ticks;
import app.openring.core.training.Training;
import app.openring.core.training.WorkoutEdits;

/**
 * Plain JVM tests for the protocol and analysis core. Vectors are the ones open_oura uses in its
 * Rust tests (captured from real rings). Run with tests/run_tests.sh.
 */
public class CoreTest {
    static int passed, failed;

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    static void settingsFind() {
        List<String> cards = Arrays.asList("Sleep Morning appointments calendar wake up", "Screen time Daily goal in minutes", "Ring Find my ring batter\u00edes");
        eq("search by words in any order", Arrays.toString(SettingsFind.match(" goal SCREEN ", cards)), "[false, true, false]");
        eq("search ignores accents", Arrays.toString(SettingsFind.match("batteries", cards)), "[false, false, true]");
        eq("an empty search fits all", Arrays.toString(SettingsFind.match("  ", cards)), "[true, true, true]");
        for (String typo : new String[] {"calender", "calndar", "calenddar", "claendar"}) eq("typo " + typo, Arrays.toString(SettingsFind.match(typo, cards)), "[true, false, false]");
        eq("too far off", Arrays.toString(SettingsFind.match("kalender", cards)), "[false, false, false]");
        eq("short words must fit", Arrays.toString(SettingsFind.match("rong", cards)) + Arrays.toString(SettingsFind.match("rng", cards)), "[false, false, true][false, false, false]");
    }

    static void eq(String name, Object a, Object b) {
        boolean ok = a == null ? b == null : a.equals(b);
        if (!ok) System.out.println("  expected " + b + " got " + a);
        check(name, ok);
    }

    /** Scripted transport: each request hex maps to response frames. */
    static class Mock implements RingClient.Link {
        final Map<String, List<byte[]>> script = new HashMap<String, List<byte[]>>();
        final List<String> writes = new ArrayList<String>();
        final Deque<byte[]> inbox = new ArrayDeque<byte[]>();

        void on(String req, String... frames) {
            List<byte[]> l = new ArrayList<byte[]>();
            for (String f : frames) l.add(Hex.decode(f));
            script.put(req, l);
        }

        public void write(byte[] data) {
            String h = Hex.encode(data);
            writes.add(h);
            List<byte[]> r = script.get(h);
            if (r != null) inbox.addAll(r);
        }

        public byte[] poll(long timeoutMs) {
            return inbox.poll();
        }

        public void clearInbox() {
            inbox.clear();
        }
    }

    /** Builds a stage array from (code, epochs) pairs. */
    static int[] runs(int... pairs) {
        int n = 0;
        for (int i = 1; i < pairs.length; i += 2) n += pairs[i];
        int[] out = new int[n];
        int k = 0;
        for (int i = 0; i < pairs.length; i += 2) for (int j = 0; j < pairs[i + 1]; j++) out[k++] = pairs[i];
        return out;
    }

    static void stageFilter() {
        int D = Stager.DEEP, L = Stager.LIGHT, R = Stager.REM, W = Stager.WAKE;
        int B = StageFilter.BALANCED, C = StageFilter.CALM;
        // short REM blips inside light merge into light
        int[] remBlips = runs(L, 40, R, 3, L, 40, R, 4, L, 40);
        eq("REM blips merge into light", Arrays.toString(StageFilter.filter(remBlips, B)), Arrays.toString(runs(L, 127)));
        // a 2 minute awakening survives Balanced and Calm; 90 seconds survives Balanced only
        int[] wake2 = runs(L, 40, W, 4, L, 40);
        eq("2 minute awakening survives Balanced", Arrays.toString(StageFilter.filter(wake2, B)), Arrays.toString(wake2));
        eq("2 minute awakening survives Calm", Arrays.toString(StageFilter.filter(wake2, C)), Arrays.toString(wake2));
        int[] wake90 = runs(L, 40, W, 3, L, 40);
        eq("90 s awakening survives Balanced", Arrays.toString(StageFilter.filter(wake90, B)), Arrays.toString(wake90));
        eq("90 s awakening merges under Calm", Arrays.toString(StageFilter.filter(wake90, C)), Arrays.toString(runs(L, 83)));
        // a 30 s awakening merges under Balanced, into the neighbour closest in depth (REM before light)
        int[] wake30 = runs(L, 40, W, 1, R, 40);
        eq("30 s awakening merges under Balanced", Arrays.toString(StageFilter.filter(wake30, B)), Arrays.toString(runs(L, 40, R, 41)));
        // a short awake run is kept even though it is shorter than the stage minimum
        int[] wake1min = runs(D, 30, W, 2, D, 30);
        eq("1 minute awakening kept under Balanced", Arrays.toString(StageFilter.filter(wake1min, B)), Arrays.toString(wake1min));
        // short deep between light and REM: light is closer in depth
        int[] deepBlip = runs(L, 20, D, 2, R, 20);
        eq("short deep joins light", Arrays.toString(StageFilter.filter(deepBlip, B)), Arrays.toString(runs(L, 22, R, 20)));
        // tie in depth goes to the longer neighbour
        int[] tie = runs(D, 10, L, 3, D, 30);
        eq("tie goes to the longer neighbour", Arrays.toString(StageFilter.filter(tie, B)), Arrays.toString(runs(D, 43)));
        // unknown epochs are never changed and never absorb anything
        int[] unk = runs(0, 5, R, 2, L, 30, 0, 3, L, 30);
        int[] fu = StageFilter.filter(unk, C);
        eq("unknown epochs stay", Arrays.toString(fu), Arrays.toString(runs(0, 5, L, 32, 0, 3, L, 30)));
        int[] lonely = runs(0, 5, R, 2, 0, 5);
        eq("run between unknowns stays", Arrays.toString(StageFilter.filter(lonely, C)), Arrays.toString(lonely));
        // awake at the edges of the night stays, so falling asleep and waking up do not move
        int[] edges = runs(W, 3, L, 18, W, 3);
        eq("awake at the night's edges stays under Calm", Arrays.toString(StageFilter.filter(edges, C)), Arrays.toString(edges));
        int[] edgeUnknown = runs(0, 2, W, 1, L, 30, W, 1, 0, 2);
        eq("awake next to missing data stays", Arrays.toString(StageFilter.filter(edgeUnknown, B)), Arrays.toString(edgeUnknown));
        // Detailed returns the input unchanged, every level keeps the length
        int[] busy = new int[960];
        Random rnd = new Random(3);
        for (int i = 0; i < busy.length; i++) busy[i] = rnd.nextInt(10) == 0 ? 0 : 1 + rnd.nextInt(4);
        eq("Detailed is unchanged", Arrays.toString(StageFilter.filter(busy, StageFilter.DETAILED)), Arrays.toString(busy));
        for (int lv = 0; lv < 3; lv++) {
            int[] f = StageFilter.filter(busy, lv);
            boolean sameUnknown = f.length == busy.length;
            for (int i = 0; i < busy.length && sameUnknown; i++) sameUnknown = (busy[i] == 0) == (f[i] == 0);
            check("level " + lv + " keeps length and unknown epochs", sameUnknown);
        }
        // after filtering no run of known stages is shorter than its minimum (unless boxed in by unknowns)
        int[] f = StageFilter.filter(Stager.smooth(busy, 5), C);
        boolean ok = true;
        for (int i = 0; i < f.length; ) {
            int j = i;
            while (j < f.length && f[j] == f[i]) j++;
            int min = f[i] == W ? 4 : 10;
            boolean prevSleep = i > 0 && f[i - 1] != 0 && f[i - 1] != W, nextSleep = j < f.length && f[j] != 0 && f[j] != W;
            boolean boxed = (i == 0 || f[i - 1] == 0) && (j == f.length || f[j] == 0)
                    || f[i] == W && (i == 0 || f[i - 1] == 0 || j == f.length || f[j] == 0)
                    // sleep never merges into awake (issue #28): with no sleep neighbour it may stay short
                    || f[i] != W && !prevSleep && !nextSleep;
            if (f[i] != 0 && j - i < min && !boxed) ok = false;
            i = j;
        }
        check("Calm leaves no short runs", ok);
        check("filter reduces stage changes", StageFilter.changes(f) < StageFilter.changes(busy));
        eq("stage changes count", StageFilter.changes(runs(L, 5, D, 5, 0, 2, D, 3, W, 2)), 2);
        eq("awake runs inside the night", StageFilter.wakeRuns(runs(W, 10, L, 5, W, 1, L, 5, W, 3, R, 2, W, 20)), 2);

        stageFilterKeepsSleep();

        // NightAnalyzer: metrics and score come from the filtered stages, the raw ones are kept
        int[] remFlicker = new int[8 * 120];
        Arrays.fill(remFlicker, L);
        for (int i = 100; i < 900; i += 40) remFlicker[i] = R; // 30 s REM blips
        remFlicker[500] = W;
        Night raw = metricsOnly(remFlicker, StageFilter.DETAILED);
        Night bal = metricsOnly(remFlicker, B);
        eq("raw stages kept", Arrays.toString(bal.stagesRaw), Arrays.toString(remFlicker));
        check("REM minutes come from filtered stages", raw.remMin > 0 && bal.remMin == 0);
        eq("detail level recorded", bal.stageDetail, B);
    }

    /** Issue #28: the detail filter never turns sleep into awake and never adds wake ups. */
    static void stageFilterKeepsSleep() {
        int D = Stager.DEEP, L = Stager.LIGHT, R = Stager.REM, W = Stager.WAKE;
        int B = StageFilter.BALANCED, C = StageFilter.CALM;
        // case 1: a 30 s REM next to a 30 s awake joins deep, then the 30 s awake joins deep too
        int[] c1 = runs(D, 40, R, 1, W, 1, D, 40);
        eq("short REM next to awake joins deep, not awake", Arrays.toString(StageFilter.filter(c1, B)), Arrays.toString(runs(D, 82)));
        Night d1 = metricsOnly(c1, StageFilter.DETAILED), b1 = metricsOnly(c1, B);
        eq("case 1 Detailed: no wake up", d1.awakenings, 0);
        eq("case 1 Balanced: no wake up added", b1.awakenings, 0);
        check("case 1 Balanced: no awake time added", b1.awakeMin == 0 && b1.efficiency >= d1.efficiency);
        // case 2: 2 minutes of REM before a 1 minute wake up join deep, the wake up stays as it is
        int[] c2 = runs(D, 40, R, 4, W, 2, D, 40);
        eq("short REM before a wake up joins deep", Arrays.toString(StageFilter.filter(c2, B)), Arrays.toString(runs(D, 44, W, 2, D, 40)));
        Night d2 = metricsOnly(c2, StageFilter.DETAILED), b2 = metricsOnly(c2, B);
        eq("case 2 Balanced: same wake ups as Detailed", b2.awakenings, d2.awakenings);
        check("case 2 Balanced: awake minutes and efficiency as Detailed", near(b2.awakeMin, 1.0) && near(b2.awakeMin, d2.awakeMin)
                && near(b2.efficiency, d2.efficiency));
        // case 3: REM between two 1 minute wake ups has no sleep neighbour, so it stays
        int[] c3 = runs(L, 40, W, 2, R, 3, W, 2, L, 40);
        eq("sleep between two wake ups stays under Balanced", Arrays.toString(StageFilter.filter(c3, B)), Arrays.toString(c3));
        Night b3 = metricsOnly(c3, B);
        check("case 3 Balanced: 2 wake ups, 2 minutes awake", b3.awakenings == 2 && near(b3.awakeMin, 2.0));
        // Calm hides the two 1 minute wake ups (documented), after which the REM has sleep around it and joins light
        eq("Calm: short wake ups join sleep, then the REM joins light", Arrays.toString(StageFilter.filter(c3, C)), Arrays.toString(runs(L, 87)));
        // Calm keeps 2 minute wake ups; the short REM between them stays, it was sleep
        int[] c4 = runs(L, 40, W, 4, R, 3, W, 4, L, 40);
        eq("sleep between two long wake ups stays under Calm", Arrays.toString(StageFilter.filter(c4, C)), Arrays.toString(c4));
        // short sleep between awake and the night's edge or missing data stays
        int[] c5 = runs(0, 3, L, 2, W, 6, L, 40);
        eq("short sleep next to awake and missing data stays", Arrays.toString(StageFilter.filter(c5, B)), Arrays.toString(c5));

        // property test: random nights with short and long runs and missing data
        Random rnd = new Random(28);
        int notSubset = 0, moreWakes = 0, moreWakeRuns = 0, moreAwake = 0, moved = 0, balancedDiffers = 0, nights = 20000;
        for (int t = 0; t < nights; t++) {
            int len = 20 + rnd.nextInt(200);
            int[] s = new int[len];
            for (int i = 0; i < len; ) {
                int code = rnd.nextInt(12) == 0 ? 0 : 1 + rnd.nextInt(4);
                int run = 1 + rnd.nextInt(rnd.nextBoolean() ? 3 : 12);
                for (int k = 0; k < run && i < len; k++) s[i++] = code;
            }
            Night det = metricsOnly(s, StageFilter.DETAILED);
            for (int lv = B; lv <= C; lv++) {
                int[] f = StageFilter.filter(s, lv);
                for (int i = 0; i < len; i++) if (f[i] == W && s[i] != W) { notSubset++; break; }
                Night n = metricsOnly(s, lv);
                if (n.awakenings > det.awakenings) moreWakes++;
                if (StageFilter.wakeRuns(f) > StageFilter.wakeRuns(s)) moreWakeRuns++;
                if (n.awakeMin > det.awakeMin + 1e-9) moreAwake++;
                if (!(Double.isNaN(det.sleepStart) ? Double.isNaN(n.sleepStart) : n.sleepStart == det.sleepStart && n.sleepEnd == det.sleepEnd)) moved++;
                if (lv == B && n.awakenings != det.awakenings) balancedDiffers++;
            }
        }
        eq("random nights: awake in the result was awake in the input", notSubset, 0);
        eq("random nights: wake ups never above Detailed", moreWakes, 0);
        eq("random nights: awake runs of any length never above the input", moreWakeRuns, 0);
        eq("random nights: awake minutes never above Detailed", moreAwake, 0);
        eq("random nights: falling asleep and waking up do not move", moved, 0);
        eq("random nights: Balanced counts the same wake ups as Detailed", balancedDiffers, 0);
    }

    /** Issue #70: the Settings preview, the Sleep page and the night timeline count wake ups the same way. */
    static void wakeUps() {
        int L = Stager.LIGHT, W = Stager.WAKE;
        int B = StageFilter.BALANCED, C = StageFilter.CALM;
        // the issue's example: two 30 s pieces and one 1.5 minute wake up
        int[] ex = runs(L, 20, W, 1, L, 20, W, 1, L, 20, W, 3, L, 20);
        eq("example Detailed: 1 wake up", WakeUps.count(ex, 30), 1);
        eq("example Detailed: 2 pieces under a minute", WakeUps.shortOnes(ex, 30), 2);
        eq("example Detailed: wake up listed at its steps", Arrays.toString(WakeUps.list(ex, 30).get(0)), "[62, 65]");
        eq("example Balanced: 1 wake up, no short pieces", WakeUps.count(StageFilter.filter(ex, B), 30) * 10
                + WakeUps.shortOnes(StageFilter.filter(ex, B), 30), 10);
        eq("example Calm: the 1.5 minute wake up is folded", WakeUps.count(StageFilter.filter(ex, C), 30)
                + WakeUps.shortOnes(StageFilter.filter(ex, C), 30), 0);
        for (int lv = 0; lv < 3; lv++) {
            eq("example level " + lv + ": preview count equals the night's wake ups",
                    WakeUps.count(StageFilter.filter(ex, lv), 30), metricsOnly(ex, lv).awakenings);
        }
        // awake before falling asleep and after waking up is not a wake up, nor a short piece
        int[] edges = runs(W, 10, L, 20, W, 1, L, 20, W, 10);
        eq("edges are not wake ups", WakeUps.count(edges, 30), 0);
        eq("awake at the edges is not a short piece either, only the 30 s inside counts", WakeUps.shortOnes(edges, 30), 1);
        eq("no sleep, no wake ups", WakeUps.count(runs(W, 10, 0, 5), 30) + WakeUps.shortOnes(runs(W, 10), 30), 0);
        eq("empty night", WakeUps.count(new int[0], 30), 0);
        // missing data splits awake runs; each part is judged on its own
        eq("missing data inside awake", WakeUps.count(runs(L, 5, W, 1, 0, 2, W, 2, L, 5), 30), 1);
        // other step lengths: a minute is 1 step of 60 s, 4 steps of 15 s; rounding in the step does not add one
        eq("60 s steps: one step is a wake up", WakeUps.count(runs(L, 5, W, 1, L, 5), 60), 1);
        eq("15 s steps: 3 steps are not", WakeUps.count(runs(L, 5, W, 3, L, 5), 15), 0);
        eq("15 s steps: 4 steps are", WakeUps.count(runs(L, 5, W, 4, L, 5), 15), 1);
        eq("a step a little under 30 s still needs 2", WakeUps.minSteps(29.99999999), 2);
        eq("a step a little over 30 s still needs 2", WakeUps.minSteps(30.00000001), 2);
        eq("odd step length", WakeUps.minSteps(25), 3);
        eq("no step length", WakeUps.minSteps(0), 1);

        // shown times (display only): clock times and minutes come from the same whole minutes
        double t0 = 1_700_000_000 - 1_700_000_000 % 60; // a whole minute
        eq("rounds down under half a minute", WakeUps.roundMin(t0 + 29), t0);
        eq("rounds up from half a minute", WakeUps.roundMin(t0 + 30), t0 + 60);
        // the review's demo case: 23:41:40 to 23:44:10 showed "Awake for 4 min, back asleep 23:44" after "23:41"
        double a = t0 + 100, b = t0 + 250;
        eq("minutes match the rounded clocks", WakeUps.shownMinutes(a, b), (long) ((WakeUps.roundMin(b) - WakeUps.roundMin(a)) / 60));
        eq("demo case shows 2 min (23:42 to 23:44)", WakeUps.shownMinutes(a, b), 2L);
        eq("a one minute wake up never shows 0 min", WakeUps.shownMinutes(t0 + 29, t0 + 89), 1L);
        eq("under a minute may show 0", WakeUps.shownMinutes(t0 + 31, t0 + 89), 0L);
        Random rr = new Random(83);
        int unordered = 0, mismatch = 0;
        for (int k = 0; k < 20000; k++) {
            double x = t0 + rr.nextDouble() * 86400, y = x + rr.nextDouble() * 7200;
            if (WakeUps.roundMin(y) < WakeUps.roundMin(x)) unordered++;
            long m = WakeUps.shownMinutes(x, y), diff = Math.round((WakeUps.roundMin(y) - WakeUps.roundMin(x)) / 60);
            if (m != diff || y - x >= 60 && m < 1) mismatch++;
        }
        eq("random spans: rounded times keep their order", unordered, 0);
        eq("random spans: shown minutes equal the clock difference", mismatch, 0);
        // the level's rule in the texts: only Calm folds wake ups of a minute or more
        eq("Detailed adds nothing", WakeUps.levelNote(StageFilter.DETAILED), null);
        eq("Balanced adds nothing", WakeUps.levelNote(B), null);
        eq("Calm names its rule", WakeUps.levelNote(C), "Calm stage detail folds being awake under 2 minutes into sleep.");
        eq("shortest kept: Balanced 1 min, Calm 2 min", WakeUps.shortestKeptMin(B) * 10 + WakeUps.shortestKeptMin(C), 12);

        // random nights: for every level, preview count = night count = timeline rows, and the old rule agrees
        Random rnd = new Random(70);
        int previewDiffers = 0, listDiffers = 0, oldRuleDiffers = 0, partsMissing = 0, nights = 20000;
        for (int t = 0; t < nights; t++) {
            int len = 20 + rnd.nextInt(200);
            int[] s = new int[len];
            for (int i = 0; i < len; ) {
                int code = rnd.nextInt(12) == 0 ? 0 : 1 + rnd.nextInt(4);
                int run = 1 + rnd.nextInt(rnd.nextBoolean() ? 3 : 12);
                for (int k = 0; k < run && i < len; k++) s[i++] = code;
            }
            for (int lv = 0; lv < 3; lv++) {
                Night n = metricsOnly(s, lv);
                // what Settings draws: the stored raw stages with this level
                int[] f = StageFilter.filter(n.stagesRaw, lv);
                if (WakeUps.count(f, 30) != n.awakenings) previewDiffers++;
                if (WakeUps.list(n.stages, 30).size() != n.awakenings) listDiffers++;
                if (oldRule(f) != n.awakenings) oldRuleDiffers++;
                if (WakeUps.count(f, 30) + WakeUps.shortOnes(f, 30) != StageFilter.wakeRuns(f)) partsMissing++;
            }
        }
        eq("random nights: preview count equals the night's wake ups at every level", previewDiffers, 0);
        eq("random nights: timeline lists exactly the counted wake ups", listDiffers, 0);
        eq("random nights: same count as the rule before", oldRuleDiffers, 0);
        eq("random nights: wake ups and short pieces are all awake runs", partsMissing, 0);
    }

    /** The wake up count before issue #70 (NightAnalyzer.countBouts with 2 steps), as the reference. */
    static int oldRule(int[] st) {
        int onset = -1, last = -1;
        for (int i = 0; i < st.length; i++) if (st[i] >= 1 && st[i] <= 3) { if (onset < 0) onset = i; last = i; }
        if (onset < 0) return 0;
        int count = 0, run = 0;
        for (int i = onset; i <= last; i++) {
            if (st[i] == Stager.WAKE) run++;
            else { if (run >= 2) count++; run = 0; }
        }
        if (run >= 2) count++;
        return count;
    }

    static Night metricsOnly(int[] stages, int level) {
        NightAnalyzer.Input in = new NightAnalyzer.Input();
        in.start = 1_700_000_000;
        in.end = in.start + stages.length * 30;
        in.ringStages = stages; // taken as the ring's own hypnogram, so the stager does not run
        in.stageDetail = level;
        return NightAnalyzer.analyze(in);
    }

    static void pattern() {
        app.openring.core.analysis.SleepPattern p = new app.openring.core.analysis.SleepPattern();
        // night 1: 23:00 to 07:00 all light; night 2: 00:00 to 06:00 all deep
        int[] a = new int[8 * 120];
        java.util.Arrays.fill(a, 2);
        int[] b = new int[6 * 120];
        java.util.Arrays.fill(b, 1);
        p.add(23 * 60, a, 30);
        p.add(0, b, 30);
        int bin2am = (26 * 60 - app.openring.core.analysis.SleepPattern.ANCHOR_MIN) / app.openring.core.analysis.SleepPattern.BIN_MIN;
        int bin2330 = (23 * 60 + 30 - app.openring.core.analysis.SleepPattern.ANCHOR_MIN) / app.openring.core.analysis.SleepPattern.BIN_MIN;
        check("pattern: both nights in bed at 02:00", Math.abs(p.inBed(bin2am) - 1.0) < 1e-6);
        check("pattern: half deep, half light at 02:00", Math.abs(p.share(bin2am, 1) - 0.5) < 1e-6 && Math.abs(p.share(bin2am, 2) - 0.5) < 1e-6);
        check("pattern: one of two nights in bed at 23:30", Math.abs(p.inBed(bin2330) - 0.5) < 1e-6);
        int[] r = p.range(0.05);
        check("pattern: range from 22:00 to 08:00", app.openring.core.analysis.SleepPattern.clockMin(r[0]) == 22 * 60
                && app.openring.core.analysis.SleepPattern.clockMin(r[1]) == 8 * 60);
        p.add(13 * 60, a, 30); // an afternoon start lands after 12:00 and is ignored by the bins, but counts as a night
        check("pattern: counts nights", p.nights() == 3);
    }

    static byte[] b(int... v) {
        byte[] out = new byte[v.length];
        for (int i = 0; i < v.length; i++) out[i] = (byte) v[i];
        return out;
    }

    /** Event decoders, byte for byte, including the ways bad input is rejected. */
    static void decoders() {
        int[][] h = EventCodec.hrv(b(58, 42, 61, 39));
        check("hrv: two 5 minute pairs", h != null && h[0][0] == 58 && h[1][0] == 42 && h[0][1] == 61 && h[1][1] == 39);
        check("hrv: odd length rejected", EventCodec.hrv(b(58, 42, 61)) == null);
        check("hrv: empty rejected", EventCodec.hrv(new byte[0]) == null);

        // ibi 1000 ms = 125 << 3, quality 1 in bits 3..4 of the second byte
        int[][] g = EventCodec.greenIbi(b(125, 1 << 3, 100, (2 << 3) | 5));
        check("green ibi: value and quality", g != null && g[0][0] == 1000 && g[1][0] == 1 && g[0][1] == 805 && g[1][1] == 2);
        check("green ibi: too short", EventCodec.greenIbi(b(1)) == null);

        int[] ia = EventCodec.ibiAmplitude(b(100, 101, 102, 103, 104, 105, 1, 0, 1, 0, 1, 0, 0, 0));
        check("ibi amplitude: 6 packed values", ia != null && ia.length == 6 && ia[0] == 801 && ia[1] == 808 && ia[2] == 817);
        check("ibi amplitude: wrong size", EventCodec.ibiAmplitude(new byte[13]) == null);

        double[] t = EventCodec.temps(b(0xca, 0x0d, 0x10, 0x0b));  // 3530, 2832 centi degrees
        check("temps: centi degrees", t != null && Math.abs(t[0] - 35.30) < 1e-9 && Math.abs(t[1] - 28.32) < 1e-9);
        check("temps: impossible value rejected", EventCodec.temps(b(0xff, 0x7f)) == null);
        check("temps: odd length rejected", EventCodec.temps(b(1, 2, 3)) == null);

        double[] met = EventCodec.activityMet(b(1, 13, 70, 0x80, 0x85));
        check("activity: MET per minute", met != null && met.length == 4 && Math.abs(met[0] - 1.3) < 1e-9
                && Math.abs(met[1] - 7.0) < 1e-9 && Math.abs(met[2] - 12.8) < 1e-9 && Math.abs(met[3] - 13.8) < 1e-9);
        check("activity: header only", EventCodec.activityMet(b(1)) == null);

        int[] sp = EventCodec.spo2(b(0, 97, 96, 0xff));
        check("spo2: samples, sentinel dropped", sp != null && sp.length == 2 && sp[0] == 97 && sp[1] == 96);
        check("spo2: only header and sentinel", EventCodec.spo2(b(0, 0xff)) == null);

        double[] r = EventCodec.spo2R(b(0, 0x20, 0x00, 5, 0x40, 0x00, 6));
        check("spo2 R: two samples", r != null && Math.abs(r[0] - 0.5) < 1e-9 && Math.abs(r[1] - 1.0) < 1e-9);
        check("spo2 R: bad length", EventCodec.spo2R(b(0, 1, 2)) == null);
        check("spo2 from R: typical value", Math.abs(EventCodec.spo2FromR(0.5) - (105.2 - 2.55 - 3.35)) < 1e-9);
        check("spo2 from R: clamped to 85..100", EventCodec.spo2FromR(5) == 85 && EventCodec.spo2FromR(0) == 100);

        int[] ph = EventCodec.sleepPhases(b(7, 0b00011011));
        check("sleep phases: 2 bit codes, MSB first", ph != null && Arrays.equals(ph, new int[] {1, 2, 3, 4}));
        check("sleep phases: header only", EventCodec.sleepPhases(b(7)) == null);

        eq("motion: seconds in the window", EventCodec.motionSeconds(b(0x35, 0, 0, 0)), 0x15);
        eq("motion: invalid flag", EventCodec.motionSeconds(b(5, 0, 0, 0, 0x40)), -1);
        eq("motion: too short", EventCodec.motionSeconds(b(5, 0)), -1);

        long[] bt = EventCodec.bedtime(b(0x10, 0, 0, 0, 0x20, 0, 0, 0));
        check("bedtime: start and end", bt != null && bt[0] == 16 && bt[1] == 32);
        check("bedtime: too short", EventCodec.bedtime(b(1, 2, 3)) == null);

        EventCodec.SleepPeriod s = EventCodec.sleepPeriod(b(116, 16, 0, 0, 112, 8, 3, 1, 0, 0x80));
        check("sleep period: HR, breath, state", s != null && Math.abs(s.avgHr - 58) < 1e-9 && Math.abs(s.hrTrend - 1) < 1e-9
                && Math.abs(s.breath - 14) < 1e-9 && s.motionCount == 3 && s.sleepState == 1 && Math.abs(s.cv - 0.5) < 1e-9);
        check("sleep period: impossible state rejected", EventCodec.sleepPeriod(b(116, 0, 0, 0, 112, 8, 3, 5, 0, 0)) == null);
        check("sleep period: impossible motion rejected", EventCodec.sleepPeriod(b(116, 0, 0, 0, 112, 8, 130, 1, 0, 0)) == null);

        int[][] a = EventCodec.aohr(b(0, 0, 2, 61, 1, 62, 0));
        check("always on HR: bpm and quality", a != null && a[0][0] == 61 && a[1][0] == 1 && a[0][1] == 62 && a[1][1] == 0);
        check("always on HR: count mismatch", EventCodec.aohr(b(0, 0, 3, 61, 1)) == null);

        byte[] anchor = TimeLine.phoneAnchorBody(1791781944L);
        eq("anchor: phone anchor unix", EventCodec.anchorUnix(EventCodec.TIME_SYNC, anchor), 1791781944L);
        check("anchor: recognised as phone", EventCodec.isPhoneAnchor(anchor));
        check("anchor: ring time sync is not a phone anchor", !EventCodec.isPhoneAnchor(b(1, 2, 3, 4)));
        eq("anchor: rtc beacon too short", EventCodec.anchorUnix(EventCodec.RTC_BEACON, b(1, 2, 3, 4)), -1L);
        eq("anchor: other tags", EventCodec.anchorUnix(EventCodec.SPO2_EVENT, anchor), -1L);

        int[] bat = EventCodec.debugBattery(b(0x24, 93, 0x10, 0x0f));
        check("battery: percent and millivolts", bat != null && bat[0] == 93 && bat[1] == 3856);
        check("battery: text is not battery", EventCodec.debugBattery("$abc".getBytes()) == null);
        int[] ui = EventCodec.userInfo(b(35, 63, 1, 168));
        check("user info: four fields", ui != null && ui[0] == 35 && ui[3] == 168);

        // every known tag has a name, and describe never throws on garbage
        int named = 0;
        for (int tag = 0x41; tag <= 0x8f; tag++) {
            if (!EventCodec.name(tag).startsWith("0x") && !EventCodec.name(tag).startsWith("tag")) named++;
            for (byte[] junk : new byte[][] {new byte[0], b(1), b(0x24, 1, 2, 3), new byte[20]}) {
                String d = EventCodec.describe(tag, junk);
                if (d == null) { check("describe returns text for 0x" + Integer.toHexString(tag), false); break; }
            }
        }
        check("names for the known tags", named >= 30);
        eq("name: hrv", EventCodec.name(EventCodec.HRV_EVENT), "hrv_event");
    }

    static String hex(byte[] v) {
        return Hex.encode(v);
    }

    /** Request bytes sent to the ring (a wrong byte here means the ring ignores or misreads us). */
    static void requests() {
        eq("firmware request", hex(Protocol.firmware()), "0803000000");
        eq("battery request", hex(Protocol.battery()), "0c00");
        eq("auth nonce request", hex(Protocol.authNonce()), "2f012b");
        byte[] enc = new byte[16];
        Arrays.fill(enc, (byte) 0xab);
        eq("authenticate frame", hex(Protocol.authenticate(enc)), "2f112d" + "abababababababababababababababab");
        byte[] key = new byte[16];
        for (int i = 0; i < 16; i++) key[i] = (byte) i;
        eq("set key frame", hex(Protocol.setAuthKey(key)), "2410000102030405060708090a0b0c0d0e0f");
        eq("time sync", hex(Protocol.syncTime(0x0102030405L, 4)), "1209" + "0504030201000000" + "04");
        eq("forced time sync", hex(Protocol.syncTimeForced(0x0102030405L, 4)), "120a" + "0504030201000000" + "0401");
        eq("legacy get event", hex(Protocol.getEvent(0x01020304L, 50, -1)), "1009" + "04030201" + "32" + "ffffffff");
        eq("extended get event", hex(Protocol.extGetEvent(0x0102L, 300, 0)), "2f0c" + "41" + "00" + "0201000000000000" + "2c01");
        eq("data flush", hex(Protocol.dataFlush()), "280100");
        eq("check sleep analysis", hex(Protocol.checkSleepAnalysis(true)), "280101");
        eq("feature status", hex(Protocol.featureStatus(4)), "2f022004");
        eq("feature latest", hex(Protocol.featureLatest(2)), "2f022402");
        eq("set feature mode", hex(Protocol.setFeatureMode(2, Protocol.MODE_CONNECTED_LIVE)), "2f03220203");
        eq("feature subscription", hex(Protocol.setFeatureSubscription(2, 1)), "2f03260201");
        eq("realtime on demand", hex(Protocol.realtime(Protocol.REALTIME_ON_DEMAND, 2)), "0607" + "00020000" + "0200" + "00");
        eq("realtime off", hex(Protocol.realtimeOff()), "060400000000");
        eq("notification flags", hex(Protocol.setNotification(0x3f)), "1c013f");
        eq("capabilities", hex(Protocol.capabilities(1)), "2f020101");
        eq("factory reset", hex(Protocol.factoryReset()), "1a00");
        check("auth required reply recognised", Protocol.isAuthRequired(new Packet(0x2f, b(0x2f, 0x01))));
        check("other reply is not auth required", !Protocol.isAuthRequired(new Packet(0x2f, b(0x2f, 0x00))));
    }

    /** Nonce encryption must be AES with the nonce padded to one block, as the ring expects. */
    static void auth() {
        try {
            byte[] key = Hex.parseKey("4431967d8bacc2659743142b68391d9a");
            byte[] nonce = new byte[15];
            for (int i = 0; i < 15; i++) nonce[i] = (byte) (i * 7);
            byte[] enc = Auth.encryptNonce(key, nonce);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/ECB/NoPadding");
            c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"));
            byte[] plain = c.doFinal(enc);
            check("auth: one AES block", enc.length == 16);
            check("auth: decrypts to the nonce", Arrays.equals(Arrays.copyOf(plain, 15), nonce));
            check("auth: PKCS5 style padding byte", plain[15] == 1);
            byte[] k1 = Auth.newKey(), k2 = Auth.newKey();
            check("auth: new keys are random", k1.length == 16 && !Arrays.equals(k1, k2));
            check("auth: states explained", Auth.describe(Auth.WRONG_KEY).contains("rejected") && Auth.describe(0x7f).contains("0x7f"));
        } catch (Exception e) {
            check("auth: " + e, false);
        }
    }

    public static void main(String[] args) throws Exception {
        settingsFind();
        protocol();
        history();
        bundles();
        client();
        analysis();
        dayHeart();
        longWake();
        timeline();
        activityWeek();
        live();
        motion();
        pattern();
        clockChange();
        dialMath();
        stageFilter();
        wakeUps();
        stageShare();
        syncError();
        texts();
        screenTime();
        screenAwakeGrid();
        screenApps();
        screenUnlock();
        screenAppReads();
        screenScore();
        decoders();
        requests();
        auth();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** Issues #89 and #92: counted words agree with the number, toasts stay short, raw errors never reach the screen. */
    static void texts() throws IOException {
        eq("count: one", Texts.count(1, "wake up", "wake ups"), "1 wake up");
        eq("count: zero is plural", Texts.count(0, "wake up", "wake ups"), "0 wake ups");
        eq("count: two", Texts.count(2, "second", "seconds"), "2 seconds");
        eq("count: minus one is plural", Texts.count(-1, "day", "days"), "-1 days");
        eq("count: long values", Texts.count(12345678901L, "event", "events"), "12345678901 events");
        eq("word: one", Texts.word(1, "event", "events"), "event");
        eq("word: many", Texts.word(5353, "event", "events"), "events");

        String sixty = new String(new char[Texts.TOAST_MAX]).replace('\0', 'a');
        check("toast: 60 characters fit", Texts.fitsToast(sixty));
        check("toast: 61 characters go into the dialog", !Texts.fitsToast(sixty + "a"));
        check("toast: no text is not a toast", !Texts.fitsToast(null));
        check("toast: short confirmations fit", Texts.fitsToast("Backup saved") && Texts.fitsToast("Exported"));
        // passed to the toast through a variable (RingManager, then Settings), so the source scan below cannot see it
        check("toast: factory reset text fits", Texts.fitsToast(Texts.RING_RESET_DONE));

        for (boolean backup : new boolean[] {false, true}) {
            String t = Texts.saveFailed(backup);
            check("save failed " + backup + ": names what failed", t.startsWith(backup ? "The backup could not be saved." : "The export could not be saved."));
            check("save failed " + backup + ": says what to do", t.contains("Pick another place") && t.contains("try again"));
            check("save failed " + backup + ": points to the log", t.endsWith(SyncError.DETAILS));
            check("save failed " + backup + ": no raw text", !t.contains("null") && !t.contains("Exception") && !t.contains("failed:"));
            check("save failed " + backup + ": no dash as punctuation", !t.contains(" - ") && !t.contains("–") && !t.contains("—"));
        }

        // Restfulness and Move every hour (Scores)
        Night n = new Night();
        n.wasoMin = 3;
        n.awakenings = 1;
        eq("restfulness: one wake up", part(Scores.sleep(n, 0, 40), "restfulness").detail, "1 wake up, 0h 3m awake");
        n.awakenings = 2;
        eq("restfulness: two wake ups", part(Scores.sleep(n, 0, 40), "restfulness").detail, "2 wake ups, 0h 3m awake");
        n.awakenings = 0;
        eq("restfulness: no wake ups", part(Scores.sleep(n, 0, 40), "restfulness").detail, "0 wake ups, 0h 3m awake");
        Scores.ActivityInput in = activityIn(7, 5, 2, 800);
        eq("move every hour: one long sit", part(Scores.activity(in), "move_hourly").detail, "1 long sitting period");
        in.longInactiveStreaks = 3;
        eq("move every hour: three long sits", part(Scores.activity(in), "move_hourly").detail, "3 long sitting periods");

        // every toast in the app: literal texts fit in two lines, no raw error text on any message (issue #89)
        java.util.regex.Pattern literal = java.util.regex.Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");
        int toasts = 0, snacks = 0;
        List<java.io.File> files = new ArrayList<java.io.File>();
        javaFiles(new java.io.File("app/src/main/java/app/openring"), files);
        check("toast scan: app sources found", files.size() > 0);
        for (java.io.File f : files) {
            String src = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
            for (String call : new String[] {"toast(", "Toast.makeText(", "say(", "problem(", "Snack.show(", "Snack.later(", "Snack.saved("}) {
                for (int i = src.indexOf(call); i >= 0; i = src.indexOf(call, i + 1)) {
                    if (i > 0 && Character.isJavaIdentifierPart(src.charAt(i - 1)) && !call.startsWith("Toast")) continue;
                    String args = callArgs(src, i + call.length());
                    String where = f.getName() + " " + call + args;
                    check("no raw error text: " + where, !args.contains("getMessage()") && !args.matches("(?s).*\\+\\s*e\\s*$")
                            && !args.contains("failed: \""));
                    if (call.equals("say(") || call.equals("problem(")) continue;
                    // a snackbar wraps; only over an open sheet, where what was typed is checked, it becomes a toast
                    if (call.startsWith("Snack.") && !args.contains("Snack.WARN")) {
                        snacks++;
                        continue;
                    }
                    // each literal is measured alone, so a toast built from parts ("..." + x + "...") could be longer
                    // than all of them: such texts must be built before and go through say(), or be a constant measured below
                    check("toast text is not built from parts: " + where, literal.matcher(args).replaceAll("\"\"").indexOf('+') < 0);
                    java.util.regex.Matcher m = literal.matcher(args);
                    while (m.find()) {
                        toasts++;
                        check("toast fits in two lines: " + m.group(1), Texts.fitsToast(m.group(1)));
                    }
                }
            }
        }
        check("toast scan: toast texts found", toasts > 0 && snacks > 8);

        // raw exception text built anywhere on a screen, also into a variable shown later (as the export and
        // repair messages did before #89): only log lines and the SyncError mapping may use it
        java.util.regex.Pattern rawE = java.util.regex.Pattern.compile("\"\\s*\\+\\s*e(\\.toString\\(\\))?\\s*[;),]");
        int uiFiles = 0, rawLines = 0;
        for (java.io.File f : files) {
            if (!f.getPath().replace('\\', '/').contains("/ui/")) continue;
            uiFiles++;
            String[] lines = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8").split("\n");
            for (int i = 0; i < lines.length; i++) {
                String l = lines[i];
                if (l.contains("log(") || l.contains("SyncError.")) continue;
                if (l.contains("getMessage()") || rawE.matcher(l).find()) {
                    rawLines++;
                    System.out.println("  raw error text on screen: " + f.getName() + ":" + (i + 1) + " " + l.trim());
                }
            }
        }
        check("raw error scan: screen sources found", uiFiles > 0);
        eq("no raw error text built on any screen", rawLines, 0);
    }

    static void javaFiles(java.io.File dir, List<java.io.File> out) {
        java.io.File[] list = dir.listFiles();
        if (list == null) return;
        for (java.io.File f : list) {
            if (f.isDirectory()) javaFiles(f, out);
            else if (f.getName().endsWith(".java")) out.add(f);
        }
    }

    /** The argument text of a call whose opening bracket ends at {@code from}, up to the matching closing bracket. */
    static String callArgs(String src, int from) {
        int depth = 1;
        boolean str = false;
        for (int i = from; i < src.length(); i++) {
            char c = src.charAt(i);
            if (str) {
                if (c == '\\') i++;
                else if (c == '"') str = false;
            } else if (c == '"') str = true;
            else if (c == '(') depth++;
            else if (c == ')' && --depth == 0) return src.substring(from, i);
        }
        return src.substring(from);
    }

    /** Stage percentages: REM, light and deep of time asleep add up to 100, awake of time in bed (issue #32). */
    static void stageShare() {
        int[] a = StageShare.sleepShares(43, 262, 113);
        eq("shares: night like the issue's", Arrays.toString(a), "[10, 63, 27]");
        int[] third = StageShare.sleepShares(100, 100, 100);
        eq("shares: thirds add up to 100, not 99", third[0] + third[1] + third[2], 100);
        eq("shares: thirds tie goes to the first stage", Arrays.toString(third), "[34, 33, 33]");
        int[] up = StageShare.sleepShares(45, 245, 210);
        // exact 9, 49, 42 with no remainder
        eq("shares: exact values stay", Arrays.toString(up), "[9, 49, 42]");
        int[] over = StageShare.sleepShares(5.5, 5.5, 89); // 5.5 + 5.5 + 89, plain rounding gives 6 + 6 + 89 = 101
        eq("shares: no 101", over[0] + over[1] + over[2], 100);
        eq("shares: 101 case", Arrays.toString(over), "[6, 5, 89]");
        for (int t = 0; t < 200; t++) {
            int[] r = StageShare.sleepShares(t * 1.37 % 97, t * 2.11 % 300, t * 0.73 % 140 + 1);
            if (r[0] + r[1] + r[2] != 100) { check("shares: always 100 (" + t + ")", false); break; }
        }
        check("shares: no sleep gives null", StageShare.sleepShares(0, 0, 0) == null && StageShare.sleepShares(0.2, 0.3, 0.1) == null);
        check("shares: a missing stage gives null", StageShare.sleepShares(Double.NaN, 300, 50) == null
                && StageShare.sleepShares(40, Double.NaN, 50) == null && StageShare.sleepShares(40, 300, Double.NaN) == null);
        eq("shares: negative minutes count as 0", Arrays.toString(StageShare.sleepShares(0, 300, -5)), "[0, 100, 0]");
        eq("share: awake of time in bed", StageShare.share(54, 543), 10.0);
        check("share: no base", Double.isNaN(StageShare.share(10, 0)) && Double.isNaN(StageShare.share(10, Double.NaN))
                && Double.isNaN(StageShare.share(Double.NaN, 400)));
        eq("share: negative part is 0", StageShare.share(-3, 400), 0.0);
        eq("note: with range", StageShare.note(10, "sleep", StageShare.USUAL_DEEP), "10% of sleep (usual 13 to 23%)");
        eq("note: rem range", StageShare.note(27, "sleep", StageShare.USUAL_REM), "27% of sleep (usual about 20%)");
        eq("note: without range", StageShare.note(63, "sleep", null), "63% of sleep");
        eq("note: awake", StageShare.note(9, "time in bed", null), "9% of time in bed");
        eq("note: unknown with range", StageShare.note(Double.NaN, "sleep", StageShare.USUAL_DEEP), "Usual 13 to 23% of sleep");
        eq("note: unknown without range", StageShare.note(Double.NaN, "sleep", null), "No data yet");
    }

    /** Plain sentences for failed syncs; the raw texts come from the code (issue #47). */
    static void syncError() {
        Object[][] cases = {
            {"Bluetooth is off", SyncError.Kind.BLUETOOTH_OFF},
            {"Bluetooth LE scanner unavailable", SyncError.Kind.BLUETOOTH_OFF},
            {"This phone has no Bluetooth", SyncError.Kind.NO_BLUETOOTH},
            {"No ring found. Put it on its charger next to the phone, and close the Oura app if it is installed.", SyncError.Kind.NOT_FOUND},
            {"connection failed (GATT status 133)", SyncError.Kind.NOT_REACHED},
            {"ring did not accept the connection in time", SyncError.Kind.NOT_REACHED},
            {"Bluetooth refused to open a GATT connection", SyncError.Kind.NOT_REACHED},
            {"service discovery could not start", SyncError.Kind.NOT_REACHED},
            {"service discovery failed", SyncError.Kind.NOT_REACHED},
            {"Bluetooth scan failed (error 2)", SyncError.Kind.NOT_REACHED},
            {"ring disconnected", SyncError.Kind.BROKE_OFF},
            {"the ring disconnected", SyncError.Kind.BROKE_OFF},
            {"write failed (GATT status 133)", SyncError.Kind.BROKE_OFF},
            {"write was never acknowledged", SyncError.Kind.BROKE_OFF},
            {"Bluetooth stack refused the write", SyncError.Kind.BROKE_OFF},
            {"event batch ended without a summary packet (3 packets); the link was probably lost mid batch", SyncError.Kind.BROKE_OFF},
            {"extended history request failed with result code 0x02", SyncError.Kind.BROKE_OFF},
            {"no nonce response from the ring (12 packets)", SyncError.Kind.BROKE_OFF},
            {"no authenticate response (0 packets)", SyncError.Kind.BROKE_OFF},
            {"no serial response", SyncError.Kind.BROKE_OFF},
            {"storage failed; batch not acknowledged", SyncError.Kind.BROKE_OFF},
            {"ring reports 4096 bytes left but the batch was empty (cursor 12)", SyncError.Kind.BROKE_OFF},
            {"the phone could not raise the Bluetooth MTU (23), data would be cut off", SyncError.Kind.CONNECTION_SETUP},
            {"Android refused to start bonding", SyncError.Kind.PAIRING},
            {"bonding was declined or failed", SyncError.Kind.PAIRING},
            {"bonding timed out (accept the pairing request when it appears)", SyncError.Kind.PAIRING},
            {"could not subscribe to ring notifications even after bonding", SyncError.Kind.PAIRING},
            {"this device has no Oura ring service", SyncError.Kind.NOT_A_RING},
            {"ring characteristics missing", SyncError.Kind.NOT_A_RING},
            {"authentication failed: " + Auth.describe(Auth.WRONG_KEY), SyncError.Kind.KEY_REFUSED},
            {"authentication failed: " + Auth.describe(Auth.NOT_ORIGINAL_DEVICE), SyncError.Kind.KEY_REFUSED},
            {"authentication failed: " + Auth.describe(0x7f), SyncError.Kind.UNKNOWN},
            {"authentication failed: " + Auth.describe(Auth.IN_FACTORY_RESET), SyncError.Kind.RING_RESET},
            {"No ring key saved. Finish setup first.", SyncError.Kind.NO_KEY},
            {"The ring is busy with another task", SyncError.Kind.BUSY},
            {"Sync stopped", SyncError.Kind.STOPPED},
            {"Interrupted", SyncError.Kind.STOPPED},
            {"cancelled", SyncError.Kind.STOPPED},
            {"Demo mode: syncing is off", SyncError.Kind.DEMO},
            {"The ring already has a key. Factory reset it first, or use the existing key.", SyncError.Kind.KEY_EXISTS},
            {"The ring reports unfinished factory tests (status 5).", SyncError.Kind.KEY_NOT_TAKEN},
            {"The ring refused the key (status 0x03)", SyncError.Kind.KEY_NOT_TAKEN},
            {"no set key response, is the ring factory reset?", SyncError.Kind.KEY_NOT_TAKEN},
            {"the ring did not accept the change", SyncError.Kind.NOT_SAVED},
            {"Refusing: the ring that answered is 3A1B2C, not 3A1B2D", SyncError.Kind.SERIAL_MISMATCH},
            {SyncError.OTHER_RING_PREFIX + " (3A1B2C), not the saved 3A1B2D", SyncError.Kind.OTHER_RING},
            {"interrupted", SyncError.Kind.STOPPED},
            {"no firmware response", SyncError.Kind.BROKE_OFF},
            {"no battery response", SyncError.Kind.BROKE_OFF},
            {"Unexpected error: java.lang.NullPointerException: no response", SyncError.Kind.UNKNOWN},
            {"something new", SyncError.Kind.UNKNOWN},
            {"", SyncError.Kind.UNKNOWN},
            {null, SyncError.Kind.UNKNOWN},
        };
        for (Object[] k : cases) eq("sync error: " + k[0], SyncError.kind((String) k[0]), k[1]);
        eq("sync error: GATT 133 sentence", SyncError.plain("connection failed (GATT status 133)"),
                "The ring could not be reached. Keep it close to the phone (on its charger is best) and sync again.");
        check("sync error: unknown names the details", SyncError.plain("Unexpected error: java.lang.IllegalStateException").endsWith(SyncError.DETAILS)
                && SyncError.plain(null).endsWith(SyncError.DETAILS));
        check("sync error: key refused says how to set up again", SyncError.plain("authentication failed: x").endsWith(SyncError.SETUP_AGAIN));
        for (SyncError.Kind kd : SyncError.Kind.values()) {
            String raw = null;
            for (Object[] k : cases) if (k[1] == kd) { raw = (String) k[0]; break; }
            String t = SyncError.plain(raw);
            String low = t.toLowerCase(Locale.ROOT);
            check("sync error: plain text for " + kd, !t.contains(" - ") && !t.contains("\u2013") && !t.contains("\u2014")
                    && !low.contains("gatt") && !low.contains("mtu") && !low.contains("exception") && t.endsWith("."));
        }
        ringError(cases);
    }

    /** The same raw texts after pairing, a Settings action, live heart rate or game motion failed (issue #60). */
    static void ringError(Object[][] cases) {
        SyncError.Task P = SyncError.Task.PAIR, A = SyncError.Task.ACTION, L = SyncError.Task.LIVE;
        // every kind and task: plain, no jargon or raw codes, a sync is never mentioned outside a sync
        for (Object[] k : cases) {
            for (SyncError.Task task : SyncError.Task.values()) {
                String t = SyncError.plain((String) k[0], task);
                String low = t.toLowerCase(Locale.ROOT);
                check("ring error: plain " + task + " " + k[0], !t.contains(" - ") && !t.contains("\u2013") && !t.contains("\u2014")
                        && !low.contains("gatt") && !low.contains("mtu") && !low.contains("exception") && !low.contains("0x")
                        && !low.contains("status ") && !low.contains("refusing") && t.endsWith(".")
                        && (task == SyncError.Task.SYNC || k[1] == SyncError.Kind.DEMO || !low.contains("sync again")));
            }
        }
        // the texts the issue lists
        eq("ring error: serial mismatch", SyncError.plain("Refusing: the ring that answered is 3A1B2C, not 3A1B2D", A),
                "Nothing was erased: the ring that answered is 3A1B2C, but you typed 3A1B2D. Check the serial in the reset message and try again.");
        eq("ring error: serial mismatch, nothing typed", SyncError.plain("Refusing: the ring that answered is 3A1B2C, not ", A),
                "Nothing was erased: the ring that answered is 3A1B2C, but you typed nothing. Check the serial in the reset message and try again.");
        eq("ring error: serial mismatch, typed with spaces", SyncError.plain("Refusing: the ring that answered is 3A1B2C, not  3a1b2d ", A),
                "Nothing was erased: the ring that answered is 3A1B2C, but you typed 3a1b2d. Check the serial in the reset message and try again.");
        eq("ring error: serial mismatch without a typed part", SyncError.plain("Refusing: the ring that answered is ", A),
                "Nothing was erased: the ring that answered is another one, but you typed nothing. Check the serial in the reset message and try again.");
        String reach = "The ring could not be reached. Keep it close to the phone (on its charger is best) and try again.";
        eq("ring error: GATT 133 in Settings", SyncError.plain("connection failed (GATT status 133)", A), reach);
        eq("ring error: not in time in Settings", SyncError.plain("ring did not accept the connection in time", A), reach);
        eq("ring error: GATT 133 in Setup", SyncError.plain("connection failed (GATT status 133)", P), reach);
        eq("ring error: GATT 133 in live", SyncError.plain("connection failed (GATT status 133)", L),
                "The ring could not be reached. Keep it close to the phone and try again.");
        eq("ring error: key refused in Setup", SyncError.plain("authentication failed: " + Auth.describe(Auth.WRONG_KEY), P),
                "Your ring did not accept this key. Check that the key is complete and belongs to this ring, or factory reset the ring and use Pair and create a new key.");
        check("ring error: key refused in Settings points to setup", SyncError.plain("authentication failed: " + Auth.describe(Auth.WRONG_KEY), A)
                .endsWith(SyncError.SETUP_AGAIN));
        eq("ring error: reset ring in Setup", SyncError.plain("authentication failed: " + Auth.describe(Auth.IN_FACTORY_RESET), P),
                "Your ring was factory reset and has no key yet. Use Pair and create a new key, or tick Install this key on a factory reset ring.");
        eq("ring error: key status in Setup", SyncError.plain("The ring refused the key (status 0x03)", P),
                "The ring did not take the new key. Check that it was factory reset (blinking blue on the dock means done), put it on its charger next to the phone and try again.");
        eq("ring error: factory tests in Setup", SyncError.plain("The ring reports unfinished factory tests (status 5).", P),
                SyncError.plain("The ring refused the key (status 0x03)", P));
        eq("ring error: key exists kept", SyncError.plain("The ring already has a key. Factory reset it first, or use the existing key.", P),
                "The ring already has a key. Factory reset it first, or use the existing key.");
        eq("ring error: change not saved", SyncError.plain("the ring did not accept the change", A),
                "The ring did not save the change. Keep it close to the phone and try again.");
        eq("ring error: busy in Settings", SyncError.plain("The ring is busy with another task", A),
                "The ring is busy with a sync, live heart rate or a game. Try again in a minute.");
        eq("ring error: broke off in Setup", SyncError.plain("no serial response", P),
                "The connection to the ring broke off. Keep the ring close and try again.");
        eq("ring error: not found in live", SyncError.plain("No ring found. Put it on its charger next to the phone, and close the Oura app if it is installed.", L),
                "Your ring was not found. Keep it close to the phone, close the Oura app if it is installed, and try again.");
        eq("ring error: bluetooth off in Setup", SyncError.plain("Bluetooth is off", P), "Bluetooth is off or not ready. Turn it on and try again.");
        eq("ring error: pairing in Settings", SyncError.plain("bonding was declined or failed", A),
                "The phone and the ring could not pair. Try again and accept the pairing request when it appears.");
        eq("ring error: stopped in live", SyncError.plain("interrupted", L), "This was stopped before it finished. Try again when you like.");
        eq("ring error: unknown in Setup", SyncError.plain("java.lang.NullPointerException", P),
                "Pairing did not finish because of an unexpected problem. Try again.");
        check("ring error: unknown in Settings and live names the details", SyncError.plain("java.lang.NullPointerException", A).endsWith(SyncError.DETAILS)
                && SyncError.plain(null, L).endsWith(SyncError.DETAILS));
        eq("ring error: unknown auth state is no reason to set up again", SyncError.plain("authentication failed: " + Auth.describe(0x7f)),
                "The sync did not finish because of an unexpected problem. Sync again. " + SyncError.DETAILS);
        eq("ring error: a different ring answered", SyncError.plain(SyncError.OTHER_RING_PREFIX + " (3A1B2C), not the saved 3A1B2D", A),
                "Nothing was erased: a different ring (3A1B2C) answered. Move other rings away from the phone and try again.");
        eq("ring error: a different ring without serial", SyncError.plain(SyncError.OTHER_RING_PREFIX, A),
                "Nothing was erased: a different ring answered. Move other rings away from the phone and try again.");
        // the sentences on the main screen stay as #47 wrote them, pinned word for word
        String[][] sync = {
            {"Bluetooth is off", "Bluetooth is off or not ready. Turn it on and sync again."},
            {"This phone has no Bluetooth", "This phone has no Bluetooth, so it cannot reach the ring."},
            {"No ring found. Put it on its charger next to the phone, and close the Oura app if it is installed.",
                "Your ring was not found. Put it on its charger next to the phone, close the Oura app if it is installed, and sync again."},
            {"connection failed (GATT status 133)", "The ring could not be reached. Keep it close to the phone (on its charger is best) and sync again."},
            {"the ring disconnected", "The connection to the ring broke off during the sync. Keep the ring close and sync again, the next sync continues where this one stopped."},
            {"the phone could not raise the Bluetooth MTU (23), data would be cut off",
                "This phone's Bluetooth could not set up the connection the ring needs. Turn Bluetooth off and on, then sync again."},
            {"bonding was declined or failed", "The phone and the ring could not pair. Sync again and accept the pairing request when it appears."},
            {"ring characteristics missing", "The device that answered is not an Oura ring. Sync again with your ring close to the phone."},
            {"authentication failed: " + Auth.describe(Auth.WRONG_KEY),
                "Your ring did not accept the key saved on this phone (it may have been paired again with another app). Set it up again in Settings, Careful, Use a different key or ring."},
            {"authentication failed: " + Auth.describe(Auth.IN_FACTORY_RESET),
                "Your ring was factory reset and has no key yet. Set it up again in Settings, Careful, Use a different key or ring."},
            {"No ring key saved. Finish setup first.", "No ring key is saved on this phone. Finish the setup first."},
            {"The ring is busy with another task", "The ring is busy with live heart rate or a game. Sync again in a minute."},
            {"Sync stopped", "The sync was stopped. Sync again when you like."},
            {"Demo mode: syncing is off", "Syncing is off in demo mode."},
            {"Unexpected error: java.lang.IllegalStateException",
                "The sync did not finish because of an unexpected problem. Sync again. Details are in Settings, Help and diagnostics, Data check and log."},
        };
        for (String[] k : sync) {
            eq("ring error: sync sentence for " + k[0], SyncError.plain(k[0]), k[1]);
            eq("ring error: sync task same for " + k[0], SyncError.plain(k[0], SyncError.Task.SYNC), k[1]);
        }
        // games: the reason and that touch steering goes on, never cut by the three line drawing
        eq("ring error: game text", SyncError.game("authentication failed: " + Auth.describe(Auth.WRONG_KEY)),
                "Ring motion stopped. Your ring did not accept the key saved on this phone. Touch steering works meanwhile.");
        eq("ring error: game text unknown", SyncError.game(null), "Ring motion stopped. Something unexpected went wrong. Touch steering works meanwhile.");
        for (Object[] k : cases) {
            String g = SyncError.game((String) k[0]);
            List<String> lines = SyncError.wrap(g, SyncError.GAME_LINE);
            boolean fits = lines.size() <= SyncError.GAME_LINES;
            for (String line : lines) fits &= line.length() <= SyncError.GAME_LINE;
            check("ring error: game text fits for " + k[0] + " (" + g + ")", fits && !g.contains("(") && String.join(" ", lines).equals(g));
        }
        eq("ring error: wrap", SyncError.wrap("aaa bbb  ccc dddddddd", 7), Arrays.asList("aaa bbb", "ccc", "dddddddd"));
    }

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    /** Apps in front and apps left out of screen time (1.15). */
    static void screenApps() {
        final int ON = ScreenTime.APP_ON, OFF = ScreenTime.APP_OFF, SOFF = ScreenTime.OFF;
        String m = "com.google.android.apps.maps", c = "com.chat";
        // maps 100 to 200; chat opens twice (second screen of the same app ignored) and is closed by the screen going off
        java.util.Map<String, List<double[]>> a = ScreenTime.appSessions(
                new double[] {100, 200, 210, 220, 300, 400},
                new int[] {ON, OFF, ON, ON, SOFF, ON},
                new String[] {m, m, c, c, null, m}, 0, 500);
        check("apps: maps range", a.get(m).size() == 2 && near(a.get(m).get(0)[0], 100) && near(a.get(m).get(0)[1], 200));
        check("apps: still open runs to now", near(a.get(m).get(1)[0], 400) && near(a.get(m).get(1)[1], 500));
        check("apps: second screen of an app ignored, screen off closes", a.get(c).size() == 1 && near(a.get(c).get(0)[0], 210) && near(a.get(c).get(0)[1], 300));
        // an "off" right after the start of the read: in front since then; a late one is ignored
        java.util.Map<String, List<double[]>> lead = ScreenTime.appSessions(new double[] {60, 9000}, new int[] {OFF, OFF}, new String[] {m, c}, 10, 10000);
        check("apps: lead in from the read start", lead.get(m) != null && near(lead.get(m).get(0)[0], 10) && near(lead.get(m).get(0)[1], 60));
        check("apps: late first off ignored", lead.get(c) == null);
        java.util.Map<String, List<double[]>> boot = ScreenTime.appSessions(new double[] {10, 50}, new int[] {ON, ScreenTime.STARTUP}, new String[] {c, null}, 0, 100);
        check("apps: a restart closes apps", boot.get(c).size() == 1 && near(boot.get(c).get(0)[1], 50));
        check("apps: unknown package is skipped", ScreenTime.appSessions(new double[] {1}, new int[] {ON}, new String[] {null}, 0, 9).isEmpty());

        List<double[]> screen = new ArrayList<double[]>();
        screen.add(new double[] {0, 100});
        screen.add(new double[] {200, 300});
        List<double[]> cuts = new ArrayList<double[]>();
        cuts.add(new double[] {250, 400});
        cuts.add(new double[] {20, 30});
        cuts.add(new double[] {25, 40});
        List<double[]> left = ScreenTime.subtract(screen, cuts);
        eq("subtract: pieces", left.size(), 3);
        check("subtract: overlapping cuts merge", near(left.get(0)[1], 20) && near(left.get(1)[0], 40) && near(left.get(1)[1], 100));
        check("subtract: cut at the end", near(left.get(2)[0], 200) && near(left.get(2)[1], 250));
        check("subtract: nothing to cut", ScreenTime.subtract(screen, new ArrayList<double[]>()).size() == 2);
        List<double[]> all = new ArrayList<double[]>();
        all.add(new double[] {-10, 1000});
        check("subtract: all cut", ScreenTime.subtract(screen, all).isEmpty());
        List<double[]> touch = new ArrayList<double[]>();
        touch.add(new double[] {100, 200});
        check("subtract: touching edges keep everything", near(ScreenTime.minutes(ScreenTime.subtract(screen, touch), 0, 400), 200 / 60.0));

        java.util.Set<String> only = new java.util.HashSet<String>(java.util.Arrays.asList(m));
        eq("ranges: only the picked apps", ScreenTime.ranges(a, only).size(), 2);
        List<java.util.Map.Entry<String, Double>> per = ScreenTime.perApp(a, screen, 0, 1000);
        // maps 100..200 lies between the screen sessions (0 s), 400..500 outside; chat 210..300 is 90 s on screen
        check("per app: only time with the screen on", per.size() == 1 && per.get(0).getKey().equals(c) && near(per.get(0).getValue(), 1.5));

        check("first after", near(ScreenTime.firstAfter(screen, 50, 400), 200) && Double.isNaN(ScreenTime.firstAfter(screen, 250, 400)));
        double[] f = ScreenTime.fill(screen, 0, 400, 4);
        check("fill per step", near(f[0], 1) && near(f[1], 0) && near(f[2], 1) && near(f[3], 0));
        double[] half = ScreenTime.fill(screen, 0, 400, 8);
        check("fill: half steps", near(half[0], 1) && near(half[1], 1) && near(half[2], 0));
        check("fill: empty range", ScreenTime.fill(screen, 10, 10, 3)[0] == 0);

        eq("name: maps", ScreenTime.shortName(m), "Maps");
        eq("name: firefox", ScreenTime.shortName("org.mozilla.firefox"), "Firefox");
        eq("name: whatsapp", ScreenTime.shortName("com.whatsapp"), "Whatsapp");
        eq("name: demo", ScreenTime.shortName("demo.maps"), "Maps");
        eq("name: one word", ScreenTime.shortName("launcher"), "Launcher");
        eq("name: nothing", ScreenTime.shortName(""), "Unknown app");
    }

    /** Phone use from unlocking (1.20): the lock screen lighting up does not count. */
    static void screenUnlock() {
        final int ON = ScreenTime.ON, OFF = ScreenTime.OFF, L = ScreenTime.LOCKED, U = ScreenTime.UNLOCKED, A = ScreenTime.ALIVE;
        // locked earlier (50); a message lights the lock screen 100..110: nothing; then on 200, unlock 205, off 400
        List<double[]> s = ScreenTime.sessions(new double[] {50, 100, 110, 200, 205, 400}, new int[] {L, ON, OFF, ON, U, OFF}, -10000, 1000);
        eq("unlock: lock screen glance not counted", s.size(), 1);
        check("unlock: from unlocking to off", near(s.get(0)[0], 205) && near(s.get(0)[1], 400));
        // a phone without a lock screen never logs one: screen on counts
        List<double[]> plain = ScreenTime.sessions(new double[] {100, 110, 200, 400}, new int[] {ON, OFF, ON, OFF}, 0, 1000);
        check("no lock screen: screen on counts", plain.size() == 2 && near(plain.get(1)[0], 200));
        // locking with the screen still on ends the session (a screen saver behind the lock stays out)
        List<double[]> lock = ScreenTime.sessions(new double[] {10, 50, 60, 5000}, new int[] {U, L, A, OFF}, 0, 9000);
        check("unlock: locking ends it", lock.size() == 1 && near(lock.get(0)[0], 10) && near(lock.get(0)[1], 50));
        // screen back on within the lock delay (no lock logged): counts
        List<double[]> delay = ScreenTime.sessions(new double[] {10, 20, 22, 30}, new int[] {U, OFF, ON, OFF}, 0, 99);
        check("unlock: lock delay use counts", delay.size() == 2 && near(delay.get(1)[0], 22));
        // a phone that shows its lock screen only when the screen comes on: the glance is dropped
        List<double[]> late = ScreenTime.sessions(new double[] {10, 20, 30, 31, 35}, new int[] {U, OFF, ON, L, OFF}, 0, 99);
        check("unlock: lock screen shown at screen on is a glance", late.size() == 1 && near(late.get(0)[1], 20));
        // face unlock logged before the screen on: the session starts with the screen
        List<double[]> face = ScreenTime.sessions(new double[] {5, 100, 101, 200}, new int[] {L, U, ON, OFF}, -10000, 999);
        check("unlock: unlock while dark starts with the screen", face.size() == 1 && near(face.get(0)[0], 101));
        // an unlock while the screen is off never counts dark time
        List<double[]> dark = ScreenTime.sessions(new double[] {5, 10, 20, 500, 600}, new int[] {L, ON, OFF, U, L}, -10000, 999);
        check("unlock: no dark time", dark.isEmpty());
        // switching the lock screen off later: screen on counts again right after the last unlock
        List<double[]> none = ScreenTime.sessions(new double[] {10, 20, 30, 40}, new int[] {U, OFF, ON, OFF}, 0, 99);
        check("lock screen switched off: still counted", none.size() == 2);
        // the read starts while in use: locked soon after the start means in use since then
        List<double[]> lead = ScreenTime.sessions(new double[] {60}, new int[] {L}, 10, 99);
        check("unlock: lead in until locked", lead.size() == 1 && near(lead.get(0)[0], 10) && near(lead.get(0)[1], 60));
        List<double[]> open = ScreenTime.sessions(new double[] {70}, new int[] {U}, 0, 99);
        check("unlock: still in use runs to now", open.size() == 1 && near(open.get(0)[1], 99));
        // widen only for the display, at finds the session
        List<double[]> w = ScreenTime.widen(s, 600);
        check("widen: at least the minimum", near(w.get(0)[1], 805) && near(s.get(0)[1], 400));
        check("widen: zero keeps the list", ScreenTime.widen(s, 0) == s);
        check("at: inside and outside", ScreenTime.at(s, 300) != null && ScreenTime.at(s, 500) == null);
        // apps: another app in front closes the one whose "went to the back" is missing
        String a = "a.app", b = "b.app";
        java.util.Map<String, List<double[]>> m = ScreenTime.appSessions(new double[] {10, 50, 80}, new int[] {ScreenTime.APP_ON, ScreenTime.APP_ON, ScreenTime.APP_OFF},
                new String[] {a, b, b}, 0, 1000);
        check("apps: next app closes the previous one", near(m.get(a).get(0)[1], 50) && m.get(a).size() == 1 && near(m.get(b).get(0)[0], 50));
    }

    // ------------------------------------------------------- issue #71, apps read more than once

    /** Android usage event types the way data/ScreenUse maps them (copied here, that class needs Android). */
    static int screenKind(int type) {
        switch (type) {
            case 15: return ScreenTime.ON;
            case 16: return ScreenTime.OFF;
            case 26: return ScreenTime.SHUTDOWN;
            case 27: return ScreenTime.STARTUP;
            case 17: return ScreenTime.LOCKED;
            case 18: return ScreenTime.UNLOCKED;
            case 1: case 7: return ScreenTime.ALIVE;
            default: return 0;
        }
    }

    static int appKind(int type) {
        switch (type) {
            case 1: return ScreenTime.APP_ON;
            case 2: return ScreenTime.APP_OFF;
            case 16: return ScreenTime.OFF;
            case 26: return ScreenTime.SHUTDOWN;
            case 27: return ScreenTime.STARTUP;
            default: return 0;
        }
    }

    /**
     * Reads a log the way ScreenUse.collect does, once at each of {@code reads}: screen sessions from
     * the newest stored session start (a session with a known start replaces the stored one), apps
     * from {@link ScreenTime#appsReadFrom}, stored with {@link ScreenTime#store}. Returns {apps, screen}.
     */
    @SuppressWarnings("unchecked")
    static Object[] readLog(double[] t, int[] type, String[] pkg, double[] reads, double back) {
        Map<String, List<double[]>> apps = new LinkedHashMap<String, List<double[]>>();
        TreeMap<Double, double[]> screen = new TreeMap<Double, double[]>();
        boolean first = true;
        for (double now : reads) {
            double screenFrom = screen.isEmpty() ? back : screen.lastKey();
            double newest = -1;
            for (List<double[]> l : apps.values()) for (double[] r : l) newest = Math.max(newest, r[0]);
            double appFrom = ScreenTime.appsReadFrom(first, back, screenFrom, newest, now);
            List<Double> at = new ArrayList<Double>(), st = new ArrayList<Double>();
            List<Integer> ak = new ArrayList<Integer>(), sk = new ArrayList<Integer>();
            List<String> ap = new ArrayList<String>();
            for (int i = 0; i < t.length && t[i] < now; i++) {
                int a = appKind(type[i]), k = screenKind(type[i]);
                if (a != 0 && t[i] >= appFrom) {
                    at.add(t[i]);
                    ak.add(a);
                    ap.add(a == ScreenTime.APP_ON || a == ScreenTime.APP_OFF ? pkg[i] : null);
                }
                if (k != 0 && t[i] >= screenFrom) {
                    st.add(t[i]);
                    sk.add(k);
                }
            }
            double[] atA = new double[at.size()], stA = new double[st.size()];
            int[] akA = new int[ak.size()], skA = new int[sk.size()];
            for (int i = 0; i < atA.length; i++) {
                atA[i] = at.get(i);
                akA[i] = ak.get(i);
            }
            for (int i = 0; i < stA.length; i++) {
                stA[i] = st.get(i);
                skA[i] = sk.get(i);
            }
            ScreenTime.store(apps, ScreenTime.appSessions(atA, akA, ap.toArray(new String[0]), appFrom, now));
            for (double[] s : ScreenTime.sessions(stA, skA, screenFrom, now)) screen.put(s[0], s);
            first = false;
        }
        return new Object[] {apps, new ArrayList<double[]>(screen.values())};
    }

    static double appMin(Map<String, List<double[]>> apps, List<double[]> screen, String p) {
        for (Map.Entry<String, Double> e : ScreenTime.perApp(apps, screen, -1e12, 1e12, 0)) if (e.getKey().equals(p)) return e.getValue();
        return 0;
    }

    static boolean sameApps(Map<String, List<double[]>> a, Map<String, List<double[]>> b) {
        if (!a.keySet().equals(b.keySet())) return false;
        for (String p : a.keySet()) {
            List<double[]> x = a.get(p), y = b.get(p);
            if (x.size() != y.size()) return false;
            for (int i = 0; i < x.size(); i++) if (!near(x.get(i)[0], y.get(i)[0]) || !near(x.get(i)[1], y.get(i)[1])) return false;
        }
        return true;
    }

    /** Issue #71: reading the log twice gives the apps the same time as reading it once; rows add up. */
    @SuppressWarnings("unchecked")
    static void screenAppReads() {
        // the issue's case: a call over the lock screen while a background sync reads the log at 1100
        double[] t = {900, 900.5, 1000, 1005, 1010, 1200, 1201, 1201.5};
        int[] ty = {16, 17, 15, 1, 18, 2, 16, 17};
        String d = "dialer";
        String[] pk = {null, null, null, d, null, d, null, null};
        Object[] once = readLog(t, ty, pk, new double[] {1300}, 890);
        Object[] twice = readLog(t, ty, pk, new double[] {1100, 1300}, 890);
        Map<String, List<double[]>> a1 = (Map<String, List<double[]>>) once[0], a2 = (Map<String, List<double[]>>) twice[0];
        List<double[]> s1 = (List<double[]>) once[1];
        check("issue 71: one read gives the dialer 3.2 min", Math.abs(appMin(a1, s1, d) - 190 / 60.0) < 1e-9);
        check("issue 71: two reads store one dialer row, the same as one read", sameApps(a1, a2) && a2.get(d).size() == 1
                && near(a2.get(d).get(0)[0], 1005) && near(a2.get(d).get(0)[1], 1200));
        check("issue 71: two reads give the dialer 3.2 min, not 4.7", Math.abs(appMin(a2, (List<double[]>) twice[1], d) - 190 / 60.0) < 1e-9);
        // the phone logs no "went to the back": screen off ends the dialer, nothing goes to "no app in front"
        double[] tn = {900, 900.5, 1000, 1005, 1010, 1201, 1201.5};
        int[] tyn = {16, 17, 15, 1, 18, 16, 17};
        String[] pkn = {null, null, null, d, null, null, null};
        Object[] twiceN = readLog(tn, tyn, pkn, new double[] {1100, 1300}, 890);
        check("issue 71: without its back entry the dialer keeps its time (not 1.5 min)",
                Math.abs(appMin((Map<String, List<double[]>>) twiceN[0], (List<double[]>) twiceN[1], d) - 191 / 60.0) < 1e-9);
        // rows stored twice by older versions count once: per app, and when left out of the total
        Map<String, List<double[]>> old = new LinkedHashMap<String, List<double[]>>();
        old.put(d, new ArrayList<double[]>(Arrays.asList(new double[] {1005, 1100}, new double[] {1010, 1200})));
        List<double[]> scr = new ArrayList<double[]>();
        scr.add(new double[] {1010, 1201});
        check("old doubled rows: the dialer counts 3.2 min", Math.abs(appMin(old, scr, d) - 190 / 60.0) < 1e-9);
        Set<String> ex = new HashSet<String>(Arrays.asList(d));
        check("old doubled rows: the total does not change by merging", near(ScreenTime.minutes(ScreenTime.subtract(scr, ScreenTime.ranges(old, ex)), 0, 2000),
                ScreenTime.minutes(ScreenTime.subtract(scr, ScreenTime.ranges(ScreenTime.merge(old), ex)), 0, 2000)));
        check("old doubled rows: merged into one", ScreenTime.merge(old).get(d).size() == 1 && near(ScreenTime.merge(old).get(d).get(0)[1], 1200));

        // the lead rule: only the first app entry of a read counts from the read start
        Map<String, List<double[]>> lead = ScreenTime.appSessions(new double[] {10, 20, 30}, new int[] {ScreenTime.APP_OFF, ScreenTime.APP_ON, ScreenTime.APP_OFF},
                new String[] {"a", "b", "c"}, 0, 100);
        check("lead: the first back entry counts from the read start", near(lead.get("a").get(0)[0], 0) && near(lead.get("a").get(0)[1], 10));
        check("lead: a later back entry without its front entry is ignored", lead.get("c") == null && near(lead.get("b").get(0)[1], 100));
        Map<String, List<double[]>> afterOff = ScreenTime.appSessions(new double[] {10, 30}, new int[] {ScreenTime.OFF, ScreenTime.APP_OFF},
                new String[] {null, "c"}, 0, 100);
        check("lead: not after the screen went off", afterOff.isEmpty());

        // where the next read starts
        check("read from: first read goes back", near(ScreenTime.appsReadFrom(true, 100, 500, 400, 1000), 100));
        check("read from: the newest app", near(ScreenTime.appsReadFrom(false, 100, 500, 400, 1000), 400));
        check("read from: never before back", near(ScreenTime.appsReadFrom(false, 100, 500, 50, 1000), 100));
        check("read from: no app yet", near(ScreenTime.appsReadFrom(false, 100, 500, -1, 1000), 500));
        check("read from: a stored start in the future does not stop reading", near(ScreenTime.appsReadFrom(false, 100, 500, 5000, 1000), 1000)
                && near(ScreenTime.appsReadFrom(false, 100, 2000, -1, 1000), 1000));

        // merging and storing
        List<double[]> m = ScreenTime.mergeRanges(Arrays.asList(new double[] {30, 40}, new double[] {0, 10}, new double[] {10, 20}, new double[] {35, 50}, new double[] {5, 5}));
        check("merge: touching and overlapping ranges join, empty ones go", m.size() == 2 && near(m.get(0)[1], 20) && near(m.get(1)[0], 30) && near(m.get(1)[1], 50));
        Map<String, List<double[]>> st = new LinkedHashMap<String, List<double[]>>();
        Map<String, List<double[]>> add = new LinkedHashMap<String, List<double[]>>();
        add.put("a", new ArrayList<double[]>(Arrays.asList(new double[] {0, 10})));
        ScreenTime.store(st, add);
        ScreenTime.store(st, add);
        check("store: the same range twice is one row", st.get("a").size() == 1);
        add.put("a", new ArrayList<double[]>(Arrays.asList(new double[] {5, 15}, new double[] {20, 30})));
        ScreenTime.store(st, add);
        check("store: an overlapping range extends the row", st.get("a").size() == 2 && near(st.get("a").get(0)[1], 15));

        // one app in front at a time: the app that came to the front later holds the overlap
        Map<String, List<double[]>> ov = new LinkedHashMap<String, List<double[]>>();
        ov.put("a", new ArrayList<double[]>(Arrays.asList(new double[] {0, 100})));
        ov.put("b", new ArrayList<double[]>(Arrays.asList(new double[] {40, 60})));
        ov.put("c", new ArrayList<double[]>(Arrays.asList(new double[] {200, 210})));
        ov.put("e", new ArrayList<double[]>(Arrays.asList(new double[] {200, 205})));
        ov.put("f", new ArrayList<double[]>(Arrays.asList(new double[] {300, 300})));
        Map<String, List<double[]>> one = ScreenTime.oneAtATime(ov);
        check("one at a time: the earlier app keeps both sides", one.get("a").size() == 2 && near(one.get("a").get(0)[1], 40) && near(one.get("a").get(1)[0], 60)
                && near(one.get("a").get(1)[1], 100));
        check("one at a time: the later app holds its time", one.get("b").size() == 1 && near(one.get("b").get(0)[0], 40) && near(one.get("b").get(0)[1], 60));
        check("one at a time: same start, the first name wins, the other keeps the rest", near(one.get("c").get(0)[0], 200) && near(one.get("c").get(0)[1], 210)
                && one.get("e") == null && one.get("f") == null);

        // randomized: logs read 1 to 4 extra times at random moments give exactly the rows of one read
        Random rnd = new Random(71);
        int differ = 0, longer = 0, overRaw = 0;
        String[] names = {"a", "b", "c", "d", "dialer"};
        for (int run = 0; run < 2000; run++) {
            List<Double> lt = new ArrayList<Double>();
            List<Integer> lty = new ArrayList<Integer>();
            List<String> lp = new ArrayList<String>();
            double x = 50;
            int sessions = 2 + rnd.nextInt(10);
            for (int i = 0; i < sessions; i++) {
                x += 5 + rnd.nextDouble() * 2000;
                logAdd(lt, lty, lp, x, 15, null);
                String cur = null;
                if (rnd.nextDouble() < 0.2) {
                    cur = "dialer"; // a call or the camera over the lock screen
                    x += 0.5 + rnd.nextDouble();
                    logAdd(lt, lty, lp, x, 1, cur);
                }
                if (rnd.nextDouble() < 0.9) {
                    x += 0.5 + rnd.nextDouble() * 5;
                    logAdd(lt, lty, lp, x, 18, null);
                }
                int n = rnd.nextInt(4);
                for (int j = 0; j < n; j++) {
                    String next = names[rnd.nextInt(names.length)];
                    x += 1 + rnd.nextDouble() * 300;
                    if (cur != null && !next.equals(cur) && rnd.nextDouble() < 0.8) {
                        logAdd(lt, lty, lp, x, 2, cur);
                        x += 0.01 + rnd.nextDouble() * 0.5;
                    }
                    logAdd(lt, lty, lp, x, rnd.nextDouble() < 0.1 ? 7 : 1, next);
                    if (lty.get(lty.size() - 1) == 1) cur = next;
                }
                x += 1 + rnd.nextDouble() * 600;
                if (rnd.nextDouble() < 0.03) {
                    logAdd(lt, lty, lp, x, 26, null); // the phone died or restarted
                    x += 20 + rnd.nextDouble() * 60;
                    logAdd(lt, lty, lp, x, 27, null);
                    continue;
                }
                if (cur != null && rnd.nextDouble() < 0.7) {
                    logAdd(lt, lty, lp, x, 2, cur);
                    x += 0.01 + rnd.nextDouble() * 0.5;
                }
                logAdd(lt, lty, lp, x, 16, null);
                x += 0.1 + rnd.nextDouble();
                logAdd(lt, lty, lp, x, 17, null);
            }
            double end = x + 100;
            double[] rt = new double[lt.size()];
            int[] rty = new int[rt.length];
            for (int i = 0; i < rt.length; i++) {
                rt[i] = lt.get(i);
                rty[i] = lty.get(i);
            }
            String[] rp = lp.toArray(new String[0]);
            int k = 1 + rnd.nextInt(4);
            double[] reads = new double[k + 1];
            for (int i = 0; i < k; i++) reads[i] = 40 + rnd.nextDouble() * (end - 40);
            Arrays.sort(reads, 0, k);
            reads[k] = end;
            Object[] r1 = readLog(rt, rty, rp, new double[] {end}, 0);
            Object[] rk = readLog(rt, rty, rp, reads, 0);
            Map<String, List<double[]>> one1 = (Map<String, List<double[]>>) r1[0], many = (Map<String, List<double[]>>) rk[0];
            List<double[]> screen = (List<double[]>) r1[1];
            boolean same = sameApps(one1, many);
            double raw = ScreenTime.minutes(screen, -1e12, 1e12), sum = 0;
            for (String p : names) {
                double v1 = appMin(one1, screen, p), vk = appMin(many, screen, p);
                same &= Math.abs(v1 - vk) < 1e-9;
                if (vk > raw + 1e-9) longer++;
            }
            for (Map.Entry<String, Double> e : ScreenTime.perApp(ScreenTime.oneAtATime(many), screen, -1e12, 1e12, 0)) sum += e.getValue();
            if (sum > raw + 1e-9) overRaw++;
            if (!same) differ++;
        }
        eq("random logs: reading 2 to 5 times gives the same app rows and minutes as once (of 2000)", differ, 0);
        eq("random logs: no app has more minutes than the phone use", longer, 0);
        eq("random logs: apps together never more than the phone use", overRaw, 0);

        // rows that add up: the demo case of the issue, 52.35 min shown as 54m when rounded one by one
        List<Map.Entry<String, Double>> per = new ArrayList<Map.Entry<String, Double>>();
        double[] mins = {15.6, 15.55, 14.6, 2.6, 2.6, 1.4};
        for (int i = 0; i < mins.length; i++) per.add(new AbstractMap.SimpleEntry<String, Double>("app" + i, mins[i]));
        List<ScreenTime.AppRow> rows = ScreenTime.appRows(per, new HashSet<String>(), 52.35);
        long shown = 0, single = 0;
        for (ScreenTime.AppRow r : rows) shown += r.shownMin;
        for (double v : mins) single += Math.round(v);
        check("rounding: one by one the rows add up to 54", single == 54);
        check("rounding: together they add up to the total of 52", shown == 52 && rows.size() == 6);
        check("rounding: largest remainder", Arrays.equals(ScreenTime.roundTogether(new double[] {1.4, 1.4, 1.2}), new long[] {2, 1, 1}));
        check("rounding: a tie goes to the earlier row", Arrays.equals(ScreenTime.roundTogether(new double[] {0.5, 0.5}), new long[] {1, 0}));
        check("rounding: down to a smaller target", Arrays.equals(ScreenTime.roundTogether(new double[] {2.0, 1.1}, 2), new long[] {1, 1}));
        check("rounding: negative counts as 0", Arrays.equals(ScreenTime.roundTogether(new double[] {-3, 2.6}), new long[] {0, 3}));

        // the list: 8 apps of their own, small and further apps in Other apps, apps left out always shown
        per.clear();
        for (int i = 0; i < 10; i++) per.add(new AbstractMap.SimpleEntry<String, Double>("p" + i, 20.0 - i));
        per.add(new AbstractMap.SimpleEntry<String, Double>("small", 0.3));
        per.add(new AbstractMap.SimpleEntry<String, Double>("out", 0.2));
        Set<String> leftOut = new HashSet<String>(Arrays.asList("p1", "out"));
        double counted = 0;
        for (Map.Entry<String, Double> e : per) if (!leftOut.contains(e.getKey())) counted += e.getValue();
        counted += 3.27; // time with no app in front
        rows = ScreenTime.appRows(per, leftOut, counted, 19.2);
        int own = 0, outRows = 0;
        long countedShown = 0, outShown = 0;
        ScreenTime.AppRow other = null, none = null;
        for (ScreenTime.AppRow r : rows) {
            if (r.kind == ScreenTime.AppRow.APP && !r.excluded) own++;
            if (r.excluded) {
                outRows++;
                outShown += r.shownMin;
            } else countedShown += r.shownMin;
            if (r.kind == ScreenTime.AppRow.OTHER) other = r;
            if (r.kind == ScreenTime.AppRow.NO_APP) none = r;
        }
        check("list: the 8 most used apps counted get a row", own == 8);
        check("list: apps left out always get a row, even a tiny one", outRows == 2);
        check("list: Other apps holds the 9th app counted and the small one", other != null && other.apps == 2 && Math.abs(other.exactMin - 11.3) < 1e-9);
        check("list: no app in front is the rest of the total", none != null && Math.abs(none.exactMin - 3.27) < 1e-9);
        check("list: counted rows add up to the day's total", countedShown == Math.round(counted));
        check("list: rows left out add up to Not counted", outShown == 19);
        check("list: order is apps, Other apps, No app in front, then the ones left out", rows.get(8) == other && rows.get(9) == none && rows.get(10).excluded);
        check("list: an empty Other apps and no app in front are left out",
                ScreenTime.appRows(per.subList(0, 3), new HashSet<String>(), 20 + 19 + 18).size() == 3);
        // review of #84: no own row shows 0m, the cases of an empty list, counted rows never above the total
        List<Map.Entry<String, Double>> tiny = new ArrayList<Map.Entry<String, Double>>();
        tiny.add(new AbstractMap.SimpleEntry<String, Double>("a", 20 / 60.0));
        check("empty list: one app of 20 s rounds away", ScreenTime.appRows(tiny, new HashSet<String>(), 20 / 60.0).isEmpty());
        eq("empty list: says apps were in front for less than a minute", ScreenTime.emptyListText(tiny), "Apps were in front for less than a minute in all on this day.");
        eq("empty list: no app at all", ScreenTime.emptyListText(new ArrayList<Map.Entry<String, Double>>()), "No app was in front on this day.");
        List<Map.Entry<String, Double>> three = new ArrayList<Map.Entry<String, Double>>();
        for (String p : new String[] {"a", "b", "c"}) three.add(new AbstractMap.SimpleEntry<String, Double>(p, 0.6));
        List<ScreenTime.AppRow> r3 = ScreenTime.appRows(three, new HashSet<String>(), 1.8);
        boolean zero = false;
        long sum3 = 0;
        for (ScreenTime.AppRow r : r3) {
            zero |= r.kind == ScreenTime.AppRow.APP && r.shownMin == 0;
            sum3 += r.shownMin;
        }
        check("an app that rounds to 0m joins Other apps, no own row shows 0m", !zero && r3.size() == 2 && sum3 == 2);
        List<Map.Entry<String, Double>> over = new ArrayList<Map.Entry<String, Double>>();
        over.add(new AbstractMap.SimpleEntry<String, Double>("a", 10.0));
        over.add(new AbstractMap.SimpleEntry<String, Double>("b", 8.0));
        List<ScreenTime.AppRow> ro = ScreenTime.appRows(over, new HashSet<String>(), 15.0);
        check("old overlapping rows: counted rows capped at the total", ro.size() == 2 && ro.get(0).shownMin + ro.get(1).shownMin == 15
                && Math.abs(ro.get(0).exactMin + ro.get(1).exactMin - 15) < 1e-9);
        List<Map.Entry<String, Double>> full = new ArrayList<Map.Entry<String, Double>>();
        full.add(new AbstractMap.SimpleEntry<String, Double>("launcher", 17.15));
        full.add(new AbstractMap.SimpleEntry<String, Double>("b", 17.15));
        full.add(new AbstractMap.SimpleEntry<String, Double>("c", 17.2));
        List<ScreenTime.AppRow> rf = ScreenTime.appRows(full, new HashSet<String>(), 17.15 + 17.15 + 17.2);
        long sumF = 0;
        for (ScreenTime.AppRow r : rf) sumF += r.shownMin;
        check("apps cover the whole total: no row for no app in front, rows add up to the total", rf.size() == 3 && sumF == 52);
        List<Map.Entry<String, Double>> leftTiny = new ArrayList<Map.Entry<String, Double>>(tiny);
        List<ScreenTime.AppRow> rl = ScreenTime.appRows(leftTiny, new HashSet<String>(Arrays.asList("a")), 0, 20 / 60.0);
        check("an app left out keeps its row also under a minute", rl.size() == 1 && rl.get(0).excluded && rl.get(0).shownMin == 0);
        check("list: unknown total gives no row for no app in front", ScreenTime.appRows(per.subList(0, 1), new HashSet<String>(), Double.NaN).size() == 1);
    }

    static void logAdd(List<Double> t, List<Integer> ty, List<String> p, double at, int type, String pkg) {
        t.add(at);
        ty.add(type);
        p.add(pkg);
    }

    /** Screen score (1.15): amount against the goal, before bed and during the night. */
    static void screenScore() {
        check("score: half the goal is best", near(ScreenScore.amount(90, 180), 100));
        check("score: the goal gives 70", near(ScreenScore.amount(180, 180), 70));
        check("score: 1.5 times the goal", near(ScreenScore.amount(270, 180), 35));
        check("score: twice the goal gives 0", near(ScreenScore.amount(360, 180), 0) && near(ScreenScore.amount(999, 180), 0));
        check("score: no goal uses 3 hours", near(ScreenScore.amount(180, 0), 70));
        check("score: before bed", near(ScreenScore.bedtime(5), 100) && near(ScreenScore.bedtime(25), 50) && near(ScreenScore.bedtime(60), 0));
        check("score: night", near(ScreenScore.night(0.5), 100) && near(ScreenScore.night(20), 0) && ScreenScore.night(10) > 40 && ScreenScore.night(10) < 60);
        ScreenScore.Result r = ScreenScore.of(180, 180, 25, 0);
        eq("score: weighted", r.value, (int) Math.round(0.5 * 70 + 0.3 * 50 + 0.2 * 100));
        ScreenScore.Result n = ScreenScore.of(90, 180, Double.NaN, Double.NaN);
        check("score: without a night only the amount", n.value == 100 && Double.isNaN(n.bedtime) && Double.isNaN(n.night));
        check("score: worst day", ScreenScore.of(600, 120, 60, 60).value == 0);
    }

    /** Screen time (issue #13): sessions from the on and off log, totals, and phone use in a sleep window. */
    static void screenTime() {
        final int ON = ScreenTime.ON, OFF = ScreenTime.OFF, SD = ScreenTime.SHUTDOWN;
        // on, off; a second "on" while on is ignored; shutdown closes; still on at the end runs to now
        List<double[]> s = ScreenTime.sessions(new double[] {100, 160, 200, 230, 260, 300, 400}, new int[] {ON, OFF, ON, ON, OFF, ON, SD}, 0, 1000);
        eq("screen: sessions", s.size(), 3);
        check("screen: plain session", near(s.get(0)[0], 100) && near(s.get(0)[1], 160));
        check("screen: double on keeps one session", near(s.get(1)[0], 200) && near(s.get(1)[1], 260));
        check("screen: shutdown closes", near(s.get(2)[1], 400));
        List<double[]> open = ScreenTime.sessions(new double[] {500}, new int[] {ON}, 0, 900);
        check("screen: still on ends now", open.size() == 1 && near(open.get(0)[1], 900));
        List<double[]> lead = ScreenTime.sessions(new double[] {50, 70, 80}, new int[] {OFF, ON, OFF}, 10, 900);
        check("screen: log starting with off was on since the start", lead.size() == 2 && near(lead.get(0)[0], 10) && near(lead.get(0)[1], 50));
        List<double[]> late = ScreenTime.sessions(new double[] {10 + 3 * 3600, 20000, 20100}, new int[] {OFF, ON, OFF}, 10, 30000);
        check("screen: a first off long after the start is not a made up day long session", late.size() == 1 && near(late.get(0)[0], 20000));
        final int AL = ScreenTime.ALIVE, UP = ScreenTime.STARTUP;
        List<double[]> died = ScreenTime.sessions(new double[] {1000, 1200, 1300, 30000, 30100, 30400}, new int[] {ON, AL, AL, UP, ON, OFF}, 0, 40000);
        check("screen: phone died with the screen on, session ends at its last use", died.size() == 2 && near(died.get(0)[1], 1300)
                && near(died.get(1)[0], 30100));
        List<double[]> idle = ScreenTime.sessions(new double[] {500, 600, 700}, new int[] {AL, ON, OFF}, 0, 1000);
        check("screen: use while off does not open a session", idle.size() == 1 && near(idle.get(0)[0], 600));
        List<double[]> stray = ScreenTime.sessions(new double[] {50, 60}, new int[] {ON, OFF}, 10, 900);
        eq("screen: no made up session before a normal start", stray.size(), 1);
        eq("screen: empty log", ScreenTime.sessions(new double[0], new int[0], 0, 100).size(), 0);

        // totals: one session across a border is split, longest is cut at the borders
        List<double[]> d = new ArrayList<double[]>();
        d.add(new double[] {3000, 4200});    // 20 min across the 3600 border
        d.add(new double[] {5000, 5060});    // 1 min
        d.add(new double[] {7000, 9400});    // 40 min across 7200
        check("screen: minutes in range", near(ScreenTime.minutes(d, 3600, 7200), 10 + 1 + 3.3333333333));
        double[] bins = ScreenTime.perBin(d, new double[] {0, 3600, 7200, 10800});
        check("screen: per hour", near(bins[0], 10) && near(bins[1], 10 + 1 + 200 / 60.0) && near(bins[2], 2200 / 60.0));
        eq("screen: turned on counts starts in range", ScreenTime.turnedOn(d, 3600, 7200), 2);
        check("screen: longest cut at the border", near(ScreenTime.longest(d, 3600, 7200), 10));
        ScreenTime.Day day = ScreenTime.day(d, new double[] {0, 3600, 7200, 10800});
        check("screen: day", near(day.totalMin, 61) && day.turnedOn == 3 && near(day.longestMin, 40) && day.hourly.length == 3);

        // trimming a sleep window [10000, 40000)
        List<double[]> t = new ArrayList<double[]>();
        t.add(new double[] {9000, 10900});   // phone in hand when the "night" starts
        t.add(new double[] {11200, 11500});  // more within 10 minutes: start moves again
        t.add(new double[] {20000, 20300});  // a phone check in the middle: not an edge
        double[] w = ScreenTime.trim(10000, 40000, t);
        check("screen: start moves past phone use, repeated", near(w[0], 11500) && near(w[1], 40000));
        List<double[]> tail = new ArrayList<double[]>();
        tail.add(new double[] {39500, 41000});
        double[] w2 = ScreenTime.trim(10000, 40000, tail);
        check("screen: end moves before phone use", near(w2[0], 10000) && near(w2[1], 39500));
        List<double[]> shortLook = new ArrayList<double[]>();
        shortLook.add(new double[] {10100, 10130}); // 30 s look at the clock does not move the edge
        check("screen: short look keeps the edge", near(ScreenTime.trim(10000, 40000, shortLook)[0], 10000));
        List<double[]> couch = new ArrayList<double[]>();
        couch.add(new double[] {9000, 11000});
        couch.add(new double[] {11300, 13000});
        double[] w3 = ScreenTime.trim(10000, 13200, couch);
        check("screen: window used up by the phone", w3[1] - w3[0] < ScreenTime.MIN_WINDOW_S);
        double[] same = ScreenTime.trim(10000, 40000, new ArrayList<double[]>());
        check("screen: no phone use, no change", near(same[0], 10000) && near(same[1], 40000));

        // awake marking: 30 s steps from 0; on for 20 s of step 2, 10 s of step 4, all of 6 and 7
        int[] st = {2, 2, 2, 2, 1, 1, 3, 3, 2, 2};
        List<double[]> m = new ArrayList<double[]>();
        m.add(new double[] {65, 85});
        m.add(new double[] {130, 140});
        m.add(new double[] {180, 240});
        int changed = ScreenTime.markAwake(st, 0, 300, m);
        eq("screen: awake marking", Arrays.toString(st), "[2, 2, 4, 2, 1, 1, 4, 4, 2, 2]");
        eq("screen: marked count", changed, 3);
        int[] already = {4, 4};
        eq("screen: no phone use in range, nothing counted", ScreenTime.markAwake(already, 0, 60, m), 0);
        int[] awakeAlready = {4, 2, 2};
        eq("screen: phone use while already awake still counts", ScreenTime.markAwake(awakeAlready, 60, 150, m), 1);
    }

    /** The awake rule before issue #41: a step is awake when the screen was on for 15 s of it. */
    static boolean[] oldAwake(int n, double start, double end, List<double[]> sessions) {
        boolean[] out = new boolean[n];
        double step = (end - start) / n;
        for (int i = 0; i < n; i++) {
            double a = start + i * step, b = a + step, on = 0;
            for (double[] x : sessions) on += Math.max(0, Math.min(x[1], b) - Math.max(x[0], a));
            out[i] = on >= ScreenTime.AWAKE_MIN_S * step / 30.0;
        }
        return out;
    }

    /** Issue #72: the Body tab's Lowest, Average and Highest are the line's own points. */
    static void dayHeart() {
        double ds = 1_760_000_000L - 1_760_000_000L % 86400, de = ds + 86400;
        TS readings = new TS();
        double run = ds + 18 * 3600, calm = ds + 4 * 3600;
        for (double t = ds; t < de; t += 2) {
            if (t >= run && t < run + 600) readings.add(t, 130);       // a 10 minute run
            else if (t >= calm && t < calm + 900) readings.add(t, 50); // a calm quarter hour
            else readings.add(t, 60);
        }
        TS line = DayHeart.curve(readings, ds, de);
        DayHeart d = DayHeart.of(line, ds, de);
        double oldHigh = Stats.percentile(readings.values(), 0.98);
        check("day heart: the old 98th percentile cut the run off", oldHigh < 70);
        eq("day heart: Highest is the line's highest point", d.high, line.max());
        check("day heart: Highest shows the run", d.high > 100);
        check("day heart: no drawn point above Highest", d.high >= line.max() && d.points == line.size() && d.points == 96);
        eq("day heart: Lowest is the line's lowest point", d.low, line.min());
        check("day heart: Lowest is the calm quarter hour", near(d.low, 50) && near(d.lowAt, ds + 4 * 3600 + 450));
        check("day heart: Highest at the run's quarter hour", d.highAt == ds + 18 * 3600 + 450);
        eq("day heart: Average counts each quarter hour once", d.avg, line.mean());

        // only the points the chart draws: inside the day, with a value
        TS edges = new TS();
        edges.add(ds - 1, 200);
        edges.add(ds + 450, 70);
        edges.add(ds + 1350, Double.NaN);
        edges.add(ds + 2250, 80);
        edges.add(de + 1, 20);
        DayHeart e = DayHeart.of(edges, ds, de);
        check("day heart: points outside the day and without a value left out", e.points == 2 && e.low == 70 && e.high == 80 && e.avg == 75);
        DayHeart none = DayHeart.of(new TS(), ds, de);
        check("day heart: no points gives no numbers", none.points == 0 && Double.isNaN(none.low) && Double.isNaN(none.avg)
                && Double.isNaN(none.high) && Double.isNaN(none.lowAt) && Double.isNaN(DayHeart.of(null, ds, de).high));

        // a clock change: 25 and 23 hour days keep one point per quarter hour
        eq("day heart: 25 hour day has 100 quarter hours", DayHeart.maxPoints(ds, ds + 25 * 3600), 100);
        eq("day heart: 23 hour day has 92 quarter hours", DayHeart.maxPoints(ds, ds + 23 * 3600), 92);
        TS long25 = new TS();
        for (double t = ds; t < ds + 25 * 3600; t += 60) long25.add(t, 60);
        eq("day heart: 25 hour day line", DayHeart.curve(long25, ds, ds + 25 * 3600).size(), 100);

        // issue #97: one plausibility range for heart rate from every ring source
        check("heart rate range: 30 and 220 count", EventCodec.plausibleHr(30) && EventCodec.plausibleHr(220) && EventCodec.plausibleHr(52));
        check("heart rate range: 29, 221, 250 and 0 do not", !EventCodec.plausibleHr(29) && !EventCodec.plausibleHr(221)
                && !EventCodec.plausibleHr(250) && !EventCodec.plausibleHr(0) && !EventCodec.plausibleHr(Double.NaN));
    }

    static int awakeCount(int[] st) {
        int c = 0;
        for (int x : st) if (x == 4) c++;
        return c;
    }

    /** Issue #41: a short phone check counts wherever it falls on the 30 second grid. */
    static void screenAwakeGrid() {
        // one check slid over every start time in a step (tenths of a second, the borders included)
        double[] lengths = {15, 20, 25, 29, 29.9};
        boolean always = true, atMostTwo = true, mostIsMarked = true;
        String miss = "";
        for (double len : lengths) {
            for (int k = 0; k <= 300; k++) {
                double s0 = 600 + k / 10.0;
                int[] st = new int[120];
                Arrays.fill(st, 2);
                List<double[]> one = new ArrayList<double[]>();
                one.add(new double[] {s0, s0 + len});
                int r = ScreenTime.markAwake(st, 0, 3600, one);
                if (awakeCount(st) < 1 || r != awakeCount(st)) {
                    always = false;
                    miss = " (missed " + len + " s at " + s0 + ")";
                }
                atMostTwo &= awakeCount(st) <= 2;
                // the step holding most of the check is marked (the earlier one on a tie)
                int first = (int) Math.floor(s0 / 30);
                double inFirst = Math.min(s0 + len, (first + 1) * 30) - s0;
                int expect = inFirst >= len - inFirst - 1e-9 ? first : first + 1;
                mostIsMarked &= st[expect] == 4;
            }
        }
        check("screen #41: every check of 15 s or more marks a step, wherever it starts" + miss, always);
        check("screen #41: a short check marks at most two steps", atMostTwo);
        check("screen #41: the step holding most of the check is marked", mostIsMarked);

        // the cases from the issue
        int[] a = new int[120];
        List<double[]> s = new ArrayList<double[]>();
        s.add(new double[] {617.5, 642.5});
        eq("screen #41: a 25 s check split half and half marks one step", ScreenTime.markAwake(a, 0, 3600, s), 1);
        eq("screen #41: a tie goes to the earlier step", a[20], 4);
        int[] b = new int[120];
        s.clear();
        s.add(new double[] {22, 37});
        eq("screen #41: a 15 s check from 22 s to 37 s marks one step", ScreenTime.markAwake(b, 0, 3600, s), 1);
        eq("screen #41: the step with 8 of its 15 s", b[0], 4);

        // a 14 s check never marks a step
        boolean never = true;
        for (int k = 0; k <= 300; k++) {
            double s0 = 600 + k / 10.0;
            int[] st = new int[120];
            List<double[]> one = new ArrayList<double[]>();
            one.add(new double[] {s0, s0 + 14});
            never &= ScreenTime.markAwake(st, 0, 3600, one) == 0 && awakeCount(st) == 0;
        }
        check("screen #41: a 14 s check never marks a step", never);

        // longer sessions behave exactly as before
        boolean same = true;
        for (double len = 30; len <= 600; len += 7.3) {
            for (int k = 0; k <= 30; k++) {
                double s0 = 900 + k;
                int[] st = new int[120];
                List<double[]> one = new ArrayList<double[]>();
                one.add(new double[] {s0, s0 + len});
                ScreenTime.markAwake(st, 0, 3600, one);
                boolean[] old = oldAwake(120, 0, 3600, one);
                for (int i = 0; i < 120; i++) same &= (st[i] == 4) == old[i];
            }
        }
        check("screen #41: sessions of 30 s or more mark the same steps as before", same);

        // two short checks: in one step together 15 s still count, on both sides of a border not
        int[] two = new int[10];
        List<double[]> t = new ArrayList<double[]>();
        t.add(new double[] {32, 42});
        t.add(new double[] {45, 55});
        eq("screen #41: two 10 s checks in one step still count", ScreenTime.markAwake(two, 0, 300, t), 1);
        eq("screen #41: two 10 s checks in one step mark it", two[1], 4);
        int[] apart = new int[10];
        t.clear();
        t.add(new double[] {45, 55});
        t.add(new double[] {62, 72});
        eq("screen #41: 10 s checks on both sides of a border do not count", ScreenTime.markAwake(apart, 0, 300, t), 0);
        // a short check over a border, one of its steps already marked with another check: nothing extra
        int[] next = new int[10];
        t.clear();
        t.add(new double[] {50, 70}); // 10 s in step 1, 10 s in step 2
        t.add(new double[] {72, 78}); // step 2 now has 16 s
        eq("screen #41: a check with a step already marked adds no step", ScreenTime.markAwake(next, 0, 300, t), 1);
        eq("screen #41: that step is the one marked", next[2], 4);
        // the part outside the window does not count
        int[] edge = new int[10];
        t.clear();
        t.add(new double[] {-10, 10});
        eq("screen #41: only 10 s inside the window, nothing marked", ScreenTime.markAwake(edge, 0, 300, t), 0);
        t.clear();
        t.add(new double[] {-10, 16});
        eq("screen #41: 16 s inside the window marks the first step", ScreenTime.markAwake(edge, 0, 300, t), 1);

        // random nights: every step the old rule marked is still marked, extra steps only from
        // checks under 30 s with 15 s inside the window, at most one each
        Random rnd = new Random(41);
        boolean superset = true, fewExtra = true;
        for (int night = 0; night < 3000; night++) {
            int n = 60 + rnd.nextInt(60);
            double start = rnd.nextInt(1000), end = start + n * 30;
            List<double[]> ss = new ArrayList<double[]>();
            double cur = start - 40;
            int shortOnes = 0;
            while (cur < end) {
                cur += 1 + rnd.nextDouble() * 200;
                double len = rnd.nextInt(4) == 0 ? 30 + rnd.nextDouble() * 300 : rnd.nextDouble() * 32;
                ss.add(new double[] {cur, cur + len});
                double in = Math.min(cur + len, end) - Math.max(cur, start);
                if (len < 30 && in >= 15) shortOnes++;
                cur += len;
            }
            int[] st = new int[n];
            Arrays.fill(st, 1);
            ScreenTime.markAwake(st, start, end, ss);
            boolean[] old = oldAwake(n, start, end, ss);
            int extra = 0;
            for (int i = 0; i < n; i++) {
                if (old[i] && st[i] != 4) superset = false;
                if (!old[i] && st[i] == 4) extra++;
            }
            fewExtra &= extra <= shortOnes;
        }
        check("screen #41: random nights keep every step the old rule marked", superset);
        check("screen #41: extra steps only from short checks, at most one each", fewExtra);
    }

    static void protocol() {
        byte[] key = Hex.decode("4431967d8bacc2659743142b68391d9a");
        byte[] nonce = Hex.decode("0e2d6a0a08c99b4365f458e6e97382");
        eq("auth known answer", Hex.encode(Auth.encryptNonce(key, nonce)), "a38a8772d3acb6db5c2b516dd56987c8");
        eq("firmware request", Hex.encode(Protocol.firmware()), "0803000000");
        eq("get event", Hex.encode(Protocol.getEvent(0, 8, -1)), "10090000000008ffffffff");
        eq("ext get event", Hex.encode(Protocol.extGetEvent(123400, 0xffff, 0)), "2f0c410008e2010000000000ffff");
        eq("data flush", Hex.encode(Protocol.dataFlush()), "280100");
        eq("set feature", Hex.encode(Protocol.setFeatureMode(2, 3)), "2f03220203");
        eq("event subscribe", Hex.encode(Protocol.eventSubscribe(0x14, 0x1000)), "1803140010");
        List<Packet> many = Packet.parseMany(Hex.decode("0d0639000000360f290100"));
        eq("parse many count", many.size(), 2);
        eq("parse many tags", many.get(1).tag, 0x29);
        Packet padded = Packet.parse(new byte[] {0x25, 0x01, 0x00, 0x77});
        eq("parse padding", padded.payload.length, 1);
        int[] live = RingClient.parseLiveHr(new byte[] {0x2f, 0x08, 0x28, 0x02, 0x00, 0x02, 0x00, 0x00, 0x59, 0x13});
        eq("live hr bpm", live[0], 70);
        eq("live hr ibi", live[1], 857);
        int[][] hrv = EventCodec.hrv(new byte[] {50, 40, 52, 44});
        eq("hrv hr", hrv[0][1], 52);
        eq("hrv rmssd", hrv[1][1], 44);
        double[] met = EventCodec.activityMet(new byte[] {0, 10, (byte) 0x81});
        check("met scale", Math.abs(met[0] - 1.0) < 1e-9 && Math.abs(met[1] - 13.0) < 1e-9);
        int[] ph = EventCodec.sleepPhases(new byte[] {0, (byte) 0x1b});
        eq("phases", Arrays.toString(ph), "[1, 2, 3, 4]");
        int[] bat = EventCodec.debugBattery(new byte[] {0x24, 95, 0x68, 0x10});
        eq("battery debug", bat[1], 4200);
        double[] temps = EventCodec.temps(new byte[] {(byte) 0x4c, 0x0d});
        check("temp", Math.abs(temps[0] - 34.04) < 1e-9);
    }

    /** One extended envelope packet (2f .. 43) holding 0x46 temperature events at these varints. */
    // the frame length is one byte, so the bundle body must stay at 252 bytes or less
    static Packet bundle(long... varints) {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        for (long v : varints) {
            java.io.ByteArrayOutputStream vb = new java.io.ByteArrayOutputStream();
            do {
                int x = (int) (v & 0x7f);
                v >>>= 7;
                vb.write(v != 0 ? x | 0x80 : x);
            } while (v != 0);
            b.write(0);
            b.write(0x46);
            b.write(vb.size() + 2);
            b.write(vb.toByteArray(), 0, vb.size());
            b.write(0x98);
            b.write(0x0e);
        }
        byte[] body = b.toByteArray();
        byte[] f = new byte[5 + body.length];
        f[0] = 0x2f;
        f[1] = (byte) (3 + body.length);
        f[2] = 0x43;
        f[3] = (byte) body.length;
        f[4] = (byte) (body.length >> 8);
        System.arraycopy(body, 0, f, 5, body.length);
        return Packet.parse(f);
    }

    static String bundleDs(ExtEnvelopeParser parser, Packet p) {
        StringBuilder sb = new StringBuilder();
        for (Packet e : parser.push(p)) sb.append(sb.length() > 0 ? " " : "").append(RingEvent.fromPacket(e).ds);
        return sb.toString();
    }

    static void bundles() throws Exception {
        // issue #31: every varint after the first is a delta, however large
        ExtEnvelopeParser ep = new ExtEnvelopeParser();
        eq("bundle: delta just under 27.8 h", bundleDs(ep, bundle(500_000_000L, 99_999_900L, 1000)), "5000000 5999999 6000009");
        eq("bundle: no long pause counted", ep.longPauses, 0);
        eq("bundle: delta of 27.8 h stays a delta", bundleDs(ep, bundle(500_000_000L, 100_000_000L, 1000)), "5000000 6000000 6000010");
        eq("bundle: long pause counted", ep.longPauses, 1);
        ep = new ExtEnvelopeParser();
        eq("bundle: delta of 55.6 h stays a delta", bundleDs(ep, bundle(500_000_000L, 200_000_000L, 1000)), "5000000 7000000 7000010");
        eq("bundle: one long pause", ep.longPauses, 1);
        // a pause longer than the time since the ring started (10 h, then 30 h) is still a pause
        ep = new ExtEnvelopeParser();
        eq("bundle: pause longer than uptime", bundleDs(ep, bundle(36_000_000L, 108_000_000L)), "360000 1440000");
        // each envelope starts with an absolute time, even a small one after a reboot
        eq("bundle: small absolute start after reboot", bundleDs(ep, bundle(200, 1000)), "2 12");
        // events in the same decisecond still move forward by one
        eq("bundle: same decisecond bumps", bundleDs(ep, bundle(500_000_000L, 1, 1)), "5000000 5000001 5000002");
        eq("bundle: count over several envelopes", ep.longPauses, 1);
        eq("bundle: longest pause", ep.longestPauseMs, 108_000_000L);

        // the batch carries the count, and the drain writes it to the log
        Packet summary = Packet.parse(Hex.decode("2f0a42010000000000000000"));
        HistoryBatch hb = HistoryBatch.decode(Arrays.asList(bundle(500_000_000L, 200_000_000L), bundle(1_000_000_000L, 150_000_000L, 1), summary));
        eq("batch: long pauses summed", hb.longPauses, 2);
        eq("batch: long pauses kept by validate", HistoryBatch.validate(hb, 0).longPauses, 2);
        eq("batch: longest pause", HistoryBatch.validate(hb, 0).longestPauseMs, 200_000_000L);
        eq("log: several pauses", RingClient.longPauseText(2, 200_000_000L),
                "history: 2 pauses of more than 27 hours between stored events, kept as real time (longest 55.6 h)");

        Mock m = new Mock();
        m.on("280100", "290100");
        m.on(Hex.encode(Protocol.extGetEvent(0, 4096, 0)), Hex.encode(bundle(500_000_000L, 200_000_000L).encode()), "2f0a42020000000000000000");
        m.on(Hex.encode(Protocol.extGetEvent(7000001L * 100, 4096, 0)), "2f0a42000000000000000000");
        RingClient c = new RingClient(m).quiet(5);
        final List<String> log = new ArrayList<String>();
        c.setLog(new RingClient.Log() {
            public void log(String msg) {
                log.add(msg);
            }
        });
        RingClient.DrainResult r = c.drain(0, new RingClient.BatchSink() {
            public boolean onBatch(List<RingEvent> events, long next, long left, int total) {
                return true;
            }
        });
        eq("drain: events after a long pause", r.eventsSynced, 2);
        eq("drain: cursor after the long pause", r.nextCursor, 7000001L);
        check("drain: long pause logged", log.contains("history: 1 pause of more than 27 hours between stored events, kept as real time (longest 55.6 h)"));
    }

    static void history() throws Exception {
        List<Packet> legacy = Arrays.asList(Packet.parse(Hex.decode("43086400000074657374")), Packet.parse(Hex.decode("1106000000000000")));
        HistoryBatch b = HistoryBatch.decode(legacy);
        eq("legacy events", b.events.size(), 1);
        eq("legacy ts", b.events.get(0).ds, 100L);
        List<Packet> ext = Arrays.asList(Packet.parse(Hex.decode("2f09430600aa430364bbcc")), Packet.parse(Hex.decode("2f0a42010000000000000000")));
        b = HistoryBatch.decode(ext);
        eq("ext events", b.events.size(), 1);
        eq("ext ts", b.events.get(0).ds, 1L);
        eq("ext body", Hex.encode(b.events.get(0).body), "bbcc");
        try {
            HistoryBatch.decode(Arrays.asList(Packet.parse(Hex.decode("2f0a420000000000000000ff"))));
            check("result code error", false);
        } catch (HistoryBatch.BatchException e) {
            eq("result code", e.resultCode, 0xff);
        }
        try {
            HistoryBatch.decode(Arrays.asList(Packet.parse(Hex.decode("43086400000074657374"))));
            check("unterminated", false);
        } catch (HistoryBatch.BatchException e) {
            check("unterminated", true);
        }
    }

    static void client() throws Exception {
        Mock m = new Mock();
        m.on("2f012b", "2f102c0e2d6a0a08c99b4365f458e6e97382");
        m.on("2f112da38a8772d3acb6db5c2b516dd56987c8", "2f022e00");
        RingClient c = new RingClient(m).quiet(5);
        eq("auth ok", c.authenticate(Hex.decode("4431967d8bacc2659743142b68391d9a")), 0);

        m = new Mock();
        m.on("0803000000", "091202000003040301000105000cffeeddccbbaa");
        c = new RingClient(m).quiet(5);
        RingClient.DeviceInfo info = c.firmware();
        eq("fw", info.firmware, "3.4.3");
        eq("mac", info.mac, "AA:BB:CC:DD:EE:FF");

        // extended drain, then an empty confirming pass
        m = new Mock();
        m.on("280100", "290100");
        m.on("2f0c410000000000000000000010", "2f09430600aa430364bbcc2f0a42010000000000000000");
        m.on("2f0c4100c8000000000000000010", "2f0a42000000000000000000");
        c = new RingClient(m).quiet(5);
        final List<RingEvent> got = new ArrayList<RingEvent>();
        RingClient.DrainResult r = c.drain(0, new RingClient.BatchSink() {
            public boolean onBatch(List<RingEvent> events, long next, long left, int total) {
                got.addAll(events);
                return true;
            }
        });
        eq("drain synced", r.eventsSynced, 1);
        eq("drain cursor", r.nextCursor, 2L);
        boolean noLegacy = true;
        for (String w : m.writes) if (w.startsWith("10")) noLegacy = false;
        check("no legacy ack", noLegacy);

        // legacy fallback and replayed tail
        m = new Mock();
        m.on("280100", "290100");
        m.on("2f0c410000000000000000000010", "2f020041");
        m.on("100900000000ffffffffff", "430801000000746573741106000000000000");
        m.on("2f0c4100c8000000000000000010", "2f020041");
        m.on("100902000000ffffffffff", "430801000000746573741106000000000000");
        c = new RingClient(m).quiet(5);
        r = c.drain(0, new RingClient.BatchSink() {
            public boolean onBatch(List<RingEvent> events, long next, long left, int total) {
                return true;
            }
        });
        eq("legacy synced", r.eventsSynced, 1);
        eq("legacy cursor", r.nextCursor, 2L);
    }

    static void analysis() {
        // A synthetic 8 hour night: HR dips early, HRV rises late, little motion.
        double start = 1_760_000_000;
        double end = start + 8 * 3600;
        TS hr = new TS(), hrv = new TS(), motion = new TS(), state = new TS(), temp = new TS(), spo2 = new TS();
        Random rnd = new Random(7);
        for (double t = start; t < end; t += 300) {
            double f = (t - start) / (end - start);
            hr.add(t, 62 - 10 * Math.sin(Math.PI * Math.min(1, f * 1.6)) + rnd.nextGaussian());
            hrv.add(t, 45 + 25 * f + 6 * Math.sin(f * 30) + rnd.nextGaussian() * 3);
        }
        for (double t = start; t < end; t += 60) {
            double f = (t - start) / (end - start);
            double mv = (f < 0.04 || f > 0.97) ? 10 : (rnd.nextDouble() < 0.03 ? 6 : 0);
            motion.add(t, mv);
            state.add(t, (f < 0.04 || f > 0.97) ? 0 : 1);
            temp.add(t, 35.2 + 0.2 * Math.sin(f * 6) + rnd.nextGaussian() * 0.05);
            spo2.add(t, 96 + rnd.nextGaussian());
        }
        NightAnalyzer.Input in = new NightAnalyzer.Input();
        in.start = start;
        in.end = end;
        in.hr5 = hr;
        in.hrv5 = hrv;
        in.motion = motion;
        in.sleepState = state;
        in.temp = temp;
        in.spo2 = spo2;
        Night n = NightAnalyzer.analyze(in);
        System.out.printf("  synthetic night: source=%s asleep=%.0f deep=%.0f rem=%.0f light=%.0f awake=%.0f eff=%.0f lat=%.0f lowHR=%.1f hrv=%.0f temp=%.2f spo2=%.1f%n",
            n.stageSource, n.asleepMin, n.deepMin, n.remMin, n.lightMin, n.awakeMin, n.efficiency, n.latencyMin, n.lowestHr, n.avgHrv, n.temp, n.spo2);
        eq("staged by signals", n.stageSource, "signals");
        check("asleep plausible", n.asleepMin > 400 && n.asleepMin < 480);
        check("deep found", n.deepMin > 20);
        check("rem found", n.remMin > 20);
        check("temp computed", !Double.isNaN(n.temp));
        Night.Score s = Scores.sleep(n, 0, 40);
        System.out.println("  sleep score " + s.value);
        check("sleep score range", s.value >= 60 && s.value <= 100);

        List<double[]> bed = new ArrayList<double[]>();
        bed.add(new double[] {start + 600, start + 3 * 3600});
        bed.add(new double[] {start + 3 * 3600 + 900, start + 7 * 3600});
        List<NightFinder.Period> ps = NightFinder.find(bed, new ArrayList<NightFinder.RingRun>(), state, motion);
        eq("finder merges", ps.size(), 1);
        check("finder extends", ps.get(0).end > start + 7.4 * 3600);

        Wellness.Radar radar = Wellness.radar(new double[] {0.9, 60, 30, 18}, new double[][] {
            {0.0, 0.1, -0.1, 0.05, 0.0, -0.05, 0.1, 0.0}, {50, 51, 49, 50, 52, 48, 50, 51}, {60, 62, 58, 61, 59, 63, 60, 57}, {14, 14.5, 13.8, 14.2, 14.1, 13.9, 14.3, 14}});
        eq("radar major", radar.decision, 2);
        double[] debt = Wellness.sleepDebt(new int[] {6 * 3600, 6 * 3600, 6 * 3600, 6 * 3600, 6 * 3600}, new int[] {8 * 3600, 8 * 3600, 8 * 3600, 8 * 3600, 8 * 3600});
        check("sleep debt", debt[0] > 0 && debt[1] == 1);
        eq("nightly temp short", Double.isNaN(NightAnalyzer.nightlyTemperature(new double[] {35, 35})), true);
    }

    /** Issue #44: the weekly parts of the activity score look at the worn days only. */
    static Night.Contributor part(Night.Score s, String key) {
        for (Night.Contributor c : s.contributors) if (c.key.equals(key)) return c;
        return null;
    }

    static Scores.ActivityInput activityIn(int days, double met, int train, double kcal) {
        Scores.ActivityInput in = new Scores.ActivityInput();
        in.inactiveMin = 7 * 60;
        in.longInactiveStreaks = 1;
        in.days7 = days;
        in.targetsMetFraction = met / days;
        in.trainingDays7 = train;
        in.trainingKcal7 = kcal;
        return in;
    }

    static void activityWeek() {
        // a full week: exactly the numbers and texts from before the change
        Scores.ActivityInput full = activityIn(7, 5, 2, 800);
        eq("activity: default is a full week", new Scores.ActivityInput().days7, 7);
        Night.Score w = Scores.activity(full);
        double t = Stats.curve(5 / 7.0, new double[][] {{0, 20}, {0.15, 35}, {0.43, 62}, {0.71, 86}, {1, 100}});
        double f = Stats.curve(2, new double[][] {{0, 35}, {1, 60}, {2, 82}, {3, 100}});
        double v = Stats.curve(800, new double[][] {{0, 20}, {300, 42}, {700, 66}, {1200, 86}, {2000, 100}});
        double a = Stats.curve(7, new double[][] {{5, 100}, {7, 92}, {9, 72}, {11, 45}, {13, 20}}), m = 90;
        eq("activity week: targets unchanged", Math.round(part(w, "targets").score), Math.round(t));
        eq("activity week: targets text", part(w, "targets").detail, "5 of 7 days");
        eq("activity week: frequency unchanged", Math.round(part(w, "frequency").score), Math.round(f));
        eq("activity week: frequency text", part(w, "frequency").detail, "2 training days");
        eq("activity week: volume unchanged", Math.round(part(w, "volume").score), Math.round(v));
        eq("activity week: volume text", part(w, "volume").detail, "800 kcal this week");
        long all = Math.round((Math.round(a) * 17 + m * 33 + Math.round(t) * 24 + Math.round(f) * 12 + Math.round(v) * 14) / 100.0);
        eq("activity week: score unchanged", (long) w.value, all);

        // four worn days: share of them, training scaled up to a week
        Night.Score four = Scores.activity(activityIn(4, 3, 2, 800));
        eq("activity 4 days: targets of the worn days", Math.round(part(four, "targets").score),
            Math.round(Stats.curve(0.75, new double[][] {{0, 20}, {0.15, 35}, {0.43, 62}, {0.71, 86}, {1, 100}})));
        eq("activity 4 days: targets text", part(four, "targets").detail, "3 of 4 days");
        eq("activity 4 days: frequency scaled to a week", Math.round(part(four, "frequency").score), 100L); // 3.5 a week
        eq("activity 4 days: frequency text", part(four, "frequency").detail, "2 training days in 4 days");
        eq("activity 4 days: volume scaled to a week", Math.round(part(four, "volume").score),
            Math.round(Stats.curve(1400, new double[][] {{0, 20}, {300, 42}, {700, 66}, {1200, 86}, {2000, 100}})));
        eq("activity 4 days: volume text", part(four, "volume").detail, "800 kcal in 4 days");
        check("activity 4 days: higher than the same days counted against 7", four.value > Scores.activity(activityIn(7, 3, 2, 800)).value);

        // fewer than 3 worn days: the weekly parts are left out, the daily ones carry the score
        for (int n = 1; n < Scores.MIN_WEEK_DAYS; n++) {
            Night.Score few = Scores.activity(activityIn(n, n, 1, 400));
            eq("activity " + n + " days: two daily parts only", few.contributors.size(), 2);
            eq("activity " + n + " days: score from the daily parts", (long) few.value, Math.round((Math.round(a) * 17 + m * 33) / 50.0));
        }
        eq("activity: one training day is singular", part(Scores.activity(activityIn(3, 2, 1, 400)), "frequency").detail, "1 training day in 3 days");
        eq("activity 3 days: weekly parts join", Scores.activity(activityIn(3, 2, 1, 400)).contributors.size(), 5);
        eq("activity: day count above 7 is a week", part(Scores.activity(activityIn(9, 9, 2, 800)), "frequency").detail, "2 training days");
    }

    /** Ring sleep state every 5 minutes from {@code from} to {@code to} (hours after midnight UTC), awake in {@code awake} (hours), no samples in {@code off}. */
    static TS ringState(double from, double to, double[] awake, double[] off) {
        TS st = new TS();
        double day = 1_760_000_000L - 1_760_000_000L % 86400;
        for (double h = from; h < to; h += 5 / 60.0) {
            if (off != null && h >= off[0] && h < off[1]) continue;
            boolean aw = awake != null && h >= awake[0] && h < awake[1];
            st.add(day + h * 3600, aw ? 0 : 1);
        }
        return st;
    }

    static List<NightFinder.Period> findIn(TS st, NightFinder.LocalClock clock) {
        TS support = new TS();
        for (int i = 0; i < st.size(); i++) support.add(st.t(i), 1);
        return NightFinder.find(new ArrayList<double[]>(), new ArrayList<NightFinder.RingRun>(), st, support, clock);
    }

    static double awakeMin(NightFinder.Period p) {
        double s = 0;
        for (double[] a : p.awake) s += a[1] - a[0];
        return s / 60;
    }

    /** Issue #42: a long wake up in the middle of the night joins the two pieces, a nap does not. */
    static void longWake() {
        NightFinder.LocalClock utc = new NightFinder.LocalClock() {
            @Override
            public int minuteOfDay(double unix) {
                return (int) (((long) unix % 86400) / 60);
            }
        };
        // night 23:00 to 07:00 (hours from midnight; -1 is 23:00 the evening before)
        List<NightFinder.Period> ps = findIn(ringState(-1, 7, new double[] {2.5, 3.75}, null), utc);
        eq("75 min wake up at 02:30 is one night", ps.size(), 1);
        check("75 min wake up returned as awake", ps.size() == 1 && Math.abs(awakeMin(ps.get(0)) - 75) <= 10);
        check("joined night keeps its edges", ps.size() == 1 && ps.get(0).end - ps.get(0).start <= 8 * 3600);
        ps = findIn(ringState(-1, 7, new double[] {2.5, 4.5}, null), utc);
        eq("120 min wake up is one night", ps.size(), 1);
        check("120 min wake up returned as awake", ps.size() == 1 && Math.abs(awakeMin(ps.get(0)) - 120) <= 10);
        eq("200 min wake up stays two sleeps", findIn(ringState(-1, 7, new double[] {2.5, 2.5 + 200 / 60.0}, null), utc).size(), 2);
        eq("without a clock the old rule splits it", findIn(ringState(-1, 7, new double[] {2.5, 3.75}, null), null).size(), 2);
        // sofa 19:00 to 21:00, awake 21:00 to 22:15, bed 22:15: the middle of the gap is 21:37
        eq("evening wake up keeps the sofa sleep apart", findIn(ringState(19, 30, new double[] {21, 22.25}, null), utc).size(), 2);
        // ring taken off 02:30 to 03:45: no sleep state in the gap, not a wake up
        eq("ring taken off is not joined", findIn(ringState(-1, 7, null, new double[] {2.5, 3.75}), utc).size(), 2);
        // a wake up ending 06:20 joins, one ending 06:50 does not
        eq("early morning wake up joins", findIn(ringState(-1, 8, new double[] {5, 6 + 20 / 60.0}, null), utc).size(), 1);
        eq("wake up past 06:30 does not join", findIn(ringState(-1, 9, new double[] {5.5, 6 + 50 / 60.0}, null), utc).size(), 2);
        // review of #42: sofa 20:30 to 22:30, awake to 00:30, bed: the sofa started before 21:00
        eq("sofa sleep from 20:30 stays apart", findIn(ringState(20.5, 31.5, new double[] {22.5, 24.5}, null), utc).size(), 2);
        // asleep 23:00 to 04:00, up 04:00 to 06:30, nap 06:30 to 08:00: the gap reaches 06:30
        eq("nap after getting up stays apart", findIn(ringState(-1, 8, new double[] {4, 6.5}, null), utc).size(), 2);
        // a bed at 21:30, asleep to 23:00, awake to 00:30 is one night
        eq("early bed with a long wake up joins", findIn(ringState(21.5, 31, new double[] {23, 24.5}, null), utc).size(), 1);
        // a staged ring piece 23:00 to 02:30 joined with an unstaged one 03:45 to 07:00: the ring's
        // codes keep their times, the gap is awake, the unstaged piece unknown
        {
            double day = 1_760_000_000L - 1_760_000_000L % 86400;
            double rs = day - 3600, re = day + 2.5 * 3600;
            int[] codes = new int[(int) ((re - rs) / 30)];
            for (int i = 0; i < codes.length; i++) codes[i] = rs + i * 30 < day ? 1 : 3; // deep before midnight, REM after
            List<NightFinder.RingRun> runs = new ArrayList<NightFinder.RingRun>();
            runs.add(new NightFinder.RingRun(rs, re, codes));
            TS st = ringState(-1, 7, new double[] {2.5, 3.75}, null);
            TS support = new TS();
            for (int i = 0; i < st.size(); i++) support.add(st.t(i), 1);
            List<NightFinder.Period> sp = NightFinder.find(new ArrayList<double[]>(), runs, st, support, utc);
            eq("staged and unstaged pieces join", sp.size(), 1);
            if (sp.size() == 1) {
                NightFinder.Period q = sp.get(0);
                int[] al = NightFinder.align(new NightFinder.RingRun(q.end - q.codes.length * 30.0, q.end, q.codes), q.start, q.end);
                int at2330 = al[(int) ((day - 1800 - q.start) / 30)], at0100 = al[(int) ((day + 3600 - q.start) / 30)];
                int at0300 = al[(int) ((day + 3 * 3600 - q.start) / 30)], at0500 = al[(int) ((day + 5 * 3600 - q.start) / 30)];
                check("stitched codes cover the whole night", Math.abs(q.codes.length * 30.0 - (q.end - q.start)) <= 30);
                check("ring codes keep their times", at2330 == 1 && at0100 == 3);
                check("gap is awake, unstaged piece unknown", at0300 == 4 && at0500 == 0);
            }
        }
        // a short doze inside the gap is not counted as awake
        List<double[]> asleep = new ArrayList<double[]>();
        asleep.add(new double[] {100, 200});
        List<double[]> parts = NightFinder.awakeParts(0, 300, asleep);
        check("awake parts leave sleep out", parts.size() == 2 && parts.get(0)[1] == 100 && parts.get(1)[0] == 200);
        // the analyser counts the ring's awake time even when heart rate and movement look calm
        NightAnalyzer.Input in = new NightAnalyzer.Input();
        double day = 1_760_000_000L - 1_760_000_000L % 86400;
        in.start = day - 3600;
        in.end = day + 7 * 3600;
        for (double t = in.start; t < in.end; t += 300) {
            in.hr5.add(t, 55);
            in.hrv5.add(t, 60);
        }
        for (double t = in.start; t < in.end; t += 60) in.motion.add(t, 0);
        Night calm = NightAnalyzer.analyze(in);
        in.ringAwake.add(new double[] {day + 2.5 * 3600, day + 3.75 * 3600});
        Night woke = NightAnalyzer.analyze(in);
        check("ring awake gap counts as awake", woke.awakeMin - calm.awakeMin >= 70 && woke.awakenings >= 1);
        check("ring awake gap lowers the score", Scores.sleep(woke, 0, 40).value < Scores.sleep(calm, 0, 40).value);
    }

    static void timeline() {
        long now = 1_760_000_000L;
        // boot A: ds 1,000,000..1,200,000 with a ring time_sync at 1,100,000
        // boot B (reboot): ds 1,000..50,000, no ring record, phone anchor appended after the drain
        // boot C: an old restart with no time record at all
        List<long[]> rows = new ArrayList<long[]>(); // id, epoch, ds, anchor, phone
        long id = 1;
        for (long ds = 1_000_000; ds <= 1_200_000; ds += 10_000) rows.add(new long[] {id++, 1, ds, ds == 1_100_000 ? now - 86400 : -1, 0});
        for (long ds = 1_000; ds <= 50_000; ds += 1_000) rows.add(new long[] {id++, 1, ds, -1, 0});
        rows.add(new long[] {id++, 1, 50_000, now, 1}); // phone anchor for the newest event
        for (long ds = 500; ds <= 900; ds += 100) rows.add(new long[] {id++, 2, ds, -1, 0}); // new sync epoch, undated
        int n = rows.size();
        long[] ids = new long[n], ep = new long[n], ds = new long[n], an = new long[n];
        boolean[] ph = new boolean[n];
        for (int i = 0; i < n; i++) {
            long[] r = rows.get(i);
            ids[i] = r[0]; ep[i] = r[1]; ds[i] = r[2]; an[i] = r[3]; ph[i] = r[4] == 1;
        }
        List<TimeLine.Segment> segs = TimeLine.build(ids, ep, ds, an, ph, now);
        eq("segments", segs.size(), 3);
        eq("boot A anchors", segs.get(0).anchors.size(), 1);
        eq("boot B gets phone anchor", segs.get(1).anchors.size(), 1);
        eq("boot C undated", segs.get(2).anchors.size(), 0);
        check("boot A dated", Math.abs(TimeLine.unixAt(segs.get(0), 1_200_000) - (now - 86400 + 10_000)) < 1e-6);
        check("boot B dated", Math.abs(TimeLine.unixAt(segs.get(1), 1_000) - (now - 4900)) < 1e-6);
        check("boot C NaN", Double.isNaN(TimeLine.unixAt(segs.get(2), 600)));
        // a future or ancient anchor is ignored
        boolean[] noPhone = new boolean[1];
        List<TimeLine.Segment> bad = TimeLine.build(new long[] {1}, new long[] {1}, new long[] {5}, new long[] {now + 86400}, noPhone, now);
        eq("future anchor ignored", bad.get(0).anchors.size(), 0);
        byte[] body = TimeLine.phoneAnchorBody(now);
        check("phone body", EventCodec.isPhoneAnchor(body) && EventCodec.anchorUnix(EventCodec.TIME_SYNC, body) == now);
    }

    static void live() {
        // 2f 08 28 02 01 01 0000 5913 -> feature 2, status measuring, ibi 857 valid
        RingClient.LiveIndication li = RingClient.parseLive(Packet.parse(new byte[] {0x2f, 0x08, 0x28, 0x02, 0x01, 0x01, 0x00, 0x00, 0x59, 0x13}));
        eq("live bpm", li.bpm, 70);
        eq("live status", li.status, 1);
        RingClient.LiveIndication searching = RingClient.parseLive(Packet.parse(new byte[] {0x2f, 0x04, 0x28, 0x02, 0x02, 0x01}));
        eq("live searching", searching.bpm, -1);
        eq("live searching status", RingClient.statusText(searching.status), "searching for your pulse");
        // two packets in one notification
        List<Packet> two = Packet.parseMany(Hex.decode("2f0828020101000059132f082802010100005013"));
        eq("concatenated live", RingClient.parseLive(two.get(1)).ibi, 0x350);
    }

    static void motion() {
        // open_oura's captured ACM layout: 33 0c 32 01 | 1,2,3 | 4,5,6
        List<int[]> f = Tilt.parseFrame(new byte[] {0x33, 0x0c, 0x32, 0x01, 1, 0, 2, 0, 3, 0, 4, 0, 5, 0, 6, 0});
        eq("acm samples", f.size(), 2);
        eq("acm second", Arrays.toString(f.get(1)), "[4, 5, 6]");
        Tilt t = new Tilt();
        t.alpha = 1;
        t.feed(0, 1000, 0); // neutral: gravity along y
        t.startCalibration();
        t.calibrateSample();
        t.finishCalibration();
        double[] s0 = t.stick();
        check("neutral is centred", Math.abs(s0[0]) < 1e-9 && Math.abs(s0[1]) < 1e-9);
        // tilt 20 degrees about z: gravity gains an x component
        t.feed((int) (1000 * Math.sin(Math.toRadians(20))), (int) (1000 * Math.cos(Math.toRadians(20))), 0);
        double[] s1 = t.stick();
        check("tilt moves one axis", Math.abs(Math.abs(s1[0]) + Math.abs(s1[1]) - (20 - 4) / 25.0) < 0.02);
        t.feed(0, 1000, 0);
        t.feed((int) (1000 * Math.sin(Math.toRadians(60))), (int) (1000 * Math.cos(Math.toRadians(60))), 0);
        double[] s2 = t.stick();
        check("full deflection clamps", Math.abs(s2[0]) == 1 || Math.abs(s2[1]) == 1);
        app.openring.core.analysis.LiveHrv h = new app.openring.core.analysis.LiveHrv(30);
        int[] ib = {800, 820, 790, 810, 805, 830, 795, 815, 800, 1600, 810, 790};
        for (int x : ib) h.add(x);
        double r = h.rmssd();
        check("live rmssd ignores the doubled beat", r > 10 && r < 30);
    }
    static void dialMath() {
        // issue #46: the screen time clock places moments by their clock time
        java.time.ZoneId z = java.time.ZoneId.of("Europe/Zurich");
        for (String day : new String[] {"2026-03-29", "2026-10-25", "2026-10-14"}) {
            java.time.LocalDate d = java.time.LocalDate.parse(day);
            double from = d.atStartOfDay(z).toEpochSecond(), to = d.plusDays(1).atStartOfDay(z).toEpochSecond();
            check("dial " + day + ": 03:00, 06:00 and 12:00 at their ticks", DialMath.fraction(zurich(day + "T03:00:00"), from, to, z) == 0.125
                    && DialMath.fraction(zurich(day + "T06:00:00"), from, to, z) == 0.25 && DialMath.fraction(zurich(day + "T12:00:00"), from, to, z) == 0.5);
            check("dial " + day + ": angle of 06:00 is three o'clock", DialMath.angle(zurich(day + "T06:00:00"), from, to, z) == 0);
            check("dial " + day + ": midnight at both ends", DialMath.fraction(from, from, to, z) == 0 && DialMath.fraction(to, from, to, z) == 1
                    && DialMath.fraction(from - 100, from, to, z) == 0);
            // touch and back: every 5 minutes of the clock maps back to itself (except the skipped hour)
            int bad = 0;
            for (int k = 0; k < 288; k++) {
                double f = k / 288.0;
                double[] at = DialMath.instants(f, d, z);
                boolean skipped = day.equals("2026-03-29") && k >= 24 && k < 36;
                for (double x : at) if (!skipped && Math.abs(DialMath.fraction(x, from, to, z) - f) > 1e-9) bad++;
            }
            check("dial " + day + ": touch maps back to the same clock time", bad == 0);
        }
        java.time.LocalDate back = java.time.LocalDate.parse("2026-10-25"), fwd = java.time.LocalDate.parse("2026-03-29");
        double bFrom = back.atStartOfDay(z).toEpochSecond(), bTo = back.plusDays(1).atStartOfDay(z).toEpochSecond();
        double fFrom = fwd.atStartOfDay(z).toEpochSecond(), fTo = fwd.plusDays(1).atStartOfDay(z).toEpochSecond();
        check("25 and 23 hour days", bTo - bFrom == 25 * 3600 && fTo - fFrom == 23 * 3600);
        double first0215 = java.time.Instant.parse("2026-10-25T00:15:00Z").getEpochSecond(), second0215 = first0215 + 3600;
        List<double[]> twice = new ArrayList<double[]>();
        twice.add(new double[] {first0215, first0215 + 150});
        twice.add(new double[] {second0215, second0215 + 300});
        double[] fb = DialMath.fill(twice, bFrom, bTo, z, 288);
        int lit = 0;
        for (double v : fb) if (v > 0) lit++;
        check("clocks back: both 02:15 uses on the 02:15 line, the fuller wins", fb[27] == 1 && lit == 1);
        List<double[]> spring = new ArrayList<double[]>();
        spring.add(new double[] {fFrom, fTo});
        double[] ff = DialMath.fill(spring, fFrom, fTo, z, 288);
        boolean emptyHour = true, restFull = true;
        for (int k = 0; k < 288; k++) {
            if (k >= 24 && k < 36) emptyHour &= ff[k] == 0;
            else restFull &= ff[k] == 1;
        }
        check("clocks forward: 02:00 to 03:00 stays empty, the rest is filled", emptyHour && restFull);
        List<double[]> at0310 = new ArrayList<double[]>();
        at0310.add(new double[] {zurich("2026-03-29T03:10:00"), zurich("2026-03-29T03:15:00")});
        double[] f3 = DialMath.fill(at0310, fFrom, fTo, z, 288);
        check("clocks forward: a use at 03:10 is on step 38", f3[38] == 1 && f3[37] == 0 && f3[39] == 0);
        double[] rows = DialMath.fill(at0310, fFrom, fTo, z, 96);
        check("day rows: 15 minute clock steps", rows[12] == 1.0 / 3);
        double[] two = DialMath.instants(2.5 / 24, back, z);
        check("touching 02:30 on the long day gives both moments", two.length == 2 && two[1] - two[0] == 3600
                && two[0] == java.time.Instant.parse("2026-10-25T00:30:00Z").getEpochSecond());
        double[] gap = DialMath.instants(2.5 / 24, fwd, z);
        check("touching the skipped hour gives the switch", gap.length == 1 && gap[0] == java.time.Instant.parse("2026-03-29T01:00:00Z").getEpochSecond());
        check("touching the end of the day gives midnight", DialMath.instants(1, back, z)[0] == bTo && DialMath.instants(0, back, z)[0] == bFrom);
        double[] arcB = DialMath.changeArc(ClockChange.find(z, bFrom, bTo)), arcF = DialMath.changeArc(ClockChange.find(z, fFrom, fTo));
        check("orange arc over 02:00 to 03:00 on both days", arcB[0] == 2 / 24.0 && arcB[1] == 1 / 24.0 && arcF[0] == 2 / 24.0 && arcF[1] == 1 / 24.0);
        check("no arc on a normal day", DialMath.changeArc(ClockChange.find(z, zurich("2026-10-14T00:00:00"), zurich("2026-10-15T00:00:00"))) == null);
        eq("dial text back", ClockChange.dialText(ClockChange.find(z, bFrom, bTo)), "The clocks went back one hour on this day (03:00 became 02:00). "
                + "The hour from 02:00 to 03:00 happened twice, phone use in both shows on the same part of the clock, marked in orange.");
        eq("dial text forward", ClockChange.dialText(ClockChange.find(z, fFrom, fTo)), "The clocks went forward one hour on this day (02:00 became 03:00), "
                + "so the part of the clock from 02:00 to 03:00, marked in orange, stays empty.");
        check("no dial text without a change", ClockChange.dialText(null) == null);
        // issue #97: a time in the repeated hour says which pass it is in
        eq("repeat note: 02:22 summer time is the first time", ClockChange.repeatNote(z, java.time.Instant.parse("2026-10-25T00:22:00Z").getEpochSecond()), " (first time)");
        eq("repeat note: 02:22 winter time is the second time", ClockChange.repeatNote(z, java.time.Instant.parse("2026-10-25T01:22:00Z").getEpochSecond() + 0.7), " (second time)");
        eq("repeat note: 01:59 has none", ClockChange.repeatNote(z, zurich("2026-10-25T01:59:00")), "");
        eq("repeat note: 03:00 has none", ClockChange.repeatNote(z, java.time.Instant.parse("2026-10-25T02:00:00Z").getEpochSecond()), "");
        eq("repeat note: last second of the second pass", ClockChange.repeatNote(z, java.time.Instant.parse("2026-10-25T01:59:59Z").getEpochSecond()), " (second time)");
        eq("repeat note: none on the spring day and a normal day", ClockChange.repeatNote(z, zurich("2026-03-29T03:30:00"))
                + ClockChange.repeatNote(z, zurich("2026-10-14T02:22:00")), "");
        check("repeat note: none without a zone or time", ClockChange.repeatNote(null, bFrom).isEmpty() && ClockChange.repeatNote(z, Double.NaN).isEmpty());
        // the sleep stages readout (review of #104): note on the touched time, on an end only when its pass differs
        double s1 = java.time.Instant.parse("2026-10-25T00:00:00Z").getEpochSecond();
        eq("stage tip: normal night unchanged", ClockChange.stageTip(z, zurich("2026-10-14T02:22:00"), "Deep", zurich("2026-10-14T02:15:00"),
                zurich("2026-10-14T02:40:00")), "02:22  Deep, 02:15 to 02:40 (25 min)");
        eq("stage tip: inside the second pass the touched time says it once", ClockChange.stageTip(z, s1 + 3600 + 22 * 60, "Deep", s1 + 3600 + 15 * 60,
                s1 + 3600 + 40 * 60), "02:22 (second time)  Deep, 02:15 to 02:40 (25 min)");
        eq("stage tip: a stretch across the change marks the other pass", ClockChange.stageTip(z, s1 + 50 * 60, "Light", s1 + 40 * 60, s1 + 65 * 60),
                "02:50 (first time)  Light, 02:40 to 02:05 (second time) (25 min)");
        eq("stage tip: touched after the hour, start in it", ClockChange.stageTip(z, s1 + 2 * 3600 + 600, "REM", s1 + 3600 + 50 * 60, s1 + 2 * 3600 + 1200),
                "03:10  REM, 02:50 (second time) to 03:20 (30 min)");
        eq("repeat text back", ClockChange.repeatText(ClockChange.find(z, bFrom, bTo)), "The clocks went back one hour on this day (03:00 became 02:00), "
                + "so 02:00 to 03:00 happened twice. Times in that hour show (first time) or (second time).");
        check("no repeat text going forward or without a change", ClockChange.repeatText(ClockChange.find(z, fFrom, fTo)) == null && ClockChange.repeatText(null) == null);
        java.time.ZoneId lh = java.time.ZoneId.of("Australia/Lord_Howe");
        java.time.LocalDate lhd = java.time.LocalDate.parse("2026-04-05");
        ClockChange.Change half = ClockChange.find(lh, lhd.atStartOfDay(lh).toEpochSecond(), lhd.plusDays(1).atStartOfDay(lh).toEpochSecond());
        check("30 minute change: half an hour arc and text", DialMath.changeArc(half)[1] == 30 / 1440.0
                && ClockChange.dialText(half).startsWith("The clocks went back 30 minutes on this day"));
        // a night inside the repeated hour, 02:40 summer time to 02:20 winter time, keeps its 40 minutes
        List<double[]> inside = new ArrayList<double[]>();
        inside.add(new double[] {java.time.Instant.parse("2026-10-25T00:40:00Z").getEpochSecond(), java.time.Instant.parse("2026-10-25T01:20:00Z").getEpochSecond()});
        double[] fi = DialMath.fill(inside, bFrom, bTo, z, 288);
        int on = 0;
        for (double v : fi) if (v > 0) on++;
        check("a night inside the repeated hour keeps its width", on == 8 && fi[24] == 1 && fi[27] == 1 && fi[32] == 1 && fi[35] == 1 && fi[28] == 0);
        check("empty day fills nothing", DialMath.fill(twice, bFrom, bFrom, z, 288)[0] == 0);
    }

    static double zurich(String local) {
        return java.time.LocalDateTime.parse(local).atZone(java.time.ZoneId.of("Europe/Zurich")).toEpochSecond();
    }

    static void clockChange() {
        // issue #22: daylight saving inside a night
        java.time.ZoneId z = java.time.ZoneId.of("Europe/Zurich");
        ClockChange.Change back = ClockChange.find(z, zurich("2026-10-24T22:30:00"), zurich("2026-10-25T07:00:00"));
        check("clocks back found", back != null);
        eq("clocks back at 01:00 UTC", (long) back.at, java.time.Instant.parse("2026-10-25T01:00:00Z").getEpochSecond());
        eq("clocks back is minus 60", back.minutes, -60);
        eq("clocks back local times", back.from + " to " + back.to, "03:00 to 02:00");
        ClockChange.Change fwd = ClockChange.find(z, zurich("2026-03-28T23:00:00"), zurich("2026-03-29T07:00:00"));
        check("clocks forward found", fwd != null);
        eq("clocks forward at 01:00 UTC", (long) fwd.at, java.time.Instant.parse("2026-03-29T01:00:00Z").getEpochSecond());
        eq("clocks forward is plus 60", fwd.minutes, 60);
        eq("clocks forward local times", fwd.from + " to " + fwd.to, "02:00 to 03:00");
        check("normal night has no change", ClockChange.find(z, zurich("2026-10-20T22:30:00"), zurich("2026-10-21T07:00:00")) == null);
        check("UTC has no change", ClockChange.find(java.time.ZoneOffset.UTC, 1790000000, 1790030000) == null);
        double sw = java.time.Instant.parse("2026-10-25T01:00:00Z").getEpochSecond();
        check("night ending at the switch has none", ClockChange.find(z, sw - 8 * 3600, sw) == null);
        check("night starting at the switch has it", ClockChange.find(z, sw, sw + 3600) != null);
        check("bad window has none", ClockChange.find(z, sw, sw) == null && ClockChange.find(null, 0, 1) == null
                && ClockChange.find(z, Double.NaN, sw) == null);
        java.time.ZoneId lh = java.time.ZoneId.of("Australia/Lord_Howe");
        ClockChange.Change half = ClockChange.find(lh, java.time.LocalDateTime.parse("2026-04-04T22:00:00").atZone(lh).toEpochSecond(),
                java.time.LocalDateTime.parse("2026-04-05T07:00:00").atZone(lh).toEpochSecond());
        eq("Lord Howe goes back 30 minutes", half == null ? 0 : half.minutes, -30);
        eq("text back", ClockChange.text(-60, "03:00", "02:00"), "The clocks went back one hour that night (03:00 became 02:00). "
                + "Sleep times count the real hours, so you had one hour more in bed than the clock shows.");
        eq("text forward", ClockChange.text(60, "02:00", "03:00"), "The clocks went forward one hour that night (02:00 became 03:00). "
                + "Sleep times count the real hours, so the night was one hour shorter than the clock shows.");
        check("text 30 minutes", ClockChange.text(-30, "02:00", "01:30").startsWith("The clocks went back 30 minutes that night (02:00 became 01:30)"));
        check("text two hours", ClockChange.text(120, "02:00", "04:00").contains("forward 2 hours"));
        check("text without stored times", ClockChange.text(-60, "", null).startsWith("The clocks went back one hour that night. Sleep"));
        travel();
        combine();
        training();
        weeklyReview();
        tellHealthbase();
        trail();
        receipts();
        starsByDay();
        foodDay();
        northStar();
        naps();
        caffeineFromMac();
        food();
        warmupTicks();
        workoutEdits();
        settingsScreen();
        trainingTimes();
        screens();
        watchApp();
        mornings();
        sameMeal();
        bedtime();
        sleepSounds();
        sharedSettings();
        stress();
        bodyWeight();
        bloodPressure();
    }

    static java.util.Map<String, Integer> best(Object... v) {
        java.util.Map<String, Integer> m = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < v.length; i += 2) m.put((String) v[i], (Integer) v[i + 1]);
        return m;
    }

    static String target(String id, int sets, int lo, int hi, int[] last, double kg) {
        Training.Target t = Training.targets(Training.exercise(id), sets, lo, hi, last == null ? null : new Training.Entry(0, "a", id, last, kg, false), false);
        return Training.join(t.sets, " ") + " with " + Training.kg(t.kg) + (t.ready ? " ready" : "");
    }

    static void training() {
        java.time.ZoneId z = java.time.ZoneId.of("Australia/Perth");
        java.time.LocalDate mon = java.time.LocalDate.parse("2026-12-21");
        long t = mon.atTime(18, 0).atZone(z).toEpochSecond();
        for (Training.Exercise x : Training.all()) {
            check("exercise complete: " + x.name, (x.video.isEmpty() || x.video.length() == 11) && x.by.isEmpty() == x.video.isEmpty() && (x.cues.length == 3 || x.cues.length == 0) && x.photos >= 1 && x.photos <= 2);
            for (String part : x.figure.split(";")) {
                String[] n = part.split(" ");
                boolean head = n[0].equals("h") || n[0].equals("j");
                check("figure of " + x.id + ": " + part, "eghjp".contains(n[0]) && n.length % 2 == 1 && (head ? n.length == 3 : n.length >= 5));
                for (int i = 1; i < n.length; i++) Float.parseFloat(n[i]);
            }
        }
        for (String[] s : Training.sessions()) for (String[] it : Training.items(s[0])) {
            check("session " + s[0] + " knows " + it[0], it[0].equals("skill") || Training.exercise(it[0]) != null);
        }
        eq("sets", Training.join(Training.parseSets(" 8,8  7 "), " "), "8 8 7");
        for (String bad : new String[] {"", "abc", "0", "-3", "601", "1 1 1 1 1 1 1 1 1 1 1 1 1", null}) check("bad sets: " + bad, Training.parseSets(bad) == null);
        check("weight", Training.parseKg("") == 0 && Training.parseKg("7,5") == 7.5 && Double.isNaN(Training.parseKg("-1")) && Double.isNaN(Training.parseKg("x")));

        Training.Goal pl = Training.goal("planche"), hs = Training.goal("handstand"), both = Training.goal("hs2planche");
        check("five goals, the first for an unknown id", Training.goals().size() == 5 && Training.goal("?") == pl);
        for (Training.Goal g : Training.goals()) {
            int sum = 0;
            for (Training.Step s : g.steps) sum += s.weight;
            check("steps of " + g.name + " add up", sum == 100 && g.photo != null);
        }
        List<Training.Block> warm = Training.warmupBlocks("a");
        check("warm-up: hangs first, drills done together share a row", warm.size() == 4 && warm.get(0).drills.get(0).id.equals("u-hang") && warm.get(1).drills.size() == 3 && warm.get(2).drills.size() == 5);
        eq("warm-up: a group has its own name, a single drill keeps its own", warm.get(2).name() + ", " + Training.warmupBlocks("b").get(0).name(), "Wrists on the floor, Relaxed hang");
        eq("warm-up: bar, then mat", warm.get(0).area() + ", " + warm.get(1).area(), "Pull-up bar, Yoga mat");
        for (String[] s : Training.sessions()) {
            java.util.Set<String> seen = new java.util.HashSet<String>();
            String at = "";
            for (String[] it : Training.items(s[0])) {
                String here = it[0].equals("skill") ? Training.skillArea(s[0]) : Training.area(s[0], Training.exercise(it[0]));
                check("session " + s[0] + " visits " + here + " once", here.equals(at) ? here.length() > 0 : seen.add(here));
                at = here;
            }
        }
        check("nothing logged: first step", Training.currentStep(pl, best()) == 0 && Training.progress(pl, best()) == 0);
        check("target reached: next step", Training.currentStep(pl, best("lean", 30)) == 1 && Training.currentStep(pl, best("lean", 29)) == 0);
        check("a harder step finishes the easier ones", Training.currentStep(pl, best("tuck", 15)) == 3);
        check("half of a step counts", Training.progress(pl, best("tuck", 15, "advtuck", 6)) == 32.5 && Training.progress(pl, best("lean", 15)) == 1 && Training.progress(pl, best("straddle", 5)) == 100);
        check("a planche is no handstand", Training.currentStep(both, best("advtuck", 12)) == 0 && Training.stepsDone(both, best("advtuck", 12))[3]);
        check("lowering to the straddle finishes both", Training.currentStep(both, best("negstraddle", 3)) == both.steps.length);
        check("one exercise with several targets", Training.currentStep(hs, best("handstand", 12)) == 3);
        // the same numbers as Healthbase's test_training.py
        eq("first practice", Training.join(Training.skillSets(pl.steps[2], 0, null, false), " "), "8 8 8 8 8 8");
        check("practice grows to the target", Training.skillSets(pl.steps[2], 10, new int[] {9, 9, 9}, false)[0] == 10
                && Training.skillSets(pl.steps[2], 15, new int[] {15, 15, 15}, false)[0] == 15);
        check("easy week halves the sets", Training.skillSets(pl.steps[2], 10, new int[] {6, 6}, true).length == 3);
        eq("lowering starts with one rep", Training.join(Training.skillSets(both.steps[2], 0, null, false), " "), "1 1 1 1");
        eq("targets: first time", target("dip", 4, 6, 12, null, 0), "6 6 6 6 with 0");
        eq("targets: the weakest sets grow", target("dip", 4, 6, 12, new int[] {8, 8, 7, 7}, 10), "8 8 8 8 with 10");
        eq("targets: more weight", target("dip", 4, 6, 12, new int[] {12, 12, 12, 12}, 10), "6 6 6 6 with 12.5");
        eq("targets: too few sets for more weight", target("dip", 4, 6, 12, new int[] {12, 12}, 0), "12 12 12 12 with 0");
        eq("targets: harder version", target("row", 3, 8, 12, new int[] {12, 12, 12}, 0), "12 12 12 with 0 ready");
        eq("targets: long holds grow by 5 s", target("plank", 3, 30, 60, new int[] {30, 30, 30}, 0), "35 35 35 with 0");

        List<Training.Entry> tick = new ArrayList<Training.Entry>();
        Training.add(tick, t, "a", "plank", new int[] {60}, 0, z);
        Training.add(tick, t + 2400, "a", "dip", new int[] {8, 8}, 0, z);
        Training.add(tick, t + 2460, "a", "dip", new int[] {9, 8}, 0, z);
        check("ticked one by one is one workout", tick.size() == 2 && tick.get(1).at == t && tick.get(1).best() == 9);
        eq("the session stays for the day", Training.recommend(tick, mon, pl, false, null, 0, z).session, "a");
        Training.Sum sum = Training.sum(tick, mon.withDayOfMonth(1), mon.withDayOfMonth(1).plusMonths(1), z);
        check("month totals", sum.days == 1 && sum.sets == 3 && sum.hold == 60 && sum.reps == 17);
        check("undo one exercise", Training.remove(tick, "a", "dip", mon, z) && !Training.remove(tick, "a", "dip", mon, z) && tick.size() == 1);
        Training.add(tick, t, "a", "lean", new int[] {31}, 0, z);
        check("a step ticked today stays today", Training.today(pl, tick, "a", mon, z) == pl.steps[0] && Training.today(pl, tick, "b", mon.plusDays(2), z) == pl.steps[1]);

        List<Training.Entry> log = new ArrayList<Training.Entry>();
        log.add(new Training.Entry(t, "a", "dip", new int[] {8, 7}, 7.5, false));
        log.add(new Training.Entry(t, "a", "lean", new int[] {20, 22}, 0, false));
        log.add(new Training.Entry(t + 86400, "b", "squat", new int[] {8}, 60, true));
        check("sixth week is easy", !Training.easyWeek(log, mon, z) && Training.easyWeek(log, mon.plusWeeks(5), z) && !Training.easyWeek(log, mon.plusWeeks(6), z));
        check("days per week", Training.daysPerWeek(log, mon.plusDays(8), z, 3)[1] == 2 && Training.daysPerWeek(log, mon.plusDays(8), z, 3)[2] == 0);
        check("best hold", Training.best(Training.bests(log, Long.MAX_VALUE), "lean") == 22 && Training.best(Training.bests(log, t), "lean") == 0);
        String csv = Training.toCsv(log, z);
        eq("csv leaves the Mac's rows out", csv, "ts,session,exercise,sets,kg\n2026-12-21T18:00:00,a,dip,8 7,7.5\n2026-12-21T18:00:00,a,lean,20 22,0\n");
        List<Training.Entry> back = Training.fromCsv(csv + "broken\n2026-99-01T00:00:00,a,dip,8,0\n2026-12-21T18:00:00,a,nope,8,0\n", z, false);
        check("csv read back without the damaged rows", back.size() == 2 && back.get(0).at == t && back.get(0).kg == 7.5 && back.get(1).best() == 22);
        ownWeights(z, mon, t);
        versions(z, mon, t);
        check("the Mac's CSV with 60.0 kg", Training.fromCsv("ts,session,exercise,sets,kg\n2026-12-22T18:00:00,b,squat,8 6,60.0\n", z, true).get(0).text().equals("8, 6 with 60 kg"));
    }

    /** The same examples as Healthbase's test_every_set_has_its_own_weight. */
    private static void ownWeights(java.time.ZoneId z, java.time.LocalDate mon, long t) {
        Training.Entry e = new Training.Entry(t, "b", "squat", new int[] {8, 8, 6}, 0, new double[] {50, 50, 55}, false);
        check("the heaviest set stands for the exercise", e.kg == 55 && e.kgAt(0) == 50 && e.kgAt(2) == 55 && e.top() == 2);
        eq("every set with its weight", e.text(), "8 x 50, 8 x 50, 6 x 55 kg");
        eq("one weight for all reads as before", new Training.Entry(t, "b", "squat", new int[] {8, 6}, 0, new double[] {50, 50}, false).text(), "8, 6 with 50 kg");
        String csv = Training.toCsv(java.util.Collections.singletonList(e), z);
        eq("stored in the sets", csv, "ts,session,exercise,sets,kg\n2026-12-21T18:00:00,b,squat,8@50 8@50 6,55\n");
        Training.Entry back = Training.fromCsv(csv, z, false).get(0);
        check("read back", back.text().equals(e.text()) && back.kg == 55);
        for (String bad : new String[] {"8@", "8@x", "@50", "8@501", "8@-1"}) check("bad weight: " + bad, Training.parseSets(bad) == null);
        Training.Target n = Training.targets(Training.exercise("squat"), 3, 6, 10, e, false);
        check("next time the weights stay with their sets", Training.join(n.sets, " ").equals("8 8 7") && n.kgAt(0) == 50 && n.kgAt(2) == 55);
        Training.Entry full = new Training.Entry(t, "b", "squat", new int[] {10, 10, 10}, 0, new double[] {50, 50, 55}, false);
        n = Training.targets(Training.exercise("squat"), 3, 6, 10, full, false);
        check("at the top every weight goes up", Training.join(n.sets, " ").equals("6 6 6") && n.kgAt(0) == 52.5 && n.kgAt(2) == 57.5);
        n = Training.targets(Training.exercise("squat"), 3, 6, 10, full, false, -1);
        check("a lighter week takes a tenth off each", n.kgAt(0) == 45 && n.kgAt(2) == 47.5);
        double[] w = Training.weigh(e, 4, 60);
        check("a set from the watch adds its own weight", w[0] == 50 && w[2] == 55 && w[3] == 60 && Training.weigh(e, 1, 60)[0] == 50 && Training.weigh(null, 1, 40)[0] == 40);
        app.openring.core.training.WorkoutEdits ed = new app.openring.core.training.WorkoutEdits();
        ed.put(e, new int[] {8, 6}, 60, new double[] {50, 60}, 5, 0, z);
        check("a change for the Mac keeps the weights", ed.toCsv().contains("b,squat,8@50 6,60,5\n") && app.openring.core.training.WorkoutEdits.parse(ed.toCsv()).edits.get(0).kgs[0] == 50);
    }

    /** The same examples as Healthbase's test_easier_and_harder_versions. */
    private static void versions(java.time.ZoneId z, java.time.LocalDate mon, long t) {
        for (Training.Exercise x : Training.all()) {
            List<Training.Exercise> l = Training.ladder(x.id);
            if (l != null) {
                check("versions of " + x.name, l.contains(x) && l.size() > 1);
                for (Training.Exercise o : l) check("counted alike: " + o.name, o != null && o.hold == x.hold && o.min == x.min);
            }
        }
        List<Training.Entry> log = new ArrayList<Training.Entry>();
        java.util.Map<String, String> picks = new java.util.HashMap<String, String>();
        eq("the plan's own", String.join(" ", Training.rows(log, "b", picks, z)), "skill pike pseudo hollow squat chinup");
        picks.put("b.pike", "pikebox 2026-12-21");
        eq("a picked version", Training.rows(log, "b", picks, z)[1], "pikebox");
        picks.put("b.pike", "dip 2026-12-21");
        eq("not one of another movement", Training.rows(log, "b", picks, z)[1], "pike");
        picks.put("b.pike", "pikebox 2026-12-21");
        log.add(new Training.Entry(t + 2 * 86400, "b", "pikeeasy", new int[] {8}, 0, false));
        eq("what was done later counts more", Training.rows(log, "b", picks, z)[1], "pikeeasy");
        eq("other workouts keep theirs", Training.rows(log, "away", picks, z)[2], "pike");
        List<Training.Entry> row = new ArrayList<Training.Entry>();
        row.add(new Training.Entry(t, "ra", "ringrow", new int[] {8}, 0, false));
        String[] ra = Training.rows(row, "ra", null, z);
        check("one logged exercise fills one row", ra[1].equals("ringrow") && ra[2].equals("archerrow"));
        for (Training.Exercise x : Training.versions("ra", 1, ra)) check("the other row's exercise is no choice", !x.id.equals("archerrow"));
        java.util.Set<String> did = new java.util.HashSet<String>(java.util.Arrays.asList("ringrow"));
        check("an easier version finishes its row once", Training.doneItems("ra", Training.goal("ringmu"), did) == 1 && Training.doneItems("b", Training.goal("planche"), new java.util.HashSet<String>(java.util.Arrays.asList("pikebox"))) == 1);
        check("rings or not", Training.rings("ra", ra) && Training.rings("a", Training.rows(log, "a", null, z)) && !Training.rings("b", Training.rows(log, "b", null, z)));
        picks.put("a.row", "barrow 2026-12-21");
        check("without rings once the row is done on a bar", !Training.rings("a", Training.rows(log, "a", picks, z)));
        check("away from the ring is no error", app.openring.core.SyncError.away("No ring found. Put it on") && !app.openring.core.SyncError.away("Bluetooth is off") && !app.openring.core.SyncError.away(null));
    }

    private static void week(List<Training.Entry> log, long start, int dip, int pull, java.time.ZoneId z) {
        for (int d = 0; d < 5; d += 2) {
            Training.add(log, start + d * 86400L, "a", "dip", new int[] {dip, dip, dip, dip}, 0, z);
            Training.add(log, start + d * 86400L, "a", "pullup", new int[] {pull, pull, pull, pull}, 0, z);
        }
    }

    private static String aim(String id, int sets, int lo, int hi, int[] last, double kg, int step) {
        Training.Target t = Training.targets(Training.exercise(id), sets, lo, hi, new Training.Entry(0, "a", id, last, kg, false), false, step);
        return Training.join(t.sets, " ") + " with " + Training.kg(t.kg);
    }

    /** The same examples as Healthbase's test_weekly_review_adjusts_the_next_week and test_ring_goals. */
    static void foodDay() {
        java.util.List<double[]> m = new java.util.ArrayList<double[]>();
        eq("an empty day", NorthStar.foodDay(m, Double.NaN, 30, null).toString(), "[Nothing is logged for this day.]");
        m.add(new double[] {480, Double.NaN});
        eq("an open day", NorthStar.foodDay(m, Double.NaN, 30, null).toString(), "[Some entries have no calories yet, so this day is not complete.]");
        m.clear();
        m.add(new double[] {480, 400});
        m.add(new double[] {780, 500});
        m.add(new double[] {1290, 700});
        eq("a late dinner", NorthStar.foodDay(m, 18, 30, null).toString(), "[You were 12 g short on fibre. A cup of cooked lentils or beans covers about that much., "
                + "Your last meal was at 9:30 pm. Finish by 8:00 pm, three hours before your bedtime, for lighter digestion at night.]");
        m.clear();
        m.add(new double[] {480, 300});
        m.add(new double[] {1100, 400});
        eq("a thin log", NorthStar.foodDay(m, 31, 30, null).toString(), "[Only about 700 kcal is logged, so meals are probably missing., You reached your fibre goal with about 31 g., "
                + "Your last meal was at 6:20 pm. That was early enough for good sleep.]");
    }

    static void starsByDay() {
        java.util.List<NorthStar.Night> n = new java.util.ArrayList<NorthStar.Night>();
        n.add(new NorthStar.Night(0, -120, 360, 420, 0));
        n.add(new NorthStar.Night(1, -120, 360, 420, 0));
        NorthStar.Star tonight = NorthStar.sleep(n), s = NorthStar.lastNight(n, tonight);
        eq("the morning is about last night", s.goal, "Get ten minutes of daylight this morning");
        check("how much is missing", s.why.startsWith("You slept 7h 00m. ") && s.why.contains("30 min less than you need") && s.times == null && s.week.equals(tonight.week));
        java.util.List<NorthStar.Night> one = new java.util.ArrayList<NorthStar.Night>();
        check("no night, no change", NorthStar.lastNight(one, tonight) == tonight);
        one.add(new NorthStar.Night(0, -120, 420, 450, 20));
        check("naps count in the morning", NorthStar.lastNight(one, tonight).why.startsWith("You slept 7h 50m. "));
        one.set(0, new NorthStar.Night(0, -120, 420, 380, 0));
        eq("a short night asks for a nap", NorthStar.lastNight(one, tonight).goal, "Take a 20 minute nap before 3:30 pm");
        one.set(0, new NorthStar.Night(1, -120, 420, 450, 0));
        eq("last night is missing", NorthStar.lastNight(one, tonight).goal, "Sync your ring to see last night");
        check("morning", !NorthStar.isMorning(239) && NorthStar.isMorning(240) && NorthStar.isMorning(719) && !NorthStar.isMorning(720));
        check("the day is done", !NorthStar.isDone(1199) && NorthStar.isDone(1200) && NorthStar.isDone(100));
        java.util.List<String> none = new java.util.ArrayList<String>();
        NorthStar.Star r = NorthStar.ready(0, none);
        check("nothing more after 8 pm", NorthStar.evening(r, true, 1199, 0) == r && NorthStar.evening(r, true, 1200, 0).goal.equals("Dim the lights and wind down now")
                && NorthStar.evening(NorthStar.ready(3, none), true, 1200, 3).goal.startsWith("Wear your ring") && NorthStar.evening(r, false, 1200, 0).goal.equals("Stretch for five minutes before bed"));
        java.util.List<Integer> steps = java.util.Collections.singletonList(7000);
        check("steps after 8 pm", NorthStar.activity(9000, steps, 1210).goal.equals("Reach 8,000 steps tomorrow") && NorthStar.activity(9000, steps, 1210).done.equals("done today") && NorthStar.activity(900, steps, 1210).done.isEmpty() && NorthStar.activity(9000, steps, 1100).goal.startsWith("Add a 10"));
        NorthStar.Bed bed = NorthStar.bedtime(n);
        eq("screens in the morning", NorthStar.screen(300, 20, 5, 7, 5, bed, 0, 0, 500).goal, "Keep all screens under 4h 00m today");
        check("screens from noon", NorthStar.screen(300, 20, 5, 7, 5, bed, 0, 0, 800).goal.startsWith("Put every screen away by"));
        eq("scrolling in the morning", NorthStar.screen(300, 100, 5, 7, 5, bed, 0, 0, 500).goal, "Keep Instagram and Facebook under 1h 15m today");
        NorthStar.Star late = NorthStar.screen(300, 100, 5, 7, 5, bed, 0, 0, 800);
        check("scrolling from noon", late.goal.startsWith("Put every screen away by") && late.why.contains("stand at 5 min today, and your limit is 1h 15m"));
        check("fibre after dinner", NorthStar.fibre(20, 10, 30, true).goal.equals("Reach 25 g of fibre tomorrow") && NorthStar.fibre(20, 40, 30, true).goal.equals("Choose a breakfast with fibre for tomorrow"));
        eq("weight after dinner", NorthStar.weight(2, true).goal, "Fill half your plate with vegetables tomorrow");
        check("dinner time", !NorthStar.afterDinner(1100, null) && NorthStar.afterDinner(1201, null) && NorthStar.afterDinner(60, null));
    }

    static void receipts() {
        double[][] rest = {{77, 10}, {41, 15}, {94, 10}, {28, 10}, {70, 10}, {100, 10}};
        eq("the sleep score without its nap", app.openring.core.analysis.Scores.withoutNaps(rest, 35, 372.5, 35), 67);
        check("a nap of 40 minutes", app.openring.core.analysis.Sleeps.verdict(40, 734).contains("groggy for half an hour") && !app.openring.core.analysis.Sleeps.verdict(40, 734).contains("4 pm"));
        check("short, long and late naps", app.openring.core.analysis.Sleeps.verdict(20, 734).contains("without leaving") && app.openring.core.analysis.Sleeps.verdict(90, 734).contains("whole sleep cycle")
                && app.openring.core.analysis.Sleeps.verdict(20, 1000).endsWith("falling asleep tonight can take longer."));
        String own = FoodLog.add("", 1000000000L, "One banana"), file = "open-ring-food.csv", sha = "652c8c2d590e94d42ada5bf36b5be5ed95d5dbca0c6ce0c8b5b4af01bf4e87b6";
        eq("the same fingerprint as on the Mac", Receipts.fingerprint(FoodLog.toCsv(own)), sha);
        String got = "file,sha256,at\n" + file + "," + sha + ",1000100\n";
        Receipts.Food f = Receipts.food(own, null, got, file);
        check("the receipt confirms every note", f.safe() && f.at == 1000100 && f.title(1).equals("Your entry is on your computer"));
        String two = FoodLog.add(own, 1000060000L, "Soup"), mac = FoodLog.HEAD + "\ne|p1000000000|1000000|80|120|0|Banana||One banana\n";
        f = Receipts.food(two, mac, got, file);
        check("a new note waits", !f.safe() && f.at == 0 && f.waiting.size() == 1 && f.waiting.contains("p1000060000") && f.since == 1000060);
        eq("one entry waits", f.title(2), "1 entry waits for your computer");
        check("after a day it says where to look", !f.text(1000100).contains("Syncthing") && f.text(1100100).contains("Syncthing"));
        String changed = FoodLog.change(own, FoodLog.entries(own, mac).get(0), 90, 1000200);
        f = Receipts.food(changed, mac, got, file);
        check("a correction waits", !f.safe() && f.waiting.isEmpty() && f.change);
        f = Receipts.food(own, mac, null, file);
        check("an older Healthbase without receipts", f.safe() && f.at == 0);
        check("nothing came back yet", !Receipts.food(own, null, null, file).safe() && Receipts.food("", null, null, file).safe());
        check("a broken receipt confirms nothing", Receipts.confirmed("x\n" + file + "," + sha + ",soon", file, sha) == 0);
        check("all five goals can be shared", app.openring.core.SharedSettings.parse("{\"goal\": [4, 50]}").get("goal")[0] == 4 && !app.openring.core.SharedSettings.parse("{\"goal\": [5, 50]}").containsKey("goal"));
    }

    static Trail.Stop stop(int tab, int day, boolean auto, String inside, long at) {
        Trail.Stop s = new Trail.Stop();
        s.tab = tab;
        s.date = java.time.LocalDate.of(2026, 12, day);
        s.auto = auto;
        s.inside = inside;
        s.at = at;
        return s;
    }

    static String at(Trail.Stop s) {
        return s == null ? "none" : s.tab + "/" + s.date.getDayOfMonth() + (s.auto ? " auto" : "") + (s.inside == null ? "" : " " + s.inside);
    }

    static void trail() {
        Trail t = new Trail();
        t.arrived(stop(0, 27, true, null, 0));
        t.arrived(stop(0, 28, true, null, 5000)); // the newest day came in by itself
        check("trail: following the newest day is no step", !t.older());
        t.arrived(stop(1, 28, true, null, 10000));
        t.arrived(stop(1, 27, false, null, 20000));
        t.read(300);
        t.arrived(stop(1, 25, false, null, 30000));
        t.arrived(stop(10, 25, false, null, 40000));
        eq("trail: back to the page with its day", at(t.go(-1)), "1/25");
        Trail.Stop s = t.go(-1);
        eq("trail: back to the day before that, where it was left", at(s) + " " + s.y, "1/27 300");
        eq("trail: back to the newest day", at(t.go(-1)), "1/28 auto");
        eq("trail: back to the first page", at(t.go(-1)), "0/28 auto");
        eq("trail: nothing before it", at(t.go(-1)), "none");
        eq("trail: forward", at(t.go(1)) + ", " + at(t.go(1)), "1/28 auto, 1/27");
        t.arrived(stop(1, 27, false, null, 50000));
        check("trail: drawn again, forward is kept", t.newer());
        t.arrived(stop(1, 26, false, null, 60000));
        t.arrived(stop(1, 25, false, null, 60400));
        t.arrived(stop(1, 24, false, null, 60800));
        check("trail: a new day ends forward", !t.newer());
        eq("trail: days only passed do not count", at(t.go(-1)), "1/27");
        t.arrived(stop(9, 27, false, "goal", 70000));
        t.arrived(stop(9, 20, false, "goal", 71000));
        eq("trail: a page inside has no day of its own", at(t.go(-1)), "1/27");
        Trail u = new Trail();
        u.arrived(stop(1, 28, true, null, 0));
        u.arrived(stop(1, 27, false, null, 9000));
        u.arrived(stop(1, 28, false, null, 9500));
        check("trail: a day forth and back leaves nothing behind", !u.older());
        for (int i = 0; i < 200; i++) u.arrived(stop(i % 2, 20, false, null, 10000 + i * 5000));
        int n = 0;
        while (u.go(-1) != null) n++;
        check("trail: fifty at most", n == 49);
    }

    static void tellHealthbase() {
        String own = TellLog.add(TellLog.add("", 1000000000L, "Eggs, 75 kilos | and\ndips"), 1000000000L, "Soup"), none = TellLog.add(own, 1000000001L, "  ");
        eq("told: sent to the Mac", TellLog.toCsv(own), "id,logged,said\nt1000000000,1000000,Eggs, 75 kilos and dips\nt1000000001,1000000,Soup\n");
        eq("told: nothing said, nothing kept", none, own);
        List<TellLog.Note> n = TellLog.notes(own, null);
        check("told: newest first and waiting", n.size() == 2 && n.get(0).said.equals("Soup") && n.get(1).state().equals("Waiting for your Mac to sort it"));
        n = TellLog.notes(own, TellLog.HEAD + "\nt1000000000|done|Eggs, 8:00 AM; Weight 75 kg|Dip: say the sets\nt1000000001|wait||Claude took too long\nbroken|line\n");
        eq("told: what was logged and what not", n.get(1).state(), "Logged: Eggs, 8:00 AM; Weight 75 kg\nNot logged: Dip: say the sets");
        eq("told: a problem", n.get(0).state(), "Not sorted yet: Claude took too long");
        List<TellLog.Feedback> fb = TellLog.feedback(TellLog.FEED_HEAD + "\nn5|999000|mac|done|Done, in version 1.80|Dark charts|Make the charts dark\nt1000000000|1000000|phone|open|Received|Fix it|It does nothing, fix it\nbroken|x\n", n);
        StringBuilder all = new StringBuilder();
        for (TellLog.Feedback f : fb) all.append(f.id).append(' ').append(f.state).append(' ').append(f.status).append(' ').append(f.title.isEmpty() ? f.said : f.title).append('\n');
        eq("told: the Feedback page, newest first, with what waits", all.toString(), "t1000000000 open Received Fix it\nt1000000001 wait Waiting for your Mac Soup\nn5 done Done, in version 1.80 Dark charts\n");
        check("told: no list from the Mac yet", TellLog.feedback(null, n).size() == 1);
        List<String> gone = java.util.Arrays.asList("t1000000000,1000000", "n5,999000");
        check("told: deleted feedback leaves the page", TellLog.feedback(TellLog.FEED_HEAD + "\nn5|999000|mac|done|Done|Dark charts|Make the charts dark\nn6|999001|mac|open|Received|Bigger text|Bigger text\n", new java.util.ArrayList<TellLog.Note>(), gone).size() == 1);
        eq("told: and the Mac hears of it", TellLog.dropsCsv(gone), "xn5,999000,feedback\nxt1000000000,1000000,feedback\n");
        eq("told: words deleted on the Mac go here too", TellLog.forget(own, TellLog.HEAD + "\nt1000000000|gone||\nt1000000001|done|Soup|\n"), TellLog.takeBack(own, "t1000000000"));
        String page = new String(new char[700]).replace("\0", "feedback ");
        check("told: long feedback is kept, as long as on the Mac", TellLog.clean(page.substring(0, 5999)).length() == 5999 && TellLog.clean(page + page).length() == 6000 && FoodLog.clean(page).length() == 2000);
        String back = TellLog.takeBack(own, "t1000000000");
        check("told: taken back here", TellLog.toCsv(back).contains("\nt1000000000,1000000,\n") && TellLog.notes(back, null).size() == 1);
        check("told: taken back on the Mac", TellLog.notes(own, TellLog.HEAD + "\nt1000000001|gone||").size() == 1);
        check("told: two weeks are kept", TellLog.notes(TellLog.add(own, 1000000000L + 15 * 86400000L, "Tea"), null).size() == 1);
    }

    static void weeklyReview() {
        java.time.ZoneId z = java.time.ZoneId.of("Australia/Perth");
        java.time.LocalDate mon = java.time.LocalDate.parse("2026-12-21");
        long t = mon.atTime(18, 0).atZone(z).toEpochSecond(), w = 7 * 86400L;
        eq("review: more on every set", aim("dip", 4, 6, 12, new int[] {8, 8, 7, 7}, 10, 2), "9 9 8 8 with 10");
        eq("review: repeat", aim("dip", 4, 6, 12, new int[] {8, 8, 7, 7}, 10, 0), "8 8 7 7 with 10");
        eq("review: lighter", aim("dip", 4, 6, 12, new int[] {8, 8, 7, 7}, 20, -1), "8 8 7 7 with 17.5");
        eq("review: fewer reps", aim("dip", 4, 6, 12, new int[] {10, 10, 10, 10}, 0, -1), "9 9 9 9 with 0");
        eq("review: a bigger step", aim("benchpress", 4, 6, 10, new int[] {10, 10, 10, 10}, 60, 2), "6 6 6 6 with 65");
        List<Training.Entry> log = new ArrayList<Training.Entry>();
        eq("review: nothing yet", Training.review(log, mon, z).mode, "first");
        week(log, t, 8, 6, z);
        eq("review: the first week still runs", Training.review(log, mon.plusDays(5), z).mode, "first");
        Training.Review r = Training.review(log, mon.plusWeeks(1), z);
        check("review: all new", r.mode.equals("same") && r.days == 3 && r.rows.size() == 2 && r.rows.get(0).gain == Training.Change.NEW && r.why.contains("2 new"));
        week(log, t + w, 10, 6, z);
        r = Training.review(log, mon.plusWeeks(2), z);
        check("review: more", r.mode.equals("more") && r.rows.get(0).gain == 1 && r.rows.get(0).step == 2 && r.rows.get(1).gain == 0 && r.rows.get(1).step == 1);
        eq("review: why", r.why, "You did 3 full sessions last week. Exercises: 1 went up, 1 stayed the same. What went up now goes up on every set.");
        check("review: step", Training.stepOf(log, mon.plusWeeks(2), r, "dip", z) == 2 && Training.stepOf(log, mon.plusWeeks(2), r, "squat", z) == 1);
        week(log, t + 2 * w, 7, 4, z);
        r = Training.review(log, mon.plusWeeks(3), z);
        check("review: lighter week", r.mode.equals("lighter") && r.rows.get(0).step == -1 && r.rows.get(1).step == -1);
        Training.add(log, t + 3 * w, "a", "dip", new int[] {6, 6, 6, 6}, 0, z);
        check("review: grows again once done", Training.stepOf(log, mon.plusWeeks(3).plusDays(2), r, "dip", z) == 1);
        eq("review: easy week", Training.review(log, mon.plusWeeks(5), z).mode, "easy");
        Training.Goal ring = Training.goal("ringmu"), cross = Training.goal("cross");
        check("ring goals", ring.steps.length == 9 && cross.steps.length == 9 && Training.currentStep(ring, best("ringmu", 1)) == 8 && Training.currentStep(cross, best("cross", 3)) == 9);
        List<Training.Entry> none = new ArrayList<Training.Entry>();
        check("ring sessions", Training.recommend(none, mon, ring, false, null, 0, z).session.startsWith("r") && Training.recommend(none, mon, ring, true, null, 0, z).session.equals("rshort"));
        Training.add(none, t, "free", "swim", new int[] {40}, 2, z);
        Training.add(none, t, "free", "bandstretch", new int[] {1}, 0, z);
        check("a free workout does not replace the plan", Training.recommend(none, mon, ring, false, null, 0, z).session.startsWith("r"));
        eq("amounts", none.get(0).text() + ", " + none.get(1).text(), "40 min, 2 km, Done");
        Training.Sum s = Training.sum(none, mon, mon.plusDays(1), z);
        check("cardio minutes", s.cardio == 40 && s.reps == 0 && s.hold == 0);
    }

    static List<NorthStar.Night> nights(int count, int bed, int wake, int total) {
        List<NorthStar.Night> n = new ArrayList<NorthStar.Night>();
        for (int i = 0; i < count; i++) n.add(new NorthStar.Night(i, bed, wake, total));
        return n;
    }

    /** The same examples as Healthbase's test_workout_edits.py. */
    static void workoutEdits() {
        java.time.ZoneId z = java.time.ZoneId.of("Europe/Zurich");
        String day = "2026-12-22", rows = Training.CSV_HEAD + day + "T18:10:00,a,dip,8 8,0\n" + day + "T18:10:00,a,pullup,5,0\n";
        List<Training.Entry> mac = Training.fromCsv(rows, z, true);
        WorkoutEdits mine = new WorkoutEdits();
        mine.put(mac.get(0), new int[] {9, 9}, 5, 2000, 0, z);
        mine.put(mac.get(1), null, 0, 2000, 0, z);
        String file = WorkoutEdits.HEAD + "applied,,,,,0\n" + day + ",a,dip,9 9,5,2000\n" + day + ",a,pullup,,0,2001\n";
        eq("changes written like Healthbase", mine.toCsv(), file);
        WorkoutEdits.apply(mac, WorkoutEdits.parse(file).edits, 0, z);
        check("a change shows at once", mac.size() == 1 && mac.get(0).text().equals("9, 9 with 5 kg") && mac.get(0).mac);
        mine.prune(2000);
        check("taken changes are dropped", mine.edits.size() == 1 && mine.edits.get(0).sets == null);
        mine.put(Training.fromCsv(rows, z, true).get(0), new int[] {7}, 0, 1500, 9000, z);
        check("always newer than what was taken", mine.edits.get(1).at == 9001);
        List<Training.Entry> own = Training.fromCsv(rows, z, false);
        WorkoutEdits me = new WorkoutEdits(), theirs = WorkoutEdits.parse(file + "bad\n");
        check("the other device's changes are taken once", me.take(own, theirs, z) && !me.take(own, theirs, z) && me.applied == 2001 && own.size() == 1 && own.get(0).best() == 9);
    }

    static void settingsScreen() {
        eq("settings screen first", app.openring.core.SettingsScreen.pick(java.util.Arrays.asList("a.MainActivity", "a.ui.LongSettingsActivity", "a.SettingsActivity")), "a.SettingsActivity");
        eq("else the main screen", app.openring.core.SettingsScreen.pick(java.util.Arrays.asList("a.PopupActivity", "a.MainActivity")), "a.MainActivity");
        check("never a guess", app.openring.core.SettingsScreen.pick(java.util.Arrays.asList("a.PopupActivity")) == null);
    }

    /** The same examples as Healthbase's test_ticks.py. */
    static void warmupTicks() {
        String day = "2026-12-26";
        java.util.Map<String, long[]> phone = Ticks.parse("day,drill,done,at\n2026-12-26,u-hang,1,1000\n2026-12-25,w-waves,1,900\nbad\n", day);
        check("ticks of this day only", phone.size() == 1 && phone.get("u-hang")[0] == 1);
        java.util.Map<String, long[]> mac = Ticks.parse("day,drill,done,at\n2026-12-26,u-hang,0,1500\n2026-12-26,w-circles,1,99999\n", day);
        check("the newest tick wins, never from the future", Ticks.merge(phone, mac, 5000) && !Ticks.merge(phone, mac, 5000));
        eq("written back", Ticks.toCsv(phone, day), "day,drill,done,at\n2026-12-26,u-hang,0,1500\n2026-12-26,w-circles,1,5000\n");
        check("goal is shared", app.openring.core.SharedSettings.parse("{\"goal\": [2, 50], \"excluded_apps\": \"a.b,c.d\"}").get("goal")[0] == 2 && Training.goals().size() == 5);
    }

    /** The same examples as Healthbase's test_food.py. */
    static void food() {
        String[][] keys = {{"Two chicken burgers", "2.0", "chicken burger"}, {"a chicken burger", "1.0", "chicken burger"}, {"half a pizza", "0.5", "pizza"}, {"200 g rice", "1.0", "200 g rice"},
            {"I had some fries for lunch", "1.0", "fry"}, {"a couple of tomatoes", "2.0", "tomato"}, {"KFC chicken burger", "1.0", "kfc chicken burger"}, {"2 slices of pizza", "1.0", "2 slice pizza"},
            {"Mum\u2019s hummus", "1.0", "mum hummus"}, {"1.5 bagels", "1.5", "bagel"}, {"", "1.0", ""}};
        for (String[] k : keys) {
            FoodWords.Part p = FoodWords.key(k[0]);
            eq("food " + k[0], p.qty + " " + p.key, k[1] + " " + k[2]);
        }
        java.util.Set<String> known = new java.util.HashSet<String>(java.util.Arrays.asList("chicken burger", "chip", "mac and cheese", "flat white"));
        java.util.List<FoodWords.Part> two = FoodWords.match("mac and cheese, two flat whites", known);
        check("longest food first", two.size() == 2 && two.get(0).key.equals("mac and cheese") && two.get(1).qty == 2);
        for (String other : new String[] {"KFC chicken burger", "chicken burger and half my mate's chips", "large chips", "chicken burger without the bun", ""})
            check("not guessed: " + other, FoodWords.match(other, known) == null);

        eating();
        String shot = FoodLog.add("", 1000000000L, "soup"), photoMac = FoodLog.HEAD + "\nl|photo|1|1|Photo\n";
        shot = FoodLog.add(shot, 1000000000L, FoodLog.PHOTO);
        eq("the photo gets the id of its note", FoodLog.newest(shot), "p1000000001");
        check("a photo waits for the Mac", !FoodLog.entries(shot, photoMac).get(0).known() && !FoodLog.entries(shot, photoMac).get(1).known());
        eq("a long food note is kept whole", FoodLog.clean(new String(new char[150]).replace("\0", "banana oats ")).length(), 1799);
        String own = FoodLog.add("", 1000000000L, " chicken burger, chips\n"), mac = FoodLog.HEAD + "\nl|chicken burger|500|700|Chicken burger\nl|chip|300|400|Chips\n";
        eq("csv for the Mac", FoodLog.toCsv(own), "id,logged,kcal,kcal_at,said\np1000000000,1000000,,0,chicken burger, chips\n");
        FoodLog.Entry e = FoodLog.entries(own, mac).get(0);
        eq("known foods at once", FoodLog.span(e.low, e.high) + " " + e.foods, "800 to 1100 Chicken burger, Chips");
        check("new foods wait", !FoodLog.entries(own, null).get(0).known());
        own = FoodLog.add(own, 1000000000L, "soup");
        check("two in the same moment", FoodLog.entries(own, mac).size() == 2 && FoodLog.toCsv(own).contains("p1000000001,"));
        String answer = mac + "e|p1000000000|999000|600|650|0|KFC burger||chicken burger, chips\ne|m5|2000000|||0||The AI is off|stew\ng|p1000000001\nbroken|1\n";
        java.util.List<FoodLog.Entry> all = FoodLog.entries(own, answer);
        check("the Mac's answer and its deletions", all.size() == 2 && all.get(0).problem.equals("The AI is off") && !all.get(0).known() && all.get(1).low == 600 && all.get(1).at == 999000);
        own = FoodLog.change(own, all.get(1), 700, 1000500);
        check("your number wins", FoodLog.entries(own, answer).get(1).high == 700);
        check("until the Mac has a newer one", FoodLog.entries(own, answer.replace("|650|0|", "|650|1000600|")).get(1).high == 650);
        eq("a change to a note of the Mac", FoodLog.toCsv(FoodLog.change("", all.get(0), 300, 9)), "id,logged,kcal,kcal_at,said\nm5,2000000,300,9,stew\n");
        String less = FoodLog.change(own, all.get(1), null, 1000700);
        check("deleted here", FoodLog.entries(less, answer).size() == 1 && FoodLog.toCsv(less).contains("p1000000000,1000000,,1000700,\n"));
        String moved = FoodLog.move(own, all.get(1), 990000, 1000800);
        check("moved here", FoodLog.entries(moved, answer).get(1).at == 990000 && FoodLog.toCsv(moved).endsWith("t,p1000000000,990000,1000800,\n"));
        check("moved twice keeps one line", FoodLog.toCsv(FoodLog.move(moved, all.get(1), 980000, 1000900)).split("t,p").length == 2);
        check("the Mac's newer time wins", FoodLog.entries(moved, answer + "t|p1000000000|1000900\n").get(1).at == 999000);
        String after = FoodLog.change(FoodLog.add(moved, 1000000900000L, "tea"), all.get(1), 710, 1000000901);
        check("a move survives other changes", FoodLog.toCsv(FoodLog.add(moved, 1000000500L, "tea")).contains("t,p1000000000,990000") && !after.contains("t|p"));
        eq("a new note is still the last line", FoodLog.newest(FoodLog.add(moved, 1000000500L, "tea")), "p1000000500");
        check("sum of the known ones", FoodLog.sum(all, 0, 1999999)[1] == 650 && FoodLog.sum(all, 1999999, 3000000) == null);
        check("damaged files", FoodLog.entries("x|y", "nonsense").isEmpty() && FoodLog.entries("", FoodLog.HEAD + "\ne|p1|x\nl|a").isEmpty());
        check("old notes leave the phone", !FoodLog.add(own, 1000000000L + 91L * 86400000, "tea").contains("soup"));
    }

    static String meals(List<NorthStar.Meal> menu) {
        StringBuilder sb = new StringBuilder();
        for (NorthStar.Meal m : menu) sb.append(m.name).append(' ').append(NorthStar.clock(m.at)).append(' ').append(m.protein).append(", ");
        return sb.toString();
    }

    /** The file is what Healthbase's test_caffeine.py writes. */
    static void caffeineFromMac() {
        java.time.ZoneId z = java.time.ZoneId.of("UTC");
        String mac = CaffeineLog.fromCsv("ts,mg,note\n2026-12-26T08:00,126,Double espresso\nbad,1,x\n2026-12-26T09:00,-5,x\n2026-12-26T12:00,95,\n", z);
        eq("the Mac's drinks", mac, "1798272000|126|Double espresso (Mac)\n1798286400|95|Caffeine (Mac)");
        eq("in order with the phone's", CaffeineLog.merge("1798280000|272|Pre\ndamaged", mac), "1798272000|126|Double espresso (Mac)\n1798280000|272|Pre\n1798286400|95|Caffeine (Mac)");
        check("all undone on the Mac", CaffeineLog.fromCsv("ts,mg,note\n", z).isEmpty() && CaffeineLog.merge("", "").isEmpty());
        check("no file or half a file changes nothing", CaffeineLog.fromCsv(null, z) == null && CaffeineLog.fromCsv("", z) == null);
    }

    static void heard() {
        app.openring.core.analysis.Heard h = new app.openring.core.analysis.Heard();
        h.begin("Already typed. ");
        h.maybe("two");
        h.maybe("two eggs");
        eq("heard so far", h.text(), "Already typed. two eggs");
        h.maybe("");
        h.sure("Two eggs");
        h.maybe("on toast");
        eq("a pause ends nothing", h.text(), "Already typed. Two eggs on toast");
        h.sure(null);
        h.sure(null);
        eq("the last words stay without an answer", h.text(), "Already typed. Two eggs on toast");
        h.begin(null);
        eq("a new note", h.text(), "");
        h.sure(" Coffee ");
        eq("the first words", h.text(), "Coffee");
    }

    /** The same examples as test_missed_goals_are_said in Healthbase's test_northstar.py. */
    static void missed() {
        List<NorthStar.Night> tired = nights(7, -60, 360, 400), owl = nights(7, -60, 360, 400), rested = nights(7, -60, 360, 400), older = new ArrayList<NorthStar.Night>();
        tired.set(0, new NorthStar.Night(0, -60, 360, 300));
        rested.set(0, new NorthStar.Night(0, -60, 360, 300, 40));
        owl.set(0, new NorthStar.Night(0, 60, 420, 330));
        for (NorthStar.Night n : tired) older.add(new NorthStar.Night(n.age + 1, n.bed, n.wake, n.total));
        NorthStar.Star tonight = NorthStar.sleep(tired), s = NorthStar.sleepNow(tired, tonight, 720, false);
        eq("the bedtime", tonight.goal, "Be in bed by 10:00 pm");
        for (int m : new int[] {600, 720, 930}) eq("a nap that still fits", NorthStar.sleepNow(tired, tonight, m, false).goal, "Take a 20 minute nap before 4:00 pm");
        eq("last night's bedtime", s.missed, "Missed: last night's bedtime. You went to bed at 11:00 pm, 45 min after your goal.");
        check("the times stay", s.times == tonight.times);
        s = NorthStar.sleepNow(tired, tonight, 931, false);
        eq("too late for a nap", s.missed, "Missed: today's nap. It is too late for one now, so going to bed on time is the next best thing.");
        check("the next best thing", s.goal.equals(tonight.goal) && s.ways[0].startsWith("If you are tired now") && s.why.contains("mark it here") && s.times == tonight.times);
        check("nothing to rest for at night", NorthStar.sleepNow(tired, tonight, 1210, false).ways.length == tonight.ways.length);
        check("a nap marked", NorthStar.sleepNow(tired, tonight, 931, true) == tonight);
        eq("a nap marked in the morning", NorthStar.sleepNow(tired, tonight, 600, true).goal, "Get ten minutes of daylight this morning");
        check("a nap recorded", NorthStar.sleepNow(rested, tonight, 931, false).missed.isEmpty());
        s = NorthStar.sleepNow(tired, tonight, 1360, false);
        eq("past bedtime", s.goal + ". " + s.missed, "Go to bed now. Overdue: your bedtime goal was 10:00 pm, 40 min ago.");
        check("what is left", s.why.startsWith("You can still get about 7h 00m of sleep before 6:00 am."));
        check("not yet, or up again", NorthStar.sleepNow(tired, tonight, 1329, false).goal.equals(tonight.goal) && NorthStar.sleepNow(tired, tonight, 60, false).goal.equals(tonight.goal));
        eq("after midnight", NorthStar.sleepNow(older, tonight, 60, false).missed, "Overdue: your bedtime goal was 10:00 pm, 3h 00m ago.");
        eq("a late night", NorthStar.sleepNow(owl, tonight, 600, false).missed, "Missed: last night's bedtime. You went to bed at 1:00 am, 2h 45m after your goal.");
        List<Integer> week = java.util.Collections.nCopies(7, 7000);
        s = NorthStar.activity(5200, week, 1210);
        eq("steps", s.goal + ". " + s.missed, "Reach 8,000 steps tomorrow. Missed: today's goal of 8,000 steps. You got to 5,200.");
        check("steps, still time or no data", NorthStar.activity(5200, week, 1190).missed.isEmpty() && NorthStar.activity(0, week, 1210).missed.isEmpty());
        eq("badges", app.openring.core.analysis.Goals.badge("Go to bed now") + app.openring.core.analysis.Goals.badge("Take it easy today and go to bed early"), "bedrest");
    }

    /** The same examples as Healthbase's test_naps.py. */
    static void naps() {
        double[] night = {-70, 300, 330}, again = {370, 430, 55}, nap = {800, 850, 45};
        check("a nap never beats a short night", Sleeps.main(java.util.Arrays.asList(new double[] {60, 200, 120}, new double[] {800, 980, 150})) == 0);
        check("the longer of two night pieces", Sleeps.main(java.util.Arrays.asList(new double[] {800, 980, 150}, new double[] {-60, 60, 110}, new double[] {250, 420, 160})) == 2);
        check("only a nap that day", Sleeps.main(java.util.Arrays.asList(nap, new double[] {600, 690, 80})) == 1);
        eq("names", Sleeps.kind(night, again) + ", " + Sleeps.kind(night, nap) + ", " + Sleeps.kind(night, new double[] {-400, -330, 60}) + ", " + Sleeps.kind(null, nap), "Back to sleep, Nap, Earlier sleep, Nap");
        NorthStar.Night n = Sleeps.night(0, night, java.util.Arrays.asList(nap, again));
        check("back to sleep moves the wake up, naps count apart", n.bed == -70 && n.wake == 430 && n.total == 385 && n.extra == 45 && n.slept() == 430);
        check("a nap is no night to work out a bedtime from", Sleeps.night(0, nap, new ArrayList<double[]>()) == null);
        List<NorthStar.Night> tired = nights(7, -60, 360, 400), rested = nights(7, -60, 360, 400);
        tired.set(0, new NorthStar.Night(0, -60, 360, 300));
        rested.set(0, new NorthStar.Night(0, -60, 360, 300, 90));
        check("a nap softens the earlier bedtime", NorthStar.bedtime(tired).goal < NorthStar.bedtime(rested).goal);
        check("and the later training", NorthStar.gym(tired).tired && !NorthStar.gym(rested).tired);
        check("said in words", NorthStar.sleep(rested).why.contains("5h 00m last night and 1h 30m in naps, 6h 30m together"));
        missed();
        heard();
        Night a = new Night(), b = new Night();
        a.asleepMin = b.asleepMin = 300;
        b.extraMin = 90;
        check("the sleep score counts naps", part(Scores.sleep(b, 0, 40), "total").score > part(Scores.sleep(a, 0, 40), "total").score);
    }

    /** The same examples as Healthbase's test_northstar.py. */
    static void northStar() {
        List<NorthStar.Night> s = nights(7, -60, 360, 380), late = nights(7, 60, 390, 400);
        s.set(0, new NorthStar.Night(0, 90, 345, 250));
        late.set(0, new NorthStar.Night(0, 60, 390, 310));
        check("early enough: keep the bedtime", NorthStar.bedtime(nights(7, -90, 390, 455)).goal == -90);
        check("no nights, no bedtime", NorthStar.bedtime(nights(0, 0, 0, 0)) == null);
        eq("a bedtime within reach", NorthStar.sleep(nights(7, 60, 390, 400)).goal, "Be in bed by 12:15 am");
        check("after a short night a bigger step", NorthStar.bedtime(late).goal < 15);
        check("short night", NorthStar.sleep(s).urgent == 2 && NorthStar.sleep(s).why.contains("You slept 4h 10m last night"));
        List<NorthStar.Night> old = new ArrayList<NorthStar.Night>();
        for (NorthStar.Night n : s) old.add(new NorthStar.Night(n.age + 6, n.bed, n.wake, n.total));
        check("old nights are called old", NorthStar.sleep(old).goal.startsWith("Wear your ring and be in bed by") && NorthStar.sleep(old).why.contains("6 days old"));
        double nan = Double.NaN;
        List<String> signs = NorthStar.strain(60, 100, 60, 50, 0.7, 300), none = NorthStar.strain(nan, nan, nan, nan, nan, nan);
        check("strain", signs.size() == 4 && none.isEmpty());
        List<Integer> few = java.util.Collections.nCopies(7, 3000);
        NorthStar.Star[] all = {NorthStar.ready(-1, none), NorthStar.ready(6, none), NorthStar.ready(0, none), NorthStar.ready(0, signs.subList(0, 1)), NorthStar.ready(0, signs), NorthStar.body(-1, nan, nan, nan, nan),
                NorthStar.body(0, 55, 50, 90, 100), NorthStar.body(0, 50, 50, 80, 100), NorthStar.body(0, 50, 50, 100, 100), NorthStar.live(nan, nan), NorthStar.live(1, 30), NorthStar.live(30, 1), NorthStar.live(1, 1),
                NorthStar.coverage(1, 7), NorthStar.coverage(7, 2), NorthStar.coverage(7, 7), NorthStar.activity(0, new ArrayList<Integer>(), 600), NorthStar.activity(200, few, 600), NorthStar.activity(9000, few, 600), NorthStar.activity(200, few, 1300)};
        for (NorthStar.Star x : all) check("goal, reason and week: " + x.goal, x.goal.length() > 0 && x.why.length() > 0 && x.week.length() > 0 && x.urgent >= 0 && x.urgent <= 3 && !(x.goal + x.why + x.week).contains("\u2014"));
        check("steps grow by a tenth", NorthStar.stepTarget(2900) == 3500 && NorthStar.stepTarget(7900) == 8000 && NorthStar.activity(210, few, 800).why.contains("about 35 minutes"));
        NorthStar.Bed bed = new NorthStar.Bed(-150, -150, -60, 360, 20); // 9:30 pm
        List<int[]> drinks = new ArrayList<int[]>();
        eq("last coffee", NorthStar.caffeine(0, drinks, bed, 600, false).goal, "Have your last coffee by 12:30 pm");
        eq("too late for coffee", NorthStar.caffeine(126, drinks, bed, 800, false).goal, "No more caffeine until tomorrow morning");
        drinks.add(new int[] {2, 1010, 126});
        check("late drinks counted", NorthStar.caffeine(400, drinks, bed, 600, false).urgent == 3 && NorthStar.caffeine(0, drinks, bed, 600, false).week.contains("1 of your 1 drinks"));
        NorthStar.Bed ten = new NorthStar.Bed(-105, -150, -60, 360, 20); // 10:15 pm
        List<double[]> meals = new ArrayList<double[]>();
        meals.clear();
        for (int d = 0; d < 6; d++) meals.add(new double[] {d, 780, 1995});
        NorthStar.Diet plain = new NorthStar.Diet();
        NorthStar.Star dinner = NorthStar.food(meals, ten, 1080, plain);
        eq("dinner before bed", dinner.goal, "Finish dinner by 7:15 pm");
        check("with your own numbers", dinner.why.contains("10:15 pm") && dinner.why.contains("about 2,000 kcal") && dinner.week.contains("average about 2,000 kcal") && dinner.urgent == 0);
        check("too late for dinner", NorthStar.food(meals, ten, 1200, plain).goal.startsWith("Have a light dinner by") && NorthStar.food(meals, ten, 1300, plain).goal.equals("No more big meals tonight") && NorthStar.food(meals, ten, 60, plain).goal.equals("No more big meals tonight"));
        eq("without a bedtime", NorthStar.food(meals, null, 1140, plain).goal, "Finish dinner by 8:00 pm");
        check("three days are not an average", NorthStar.food(meals.subList(0, 3), ten, 600, plain).week.startsWith("Log food on five"));
        meals.add(new double[] {1, 1200, 700});
        meals.add(new double[] {2, 60, 300}); // 1 am counts, a small snack does not
        meals.add(new double[] {3, 1300, 90});
        meals.add(new double[] {4, 1300, Double.NaN});
        dinner = NorthStar.food(meals, ten, 600, plain);
        check("late meals counted", dinner.week.contains("after 7:15 pm on 2 of the last 7 days") && dinner.urgent == 1);
        List<double[]> nothing = new ArrayList<double[]>();
        List<Integer> uneaten = new ArrayList<Integer>();
        NorthStar.Diet diet = new NorthStar.Diet();
        diet.wake = 360;
        diet.kg = 80;
        eq("meals of a rest day", meals(NorthStar.menu(diet, ten, uneaten)), "Breakfast 7:00 am 35, Lunch 12:45 pm 35, Snack 3:45 pm 20, Dinner 6:45 pm 35, ");
        check("protein from weight", NorthStar.protein(diet) == 130 && NorthStar.protein(plain) == 0);
        check("logged meals", NorthStar.menu(diet, ten, java.util.Arrays.asList(430, 770)).get(1).done && !NorthStar.menu(diet, ten, java.util.Arrays.asList(430, 770)).get(2).done);
        diet.then = 390;
        diet.slept = 300;
        check("fuel before training", NorthStar.menu(diet, ten, uneaten).get(3).what.contains("fuel for training tomorrow") && NorthStar.food(nothing, ten, 1080, diet).why.contains("You train at 6:30 am tomorrow"));
        NorthStar.Star meal = NorthStar.food(nothing, ten, 400, diet);
        eq("the next meal", meal.goal, "Have breakfast around 7:00 am, with 35 g of protein and 9 g of fibre");
        check("after a short night", meal.why.contains("You slept 5h 00m") && meal.urgent == 1);
        List<NorthStar.Meal> tomorrow = NorthStar.nextMenu(nothing, ten, 1200, diet, NorthStar.NEVER);
        check("tomorrow's meals", tomorrow.get(0).name.equals("Before training") && tomorrow.get(tomorrow.size() - 1).what.contains("vegetables") && NorthStar.nextMenu(nothing, ten, 600, diet, NorthStar.NEVER).size() == 4);
        diet.trend = -2;
        check("weight drops", NorthStar.protein(diet) == 160 && NorthStar.menu(diet, ten, uneaten).get(1).what.contains("double serve") && NorthStar.food(nothing, ten, 600, diet).week.startsWith("Your weight is dropping"));
        diet.trend = 2;
        check("weight rises", NorthStar.menu(diet, ten, uneaten).get(1).what.contains("small serve") && NorthStar.food(nothing, ten, 600, diet).week.startsWith("Your weight is rising"));
        diet.train = 390;
        diet.wake = 345;
        eq("meals of a training day", meals(NorthStar.menu(diet, ten, uneaten)).substring(0, 65), "Before training 6:00 am 0, Breakfast after training 7:45 am 35, L");
        NorthStar.Star scr = NorthStar.screen(677, 150, 14, 7, 30, bed, 0, 4);
        eq("scrolling", scr.goal, "Keep Instagram and Facebook under 2h 00m today");
        check("nights on the phone", scr.week.contains("after midnight on 4") && scr.week.contains("9:00 pm"));
        eq("scrolling is used up", NorthStar.screen(677, 150, 130, 7, 30, null, 0, 0).goal, "No more Instagram or Facebook today");
        eq("little scrolling", NorthStar.screen(300, 5, 0, 7, 50, null, 90, 0).goal, "Put every screen away by 10:30 pm");
        check("gaming is named", NorthStar.screen(300, 5, 0, 7, 50, null, 90, 0).week.contains("played games for 1h 30m"));
        overview(ten);
    }

    /** A week in which everything is fine; the same as FINE in test_northstar.py. */
    static NorthStar.Signs fine() {
        NorthStar.Signs s = new NorthStar.Signs();
        for (int i = 0; i < 7; i++) {
            s.slept.add(460);
            s.wakes.add(390);
        }
        s.last = 460;
        s.full = 5;
        s.kcal = 2400;
        s.fibre = 32;
        s.kg = 80;
        s.trend = 0;
        s.sessions = 3;
        s.steps = 9000;
        s.screens = true;
        s.beforeBed = s.scroll = 0;
        s.strained = 0;
        return s;
    }

    /** A goal is the next thing to do, never a message that something is done. The same examples as on the Mac. */
    static void reached(NorthStar.Bed ten) {
        NorthStar.Star[] stars = new NorthStar.Star[NorthStar.COUNT];
        for (int i = 0; i < stars.length; i++) stars[i] = new NorthStar.Star("goal " + i, "", "", 0);
        List<NorthStar.Top> top = NorthStar.overview(fine(), stars);
        check("all fine: tonight is next", top.size() == 1 && top.get(0).about.length == 1 && top.get(0).about[0] == NorthStar.SLEEP);
        check("all fine: a full score", NorthStar.overall(NorthStar.scores(fine())) == 100);
        NorthStar.Signs s = fine();
        s.steps = 4000;
        s.fibre = 12;
        for (int i = 0; i < 7; i++) s.slept.set(i, 410);
        top = NorthStar.overview(s, stars);
        check("three things to do", top.size() == 3 && top.get(0).about[0] == NorthStar.FIBRE && top.get(1).about[0] == NorthStar.ACTIVITY && top.get(2).about[0] == NorthStar.SLEEP);
        stars[NorthStar.ACTIVITY] = NorthStar.activity(9000, java.util.Collections.nCopies(7, 4000), 1210);
        stars[NorthStar.FIBRE] = NorthStar.fibre(12, 31, 30);
        top = NorthStar.overview(s, stars);
        check("what is reached is no North Star", top.size() == 1 && top.get(0).about[0] == NorthStar.SLEEP);
        String[] calm = NorthStar.settled(s, stars);
        check("it is on the quiet line", "done today".equals(calm[NorthStar.ACTIVITY]) && "done today".equals(calm[NorthStar.FIBRE]) && "on track".equals(calm[NorthStar.FOOD]) && calm[NorthStar.SLEEP] == null);
        List<double[]> ate = new ArrayList<double[]>();
        for (double[] m : new double[][] {{0, 425, 600}, {0, 770, 600}, {0, 950, 300}, {0, 1100, 700}}) ate.add(m);
        NorthStar.Diet d = new NorthStar.Diet();
        d.wake = 360;
        d.kg = 80;
        NorthStar.Star meal = NorthStar.food(ate, ten, 1140, d);
        check("all meals logged", meal.goal.equals("Choose tomorrow's breakfast now") && meal.done.equals("done today") && meal.ways.length == 3);

        s = fine();
        for (int i = 0; i < 7; i++) s.slept.set(i, 340);
        s.wakes.set(3, 480);
        s.bad = 2;
        s.sessions = 1;
        s.fibre = 20;
        s.steps = 4000;
        s.strained = 1;
        s.trend = -3;
        s.late = 2;
        s.beforeBed = 30;
        s.lateNights = 2;
        s.scroll = 90;
        StringBuilder all = new StringBuilder();
        for (int k : NorthStar.ROUND) all.append(Math.round(NorthStar.scores(s)[k])).append(' ');
        eq("each factor's score", all.toString(), "53 70 33 50 70 67 55 50 41 ");
        check("the overall score", NorthStar.overall(NorthStar.scores(s)) == 55);
        s.full = 1;
        s.trend = s.steps = Double.NaN;
        s.screens = false;
        check("without the unknown ones", NorthStar.overall(NorthStar.scores(s)) == 52);
        check("too little for a score", NorthStar.overall(NorthStar.scores(new NorthStar.Signs())) == -1);
        int sum = 0;
        for (int p : NorthStar.POINTS) sum += p;
        check("100 points", sum == 100 && NorthStar.ROUND.length == NorthStar.COUNT);
    }

    /** The same examples as Healthbase's test_northstar.py and test_caffeine.py. */
    static void overview(NorthStar.Bed ten) {
        NorthStar.Star s = new NorthStar.Star("Rest today", "", "week", 0);
        NorthStar.Star[] stars = new NorthStar.Star[NorthStar.COUNT];
        java.util.Arrays.fill(stars, s);
        NorthStar.Signs none = new NorthStar.Signs();
        List<NorthStar.Top> top = NorthStar.overview(none, stars);
        check("three goals without any data", top.size() == 3 && top.get(0).level == NorthStar.UNKNOWN && top.get(0).ways.length > 0);
        NorthStar.Signs bad = new NorthStar.Signs();
        for (int i = 0; i < 6; i++) {
            bad.slept.add(340);
            bad.wakes.add(400);
        }
        bad.bad = 3;
        bad.sessions = 0;
        bad.gap = 12;
        bad.full = 5;
        bad.fibre = 10;
        bad.steps = 8000;
        top = NorthStar.overview(bad, stars);
        reached(ten);
        check("the worst sleep leads, with its cause", top.get(0).about[0] == NorthStar.SLEEP && top.get(0).about[1] == NorthStar.CAFFEINE && top.get(0).why.contains("5h 40m"));
        boolean trains = false, fibre = false;
        for (NorthStar.Top t : top) for (int k : t.about) {
            trains |= k == NorthStar.TRAIN;
            fibre |= k == NorthStar.FIBRE;
        }
        check("low fibre always has a place", trains && fibre);
        bad.rest = true;
        trains = false;
        for (NorthStar.Top t : NorthStar.overview(bad, stars)) trains |= t.about[0] == NorthStar.TRAIN && t.level > 0;
        check("a day marked as rest is not nagged about", !trains);
        eq("fibre goes up in steps", NorthStar.fibre(12, 4, 30).goal, "Reach 15 g of fibre today");
        eq("fibre reached", NorthStar.fibre(29, 31, 30).goal, "Choose a breakfast with fibre for tomorrow");
        List<double[]> nothing = new ArrayList<double[]>();
        NorthStar.Diet d = new NorthStar.Diet();
        d.fibreNow = 5;
        NorthStar.Star late = NorthStar.food(nothing, ten, 1170, d);
        eq("a missed dinner gets a light one", late.goal, "Have a light dinner by 8:00 pm");
        check("with what to eat", late.ways.length == 4 && late.ways[0].startsWith("An omelette") && late.ways[3].contains("25 g short on fibre") && app.openring.core.analysis.Goals.heading(late.goal).equals("What to eat"));
        List<double[]> dined = new ArrayList<double[]>();
        dined.add(new double[] {0, 1110, 700});
        eq("after dinner nothing big", NorthStar.food(dined, ten, 1170, d).goal, "No more big meals tonight");
        List<int[]> cups = new ArrayList<int[]>();
        cups.add(new int[] {0, 400, 272});
        eq("no more coffee: the next goal", NorthStar.caffeine(272, cups, null, 600, true).goal, "Keep pre-workout for morning sessions");
        cups.add(new int[] {1, 1200, 126});
        NorthStar.Star done = NorthStar.caffeine(272, cups, null, 600, true);
        check("late cups first", done.goal.startsWith("Have tomorrow's last coffee by") && done.why.contains("done with caffeine for today, at 272 mg") && done.ways.length == 2);
        for (String goal : new String[] {late.goal, done.goal, "Dim the lights and wind down now", "Move easily for 30 minutes today", "Open Healthbase once today", "Choose tomorrow's breakfast now", "Keep tomorrow under 400 mg of caffeine", "Log every coffee for seven days", "Reach 3,500 steps today", "Be in bed by 10:15 pm", "Do Bent Arm Strength today", "Reach 15 g of fibre today"})
            check("a picture for " + goal, !app.openring.core.analysis.Goals.badge(goal).equals("star"));
        eq("drinks in a note", cups("Chicken burger and a flat white at 1pm"), "Flat white 126, ");
        eq("two and double", cups("two coffees and a double shot espresso"), "Coffee 160, Double espresso 126, ");
        eq("nothing in these", cups("decaf latte, peppermint tea and coffee cake, no coffee") + cups("Steak with a teaspoon of salt"), "");
        List<FoodLog.Entry> notes = FoodLog.entries("p1|1798272000||0|Toast and a coffee", null);
        eq("a food note is a drink", CaffeineLog.fromFood(notes, ""), "1798272000|80|Coffee (from Food)");
        milk();
        check("logged twice, counted once", CaffeineLog.fromFood(notes, "1798273000|126|Double espresso").isEmpty() && !CaffeineLog.fromFood(notes, "1798273000|272|Pre Workout 101").isEmpty());
    }

    /** The same examples as test_milk_of_a_double_espresso on the Mac. */
    static void milk() {
        long t = 1798443000L;
        eq("coffee before the milk rule", milk("", (t - 3600) + "|126|Double espresso"), "");
        eq("milk with each", milk("", (t + 60) + "|126|Double espresso\n" + (t + 120) + "|126|Double espresso (Mac)\n" + (t + 180) + "|272|Pre Workout 101"), "80 80 ");
        eq("two in a food note", milk("", (t + 60) + "|252|Double espresso (from Food)\n" + (t + 60) + "|126|Espresso\n" + (t + 60) + "|126|"), "160 ");
        eq("milk is in the note", milk((t + 600) + "||0|Double espresso with milk", (t + 60) + "|126|Double espresso"), "");
        eq("milk of something else", milk((t + 600) + "||0|Porridge with milk", (t + 60) + "|126|Double espresso"), "80 ");
        eq("a note about another cup", milk((t + 7200) + "||0|Double espresso with milk", (t + 60) + "|126|Double espresso"), "80 ");
        java.time.ZoneId z = java.time.ZoneId.of("Australia/Perth");
        List<FoodLog.Entry> none = new ArrayList<FoodLog.Entry>();
        check("coffee alone is not a day of food", CaffeineLog.milk(none, (t + 60) + "|126|Double espresso", t, z).size() == 1 && CaffeineLog.milk(none, (t + 60) + "|126|Double espresso", t + 3 * 86400, z).isEmpty());
    }

    static String milk(String note, String log) {
        List<FoodLog.Entry> notes = note.isEmpty() ? new ArrayList<FoodLog.Entry>() : FoodLog.entries("p1|" + note, null);
        StringBuilder sb = new StringBuilder();
        for (FoodLog.Entry e : CaffeineLog.milk(notes, log, Long.MAX_VALUE, java.time.ZoneId.of("Australia/Perth"))) sb.append(Math.round(e.low)).append(' ');
        return sb.toString();
    }

    static String cups(String said) {
        StringBuilder sb = new StringBuilder();
        for (String[] d : CaffeineLog.inWords(said)) sb.append(d[0]).append(' ').append(d[1]).append(", ");
        return sb.toString();
    }

    static void trainingTimes() {
        java.time.ZoneId z = java.time.ZoneId.of("Australia/Perth");
        java.time.LocalDate mon = java.time.LocalDate.parse("2026-12-21");
        Training.Goal g = Training.goal("planche");
        List<Training.Entry> log = new ArrayList<Training.Entry>();
        List<NorthStar.Night> tired = nights(7, -120, 330, 430);
        tired.set(0, new NorthStar.Night(0, 60, 360, 290));
        NorthStar.Gym early = NorthStar.gym(nights(7, -120, 330, 430)), late = NorthStar.gym(nights(7, 60, 480, 400));
        check("start times follow sleep", early.start == 375 && late.start == 420 && NorthStar.gym(nights(0, 0, 0, 0)).start == 390 && NorthStar.gym(tired).start == 420);
        Training.Plan p = Training.recommend(log, mon, g, false, null, 0, z);
        check("Monday, Wednesday, Friday", p.sessions.toString().equals("[b, a, c]") && p.days.get(1).equals(mon.plusDays(2)) && p.days.get(2).equals(mon.plusDays(4)));
        Training.Plan off = Training.recommend(log, mon, g, false, null, 0, z, true);
        check("marked as not training", off.skipped && off.state == Training.Plan.LIGHT && off.goal.equals("Rest today, then Shoulder and Leg Strength on Wednesday") && off.why.contains("without training") && !off.why.contains("15 Minute"));
        check("a tired day is moved", Training.recommend(log, mon, g, true, null, 0, z).days.get(0).equals(mon.plusDays(2)));
        eq("in the morning", Training.recommend(log, mon, g, false, early, 300, z).goal, "Do Shoulder and Leg Strength today at 6:15 am");
        p = Training.recommend(log, mon, g, false, early, 700, z);
        check("later in the day", p.goal.equals("Do Shoulder and Leg Strength today") && p.why.contains("be done by 6:30 pm"));
        p = Training.recommend(log, mon, g, false, early, 1200, z);
        check("too late today", p.goal.equals("Rest today, then Shoulder and Leg Strength on Wednesday at 6:15 am") && p.why.contains("too late"));
        for (int i = 0; i < 14; i++) for (java.time.LocalDate d : Training.recommend(log, mon.plusDays(i), g, false, early, 300, z).days) check("no weekend training", d.getDayOfWeek().getValue() % 2 == 1 && d.getDayOfWeek().getValue() < 6);
        check("weekends stay free", Training.recommend(log, mon.plusDays(5), g, false, early, 300, z).why.contains("Weekends stay free"));
        NorthStar.Star s = NorthStar.sleep(nights(7, 60, 480, 400), 420);
        check("bedtime before a training day", s.goal.equals("Be in bed by 12:15 am") && s.why.contains("You train at 7:00 am tomorrow, so get up at 6:15 am"));
        check("bedtimes before later sessions", late.bedBefore(3) == -15 && early.bedBefore(0) == NorthStar.NEVER);
    }

    /** The same examples as test_bedtime.py on the Mac. */
    static void bedtime() {
        int[] t = {-120, -100, 360};
        eq("reminder title", Bedtime.title(t), "Be in bed by 10:00 pm");
        eq("reminder", Bedtime.text(t, 0, -1), "Put your ring on now. Set your alarm for 6:00 am.");
        eq("ring left off", Bedtime.text(t, 6, 80), "Put your ring on now. Its last night was 6 days ago. Set your alarm for 6:00 am.");
        eq("ring nearly empty", Bedtime.text(t, 6, 18), "Your ring has 18% left. Charge it now, then put it on for the night. Set your alarm for 6:00 am.");
        eq("no nights: title", Bedtime.title(null), "Wear your ring to bed tonight");
        eq("no nights", Bedtime.text(null, -1, -1), "Put your ring on now. It has no night from the last two weeks.");
        check("goal", Bedtime.goal(t) == -120 && Bedtime.goal(null) == -120 && Bedtime.goal(new int[] {30, 45, 480}) == 30);
    }

    /** One meal logged more than once: the lines from the Mac, and what is settled here. */
    static void sameMeal() {
        String mac = FoodLog.HEAD + "\ne|m1|1000|100|200|0|Toast||toast\ne|p2|1100|100|200|0|Toast||more toast\ne|p3|1200|300|400|0|Soup||soup\ns|m1|p2", own = "p2|1100||0|more toast";
        List<FoodLog.Entry> all = FoodLog.entries(own, mac);
        List<List<FoodLog.Entry>> g = FoodLog.repeats(own, mac, all);
        check("found, oldest first", g.size() == 1 && g.get(0).size() == 2 && g.get(0).get(0).id.equals("m1"));
        String gone = FoodLog.change(own, g.get(0).get(0), null, 2000);
        check("one removed", FoodLog.repeats(gone, mac, FoodLog.entries(gone, mac)).isEmpty());
        String kept = FoodLog.apart(own, g.get(0), 2000);
        check("kept", FoodLog.repeats(kept, mac, FoodLog.entries(kept, mac)).isEmpty() && FoodLog.entries(kept, mac).size() == 3);
        check("told to the Mac", FoodLog.toCsv(kept).contains("\na,m1,2000,,\n") && FoodLog.toCsv(kept).contains("\na,p2,2000,,\n"));
        kept = FoodLog.change(FoodLog.add(kept, 3000000, "tea"), all.get(0), 350, 3000);
        check("remembered after other changes", FoodLog.repeats(kept, mac, FoodLog.entries(kept, mac)).isEmpty());
        check("nothing without the Mac", FoodLog.repeats(own, null, all).isEmpty());
        // a deleted note comes back as a new one at its old time, with the number typed in for it
        String log = FoodLog.add("", 1000000000L, "Two eggs"), del = FoodLog.change(log, FoodLog.entries(log, null).get(0), null, 1000001);
        FoodLog.Entry egg = FoodLog.entries(FoodLog.change(log, FoodLog.entries(log, null).get(0), 150, 1000001), null).get(0);
        check("deleted", FoodLog.entries(del, null).isEmpty());
        List<FoodLog.Entry> again = FoodLog.entries(FoodLog.restore(del, egg, 1000100000L), FoodLog.HEAD + "\ng|p1000000000");
        check("restored", again.size() == 1 && again.get(0).said.equals("Two eggs") && again.get(0).at == 1000000 && again.get(0).low == 150);
        // what came in from the Mac
        Map<String, String[]> had = new LinkedHashMap<String, String[]>(), has = new LinkedHashMap<String, String[]>();
        check("nothing new", News.fresh(had, has) == null);
        has.put("m1", new String[] {"Two eggs logged on your Mac.", "food"});
        eq("one new log", News.fresh(had, has)[0], "Two eggs logged on your Mac.");
        has.put("w1", new String[] {"75.0 kg logged on your Mac.", "body"});
        eq("two new logs", String.join(" ", News.fresh(had, has)), "2 new entries came in from your Mac. overview");
        check("no news twice", News.fresh(has, has) == null);
        String knows = FoodLog.HEAD + "\ne|p1000000000|1000000|140|170|0|Boiled egg||Two eggs";
        List<FoodLog.Entry> waiting = FoodLog.entries(log, null), done = FoodLog.entries(log, knows);
        eq("calories came in", News.estimated(waiting, done)[0], "Two eggs: 140 to 170 kcal.");
        check("typed calories are no news", News.estimated(waiting, Collections.singletonList(egg)) == null && News.estimated(done, done) == null);
        eq("a long note is cut", News.brief("Porridge with banana, a spoon of honey, a flat white and two slices of toast"), "Porridge with banana, a spoon of honey, a flat white and two\u2026");
    }

    /** The same examples as test_mornings.py on the Mac. */
    static void mornings() {
        List<NorthStar.Night> week = nights(7, -90, 422, 480);
        NorthStar.Star s = NorthStar.sleep(week);
        check("in bed, asleep, up", s.goal.equals("Be in bed by 10:30 pm") && java.util.Arrays.equals(s.times, new int[] {-90, -70, 420}));
        check("an alarm to set", s.ways[0].equals("Set your alarm for 7:00 am and put your phone across the room.") && s.ways[1].startsWith("From 9:30 pm"));
        check("no nights, no times", NorthStar.sleep(new ArrayList<NorthStar.Night>()).times == null);
        s = NorthStar.sleep(week, NorthStar.NEVER, 1200, new NorthStar.Morning(420, 360, "Site visit"));
        check("an early appointment", s.why.contains("You have \u201cSite visit\u201d at 7:00 am tomorrow, so get up at 6:00 am.") && s.times[2] == 360 && s.times[0] < -90);
        check("after midnight it is today", NorthStar.sleep(week, NorthStar.NEVER, 60, new NorthStar.Morning(420, 360, "Site visit")).why.contains("at 7:00 am today"));
        s = NorthStar.sleep(week, NorthStar.NEVER, 1200, new NorthStar.Morning(600, 540, "Call"));
        check("a late one leaves the night alone", s.why.contains("You usually wake around 7:00 am") && s.why.contains("Your first appointment tomorrow, \u201cCall\u201d at 10:00 am, leaves you enough time."));
        s = NorthStar.sleep(week, 420, 1200, new NorthStar.Morning(480, 420, "Call"));
        check("training is earlier", s.why.contains("You train at 7:00 am tomorrow, so get up at 6:15 am.") && s.why.contains("leaves you enough time"));
    }

    static void sleepSounds() {
        java.time.ZoneId z = java.time.ZoneId.of("Australia/Perth");
        double m = java.time.LocalDate.parse("2026-12-24").atStartOfDay(z).toEpochSecond(), h = 3600, now = m + 14 * h;
        String brave = "com.brave.browser", insta = "com.instagram.android";
        java.util.Map<String, List<double[]>> apps = new java.util.HashMap<String, List<double[]>>();
        apps.put(brave, ranges(m + 0.55 * h, m + 3.1 * h));
        List<double[]> left = ScreenTime.sleepSounds(apps, ranges(m + 0.55 * h, m + 3.1 * h), now, z);
        check("left playing and nothing after it", left.size() == 1 && left.get(0)[1] == m + 3.1 * h);
        List<double[]> used = ranges(m + 0.55 * h, m + 3.1 * h);
        used.add(new double[] {m + 3.2 * h, m + 3.5 * h});
        check("the phone used right after it is watching", ScreenTime.sleepSounds(apps, used, now, z).isEmpty());
        check("not known until an hour has passed", ScreenTime.sleepSounds(apps, ranges(m + 0.55 * h, m + 3.1 * h), m + 3.5 * h, z).isEmpty());
        apps.put(brave, ranges(m + 2 * h, m + 6 * h));
        used = ranges(m + 2 * h, m + 6 * h);
        used.add(new double[] {m + 6.01 * h, m + 6.5 * h});
        check("three hours played until waking up", ScreenTime.sleepSounds(apps, used, now, z).size() == 1);
        apps.put(brave, ranges(m + 8 * h, m + 12 * h));
        check("a film in the day is watching", ScreenTime.sleepSounds(apps, ranges(m + 8 * h, m + 12 * h), now, z).isEmpty());
        apps.clear();
        apps.put(insta, ranges(m + 0.5 * h, m + 4 * h));
        check("scrolling is never sleep sounds", ScreenTime.sleepSounds(apps, ranges(m + 0.5 * h, m + 4 * h), now, z).isEmpty());
    }

    static void sharedSettings() {
        java.util.Map<String, long[]> mac = app.openring.core.SharedSettings.parse("{\"age\": [41, 1000], \"height\": [999, 5], \"new\": [1, 1], \"screen_goal\": [120, 9000]}");
        check("shared settings: unknown names and wrong values left out", mac.size() == 2 && mac.get("age")[0] == 41);
        java.util.Map<String, Integer> now = new java.util.HashMap<String, Integer>();
        now.put("age", 35);
        now.put("screen_goal", 180);
        java.util.Map<String, long[]> none = new java.util.TreeMap<String, long[]>(), mine = app.openring.core.SharedSettings.note(none, now, 2000);
        eq("shared settings: first note is old", app.openring.core.SharedSettings.toJson(mine), "{\"age\": [35, 1], \"screen_goal\": [180, 1]}");
        now.put("age", 36);
        mine = app.openring.core.SharedSettings.note(mine, now, 2000);
        java.util.Map<String, long[]> news = app.openring.core.SharedSettings.newer(mine, mac, 5000);
        check("shared settings: the newest change wins, never from the future", news.size() == 1 && news.get("screen_goal")[0] == 120 && news.get("screen_goal")[1] == 5000);
        eq("shared settings: read back", app.openring.core.SharedSettings.toJson(app.openring.core.SharedSettings.parse(app.openring.core.SharedSettings.toJson(mine))), app.openring.core.SharedSettings.toJson(mine));
    }

    /** The watch: entries once only, heart rates, and which reminders are still due. */
    static void watchApp() {
        app.openring.core.CarQuick.Log q = app.openring.core.CarQuick.read("A double espresso, please");
        check("car quick: a known drink", q != null && q.kind.equals("caffeine") && q.a == 126);
        q = app.openring.core.CarQuick.read("I just had a pre-workout");
        check("car quick: pre-workout", q != null && q.kind.equals("caffeine") && q.a == 272);
        check("car quick: a drink with anything else stays a note", app.openring.core.CarQuick.read("Double espresso and two eggs") == null && app.openring.core.CarQuick.read("Two double espressos") == null && app.openring.core.CarQuick.read("Coffee") == null);
        q = app.openring.core.CarQuick.read("I weigh 74 point 2 kilos");
        check("car quick: a weight as it is spoken", q != null && q.kind.equals("weight") && q.a == 74.2);
        q = app.openring.core.CarQuick.read("Weight 75");
        check("car quick: a weight without a unit", q != null && q.a == 75);
        check("car quick: a bare number or an impossible weight is not a weight", app.openring.core.CarQuick.read("74") == null && app.openring.core.CarQuick.read("weight 740 kilos") == null && app.openring.core.CarQuick.read("I lifted 80 kilos three times") == null);
        q = app.openring.core.CarQuick.read("Blood pressure 112 over 71, pulse 58");
        check("car quick: a blood pressure", q != null && q.kind.equals("pressure") && q.a == 112 && q.b == 71 && q.c == 58);
        q = app.openring.core.CarQuick.read("blood pressure 112/71");
        check("car quick: with a slash", q != null && q.a == 112 && q.b == 71 && q.c == 0);
        check("car quick: an upper number below the lower one is not logged", app.openring.core.CarQuick.read("blood pressure 70 over 110") == null);
        q = app.openring.core.CarQuick.read("Same breakfast");
        check("car quick: the same breakfast", q != null && q.kind.equals("food") && q.a == 240 && q.b == 660 && q.name.equals("breakfast"));
        q = app.openring.core.CarQuick.read("the usual");
        check("car quick: the usual, by the clock", q != null && q.kind.equals("food") && q.a == -1);
        check("car quick: the last coffee", app.openring.core.CarQuick.read("That was my last coffee").kind.equals("mark") && app.openring.core.CarQuick.read("no more caffeine today").kind.equals("mark"));
        check("car quick: take that back", app.openring.core.CarQuick.read("Take that back").kind.equals("back") && app.openring.core.CarQuick.read("undo").kind.equals("back") && app.openring.core.CarQuick.read("Scratch that.").kind.equals("back"));
        check("car quick: a sentence about taking something back is a note", app.openring.core.CarQuick.read("I had to take the bike back to the shop") == null);
        check("car quick: nothing said", app.openring.core.CarQuick.read("") == null && app.openring.core.CarQuick.read(null) == null);
        String[] meals = {"Oats with berries", "Chicken and rice", "oats with berries!", "Two eggs on toast", "Chicken and rice"};
        int[] mins = {450, 780, 460, 440, 1150};
        eq("car quick: the breakfast eaten most often", app.openring.core.CarQuick.usual(meals, mins, 240, 660, 0), "Oats with berries");
        eq("car quick: the usual around now", app.openring.core.CarQuick.usual(meals, mins, -1, -1, 800), "Chicken and rice");
        check("car quick: no usual dinner at lunch time is not made up", app.openring.core.CarQuick.usual(meals, mins, 900, 1000, 0) == null);
        eq("car quick: said back", app.openring.core.CarQuick.done(app.openring.core.CarQuick.read("double espresso"), null), "Logged: Double espresso, 126 mg of caffeine. Say take that back to undo.");
        eq("car quick: no usual meal", app.openring.core.CarQuick.done(app.openring.core.CarQuick.read("same lunch"), null), "No usual lunch found yet, so nothing is logged. Say what you had.");
        eq("car quick: nothing to take back", app.openring.core.CarQuick.back(null), "There is nothing from this drive to take back.");
        check("car ask: what was eaten is a note", app.openring.core.CarAsk.topic("Two eggs and a coffee at 8") == null && app.openring.core.CarAsk.topic("I slept badly and my weight is 74 kilos") == null && app.openring.core.CarAsk.topic("") == null && app.openring.core.CarAsk.topic(null) == null);
        eq("car ask: sleep", app.openring.core.CarAsk.topic("How did I sleep last night?"), "Sleep");
        eq("car ask: fibre, either spelling", app.openring.core.CarAsk.topic("how much fiber have I had"), "Fibre");
        eq("car ask: steps", app.openring.core.CarAsk.topic("How many steps today"), "Steps");
        eq("car ask: blood pressure before heart rate", app.openring.core.CarAsk.topic("What's my blood pressure"), "Blood pressure");
        eq("car ask: heart rate", app.openring.core.CarAsk.topic("what is my resting heart rate"), "Resting HR");
        eq("car ask: coffee", app.openring.core.CarAsk.topic("Can I have another coffee"), "Caffeine");
        eq("car ask: score", app.openring.core.CarAsk.topic("What's my score"), "score");
        eq("car ask: the workout", app.openring.core.CarAsk.topic("What is my workout today"), "workout");
        eq("car ask: the next goal", app.openring.core.CarAsk.topic("What should I do next"), "goal");
        eq("car ask: calories", app.openring.core.CarAsk.topic("How many calories have I eaten"), "Food");
        eq("car ask: a question it cannot answer is said so, and not saved", app.openring.core.CarAsk.topic("What is the capital of France"), "unknown");
        eq("car ask: a number with its line", app.openring.core.CarAsk.number("Sleep", "7 h 24 min", "last night"), "Sleep: 7 h 24 min, last night.");
        eq("car ask: of a goal", app.openring.core.CarAsk.number("Fibre", "18 g", "of 30 g"), "Fibre: 18 g of 30 g.");
        eq("car ask: resting heart rate in words", app.openring.core.CarAsk.number("Resting HR", "52", "beats per minute"), "Resting heart rate: 52 beats per minute.");
        eq("car ask: no number is not made up", app.openring.core.CarAsk.number("Steps", "--", "today"), "There is no number for steps yet.");
        eq("car ask: the score", app.openring.core.CarAsk.score(74), "Your score today is 74 of 100.");
        eq("car ask: no score yet", app.openring.core.CarAsk.score(-1), "There is no score yet today.");
        eq("car ask: a goal and why", app.openring.core.CarAsk.goal("Reach 30 g of fibre today", "You have 18 g."), "Reach 30 g of fibre today. You have 18 g.");
        check("car ask: a week is asked for", app.openring.core.CarAsk.week("How was my sleep this week") && app.openring.core.CarAsk.week("What is my average heart rate") && !app.openring.core.CarAsk.week("How did I sleep"));
        double nan = Double.NaN;
        eq("car ask: sleep over a week", app.openring.core.CarAsk.week("Sleep", new double[] {400, 380, nan, 450, 470, 410, 444}), "Sleep in the last 7 days: 7 h 6 min a night on average, from 6 h 20 min to 7 h 50 min, over 6 days.");
        eq("car ask: steps over a week", app.openring.core.CarAsk.week("Steps", new double[] {8000, 10000, nan, nan, nan, nan, nan}), "Steps in the last 7 days: 9,000 steps a day on average, from 8,000 steps to 10,000 steps, over 2 days.");
        eq("car ask: a day without caffeine counts as a day", app.openring.core.CarAsk.week("Caffeine", new double[] {0, 126, 126, 0, 252, 126, 126}), "Caffeine in the last 7 days: 108 mg a day on average, from 0 mg to 252 mg, over 7 days.");
        eq("car ask: an empty week", app.openring.core.CarAsk.week("HRV", new double[] {nan, nan, nan, nan, nan, nan, nan}), "There are no numbers for hrv in the last 7 days.");
        check("car ask: a number that is not kept by the day says so", app.openring.core.CarAsk.week("Fibre", null).contains("only there for today"));
        check("car ask: which numbers have a week", app.openring.core.CarAsk.byDay("Sleep") && app.openring.core.CarAsk.byDay("Resting HR") && !app.openring.core.CarAsk.byDay("Fibre") && !app.openring.core.CarAsk.byDay("Weight"));
        eq("car ask: no day at all", app.openring.core.CarAsk.week("Sleep", new double[0]), "There are no numbers for sleep in the last 7 days.");
        check("car: where to speak when the app cannot listen", app.openring.core.CarNote.VIA_MESSAGE.contains("Healthbase message"));
        eq("car: a reminder as one message", app.openring.core.CarNote.reminder("Lunch?", "Say what you had"), "Lunch? Say what you had");
        eq("car: a reminder with a plain title", app.openring.core.CarNote.reminder("Fibre", "About 12 g to go."), "Fibre. About 12 g to go.");
        eq("car brief: what is known", app.openring.core.CarAsk.brief("7 h 24 min", "last night", "Reach 30 g of fibre today", "Push today at 5:30 pm"), "Good morning. You slept 7 h 24 min. Today: Reach 30 g of fibre today. Push today at 5:30 pm.");
        eq("car brief: no sleep number is left out", app.openring.core.CarAsk.brief("--", "", "Wear your ring to bed tonight.", ""), "Good morning. Today: Wear your ring to bed tonight.");
        check("car brief: nothing known, nothing said", app.openring.core.CarAsk.brief("--", null, "", null) == null);
        check("car: only a phone on the car's screen counts", app.openring.core.CarNote.driving(2) && !app.openring.core.CarNote.driving(0) && !app.openring.core.CarNote.driving(1) && !app.openring.core.CarNote.driving(7));
        eq("car: the answer says what was saved", app.openring.core.CarNote.answer("  two eggs \n and a coffee "), "Saved: two eggs and a coffee. Answer again for another note.");
        check("car: nothing heard is not called saved", !app.openring.core.CarNote.answer("  ").startsWith("Saved") && !app.openring.core.CarNote.answer(null).startsWith("Saved"));
        String longNote = app.openring.core.CarNote.answer(new String(new char[300]).replace('\0', 'a'));
        check("car: a long note is read out short", longNote.length() < 130 && longNote.contains("\u2026"));
        eq("watch update: the same version", app.openring.core.WatchUpdate.compare("1.86", "1.86"), 0);
        check("watch update: 1.9 is older than 1.86, numbers are not read as decimals", app.openring.core.WatchUpdate.compare("1.9", "1.86") < 0);
        check("watch update: a higher first number wins", app.openring.core.WatchUpdate.compare("2.0", "1.99") > 0);
        eq("watch update: a missing part counts as 0", app.openring.core.WatchUpdate.compare("1.86", "1.86.0"), 0);
        eq("watch update: letters after a number are left out", app.openring.core.WatchUpdate.compare("1.86-test", " 1.86 "), 0);
        check("watch update: an older watch is behind", app.openring.core.WatchUpdate.behind("1.85", "1.86"));
        check("watch update: a newer or equal watch is not behind", !app.openring.core.WatchUpdate.behind("1.86", "1.86") && !app.openring.core.WatchUpdate.behind("1.87", "1.86"));
        check("watch update: nothing is claimed before the phone has said its version", !app.openring.core.WatchUpdate.behind("1.85", "") && !app.openring.core.WatchUpdate.behind("1.85", null));
        eq("watch update: before the phone answered", app.openring.core.WatchUpdate.text("1.85", "")[0], "Check for updates");
        eq("watch update: the watch is older", app.openring.core.WatchUpdate.text("1.85", "1.86")[0], "Update your watch");
        check("watch update: both versions are named", app.openring.core.WatchUpdate.text("1.85", "1.86")[1].contains("1.85") && app.openring.core.WatchUpdate.text("1.85", "1.86")[1].contains("1.86"));
        eq("watch update: the phone is older", app.openring.core.WatchUpdate.text("1.87", "1.86")[0], "Update your phone");
        eq("watch update: the same", app.openring.core.WatchUpdate.text("1.86", "1.86")[0], "Up to date");
        String log = app.openring.core.WatchLedger.add("", "w1766700000001", "tell", "t5");
        log = app.openring.core.WatchLedger.add(log, "w1766700000002", "caffeine", "1766700000|126|Double espresso");
        eq("watch: an entry is known by its id", app.openring.core.WatchLedger.find(log, "w1766700000001")[1], "t5");
        eq("watch: the key may hold bars", app.openring.core.WatchLedger.find(log, "w1766700000002")[1], "1766700000|126|Double espresso");
        check("watch: a new entry is not known", app.openring.core.WatchLedger.find(log, "w1766700000003") == null);
        check("watch: only its own ids", app.openring.core.WatchLedger.valid("w1766700000001") && !app.openring.core.WatchLedger.valid("w1|x") && !app.openring.core.WatchLedger.valid(null));
        for (int i = 0; i < 700; i++) log = app.openring.core.WatchLedger.add(log, "w" + (2000000000000L + i), "food", "p" + i);
        check("watch: old entries are forgotten, new ones stay", app.openring.core.WatchLedger.find(log, "w1766700000001") == null && app.openring.core.WatchLedger.find(log, "w2000000000699") != null);
        java.util.List<long[]> hr = new java.util.ArrayList<long[]>();
        hr.add(new long[] {1000065, 90});
        hr.add(new long[] {1000070, 0});
        hr.add(new long[] {9000000, 90});
        String beats = app.openring.core.WatchLedger.heart("900000|60\n1000020|70", hr, 1000100);
        eq("watch: a minute has one heart rate, nothing impossible, old ones go", beats, "1000020|90");

        java.util.Map<String, Integer> set = new java.util.HashMap<String, Integer>();
        for (String[] s : app.openring.core.WatchSettings.ALL) set.put(s[0], Integer.parseInt(s[3]));
        app.openring.core.WatchReminders.Now n = new app.openring.core.WatchReminders.Now();
        n.minute = 540;
        n.weekday = 7;
        n.fibre = 10;
        n.fibreGoal = 30;
        n.coffeeUntil = 13 * 60;
        n.trainTomorrow = 390;
        eq("watch: a quiet Sunday", about(set, n), "food@570 coffee@750 food@840 fibre@1020 food@1200");
        n.meals.add(500);
        n.noCoffee = true;
        n.fibre = 31;
        eq("watch: what is done is not asked", about(set, n), "food@840 food@1200");
        n.minute = 600;
        n.meals.add(700);
        eq("watch: an early lunch answers lunch", about(set, n).contains("food@840") + "", "false");
        n.minute = 1260;
        eq("watch: tomorrow is planned too, without the quiet hours", about(set, n), "food@2010 coffee@2190 food@2280 fibre@2460 food@2640");
        set.put("w_quiet_to", 300);
        check("watch: the workout of tomorrow morning", about(set, n).startsWith("train@1800 "));
        set.put("w_weight", 420);
        check("watch: weighing on Monday", about(set, n).contains("weight@1860"));
        set.put("w_weight_day", 2);
        check("watch: not on Tuesday", !about(set, n).contains("weight"));
        set.put("w_quiet_from", 0);
        n.minute = 1200;
        set.put("w_dinner", 1380);
        check("watch: no quiet hours, a late dinner", about(set, n).startsWith("food@1380"));
        set.put("w_on", 0);
        eq("watch: switched off", about(set, n), "");
        java.util.Map<String, long[]> shared = app.openring.core.SharedSettings.parse("{\"w_send\": [6, 50], \"w_buzz\": [3, 50]}");
        check("watch: settings are shared and checked", shared.size() == 1 && shared.get("w_send")[0] == 6);
    }

    static String about(java.util.Map<String, Integer> set, app.openring.core.WatchReminders.Now n) {
        StringBuilder sb = new StringBuilder();
        for (app.openring.core.WatchReminders.Reminder r : app.openring.core.WatchReminders.due(set, n)) sb.append(sb.length() == 0 ? "" : " ").append(r.about).append('@').append(r.at);
        return sb.toString();
    }

    static void screens() {
        java.time.ZoneId z = java.time.ZoneId.of("Australia/Perth");
        java.time.LocalDate day = java.time.LocalDate.parse("2026-12-24");
        double m = day.atStartOfDay(z).toEpochSecond(), h = 3600;
        java.util.Map<String, List<double[]>> apps = new java.util.HashMap<String, List<double[]>>();
        apps.put("com.instagram.android", ranges(m + 9 * h, m + 10 * h));
        apps.put("com.Slack", ranges(m + 10 * h, m + 12 * h));
        AllScreens s = new AllScreens(ranges(m + 9 * h, m + 11.5 * h), m, apps, ranges(m + 9.5 * h, m + 13 * h), m, ranges(m + 18 * h, m + 21 * h), z);
        AllScreens.Day d = s.days(day, 1)[0];
        check("two screens at once count once", d.phone == 150 && d.mac == 210 && d.total == 240 && d.both == 120 && d.scroll == 60 && d.game == 180);
        List<AllScreens.Timeline> t = s.timeline(day, 3, ranges(m + 12 * h, m + 13 * h), new ArrayList<double[]>(), ranges(m + 1 * h, m + 3 * h));
        check("no days before the first data", t.size() == 1);
        double[] k = t.get(0).total;
        check("kinds: fun before work, each minute once", k[1] == 120 && k[0] == 120 && k[2] == 0 && k[3] == 180);
        check("sleep sounds have their own kind", k[AllScreens.REST] == 120);
        double[][][] q = t.get(0).slots;
        check("lanes by quarter hour", q[0].length == 96 && q[1][36][1] == 15 && q[1][44][0] == 15 && q[1][46][0] == 0 && q[0][38][0] == 15 && q[0][48][1] == 15 && q[2][72][3] == 15 && q[2][84][3] == 0);
        double now = m + 23 * h;
        double[] g = AllScreens.session(day, 1080, 1260, now, z);
        check("session from two times", g[0] == m + 18 * h && g[1] == m + 21 * h);
        check("past midnight ends the next day", AllScreens.session(day.minusDays(1), 1320, 60, now, z)[1] == m + h);
        check("no session in the future, over 12 hours or without length", AllScreens.session(day, 1320, 1410, now, z) == null
                && AllScreens.session(day, 60, 840, now, z) == null && AllScreens.session(day, 60, 60, now, z) == null);
        List<double[]> log = AllScreens.games("start,stop\n100,200\nbad,1\n300,\n500,400\n");
        check("gaming log without the damaged rows", log.size() == 2 && Double.isNaN(log.get(1)[1]));
        eq("gaming log written back", AllScreens.toCsv(log), "start,stop\n100,200\n300,\n");
        check("a forgotten timer stops after 12 hours", AllScreens.played(log, 1e6).get(1)[1] == 300 + 12 * 3600);
    }

    static List<double[]> ranges(double... v) {
        List<double[]> out = new ArrayList<double[]>();
        for (int i = 0; i < v.length; i += 2) out.add(new double[] {v[i], v[i + 1]});
        return out;
    }

    /** The same rules as Healthbase's test_stress.py. */
    static void stress() {
        java.time.ZoneId z = java.time.ZoneId.of("Australia/Perth");
        java.time.LocalDate day = java.time.LocalDate.parse("2026-12-26");
        List<long[]> log = Stress.fromCsv("ts,level\n2026-12-25T20:00:00,5\n2026-12-26T09:00:00,2\n2026-12-26T20:00:00,4\n2026-12-26T21:00:00,9\nbad,1\n", z);
        java.util.Map<java.time.LocalDate, Integer> felt = Stress.daily(log, z);
        check("the last answer of a day counts", log.size() == 3 && felt.size() == 2 && felt.get(day) == 4 && felt.get(day.minusDays(1)) == 5);
        check("answers written back", Stress.fromCsv(Stress.toCsv(log, z), z).size() == 3);
        double nan = Double.NaN;
        double[] usual = {50, 52, 48, 50, 54, 46, 50, nan};
        check("seven nights needed", Double.isNaN(Stress.distance(new double[] {50, 51, 52, 53, 54, 55}, 60)) && Stress.distance(usual, 50) == 0);
        check("far from the usual", Math.abs(Stress.distance(usual, 53) - 3 / (1.4826 * 2)) < 1e-9 && Stress.distance(usual, 90) == 4);
        check("a lower HRV is more load", Stress.raised(new double[] {Stress.load(0, -2), Stress.load(1, -2), 1.2, nan}) == 2);
        check("no night is not a calm night", Stress.raised(new double[] {nan, nan, nan, nan}) == -1);
        java.util.Set<String> texts = new java.util.HashSet<String>();
        for (int f : new int[] {0, 2, 5}) for (int s : new int[] {-1, 0, 3}) texts.add(Stress.advice(f, s));
        check("advice for each case", texts.size() == 7 && Stress.advice(3, 0).equals(Stress.advice(2, 1)));
        java.util.Map<java.time.LocalDate, Integer> f7 = new java.util.HashMap<java.time.LocalDate, Integer>();
        java.util.Map<java.time.LocalDate, Double> v7 = new java.util.HashMap<java.time.LocalDate, Double>();
        int[] levels = {5, 5, 4, 1, 2, 3, 1};
        for (int i = 0; i < 7; i++) {
            f7.put(day.plusDays(i), levels[i]);
            v7.put(day.plusDays(i), i < 3 ? 300.0 : 400.0);
        }
        double[] c = Stress.compare(f7, v7);
        check("stressful days against the others", c[0] == 300 && c[1] == 400);
        v7.remove(day);
        check("three of each needed", Stress.compare(f7, v7) == null);
    }

    static void bloodPressure() {
        java.time.ZoneId z = java.time.ZoneId.of("Australia/Perth");
        java.time.LocalDate day = java.time.LocalDate.parse("2026-12-26");
        check("a reading typed", BloodPressure.parse("120", " 80 ", "")[0] == 120 && Double.isNaN(BloodPressure.parse("120", "80", "")[2]) && BloodPressure.parse("120", "80", "62")[2] == 62);
        check("no reading", BloodPressure.parse("80", "120", "") == null && BloodPressure.parse("300", "80", "") == null && BloodPressure.parse("", "80", "") == null
                && BloodPressure.parse("120", "80", "500") == null && BloodPressure.parse("120.5", "80", "") == null);
        java.time.ZonedDateTime now = day.atTime(18, 0).atZone(z);
        Object[][] said = { // the same examples as Healthbase's test_pressure.py
            {"120 over 80", "120 80 NaN 0"}, {"120/80", "120 80 NaN 0"}, {"118 75 64", "118 75 64 0"}, {"12080", "120 80 NaN 0"},
            {"My blood pressure is 120 over 80, pulse 62, at 7 am", "120 80 62 07:00"}, {"One twenty over eighty", "120 80 NaN 0"},
            {"one hundred and eighteen over seventy-five pulse sixty two", "118 75 62 0"}, {"one oh five over sixty heart rate of fifty eight", "105 60 58 0"},
            {"ninety eight over sixty one 72 bpm", "98 61 72 0"}, {"95 on 60 at 7:30 a.m.", "95 60 NaN 07:30"}, {"110 over 70 at seven thirty am", "110 70 NaN 07:30"},
            {"110 over 70 at 16:05", "110 70 NaN 16:05"}, {"110 over 70 at 9 pm", "110 70 NaN 21:00 yesterday"}, {"yesterday at 8 pm 121 over 79", "121 79 NaN 20:00 yesterday"}};
        for (Object[] e : said) {
            double[] r = BloodPressure.inWords((String) e[0], now);
            java.time.ZonedDateTime t = r == null ? null : java.time.Instant.ofEpochSecond((long) r[3]).atZone(z);
            eq("a reading said: " + e[0], r == null ? "" : (int) r[0] + " " + (int) r[1] + " " + (Double.isNaN(r[2]) ? "NaN" : String.valueOf((int) r[2])) + " " + (r[3] == 0 ? "0" : t.toLocalTime() + (t.toLocalDate().equals(day) ? "" : " yesterday")), e[1]);
        }
        for (String no : new String[] {"", "120", "80 over 120", "my blood pressure was fine", "120 over 80 over 60 over 50", "300 over 80"}) check("no reading in: " + no, BloodPressure.inWords(no, now) == null);
        String csv = "ts,sys,dia,pulse\n2026-12-25T07:00:00,130,82,60\n2026-12-25T07:00:01,126,80,\n2026-12-26T07:00:00,120,78,58\n";
        List<double[]> log = BloodPressure.fromCsv(csv + "2026-12-26T07:02:00,80,120,\nbad,120,80,\n", z);
        eq("readings written back without the damaged rows", BloodPressure.toCsv(log, z), csv);
        check("the week's averages", java.util.Arrays.equals(BloodPressure.week(log, day, z), new double[] {125, 80, 59, 3, 2}) && BloodPressure.week(log, day.plusDays(30), z) == null);
        check("two readings in one second both stay", BloodPressure.free(log, log.get(0)[0]) == log.get(0)[0] + 2);
        check("at or above the limit", BloodPressure.advice(new double[] {135, 70, 60, 6, 3}).contains("at or above") && BloodPressure.high(new double[] {120, 85, 60, 6, 3}));
        check("below, low, too few days and none", BloodPressure.advice(new double[] {134, 84, 60, 6, 3}).contains("is below 135/85") && BloodPressure.advice(new double[] {89, 65, 60, 6, 3}).contains("low side")
                && BloodPressure.advice(new double[] {150, 95, 60, 4, 2}).contains("at least 3 days") && !BloodPressure.high(new double[] {150, 95, 60, 4, 2}) && BloodPressure.advice(null).startsWith("No reading"));
        check("measure again", BloodPressure.urgent(180, 80) && BloodPressure.urgent(150, 110) && !BloodPressure.urgent(179, 109));
    }

    static void bodyWeight() {
        java.time.ZoneId z = java.time.ZoneId.of("Australia/Perth");
        java.time.LocalDate day = java.time.LocalDate.parse("2026-12-26");
        check("weight typed", BodyWeight.parse("74,6") == 74.6 && Double.isNaN(BodyWeight.parse("20")) && Double.isNaN(BodyWeight.parse("x")));
        List<double[]> log = BodyWeight.fromCsv("ts,kg\n2026-12-10T07:00:00,76\n2026-12-20T07:00:00,75\n2026-12-26T07:00:00,74\nbad,70\n2026-12-26T07:00:00,900\n", z);
        check("weights read without the damaged rows", log.size() == 3);
        check("7 day average and change", BodyWeight.average(log, day, z) == 74.5 && BodyWeight.change(log, day, 14, z) == -1.5
                && Double.isNaN(BodyWeight.change(log, day, 60, z)));
        eq("weights written back", BodyWeight.toCsv(log, z).split("\n")[1], "2026-12-10T07:00:00,76.0");
    }

    static void combine() {
        double none = Double.NaN;
        check("both devices: average", app.openring.core.analysis.Combine.average(420, 400) == 410);
        check("one device: its own value", app.openring.core.analysis.Combine.average(none, 72) == 72
                && app.openring.core.analysis.Combine.average(50, none) == 50);
        check("no device: no value", Double.isNaN(app.openring.core.analysis.Combine.average(none, none)));
        check("resting heart rate is not mixed", app.openring.core.analysis.Combine.alone(50, 72, true) == 50 && Double.isNaN(app.openring.core.analysis.Combine.alone(none, 72, true))
                && app.openring.core.analysis.Combine.alone(none, 72, false) == 72);
        check("steps: the higher count", app.openring.core.analysis.Combine.highest(890, 9000) == 9000
                && app.openring.core.analysis.Combine.highest(230, none) == 230);
        check("steps: watch plus ring while the watch was off", app.openring.core.analysis.Combine.steps(300, 5000, 200) == 5200);
        check("steps: times unknown, the higher count", app.openring.core.analysis.Combine.steps(300, 5000, none) == 5000
                && app.openring.core.analysis.Combine.steps(230, none, 200) == 230);
        check("differ needs both", app.openring.core.analysis.Combine.differ(50, 72, 10)
                && !app.openring.core.analysis.Combine.differ(50, 55, 10) && !app.openring.core.analysis.Combine.differ(50, none, 10));
        check("mean skips missing days", app.openring.core.analysis.Combine.mean(new double[] {4000, none, 6000}) == 5000
                && Double.isNaN(app.openring.core.analysis.Combine.mean(new double[] {none})));
    }

    static void travel() {
        // issue #22 part 4: the line under the chart when a night is in another zone than the night before
        double oct = java.time.Instant.parse("2026-10-14T03:00:00Z").getEpochSecond();
        eq("travel west", ClockChange.travel("Europe/Zurich", "America/New_York", oct),
                "Times this night are in New York time, 6 hours behind where you slept the night before.");
        eq("travel east", ClockChange.travel("America/New_York", "Europe/Zurich", oct),
                "Times this night are in Zurich time, 6 hours ahead of where you slept the night before.");
        // 20 March 2026: America is on summer time already, Europe not yet
        eq("travel while the switches differ", ClockChange.travel("Europe/Zurich", "America/New_York",
                java.time.Instant.parse("2026-03-20T03:00:00Z").getEpochSecond()),
                "Times this night are in New York time, 5 hours behind where you slept the night before.");
        eq("travel half hours", ClockChange.travel("Europe/Zurich", "Asia/Kolkata", java.time.Instant.parse("2026-01-10T03:00:00Z").getEpochSecond()),
                "Times this night are in Kolkata time, 4 hours 30 minutes ahead of where you slept the night before.");
        eq("travel one hour", ClockChange.travel("Europe/London", "Europe/Zurich", oct),
                "Times this night are in Zurich time, one hour ahead of where you slept the night before.");
        check("same clock, other zone: no line", ClockChange.travel("Europe/Zurich", "Europe/Berlin", oct) == null);
        check("same zone: no line", ClockChange.travel("Europe/Zurich", "Europe/Zurich", oct) == null);
        check("missing or unknown zone: no line", ClockChange.travel(null, "Europe/Zurich", oct) == null
                && ClockChange.travel("Europe/Zurich", "", oct) == null && ClockChange.travel("Mars/Olympus", "Europe/Zurich", oct) == null
                && ClockChange.travel("Europe/Zurich", "America/New_York", Double.NaN) == null);
        eq("zone name with two parts", ClockChange.zoneName("America/Argentina/Buenos_Aires"), "Buenos Aires time");
        eq("zone name UTC", ClockChange.zoneName("UTC"), "UTC");
        eq("zone name Etc", ClockChange.zoneName("Etc/GMT-5"), "UTC+5");
        eq("zone name offset", ClockChange.zoneName("GMT-03:30"), "UTC-3:30");
        eq("zone name unknown", ClockChange.zoneName("Mars"), "Mars");
        eq("travel to a zone without a city", ClockChange.travel("Europe/Zurich", "Etc/GMT-5", oct),
                "Times this night are in UTC+5, 3 hours ahead of where you slept the night before.");
        check("unknown zone id is null", ClockChange.zone("Nowhere/Place") == null && ClockChange.zone(null) == null
                && ClockChange.zone("Asia/Tokyo") != null);
        eq("minutes alone", ClockChange.travel("Asia/Kolkata", "Asia/Kathmandu", oct),
                "Times this night are in Kathmandu time, 15 minutes ahead of where you slept the night before.");
    }

    private static java.util.List<Eating.Note> week(double kcal, int from, int to, String text, int... times) {
        java.util.List<Eating.Note> out = new java.util.ArrayList<Eating.Note>();
        for (int d = from; d <= to; d++) for (int m : times) out.add(new Eating.Note(d, m, kcal / times.length, text));
        return out;
    }

    private static Eating.Facts moves() {
        Eating.Facts f = new Eating.Facts();
        for (int i = 0; i < 6; i++) f.active.add(500.0);
        f.rest = 1800;
        f.kg = 75;
        return f;
    }

    /** The same examples as Healthbase's test_eating.py. */
    private static void eating() {
        String food = "Rice and beans";
        int[] three = {480, 780, 1110};
        Eating.Facts f = moves();
        Eating.Summary s = Eating.summary(week(0, 1, 0, food, three), new Eating.Facts());
        eq("nothing known", s.why, "This needs three complete days of food and your weight. You have 0 complete days of food.");
        java.util.List<Eating.Note> two = week(2000, 1, 2, food, three);
        two.add(new Eating.Note(0, 480, 512, "Oats"));
        s = Eating.summary(two, f);
        eq("two days are too few", s.why, "This needs three complete days of food. You have 2 complete days of food. So far today you ate about 500 kcal. On a normal day you burn about 2,500.");
        eq("no habits yet", s.habits.toString(), "[Too few complete days to judge your habits yet.]");
        s = Eating.summary(week(2100, 1, 6, food, three), f);
        eq("the log alone makes it likely", s.title, "You are likely in a calorie deficit");
        check("numbers of the log", s.why.startsWith("Your 6 complete days average about 2,100 kcal and you burn about 2,500. That is about 400 kcal a day less than you burn."));
        check("a small deficit", s.todo.startsWith("A small deficit is fine") && s.todo.endsWith("to confirm it.") && s.habits.toString().equals("[Nothing stands out this week.]"));
        check("a large deficit", Eating.summary(week(1800, 1, 6, food, three), f).todo.startsWith("Eat more. A deficit this large"));
        eq("balanced", Eating.summary(week(2400, 1, 6, food, three), f).title, "Your calories look balanced");
        eq("excess", Eating.summary(week(2900, 1, 6, food, three), f).title, "You are likely in a calorie excess");
        f.light = true;
        check("light: eat more", Eating.summary(week(2100, 1, 6, food, three), f).todo.startsWith("Eat more. You are light"));
        check("light: never less", !Eating.summary(week(2900, 1, 6, food, three), f).todo.contains("smaller"));
        f = moves();
        f.change = 1.5;
        s = Eating.summary(week(2000, 1, 6, food, three), f);
        check("weight goes before the log", s.title.equals("You are in a calorie excess") && s.why.contains("rose by 1.5 kg in four weeks. That is about 400 kcal a day more") && s.why.contains("some food is probably missing") && !s.todo.contains("confirm"));
        f.change = -2;
        s = Eating.summary(week(0, 1, 0, food, three), f);
        check("weight alone", s.title.equals("You are in a calorie deficit") && s.why.contains("about 550 kcal a day less") && s.todo.startsWith("Eat more."));
        f.change = 0.4;
        s = Eating.summary(week(3000, 1, 6, food, three), f);
        check("steady weight", s.title.equals("Your calories are in balance") && s.why.contains("estimates are probably too high"));
        f = moves();
        f.late = 3;
        f.fibre = 12;
        f.lowBp = true;
        s = Eating.summary(week(2400, 1, 6, food, 780, 1200), f);
        check("habits", s.habits.size() == 3 && s.habits.get(0).startsWith("You ate only once or twice on 6 days") && s.habits.get(0).contains("low blood pressure") && s.habits.get(1).contains("on 3 of 7 days") && s.habits.get(2).contains("12 of 30 g"));
        check("20 minutes later is the same meal", Eating.summary(week(2400, 1, 6, food, 780, 800, 1200), moves()).habits.get(0).startsWith("You ate only"));
        java.util.List<Eating.Note> low = week(700, 1, 2, food, three);
        low.addAll(week(2400, 3, 5, food, three));
        check("low days", Eating.summary(low, moves()).habits.get(0).startsWith("2 days show under 1,000 kcal"));
        eq("treats", Eating.summary(week(2400, 1, 6, "Burger and chips", three), moves()).habits.toString(), "[You had sweets, soft drinks or fried food on 6 of 7 days. Swap one for fruit, nuts or yoghurt.]");
        eq("alcohol", Eating.summary(week(2400, 1, 3, "Pasta and a glass of wine", three), moves()).habits.toString(), "[You had alcohol on 3 of 7 days. Keep at least four days without it.]");
        for (String x : new String[] {"Two beers", "a Gin & tonic"}) check(x, Eating.alcohol(x));
        for (String x : new String[] {"ginger beer", "salad with red-wine vinegar", "alcohol-free beer"}) check(x, !Eating.alcohol(x));
        for (String x : new String[] {"Fish and chips", "ice-cream", "Doughnuts"}) check(x, Eating.treat(x));
        for (String x : new String[] {"rice cakes", "stir-fried beef", "Coke Zero"}) check(x, !Eating.treat(x));
        eq("energy on a normal day", Math.round(Eating.burned(1800, java.util.Arrays.asList(100.0, 300.0))) + " " + Math.round(Eating.burned(1800, java.util.Arrays.asList(1000.0))), "2520 2980");
        eq("energy at rest", Math.round(Wellness.bmr(35, 0, 70)) + " " + Math.round(Wellness.bmr(35, 1, 70)), "1676 1414");
    }
}
