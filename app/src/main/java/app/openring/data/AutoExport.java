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
            write(c, tree, Workouts.CSV, "text/csv", 3);
            write(c, tree, Weights.CSV, "text/csv", 4);
            write(c, tree, Screens.GAMES, "text/csv", 5);
            write(c, tree, StressLog.CSV, "text/csv", 6);
            write(c, tree, Shared.FILE, "application/json", 7);
            write(c, tree, DB, "application/octet-stream", 1);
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
            return null;
        } catch (Exception e) {
            return "caffeine export failed: " + e;
        }
    }

    /** Writes only the logs kept by hand (workouts, weight, gaming, stress). Returns null on success. */
    public static String runLogs(Context c) {
        String dir = Prefs.of(c).syncDir();
        if (dir == null) return null;
        try {
            write(c, Uri.parse(dir), Workouts.CSV, "text/csv", 3);
            write(c, Uri.parse(dir), Weights.CSV, "text/csv", 4);
            write(c, Uri.parse(dir), Screens.GAMES, "text/csv", 5);
            write(c, Uri.parse(dir), StressLog.CSV, "text/csv", 6);
            write(c, Uri.parse(dir), Shared.FILE, "application/json", 7);
            return null;
        } catch (Exception e) {
            return "log export failed: " + e;
        }
    }

    /** kind: 0 daily CSV, 1 database, 2 caffeine, 3 workouts, 4 weight, 5 gaming, 6 stress, 7 settings. */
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
            if (kind == 0) Exporter.dailyCsv(c, os);
            else if (kind == 1) Exporter.database(c, os);
            else if (kind == 2) Caffeine.csv(c, os);
            else if (kind == 3) Workouts.csv(c, os);
            else if (kind == 4) Weights.csv(c, os);
            else if (kind == 5) Screens.csv(c, os);
            else if (kind == 6) StressLog.csv(c, os);
            else os.write(Shared.json(c).getBytes(StandardCharsets.UTF_8));
        } finally {
            os.close();
        }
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
