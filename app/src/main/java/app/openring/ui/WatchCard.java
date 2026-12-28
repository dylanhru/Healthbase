package app.openring.ui;

import android.app.TimePickerDialog;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.openring.R;
import app.openring.core.WatchSettings;
import app.openring.core.analysis.NorthStar;
import app.openring.data.AutoExport;
import app.openring.data.Prefs;
import app.openring.data.WatchLink;
import app.openring.sync.WatchService;

/** Settings for the Healthbase app on the watch: which watch may connect, and everything it does by itself. The Mac has the same ones. */
final class WatchCard {
    private WatchCard() {}

    /** The connection. */
    static void link(final SettingsActivity a, final LinearLayout card) {
        card.removeAllViews();
        card.addView(Ui.caption(a, "Healthbase on your watch"));
        card.addView(Ui.gap(a, 6));
        boolean there = WatchLink.address(a) != null;
        if (there) {
            long seen = WatchLink.seen(a);
            card.addView(a.line("Watch", WatchLink.name(a)));
            card.addView(a.line("Last contact", seen == 0 ? "not yet" : SettingsActivity.ago(seen)));
        }
        card.addView(Ui.body(a, there ? "What you say on your wrist goes to this phone over Bluetooth, and from here into your logs and to your Mac. Away from the phone the watch keeps it and sends it later."
                : "Say what you ate, drank, trained or want changed, straight from your wrist. Pick the watch that is paired with this phone."));
        a.action(card, there ? "Pick another watch" : "Connect a watch", Ui.OXY, new Runnable() {
            @Override
            public void run() {
                choose(a, card);
            }
        });
        if (there) a.small(card, "Disconnect", Ui.WARN, new Runnable() {
            @Override
            public void run() {
                WatchLink.allow(a, null, null);
                WatchService.stop(a);
                link(a, card);
            }
        });
    }

    private static void choose(final SettingsActivity a, final LinearLayout card) {
        if (!Permissions.granted(a)) {
            Permissions.request(a);
            return;
        }
        List<Sheet.Item> items = new ArrayList<Sheet.Item>();
        BluetoothManager bm = (BluetoothManager) a.getSystemService(Context.BLUETOOTH_SERVICE);
        if (bm.getAdapter() != null) for (final BluetoothDevice d : bm.getAdapter().getBondedDevices()) {
            final String name = d.getName() == null ? d.getAddress() : d.getName();
            BluetoothClass k = d.getBluetoothClass();
            boolean watch = k != null && k.getMajorDeviceClass() == BluetoothClass.Device.Major.WEARABLE || name.toLowerCase(Locale.ROOT).contains("watch");
            Sheet.Item i = new Sheet.Item(R.drawable.ic_live, watch ? Ui.OXY : Ui.TEXT_3, name, watch ? "Looks like a watch" : "Paired with this phone", null, new Runnable() {
                @Override
                public void run() {
                    WatchLink.allow(a, d.getAddress(), name);
                    WatchService.stop(a);
                    WatchService.start(a);
                    link(a, card);
                    Snack.show(a, Snack.OK, "Now open Healthbase on " + name + ".");
                }
            });
            items.add(watch ? 0 : items.size(), i);
        }
        if (items.isEmpty()) Snack.show(a, Snack.WARN, "No paired device found. Switch Bluetooth on first.");
        else Sheet.pick(a, "Which one is your watch?", "Only this one may connect", items, false);
    }

    /** One card per group of settings. Everything is saved as soon as it is changed. */
    static LinearLayout group(final SettingsActivity a, int group) {
        LinearLayout card = Ui.card(a);
        card.addView(Ui.caption(a, "Watch: " + WatchSettings.GROUPS[group].toLowerCase(Locale.US)));
        for (final String[] s : WatchSettings.ALL) {
            if (Integer.parseInt(s[1]) != group) continue;
            card.addView(Ui.gap(a, 12));
            if (s[2].equals("switch")) toggle(a, card, s);
            else row(a, card, s);
            card.addView(Ui.text(a, s[7], 12, Ui.TEXT_3, Ui.REGULAR));
        }
        return card;
    }

    private static void save(SettingsActivity a, String key, int v) {
        Prefs.of(a).setWatchSet(key, v);
        AutoExport.logsSoon(a); // Healthbase on the Mac shows the same
    }

    private static void toggle(final SettingsActivity a, LinearLayout card, final String[] s) {
        Switch w = new Switch(a);
        w.setText(s[6]);
        w.setTextColor(Ui.TEXT);
        w.setChecked(Prefs.of(a).watchSet(s[0]) == 1);
        w.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                save(a, s[0], on ? 1 : 0);
            }
        });
        card.addView(w, Ui.matchWrap());
    }

    static String shown(String[] s, int v) {
        if (s[2].equals("time")) return v == 0 ? "Off" : NorthStar.clock(v);
        if (s[2].equals("choice")) return s[8].split("\\|")[v];
        return v == 0 ? "Off" : v + " " + s[8];
    }

    private static void row(final SettingsActivity a, LinearLayout card, final String[] s) {
        LinearLayout r = Ui.hbox(a);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        r.setBackground(Ui.touch(a, 10));
        r.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
        r.addView(Ui.text(a, s[6], 14, Ui.TEXT, Ui.REGULAR), Ui.weight(1));
        final TextView v = Ui.text(a, shown(s, Prefs.of(a).watchSet(s[0])), 14, Ui.OXY, Ui.MEDIUM);
        r.addView(v);
        r.setContentDescription(s[6] + ", " + v.getText());
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                if (s[2].equals("time")) time(a, s, v);
                else if (s[2].equals("choice")) choice(a, s, v);
                else number(a, s, v);
            }
        });
        card.addView(r, Ui.matchWrap());
    }

    private static void set(SettingsActivity a, String[] s, TextView v, int value) {
        save(a, s[0], value);
        v.setText(shown(s, value));
        ((View) v.getParent()).setContentDescription(s[6] + ", " + v.getText());
    }

    private static void time(final SettingsActivity a, final String[] s, final TextView v) {
        int now = Prefs.of(a).watchSet(s[0]), at = now == 0 ? Math.max(480, Integer.parseInt(s[3])) : now;
        TimePickerDialog d = new TimePickerDialog(a, new TimePickerDialog.OnTimeSetListener() {
            @Override
            public void onTimeSet(TimePicker p, int h, int m) {
                set(a, s, v, Math.max(1, h * 60 + m)); // midnight is a minute later, because 0 is off
            }
        }, at / 60, at % 60, android.text.format.DateFormat.is24HourFormat(a));
        d.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "Off", new android.content.DialogInterface.OnClickListener() {
            @Override
            public void onClick(android.content.DialogInterface x, int w) {
                set(a, s, v, 0);
            }
        });
        d.show();
    }

    private static void choice(final SettingsActivity a, final String[] s, final TextView v) {
        List<Sheet.Item> items = new ArrayList<Sheet.Item>();
        String[] names = s[8].split("\\|");
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            items.add(new Sheet.Item(0, Ui.OXY, names[i], null, null, new Runnable() {
                @Override
                public void run() {
                    set(a, s, v, k);
                }
            }));
        }
        Sheet.pick(a, s[6], s[7], items, false);
    }

    private static void number(final SettingsActivity a, final String[] s, final TextView v) {
        LinearLayout box = Ui.vbox(a);
        box.addView(Ui.h2(a, s[6]));
        box.addView(Ui.text(a, "From " + s[4] + " to " + s[5] + " " + s[8] + ".", 13, Ui.TEXT_2, Ui.REGULAR));
        final EditText in = a.num(box, s[8].substring(0, 1).toUpperCase(Locale.US) + s[8].substring(1), Prefs.of(a).watchSet(s[0]));
        in.setInputType(InputType.TYPE_CLASS_NUMBER);
        final android.app.Dialog[] d = new android.app.Dialog[1];
        a.action(box, "Save", Ui.OXY, new Runnable() {
            @Override
            public void run() {
                int low = Integer.parseInt(s[4]), high = Integer.parseInt(s[5]);
                set(a, s, v, SetupActivity.num(in, Integer.parseInt(s[3]), low, high));
                d[0].dismiss();
            }
        });
        d[0] = Sheet.form(a, box);
        d[0].show();
    }
}
