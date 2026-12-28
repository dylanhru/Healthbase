package app.openring.data;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Keeps a user chosen folder (Settings, Sync folder) up to date after every sync: the daily CSV
 * and the database go there, and a dashboard.html found there is shown on the All page.
 * The folder is typically shared with a computer by Syncthing or similar; the app itself never
 * touches the network.
 */
public final class AutoExport {
    private AutoExport() {}

    public static final String CSV = "open-ring-daily.csv", DB = "open-ring.db", DASHBOARD = "dashboard.html";

    /** Writes both export files into the sync folder. Safe to call from a worker thread. Returns null on success. */
    public static String run(Context c) {
        String dir = Prefs.of(c).syncDir();
        if (dir == null) return null;
        Uri tree = Uri.parse(dir);
        try {
            Shared.take(c);
            write(c, tree, CSV, "text/csv", 0);
            write(c, tree, Caffeine.CSV, "text/csv", 2);
            write(c, tree, Food.CSV, "text/csv", 10);
            write(c, tree, Tell.CSV, "text/csv", 13);
            write(c, tree, Workouts.CSV, "text/csv", 3);
            write(c, tree, Weights.CSV, "text/csv", 4);
            write(c, tree, Pressures.CSV, "text/csv", 11);
            if (Mornings.on(c)) write(c, tree, Mornings.CSV, "text/csv", 12);
            else clear(c, tree, Mornings.CSV);
            write(c, tree, Screens.GAMES, "text/csv", 5);
            write(c, tree, StressLog.CSV, "text/csv", 6);
            write(c, tree, Shared.FILE, "application/json", 7);
            write(c, tree, Workouts.WARM, "text/csv", 8);
            write(c, tree, Workouts.EDITS, "text/csv", 9);
            write(c, tree, DB, "application/octet-stream", 1);
            Syncthing.wake(c);
            return null;
        } catch (Exception e) {
            return "sync folder export failed: " + e;
        }
    }

    /** Writes only the caffeine log, so logging a drink does not rewrite the whole database. Returns null on success. */
    public static String runCaffeine(Context c) {
        String dir = Prefs.of(c).syncDir();
        if (dir == null) return null;
        try {
            write(c, Uri.parse(dir), Caffeine.CSV, "text/csv", 2);
            Syncthing.wake(c);
            return null;
        } catch (Exception e) {
            return "caffeine export failed: " + e;
        }
    }

    /** Writes only the food notes. Returns null on success. */
    public static synchronized String runFood(Context c) {
        String dir = Prefs.of(c).syncDir();
        if (dir == null) return null;
        try {
            write(c, Uri.parse(dir), Food.CSV, "text/csv", 10);
            FoodPhotos.send(c);
            Syncthing.wake(c);
            return null;
        } catch (Exception e) {
            return "food export failed: " + e;
        }
    }

    /** Writes the logs kept by hand and the settings, each only when it changed. Returns null on success. */
    public static synchronized String runLogs(Context c) {
        String dir = Prefs.of(c).syncDir();
        if (dir == null) return null;
        try {
            Uri tree = Uri.parse(dir);
            boolean sent = false;
            sent |= changed(c, tree, Caffeine.CSV, "text/csv", 2);
            sent |= changed(c, tree, Food.CSV, "text/csv", 10);
            sent |= changed(c, tree, Tell.CSV, "text/csv", 13);
            FoodPhotos.send(c);
            sent |= changed(c, tree, Workouts.CSV, "text/csv", 3);
            sent |= changed(c, tree, Weights.CSV, "text/csv", 4);
            sent |= changed(c, tree, Pressures.CSV, "text/csv", 11);
            if (Mornings.on(c)) sent |= changed(c, tree, Mornings.CSV, "text/csv", 12);
            else clear(c, tree, Mornings.CSV);
            sent |= changed(c, tree, Screens.GAMES, "text/csv", 5);
            sent |= changed(c, tree, StressLog.CSV, "text/csv", 6);
            sent |= changed(c, tree, Shared.FILE, "application/json", 7);
            sent |= changed(c, tree, Workouts.WARM, "text/csv", 8);
            sent |= changed(c, tree, Workouts.EDITS, "text/csv", 9);
            if (sent) Syncthing.wake(c);
            return null;
        } catch (Exception e) {
            return "log export failed: " + e;
        }
    }

    /** Writes what is new and asks Syncthing to carry it over, also when it was written before. Returns null on success. */
    public static String send(Context c) {
        String err = runLogs(c);
        if (err == null && Prefs.of(c).syncDir() != null) Syncthing.wake(c);
        return err;
    }

    /** {@link #send} on its own thread, for every sync that was asked for. */
    public static void sendSoon(Context c) {
        final Context app = c.getApplicationContext();
        if (Prefs.of(app).syncDir() == null || Prefs.of(app).demo()) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                send(app);
            }
        }).start();
    }

    /** Runs {@link #runLogs} on its own thread, for example when a screen closes. */
    public static void logsSoon(Context c) {
        final Context app = c.getApplicationContext();
        if (Prefs.of(app).syncDir() == null) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                runLogs(app);
            }
        }).start();
    }

    private static boolean changed(Context c, Uri tree, String name, String mime, int kind) throws Exception {
        ByteArrayOutputStream now = new ByteArrayOutputStream();
        content(c, now, kind);
        if (new String(now.toByteArray(), StandardCharsets.UTF_8).equals(read(c, name))) return false;
        write(c, tree, name, mime, kind);
        return true;
    }

    /** Takes a file of this app out of the folder again, once its switch is off. */
    private static void clear(Context c, Uri tree, String name) throws Exception {
        Uri f = find(c.getContentResolver(), tree, name);
        if (f != null) DocumentsContract.deleteDocument(c.getContentResolver(), f);
    }

    /** Copies one food photo into the sync folder. False when there is no such folder. */
    static boolean photo(Context c, String name, java.io.File from) throws Exception {
        String dir = Prefs.of(c).syncDir();
        if (dir == null) return false;
        Uri tree = Uri.parse(dir);
        ContentResolver cr = c.getContentResolver();
        Uri to = find(cr, tree, name);
        if (to == null) to = DocumentsContract.createDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), "image/jpeg", name);
        OutputStream os = to == null ? null : cr.openOutputStream(to, "wt");
        if (os == null) throw new java.io.IOException("could not create " + name);
        try {
            java.nio.file.Files.copy(from.toPath(), os);
        } finally {
            os.close();
        }
        return true;
    }

    /** kind: 0 daily CSV, 1 database, 2 caffeine, 3 workouts, 4 weight, 5 gaming, 6 stress, 7 settings, 8 warm-up, 9 changes to workouts logged on the Mac, 10 food, 11 blood pressure, 12 morning appointments, 13 notes to sort. */
    private static void write(Context c, Uri tree, String name, String mime, int kind) throws Exception {
        ContentResolver cr = c.getContentResolver();
        Uri file = find(cr, tree, name);
        if (file == null) {
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            file = DocumentsContract.createDocument(cr, parent, mime, name);
        }
        if (file == null) throw new java.io.IOException("could not create " + name);
        OutputStream os = cr.openOutputStream(file, "wt");
        if (os == null) throw new java.io.IOException("no stream for " + name);
        try {
            content(c, os, kind);
        } finally {
            os.close();
        }
    }

    private static void content(Context c, OutputStream os, int kind) throws Exception {
        if (kind == 0) Exporter.dailyCsv(c, os);
        else if (kind == 1) Exporter.database(c, os);
        else if (kind == 2) Caffeine.csv(c, os);
        else if (kind == 3) Workouts.csv(c, os);
        else if (kind == 4) Weights.csv(c, os);
        else if (kind == 5) Screens.csv(c, os);
        else if (kind == 6) StressLog.csv(c, os);
        else if (kind == 8) Workouts.warmCsv(c, os);
        else if (kind == 9) Workouts.editsCsv(c, os);
        else if (kind == 10) Food.csv(c, os);
        else if (kind == 11) Pressures.csv(c, os);
        else if (kind == 12) Mornings.csv(c, os);
        else if (kind == 13) Tell.csv(c, os);
        else os.write(Shared.json(c).getBytes(StandardCharsets.UTF_8));
    }

    /** The logs kept by hand, as the person calls them, with their files and kinds. */
    private static final Object[][] LOGS = {{"food", Food.CSV, 10}, {"what you told Healthbase", Tell.CSV, 13}, {"caffeine", Caffeine.CSV, 2}, {"workouts", Workouts.CSV, 3}, {"weight", Weights.CSV, 4},
            {"blood pressure", Pressures.CSV, 11}, {"stress", StressLog.CSV, 6}, {"games", Screens.GAMES, 5}, {"warm-ups", Workouts.WARM, 8}, {"changed workouts", Workouts.EDITS, 9}};

    /** Which logs the computer has confirmed and which still wait for it. Reads the sync folder, so call it from a worker thread. */
    public static String received(Context c) {
        String receipts = read(c, app.openring.core.analysis.Receipts.FILE);
        if (receipts == null) return "Your computer has not confirmed anything yet. It does so once Healthbase on it is up to date and both are connected.";
        StringBuilder wait = new StringBuilder();
        long newest = 0;
        try {
            for (Object[] l : LOGS) {
                ByteArrayOutputStream now = new ByteArrayOutputStream();
                content(c, now, (Integer) l[2]);
                long at = app.openring.core.analysis.Receipts.confirmed(receipts, (String) l[1], app.openring.core.analysis.Receipts.fingerprint(now.toByteArray()));
                if (at == 0) wait.append(wait.length() == 0 ? "" : ", ").append(l[0]);
                newest = Math.max(newest, at);
            }
        } catch (Exception e) {
            return "The logs could not be compared just now.";
        }
        return wait.length() == 0 ? "\u2713 Every log you keep by hand is on your computer. Last change confirmed " + when(newest) + "."
                : "Waiting for your computer: " + wait + ". It is safe on this phone and goes over by itself.";
    }

    /** "14:31" today, "26 Dec, 14:31" before. */
    public static String when(long at) {
        java.time.ZonedDateTime t = java.time.Instant.ofEpochSecond(at).atZone(java.time.ZoneId.systemDefault());
        return t.format(java.time.format.DateTimeFormatter.ofPattern(t.toLocalDate().equals(java.time.LocalDate.now()) ? "HH:mm" : "d MMM, HH:mm", java.util.Locale.getDefault()));
    }

    /** The document with this display name inside the tree, or null. */
    public static Uri find(ContentResolver cr, Uri tree, String name) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        Cursor cur = cr.query(children, new String[] {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
        if (cur == null) return null;
        try {
            while (cur.moveToNext()) {
                if (name.equals(cur.getString(1))) return DocumentsContract.buildDocumentUriUsingTree(tree, cur.getString(0));
            }
        } finally {
            cur.close();
        }
        return null;
    }

    /** The dashboard page from the sync folder as text, or null when there is none. */
    public static String dashboard(Context c) {
        return read(c, DASHBOARD);
    }

    /** A file of the sync folder as text, or null when there is none. */
    static String read(Context c, String name) {
        String dir = Prefs.of(c).syncDir();
        if (dir == null) return null;
        try {
            Uri f = find(c.getContentResolver(), Uri.parse(dir), name);
            if (f == null) return null;
            InputStream in = c.getContentResolver().openInputStream(f);
            if (in == null) return null;
            try {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                return new String(bo.toByteArray(), StandardCharsets.UTF_8);
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return null;
        }
    }
}
