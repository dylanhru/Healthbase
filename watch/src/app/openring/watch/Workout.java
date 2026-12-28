package app.openring.watch;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/** Runs during a workout or while the live page asks for it: heart rate from the watch's own sensor, and the rest between sets. */
public final class Workout extends Service implements SensorEventListener {
    static volatile int bpm;
    static volatile long bpmAt, restEnds, began;
    static volatile boolean on;
    private static final long FORGOTTEN = 45 * 60000L;
    private final Handler h = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock awake;
    private long minute, sum;
    private int n;
    private boolean listening;
    private final Runnable restOver = () -> {
        restEnds = 0;
        Notes.feel(this, true);
        if (awake != null && awake.isHeld()) awake.release();
        note();
        Box.changed();
    };
    private final Runnable forgotten = this::stopSelf;

    static boolean canMeasure(Context c) {
        return c.checkSelfPermission(Manifest.permission.BODY_SENSORS) == PackageManager.PERMISSION_GRANTED;
    }

    static void start(Context c, int rest) {
        c.startForegroundService(new Intent(c, Workout.class).putExtra("rest", rest));
    }

    static void stop(Context c) {
        c.stopService(new Intent(c, Workout.class));
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        if (!on) began = System.currentTimeMillis();
        on = true;
        int rest = i == null ? 0 : i.getIntExtra("rest", 0);
        if (rest != 0) {
            h.removeCallbacks(restOver);
            restEnds = 0;
            if (awake != null && awake.isHeld()) awake.release();
        }
        if (rest > 0) {
            restEnds = System.currentTimeMillis() + rest * 1000L;
            awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "healthbase:rest");
            awake.acquire(rest * 1000L + 5000);
            h.postDelayed(restOver, rest * 1000L);
        }
        h.removeCallbacks(forgotten);
        h.postDelayed(forgotten, FORGOTTEN);
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(7, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH);
            else startForeground(7, build());
        } catch (RuntimeException e) { // no permission for it: the timer still runs while the page is open
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!listening && Box.set(this, "w_hr") == 1 && canMeasure(this)) {
            SensorManager sm = getSystemService(SensorManager.class);
            Sensor s = sm.getDefaultSensor(Sensor.TYPE_HEART_RATE, true);
            if (s == null) s = sm.getDefaultSensor(Sensor.TYPE_HEART_RATE);
            listening = s != null && sm.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL);
        }
        Box.changed();
        return START_NOT_STICKY;
    }

    private void note() {
        getSystemService(NotificationManager.class).notify(7, build());
    }

    private Notification build() {
        NotificationChannel ch = new NotificationChannel("workout", "During a workout", NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        Notification.Builder b = new Notification.Builder(this, "workout").setSmallIcon(R.drawable.ic_train).setOngoing(true).setContentIntent(Notes.open(this, "train")).setLocalOnly(true).setShowWhen(true).setUsesChronometer(true).setCategory(Notification.CATEGORY_WORKOUT);
        if (restEnds > 0) return b.setContentTitle("Rest").setWhen(restEnds).setChronometerCountDown(true).build();
        return b.setContentTitle("Workout").setWhen(began).build();
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        int v = Math.round(e.values[0]);
        if (v < 25 || v > 240 || e.accuracy == SensorManager.SENSOR_STATUS_NO_CONTACT || e.accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE) return;
        bpm = v;
        bpmAt = System.currentTimeMillis();
        long m = bpmAt / 60000 * 60;
        if (m != minute) flush();
        minute = m;
        sum += v;
        n++;
        Box.changed();
    }

    private void flush() {
        if (n > 0) Box.beat(this, minute, Math.round((float) sum / n));
        sum = n = 0;
    }

    @Override
    public void onAccuracyChanged(Sensor s, int a) {}

    @Override
    public void onDestroy() {
        flush();
        getSystemService(SensorManager.class).unregisterListener(this);
        h.removeCallbacksAndMessages(null);
        if (awake != null && awake.isHeld()) awake.release();
        on = false;
        bpm = 0;
        restEnds = 0;
        Link.soon(this);
        Box.changed();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
