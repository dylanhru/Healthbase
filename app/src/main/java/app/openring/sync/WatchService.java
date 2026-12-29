package app.openring.sync;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Timer;
import java.util.TimerTask;
import java.util.UUID;

import app.openring.R;
import app.openring.ble.RingManager;
import app.openring.core.WatchLedger;
import app.openring.data.AutoExport;
import app.openring.data.Json;
import app.openring.data.Prefs;
import app.openring.data.Tell;
import app.openring.data.WatchLink;
import app.openring.ui.MainActivity;
import app.openring.ui.Permissions;
import app.openring.ui.WatchDay;

/**
 * Waits for the Healthbase app on the watch. The connection is Bluetooth between two devices that are paired in Android, so it
 * is encrypted, and only the one watch picked in Settings is answered. One line of JSON comes in, two go back: first what was
 * logged, then the numbers of today, which take longer to work out.
 */
public final class WatchService extends Service {
    private static final String CHANNEL = "watch";
    private static final int ID = 9, LINE = 1 << 20;
    private static final long PATIENCE = 60000;
    private volatile boolean on;
    private volatile BluetoothServerSocket waiting;

    /** Runs while a watch is picked and Bluetooth is allowed. Asking twice does nothing. */
    public static void start(Context c) {
        if (WatchLink.address(c) == null || !Permissions.granted(c)) return;
        try {
            c.startForegroundService(new Intent(c, WatchService.class));
        } catch (RuntimeException e) {
            RingManager.get(c).log("watch link: " + e.getMessage()); // Android refused it in the background, the next start of the app does it
        }
    }

    public static void stop(Context c) {
        c.stopService(new Intent(c, WatchService.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Car.watch(this); // this service runs all day, so it also hears the car connect
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Watch connection", NotificationManager.IMPORTANCE_MIN);
        ch.setDescription("Lets the Healthbase app on your watch reach this phone. You can hide this one.");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        Notification n = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_ring).setContentTitle("Ready for " + WatchLink.name(this))
                .setContentIntent(PendingIntent.getActivity(this, ID, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).addAction(app.openring.ui.SpeakTile.action(this)).setOngoing(true).setLocalOnly(true).build();
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            else startForeground(ID, n);
        } catch (RuntimeException e) {
            RingManager.get(this).log("watch link: " + e.getMessage());
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!on) {
            on = true;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    listen();
                }
            }, "watch-link").start();
        }
        return START_STICKY;
    }

    private void listen() {
        while (on) {
            BluetoothSocket s = null;
            try {
                BluetoothAdapter a = ((BluetoothManager) getSystemService(BLUETOOTH_SERVICE)).getAdapter();
                if (a == null || !a.isEnabled()) throw new IOException("Bluetooth is off");
                BluetoothServerSocket w = a.listenUsingRfcommWithServiceRecord("Healthbase", UUID.fromString(WatchLedger.SERVICE));
                waiting = w;
                try {
                    if (!on) return;
                    s = w.accept();
                } finally {
                    w.close(); // one at a time; it opens again for the next
                }
                if (s.getRemoteDevice().getAddress().equals(WatchLink.address(this))) talk(s);
                else RingManager.get(this).log("watch link: another device tried to connect and was refused");
            } catch (IOException | RuntimeException e) {
                if (on && s != null) RingManager.get(this).log("watch link: " + e.getMessage());
                if (on && s == null) pause();
            } finally {
                close(s);
            }
        }
    }

    /** Bluetooth is off or busy: looks again a little later. */
    private void pause() {
        try {
            Thread.sleep(20000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void close(BluetoothSocket s) {
        try {
            if (s != null) s.close();
        } catch (IOException ignored) {
            // it is gone either way
        }
    }

    private void talk(final BluetoothSocket s) throws IOException {
        PowerManager.WakeLock wl = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "openring:watch");
        wl.acquire(PATIENCE);
        Timer end = new Timer(true);
        end.schedule(new TimerTask() { // a watch that walked away in the middle must not hold the line
            @Override
            public void run() {
                close(s);
            }
        }, PATIENCE);
        try {
            InputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();
            String line;
            while ((line = line(in)) != null) {
                JSONObject q = Json.parse(line);
                if (q == null) return;
                JSONObject first = WatchLink.take(this, q);
                String back = q.optString("back");
                if (!back.isEmpty()) WatchLink.takeBack(this, back);
                WatchLink.met(this);
                boolean changed = q.optJSONArray("do") != null && q.optJSONArray("do").length() > 0 || !back.isEmpty();
                String want = q.optString("want");
                if (want.equals("notes")) {
                    Tell.take(this);
                    Json.put(first, "notes", (Object) WatchLink.notes(this));
                }
                send(out, first);
                if (changed && !Prefs.of(this).demo()) AutoExport.send(this);
                else if (want.equals("notes")) app.openring.data.Syncthing.waiting(this);
                if (want.equals("day")) send(out, WatchDay.json(this));
            }
        } finally {
            end.cancel();
            if (wl.isHeld()) wl.release();
        }
    }

    private static void send(OutputStream out, JSONObject o) throws IOException {
        out.write((o.toString().replace('\n', ' ') + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') return new String(b.toByteArray(), StandardCharsets.UTF_8);
            if (b.size() >= LINE) throw new IOException("too long");
            b.write(c);
        }
        return null;
    }

    @Override
    public void onDestroy() {
        on = false;
        try {
            if (waiting != null) waiting.close();
        } catch (IOException ignored) {
            // it was closed already
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
