package app.openring.core.training;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Changes made on one device to exercises logged on the other. Each device only writes its own log, so a
 * change travels in a small file: the other device takes it over into its log and answers with the time of
 * the newest change it took, after which the change is dropped. The same rules as Healthbase's workout_edits.py.
 * File: day,session,exercise,sets,kg,at (at in milliseconds, no sets means deleted) and one row applied,,,,,at.
 */
public final class WorkoutEdits {
    public static final String HEAD = "day,session,exercise,sets,kg,at\n";

    public static final class Edit {
        public final String day, session, exercise;
        /** Null when the exercise was deleted. */
        public final int[] sets;
        public final double kg;
        /** The weight of every set when they differ, else null. */
        public final double[] kgs;
        public final long at;

        public Edit(String day, String session, String exercise, int[] sets, double kg, long at) {
            this(day, session, exercise, sets, kg, null, at);
        }

        public Edit(String day, String session, String exercise, int[] sets, double kg, double[] kgs, long at) {
            this.kgs = kgs;
            this.day = day;
            this.session = session;
            this.exercise = exercise;
            this.sets = sets;
            this.kg = kg;
            this.at = at;
        }

        boolean about(Training.Entry e, ZoneId z) {
            return e.session.equals(session) && e.exercise.equals(exercise) && Training.day(e, z).toString().equals(day);
        }
    }

    public final List<Edit> edits = new ArrayList<Edit>();
    /** The newest change of the other device that is already in this device's log. */
    public long applied;

    public static WorkoutEdits parse(String csv) {
        WorkoutEdits out = new WorkoutEdits();
        if (csv == null) return out;
        for (String line : csv.split("\r?\n")) {
            String[] p = line.split(",", -1);
            if (p.length != 6 || !p[5].matches("\\d{1,15}")) continue;
            long at = Long.parseLong(p[5]);
            if (p[0].equals("applied")) {
                out.applied = at;
                continue;
            }
            int[] sets = Training.parseSets(p[3]);
            double kg = Training.parseKg(p[4]);
            if (!p[0].matches("\\d{4}-\\d\\d-\\d\\d") || Training.exercise(p[2]) == null || (sets == null && !p[3].isEmpty()) || Double.isNaN(kg)) continue;
            out.edits.add(new Edit(p[0], p[1], p[2], sets, kg, Training.parseKgs(p[3], kg), at));
        }
        return out;
    }

    public String toCsv() {
        StringBuilder sb = new StringBuilder(HEAD).append("applied,,,,,").append(applied).append('\n');
        for (Edit e : edits) {
            sb.append(e.day).append(',').append(e.session).append(',').append(e.exercise).append(',');
            if (e.sets != null) sb.append(Training.setsText(e.sets, e.kg, e.kgs));
            sb.append(',').append(Training.kg(e.kg)).append(',').append(e.at).append('\n');
        }
        return sb.toString();
    }

    /** Notes a change; it replaces an older one of the same exercise and is always newer than what the other side took. */
    public void put(Training.Entry about, int[] sets, double kg, long now, long theyApplied, ZoneId z) {
        put(about, sets, kg, null, now, theyApplied, z);
    }

    public void put(Training.Entry about, int[] sets, double kg, double[] kgs, long now, long theyApplied, ZoneId z) {
        long at = Math.max(now, theyApplied + 1);
        for (int i = edits.size() - 1; i >= 0; i--) {
            at = Math.max(at, edits.get(i).at + 1);
            if (edits.get(i).about(about, z)) edits.remove(i);
        }
        edits.add(new Edit(Training.day(about, z).toString(), about.session, about.exercise, sets, sets == null ? 0 : kg, sets == null ? null : kgs, at));
    }

    /** Drops what the other device has taken over. */
    public void prune(long theyApplied) {
        for (int i = edits.size() - 1; i >= 0; i--) if (edits.get(i).at <= theyApplied) edits.remove(i);
    }

    /** Puts changes newer than {@code after} into a log. */
    public static void apply(List<Training.Entry> log, List<Edit> edits, long after, ZoneId z) {
        for (Edit d : edits) {
            if (d.at <= after) continue;
            for (int i = log.size() - 1; i >= 0; i--) {
                Training.Entry e = log.get(i);
                if (!d.about(e, z)) continue;
                if (d.sets == null) log.remove(i);
                else log.set(i, new Training.Entry(e.at, e.session, e.exercise, d.sets, d.kg, d.kgs, e.mac));
            }
        }
    }

    /** Takes the other device's changes into this device's own log; false when there was nothing new. */
    public boolean take(List<Training.Entry> own, WorkoutEdits theirs, ZoneId z) {
        long newest = applied;
        for (Edit d : theirs.edits) newest = Math.max(newest, d.at);
        if (newest == applied) return false;
        apply(own, theirs.edits, applied, z);
        applied = newest;
        return true;
    }
}
