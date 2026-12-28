package app.openring.core.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Notes about anything, sorted into the logs by Healthbase on the Mac. The phone keeps lines "id|time|words", no words means
 * taken back. What is said about the app itself is kept there as feedback. Healthbase answers with "id|state|logged|not logged". The other half is Healthbase's tell.py.
 */
public final class TellLog {
    private TellLog() {}

    public static final String HEAD = "healthbase told 1";
    static final int KEEP_DAYS = 14;
    /** Characters of one note, the same as in Healthbase; feedback on the app can be long. */
    static final int MAX_SAID = 6000;

    public static String clean(String said) {
        return FoodLog.clean(said, MAX_SAID);
    }

    public static final class Note {
        public String id, said, did = "", missed = "";
        /** Epoch seconds. */
        public long at;
        public boolean done;

        /** What became of it, for the line under the words. */
        public String state() {
            if (!done) return missed.isEmpty() ? "Waiting for your Mac to sort it" : "Not sorted yet: " + missed;
            String left = missed.isEmpty() ? "" : "Not logged: " + missed;
            return did.isEmpty() ? left : "Logged: " + did + (left.isEmpty() ? "" : "\n" + left);
        }
    }

    public static final String FEED_HEAD = "healthbase feedback 1";

    /** One row of the Feedback page. */
    public static final class Feedback {
        /** State: wait, open or done; status is the same in words. */
        public String id, state, status, title, said;
        /** Epoch seconds. */
        public long at;
    }

    /** Healthbase's list, "id|time|source|state|status|title|words", and the notes here it has not sorted: any of them may be feedback. Newest first. */
    public static List<Feedback> feedback(String feed, List<Note> notes) {
        List<Feedback> out = new ArrayList<Feedback>();
        if (feed != null && feed.startsWith(FEED_HEAD)) for (String line : feed.split("\\r?\\n")) {
            String[] p = line.split("\\|", -1);
            if (p.length == 7 && p[1].matches("\\d{1,12}")) out.add(row(p[0], Long.parseLong(p[1]), p[3], p[4], p[5], p[6]));
        }
        for (Note n : notes) if (!n.done) out.add(row(n.id, n.at, "wait", "Waiting for your Mac", "", n.said));
        Collections.sort(out, new java.util.Comparator<Feedback>() {
            @Override
            public int compare(Feedback a, Feedback b) {
                return Long.compare(b.at, a.at);
            }
        });
        return out;
    }

    /** The same without what was deleted here, "id,time" each, which Healthbase may not have heard of yet. */
    public static List<Feedback> feedback(String feed, List<Note> notes, java.util.Collection<String> dropped) {
        List<Feedback> out = new ArrayList<Feedback>();
        for (Feedback f : feedback(feed, notes)) if (!dropped.contains(f.id + "," + f.at)) out.add(f);
        return out;
    }

    /** The lines that tell Healthbase to delete feedback, for the end of the file with the notes. */
    public static String dropsCsv(java.util.Collection<String> dropped) {
        StringBuilder sb = new StringBuilder();
        for (String d : new java.util.TreeSet<String>(dropped)) sb.append('x').append(d).append(",feedback\n");
        return sb.toString();
    }

    /** Removes the words of the notes Healthbase has deleted. */
    public static String forget(String own, String mac) {
        if (mac != null && mac.startsWith(HEAD)) for (String line : mac.split("\\r?\\n")) {
            String[] p = line.split("\\|", -1);
            if (p.length == 4 && p[1].equals("gone")) own = takeBack(own, p[0]);
        }
        return own;
    }

    private static Feedback row(String id, long at, String state, String status, String title, String said) {
        Feedback f = new Feedback();
        f.id = id;
        f.at = at;
        f.state = state;
        f.status = status;
        f.title = title;
        f.said = said;
        return f;
    }

    /** Adds a note; what is older than two weeks was sorted long ago and is dropped here. */
    public static String add(String own, long millis, String said) {
        String s = clean(said);
        if (s.isEmpty()) return own;
        StringBuilder sb = new StringBuilder();
        long id = millis, oldest = millis / 1000 - KEEP_DAYS * 86400L;
        for (String[] p : rows(own)) {
            if (p[0].equals("t" + id)) id++;
            if (Long.parseLong(p[1]) >= oldest) sb.append(String.join("|", p)).append('\n');
        }
        return sb.append('t').append(id).append('|').append(millis / 1000).append('|').append(s).toString();
    }

    public static String takeBack(String own, String id) {
        StringBuilder sb = new StringBuilder();
        for (String[] p : rows(own)) sb.append(sb.length() == 0 ? "" : "\n").append(p[0]).append('|').append(p[1]).append('|').append(p[0].equals(id) ? "" : p[2]);
        return sb.toString();
    }

    private static List<String[]> rows(String own) {
        List<String[]> out = new ArrayList<String[]>();
        for (String line : own.split("\n")) {
            String[] p = line.split("\\|", 3);
            if (p.length == 3 && p[0].matches("t\\d{1,16}") && p[1].matches("\\d{1,12}")) out.add(p);
        }
        return out;
    }

    /** What the phone sends to Healthbase. */
    public static String toCsv(String own) {
        StringBuilder sb = new StringBuilder("id,logged,said\n");
        for (String[] p : rows(own)) sb.append(String.join(",", p)).append('\n');
        return sb.toString();
    }

    /** Newest first, without those taken back. */
    public static List<Note> notes(String own, String mac) {
        Map<String, String[]> told = new HashMap<String, String[]>();
        if (mac != null && mac.startsWith(HEAD)) for (String line : mac.split("\\r?\\n")) {
            String[] p = line.split("\\|", -1);
            if (p.length == 4) told.put(p[0], p);
        }
        List<Note> out = new ArrayList<Note>();
        for (String[] p : rows(own)) {
            String[] t = told.get(p[0]);
            if (p[2].isEmpty() || t != null && t[1].equals("gone")) continue;
            Note n = new Note();
            n.id = p[0];
            n.at = Long.parseLong(p[1]);
            n.said = p[2];
            if (t != null) {
                n.done = t[1].equals("done");
                n.did = t[2];
                n.missed = t[3];
            }
            out.add(n);
        }
        Collections.reverse(out);
        return out;
    }
}
