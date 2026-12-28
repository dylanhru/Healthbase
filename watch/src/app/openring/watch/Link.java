package app.openring.watch;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.PowerManager;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

import app.openring.core.WatchLedger;

/** Talks to Healthbase on the paired phone: a short, encrypted Bluetooth connection, only when there is something to send or to ask. */
final class Link {
    private Link() {}

    static final String DAY = "day", NOTES = "notes";
    private static final long PATIENCE = 40000;
    private static final ExecutorService one = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean queued = new AtomicBoolean();
    static volatile boolean busy;

    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT < 31 || c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    /** Sends what waits and fetches the day. Several calls in a row become one. */
    static void soon(Context c) {
        run(c, DAY, null);
    }

    static void run(Context context, String want, Runnable then) {
        Context c = context.getApplicationContext();
        boolean day = DAY.equals(want);
        if (day && then == null && !queued.compareAndSet(false, true)) return;
        PowerManager.WakeLock wl = c.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "healthbase:link");
        wl.acquire(PATIENCE * 2);
        one.execute(() -> {
            if (day && then == null) queued.set(false);
            busy = true;
            Box.changed();
            try {
                sync(c, want);
            } finally {
                busy = false;
                Alarms.plan(c);
                Box.changed();
                if (then != null) then.run();
                if (wl.isHeld()) wl.release();
            }
        });
    }

    @SuppressLint("MissingPermission")
    private static void sync(Context c, String want) {
        String why;
        try {
            if (!allowed(c)) throw new IOException("Allow Nearby devices first");
            BluetoothManager bm = c.getSystemService(BluetoothManager.class);
            BluetoothAdapter a = bm == null ? null : bm.getAdapter();
            if (a == null || !a.isEnabled()) throw new IOException("Bluetooth is off");
            String known = Box.sp(c).getString("phone", "");
            List<BluetoothDevice> phones = new ArrayList<>();
            for (BluetoothDevice d : a.getBondedDevices()) {
                BluetoothClass k = d.getBluetoothClass();
                if (d.getAddress().equals(known)) phones.add(0, d);
                else if (k == null || k.getMajorDeviceClass() == BluetoothClass.Device.Major.PHONE || k.getMajorDeviceClass() == BluetoothClass.Device.Major.UNCATEGORIZED) phones.add(d);
            }
            if (phones.isEmpty()) throw new IOException("No paired phone found");
            why = "Your phone did not answer";
            for (BluetoothDevice d : phones) {
                try {
                    talk(c, d, want);
                    Box.sp(c).edit().putString("phone", d.getAddress()).putLong("met", Box.now()).putInt("failed", 0).remove("why").apply();
                    return;
                } catch (IOException e) {
                    Box.sp(c).edit().putString("detail", d.getName() + ": " + e.getMessage()).apply();
                }
            }
        } catch (IOException | RuntimeException e) {
            why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        Box.sp(c).edit().putString("why", why).putInt("failed", Box.sp(c).getInt("failed", 0) + 1).apply();
    }

    @SuppressLint("MissingPermission")
    private static void talk(Context c, BluetoothDevice d, String want) throws IOException {
        BluetoothSocket s = d.createRfcommSocketToServiceRecord(UUID.fromString(WatchLedger.SERVICE));
        Thread end = new Thread(() -> { // a phone that is out of reach must not hold the line
            try {
                Thread.sleep(PATIENCE);
                s.close();
            } catch (InterruptedException | IOException ignored) {
                // done in time
            }
        });
        end.setDaemon(true);
        end.start();
        try {
            s.connect();
            JSONArray hr = Box.beats(c);
            JSONObject q = Queue.of("v", 1, "do", Box.queue(c), "want", want);
            if (hr.length() > 0) q.put("hr", hr);
            s.getOutputStream().write((q.toString() + "\n").getBytes(StandardCharsets.UTF_8));
            s.getOutputStream().flush();
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            took(c, line(in), hr);
            if (DAY.equals(want)) {
                JSONObject day = new JSONObject(line(in)).optJSONObject("day");
                if (day != null) day(c, day);
            }
        } catch (org.json.JSONException e) {
            throw new IOException("The answer could not be read");
        } finally {
            end.interrupt();
            s.close();
        }
    }

    /** The first line of an answer. */
    static void took(Context c, String line, JSONArray hr) throws org.json.JSONException {
        JSONObject first = new JSONObject(line);
        Box.acked(c, first.optJSONArray("ack") == null ? new JSONArray() : first.optJSONArray("ack"));
        if (!first.optBoolean("demo")) Box.beatsSent(c, hr);
        if (first.has("notes")) Box.notes(c, first.optJSONArray("notes"));
    }

    static void day(Context c, JSONObject day) {
        Alarms.due(c); // what is due now goes by the old list, the new one only has what is still to come
        Box.day(c, day);
        if (day.optJSONArray("notes") != null) Box.notes(c, day.optJSONArray("notes"));
    }

    private static String line(BufferedReader in) throws IOException {
        String s = in.readLine();
        if (s == null) throw new IOException("closed too early");
        return s;
    }
}
