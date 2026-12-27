package app.openring.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import app.openring.core.analysis.FoodLog;

/**
 * Photos of food. The camera app writes one into this app's private storage; it is made smaller, which also
 * leaves out where it was taken, and goes to the sync folder once. Healthbase on the Mac works out the calories.
 *
 * NAME.raw is fresh from the camera, NAME.new waits for the sync folder, NAME.jpg has been handed over.
 */
public final class FoodPhotos {
    private FoodPhotos() {}

    private static final int SIDE = 1280;

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "food");
        d.mkdirs();
        return d;
    }

    /** Where the camera app puts the next photo; reached only through {@link CameraFile}. */
    static File camera(Context c) {
        return new File(dir(c), "camera");
    }

    /** Starts with an empty file, so an old photo is never taken for a new one. */
    public static void clear(Context c) {
        camera(c).delete();
    }

    /** The photo just taken and not logged yet, small and the right way up; null when there is none. */
    public static Bitmap taken(Context c) {
        File shot = camera(c);
        if (shot.length() == 0) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(shot.getPath(), o);
            int side = Math.max(o.outWidth, o.outHeight);
            o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            while (side / (o.inSampleSize * 2) >= 300) o.inSampleSize *= 2;
            Bitmap b = BitmapFactory.decodeFile(shot.getPath(), o);
            if (b == null) return null;
            Matrix m = new Matrix();
            m.postRotate(turn(shot));
            return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        } catch (IOException e) {
            return null;
        }
    }

    private static int turn(File f) throws IOException {
        int t = new ExifInterface(f.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        return t == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : t == ExifInterface.ORIENTATION_ROTATE_180 ? 180 : t == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
    }

    /** Logs the photo just taken with the words beside it. False when the camera left none. Quick: the work follows in {@link #send}. */
    public static boolean log(Context c, String said) {
        File shot = camera(c);
        if (shot.length() == 0) return false;
        String id = Food.addPhoto(c, said);
        if (shot.renameTo(new File(dir(c), id + ".raw"))) return true;
        Food.forget(c, id);
        return false;
    }

    /** Shrinks and hands over every photo that is still waiting, and removes those of deleted notes. From a worker thread. */
    static synchronized void send(Context c) throws Exception {
        File[] files = dir(c).listFiles();
        if (files == null || Prefs.of(c).demo()) return;
        Set<String> kept = new HashSet<String>();
        List<FoodLog.Entry> entries = Food.entries(c);
        for (FoodLog.Entry e : entries) kept.add(e.id);
        for (File f : files) {
            String name = f.getName();
            if (!name.startsWith("p") || name.indexOf('.') < 0) continue;
            String id = name.substring(0, name.indexOf('.'));
            if (!kept.contains(id)) {
                f.delete();
                continue;
            }
            File ready = new File(dir(c), id + ".new");
            if (name.endsWith(".raw")) {
                if (!shrink(f, ready)) continue;
                f.delete();
            } else if (!name.endsWith(".new")) {
                continue;
            }
            if (AutoExport.photo(c, "open-ring-food-" + id + ".jpg", ready)) ready.renameTo(new File(dir(c), id + ".jpg"));
        }
    }

    private static boolean shrink(File from, File to) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(from.getPath(), o);
        int side = Math.max(o.outWidth, o.outHeight);
        if (side <= 0) return false;
        o = new BitmapFactory.Options();
        o.inSampleSize = 1;
        while (side / (o.inSampleSize * 2) >= SIDE) o.inSampleSize *= 2;
        Bitmap b = BitmapFactory.decodeFile(from.getPath(), o);
        if (b == null) return false;
        Matrix m = new Matrix();
        float scale = Math.min(1f, SIDE / (float) Math.max(b.getWidth(), b.getHeight()));
        m.postScale(scale, scale);
        m.postRotate(turn(from));
        Bitmap small = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        File part = new File(to.getPath() + "part");
        OutputStream os = new FileOutputStream(part);
        try {
            if (!small.compress(Bitmap.CompressFormat.JPEG, 82, os)) return false;
        } finally {
            os.close();
        }
        return part.renameTo(to);
    }

    /** A small version for the list, or null when this phone has no photo for the note. */
    public static Bitmap small(Context c, String id) {
        for (String end : new String[] {".jpg", ".new"}) {
            File f = new File(dir(c), id + end);
            if (!f.exists()) continue;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 8;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(f.getPath(), o);
        }
        return null;
    }
}
