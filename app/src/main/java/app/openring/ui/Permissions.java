package app.openring.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import app.openring.data.Mornings;
import app.openring.data.Prefs;

import java.util.ArrayList;
import java.util.List;

/** Runtime permissions for Bluetooth (and notifications for the sync indicator). */
public final class Permissions {
    private Permissions() {}

    static String[] needed() {
        List<String> l = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= 31) {
            l.add(Manifest.permission.BLUETOOTH_SCAN);
            l.add(Manifest.permission.BLUETOOTH_CONNECT);
        } else {
            l.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        return l.toArray(new String[0]);
    }

    public static boolean granted(Context c) {
        for (String p : needed()) if (c.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }

    static final int CALENDAR = 5;

    /** Switches morning appointments on. Android asks first when this app may not read the calendar yet. */
    static boolean mornings(Activity a) {
        Prefs.of(a).setMornings(true);
        if (Mornings.allowed(a)) return true;
        a.requestPermissions(new String[] {Manifest.permission.READ_CALENDAR}, CALENDAR);
        return false;
    }

    /** After Android's question: the calendars to choose from, or what to do when it was refused. */
    static void answered(final Activity a, final Runnable done) {
        if (Mornings.allowed(a)) {
            calendars(a, done);
            return;
        }
        Prefs.of(a).setMornings(false);
        android.widget.Toast.makeText(a, "Not switched on. Android has to allow the calendar.", android.widget.Toast.LENGTH_LONG).show();
        // refused for good: Android does not ask again, only its own page can change it
        if (!a.shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR)) {
            a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + a.getPackageName())));
        }
        done.run();
    }

    /** Every calendar on this phone under its account, to tick those that count. */
    static void calendars(final Activity a, final Runnable done) {
        final List<Mornings.Cal> all = Mornings.calendars(a);
        if (all.isEmpty()) {
            android.widget.Toast.makeText(a, "No calendar found. Add your account to this phone first.", android.widget.Toast.LENGTH_LONG).show();
            done.run();
            return;
        }
        final List<Sheet.Item> items = new ArrayList<Sheet.Item>();
        for (Mornings.Cal k : all) {
            Sheet.Item i = new Sheet.Item(0, Ui.OXY, k.own ? "Main calendar" : k.name, null, k.account.isEmpty() ? "On this phone" : k.account, null);
            i.on = k.on;
            items.add(i);
        }
        Sheet.many(a, "Your calendars", "Tick those with appointments you get up for", items, new Runnable() {
            @Override
            public void run() {
                StringBuilder ids = new StringBuilder();
                for (int i = 0; i < items.size(); i++) if (items.get(i).on) ids.append(ids.length() == 0 ? "" : ",").append(all.get(i).id);
                Prefs.of(a).setMorningCalendars(ids.toString());
                app.openring.data.AutoExport.logsSoon(a);
                done.run();
            }
        });
        done.run();
    }

    public static void request(Activity a) {
        List<String> l = new ArrayList<String>();
        for (String p : needed()) l.add(p);
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS);
        a.requestPermissions(l.toArray(new String[0]), 1);
    }
}
