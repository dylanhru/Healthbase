package app.openring.core.analysis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * What the computer says it has. After reading the sync folder Healthbase writes the fingerprint of every log it took in
 * to healthbase-received.csv (file,sha256,at). The same fingerprint as the log on this phone means every entry arrived.
 * The other half is Healthbase's receipts.py.
 */
public final class Receipts {
    private Receipts() {}

    public static final String FILE = "healthbase-received.csv";

    public static String fingerprint(byte[] content) {
        try {
            StringBuilder sb = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(content)) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String fingerprint(String content) {
        return fingerprint(content.getBytes(StandardCharsets.UTF_8));
    }

    /** When the computer took in exactly this content, in epoch seconds; 0 when it has not. */
    public static long confirmed(String receipts, String file, String fingerprint) {
        String[] p = rows(receipts).get(file);
        return p != null && p[1].equals(fingerprint) ? Long.parseLong(p[2]) : 0;
    }

    private static Map<String, String[]> rows(String receipts) {
        Map<String, String[]> out = new HashMap<String, String[]>();
        if (receipts != null) for (String line : receipts.split("\\r?\\n")) {
            String[] p = line.split(",");
            if (p.length == 3 && p[2].matches("\\d{1,12}")) out.put(p[0], p);
        }
        return out;
    }

    /** How the food log stands with the computer. */
    public static final class Food {
        /** Notes on this phone the computer has not listed yet. */
        public final Set<String> waiting = new LinkedHashSet<String>();
        /** Only a correction or a deletion is still on its way. */
        public boolean change;
        /** When the whole log was confirmed, 0 when it is not. */
        public long at;
        /** When the oldest waiting note was logged, 0 without one. */
        public long since;

        public boolean safe() {
            return waiting.isEmpty() && !change;
        }

        public String title(int entries) {
            if (safe()) return entries == 0 ? "Nothing waits for your computer" : entries == 1 ? "Your entry is on your computer" : "All " + entries + " entries are on your computer";
            if (waiting.isEmpty()) return "A correction waits for your computer";
            return waiting.size() + (waiting.size() == 1 ? " entry waits" : " entries wait") + " for your computer";
        }

        public String text(long now) {
            if (safe()) return "Your computer compared its copy with this phone and nothing is missing.";
            String s = "Nothing is lost: it is saved on this phone and goes over by itself when the phone and the computer are on and connected.";
            return since > 0 && now - since > 86400 ? s + " This has taken more than a day, so check that Syncthing runs on both and shows the other one as connected." : s;
        }
    }

    public static Food food(String own, String mac, String receipts, String file) {
        Food f = new Food();
        f.at = confirmed(receipts, file, fingerprint(FoodLog.toCsv(own)));
        if (f.at > 0) return f;
        for (Map.Entry<String, Long> e : FoodLog.waiting(own, mac).entrySet()) {
            f.waiting.add(e.getKey());
            f.since = f.since == 0 ? e.getValue() : Math.min(f.since, e.getValue());
        }
        // without a receipt from this version of Healthbase only whole notes can be compared
        f.change = f.waiting.isEmpty() && rows(receipts).containsKey(file);
        return f;
    }
}
