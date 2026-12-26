package app.openring.data;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Exercise photos from Healthbase on the Mac. They arrive as one file in the sync folder and are kept in
 * the app's private storage. They are not part of the app, because they belong to their makers; without
 * them the Train page shows its own drawings.
 */
public final class Photos {
    private Photos() {}

    private static final String ZIP = "healthbase-photos.zip";
    private static final long MAX = 20L * 1024 * 1024;
    /** Small versions for lists, read once on a worker thread. */
    private static volatile Map<String, Bitmap> small = new HashMap<String, Bitmap>();

    private static File dir(Context c) {
        return new File(c.getFilesDir(), "photos");
    }

    /** Unpacks the photos when the file changed. Call it from a worker thread. */
    public static synchronized void update(Context c) {
        if (Prefs.of(c).demo()) return;
        try {
            String tree = Prefs.of(c).syncDir();
            Uri zip = tree == null ? null : AutoExport.find(c.getContentResolver(), Uri.parse(tree), ZIP);
            SharedPreferences sp = c.getSharedPreferences("openring_photos", Context.MODE_PRIVATE);
            String stamp = zip == null ? null : stamp(c.getContentResolver(), zip);
            if (stamp != null && !stamp.equals(sp.getString("stamp", ""))) {
                unpack(c, zip);
                sp.edit().putString("stamp", stamp).apply();
                small = new HashMap<String, Bitmap>();
            }
        } catch (IOException | RuntimeException e) {
            // half synced or not readable: keep what is there and try again next time
        }
        if (small.isEmpty()) loadSmall(c);
    }

    private static String stamp(ContentResolver cr, Uri file) {
        Cursor q = cr.query(file, new String[] {DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE}, null, null, null);
        if (q == null) return null;
        try {
            return q.moveToFirst() ? q.getLong(0) + " " + q.getLong(1) : null;
        } finally {
            q.close();
        }
    }

    private static void unpack(Context c, Uri zip) throws IOException {
        File dir = dir(c);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no photo folder");
        InputStream in = c.getContentResolver().openInputStream(zip);
        if (in == null) throw new IOException("no stream");
        ZipInputStream z = new ZipInputStream(in);
        try {
            byte[] buf = new byte[65536];
            long total = 0;
            for (ZipEntry e = z.getNextEntry(); e != null; e = z.getNextEntry()) {
                if (!e.getName().matches("[a-z0-9-]{1,30}-[12]\\.jpg")) continue; // nothing but photos, no paths
                File part = new File(dir, e.getName() + ".part");
                OutputStream os = new FileOutputStream(part);
                try {
                    for (int n = z.read(buf); n > 0; n = z.read(buf)) {
                        total += n;
                        if (total > MAX) throw new IOException("too large");
                        os.write(buf, 0, n);
                    }
                } finally {
                    os.close();
                }
                if (!part.renameTo(new File(dir, e.getName()))) throw new IOException("could not store a photo");
            }
        } finally {
            z.close();
        }
    }

    private static void loadSmall(Context c) {
        File[] files = dir(c).listFiles();
        if (files == null) return;
        Map<String, Bitmap> m = new HashMap<String, Bitmap>();
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 2;
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        for (File f : files) {
            if (!f.getName().endsWith(".jpg")) continue;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b != null) m.put(f.getName(), b);
        }
        small = m;
    }

    /** Photo {@code n} (1 or 2) of an exercise, or null when it is not on this phone. */
    public static Bitmap get(Context c, String exercise, int n, boolean large) {
        String name = exercise + "-" + n + ".jpg";
        Bitmap b = small.get(name);
        if (b == null || !large) return b;
        Bitmap full = BitmapFactory.decodeFile(new File(dir(c), name).getPath());
        return full == null ? b : full;
    }
}
