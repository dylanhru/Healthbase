package app.openring.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.openring.ble.RingManager;
import app.openring.core.Hex;
import app.openring.core.Protocol;
import app.openring.core.SettingsFind;
import app.openring.core.Texts;
import org.json.JSONObject;

import app.openring.core.analysis.StageFilter;
import app.openring.data.Analyzer;
import app.openring.data.Db;
import app.openring.data.Exporter;
import app.openring.data.Json;
import app.openring.data.Prefs;
import app.openring.data.ScreenDays;
import app.openring.data.ScreenUse;
import app.openring.sync.SyncJob;
import app.openring.sync.SyncService;

/** Ring, profile, key, data and advanced settings. */
public final class SettingsActivity extends Activity implements RingManager.Listener {
    private static final int EXPORT_CSV = 11, EXPORT_DB = 12, BACKUP_KEY = 13, BACKUP_FULL = 14, SYNC_DIR = 15;
    private ScrollView scroll;
    private LinearLayout chips;
    private LinearLayout root;
    private TextView status;
    private final int[] featureModes = {-1, -1, -1};
    /** Detail level picked in the Sleep stage detail card, saved only with its button. */
    private int detailChoice = -1;
    private LinearLayout stagesCard;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        ScrollView s = new ScrollView(this);
        scroll = s;
        s.setBackgroundColor(Ui.BG);
        root = Ui.vbox(this);
        root.setFocusableInTouchMode(true); // so the keyboard waits for a tap into the search
        int p = Ui.dp(this, 16);
        root.setPadding(p, Ui.dp(this, 8), p, p);
        s.addView(root);
        setContentView(s);
        Dictation.over(this);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        RingManager.get(this).addListener(this);
        // back from Android's usage access page: show the new state, and read the screen log the first time
        Prefs p = Prefs.of(this);
        boolean allowedNow = ScreenUse.allowed(this);
        if (screenCard != null && allowedNow != screenAllowedShown) fillScreenCard(p); // keeps a goal being typed otherwise
        if (gamesCard != null) app.openring.ui.games.GamesActivity.fill(this, gamesCard); // new best scores
        if (!screenRead && !p.demo() && ScreenUse.supported() && allowedNow && !ScreenDays.any(Db.get(this))) {
            screenRead = true;
            updateNights("Reading screen time");
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        app.openring.data.AutoExport.logsSoon(this); // for the Mac
        RingManager.get(this).removeListener(this);
    }

    @Override
    public void onRingStatus() {
        if (status != null) status.setText(RingManager.get(this).status());
    }

    /**
     * Cards in the order people use them (issue #14): updates and the ring first, things set once in
     * the middle, rare and risky actions last. Each card's main action is a big button, the rest small.
     * One area shows at a time, picked with the chips on top. The search goes through all of them.
     */
    void build() {
        root.removeAllViews();
        cards.clear();
        final Prefs p = Prefs.of(this);
        LinearLayout top = Ui.hbox(this);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.ImageView back = new android.widget.ImageView(this);
        back.setImageResource(app.openring.R.drawable.ic_chevron_left);
        back.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT_2));
        int bp = Ui.dp(this, 8);
        back.setPadding(bp, bp, bp, bp);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                leave();
            }
        });
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        top.addView(Ui.h1(this, "Settings"));
        root.addView(top);
        root.addView(Ui.gap(this, 8));
        root.addView(searchField(), Ui.matchWrap());
        root.addView(Ui.gap(this, 10));
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chips = Ui.hbox(this);
        hs.addView(chips);
        root.addView(hs);
        root.addView(Ui.gap(this, 8));
        status = Ui.text(this, RingManager.get(this).status(), 12, Ui.TEXT_2, Ui.REGULAR);
        root.addView(status);
        root.addView(Ui.gap(this, 8));
        nothing = Ui.text(this, "", 14, Ui.TEXT_2, Ui.REGULAR);
        nothing.setVisibility(View.GONE);
        root.addView(nothing);
        if (p.demo()) {
            LinearLayout demo = Ui.card(this);
            demo.addView(Ui.caption(this, "Demo mode"));
            demo.addView(Ui.body(this, "You are looking at a made up person's data. Your own data (if any) is kept separately and untouched."));
            action(demo, p.hasKey() ? "Leave the demo, back to my ring" : "Leave the demo and connect a ring", Ui.SLEEP, new Runnable() {
                @Override
                public void run() {
                    app.openring.data.Demo.leave(SettingsActivity.this);
                    startActivity(new Intent(SettingsActivity.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                    finish();
                }
            });
            root.addView(demo);
            add(APP, updatesCard(), "version new release download");
            add(APP, speakCard(), "microphone dictate voice tile quick settings shortcut");
            carCard = Ui.card(this);
            fillCar(carCard);
            add(APP, carCard, "car android auto drive driving voice message north star");
            stagesCard = stageDetailCard(p);
            add(SLEEP, stagesCard, "rem deep light stages night");
            morningsCard = Ui.card(this);
            fillMornings(morningsCard);
            add(SLEEP, morningsCard, "wake up alarm meeting");
            bedCard = Ui.card(this);
            fillBed(bedCard);
            add(SLEEP, bedCard, "notification alert night");
            screenCard = Ui.card(this);
            fillScreenCard(p);
            add(SCREEN, screenCard, "limit usage minutes app video music");
            gamesCard = app.openring.ui.games.GamesActivity.settingsCard(this);
            add(GAMES, gamesCard, "play");
            LinearLayout about = Ui.card(this);
            about.addView(Ui.caption(this, "About"));
            about.addView(Ui.body(this, "Healthbase " + version() + ". Local first companion for the Oura Ring. Not affiliated with Oura Health. Not a medical device."));
            add(APP, about, "version licence privacy medical");
            areaChips();
            scrollToSection();
            return;
        }

        // ---- updates ----
        LinearLayout updates = updatesCard();
        add(APP, updates, "version new release download");
        add(APP, speakCard(), "microphone dictate voice tile quick settings shortcut");
        carCard = Ui.card(this);
        fillCar(carCard);
        add(APP, carCard, "car android auto drive driving voice message north star");

        // ---- ring ----
        LinearLayout ring = Ui.card(this);
        ring.addView(Ui.caption(this, "Ring"));
        ring.addView(line("Serial", nz(p.serial())));
        ring.addView(line("Model", model(p.hardware())));
        ring.addView(line("Firmware", nz(p.firmware())));
        ring.addView(line("Battery", p.battery() < 0 ? "--" : p.battery() + "%  (" + ago(p.batteryAt()) + ")"));
        ring.addView(line("Last sync", p.lastSync() == 0 ? "never" : ago(p.lastSync())));
        Db db = Db.get(this);
        ring.addView(line("Stored events", String.format(Locale.getDefault(), "%,d", db.eventCount())));
        long undated = db.undatedCount();
        if (undated > 0) ring.addView(line("Waiting for a time anchor", String.format(Locale.getDefault(), "%,d", undated)));
        action(ring, "Sync now", Ui.SLEEP, new Runnable() {
            @Override
            public void run() {
                if (!Permissions.granted(SettingsActivity.this)) {
                    Permissions.request(SettingsActivity.this);
                    return;
                }
                SyncService.start(SettingsActivity.this);
            }
        });
        small(ring, "Find my ring", Ui.OXY, new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(SettingsActivity.this, FinderActivity.class));
            }
        });
        Switch sw = new Switch(this);
        sw.setText("Sync about every 3 hours when the ring is nearby");
        sw.setTextColor(Ui.TEXT);
        sw.setChecked(p.backgroundSync());
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                p.setBackgroundSync(on);
                SyncJob.schedule(SettingsActivity.this);
            }
        });
        LinearLayout.LayoutParams swl = Ui.matchWrap();
        swl.setMargins(0, Ui.dp(this, 10), 0, 0);
        ring.addView(sw, swl);
        add(RING, ring, "oura bluetooth connect battery background sync serial");

        // ---- the app on the watch ----
        watchCard = Ui.card(this);
        WatchCard.link(this, watchCard);
        add(WATCH, watchCard, "pixel watch wear bluetooth connect pair");
        for (int g = 0; g < app.openring.core.WatchSettings.GROUPS.length; g++) add(WATCH, WatchCard.group(this, g), "watch wrist notification alert buzz vibration microphone voice dictation");

        // ---- profile ----
        LinearLayout prof = Ui.card(this);
        prof.addView(Ui.caption(this, "Profile and goals"));
        prof.addView(Ui.text(this, "Used for calories, goals and the sleep you need at your age.", 12, Ui.TEXT_3, Ui.REGULAR));
        LinearLayout body = Ui.hbox(this);
        body.setGravity(android.view.Gravity.BOTTOM); // inputs stay level when a label wraps
        final EditText age = num(column(body, 0), "Age", p.age());
        final EditText weight = num(column(body, 1), "Weight (kg)", p.weightKg());
        final EditText height = num(column(body, 2), "Height (cm)", p.heightCm());
        prof.addView(body, Ui.matchWrap());
        if (sexChoice < 0) sexChoice = p.sex();
        prof.addView(Ui.gap(this, 8));
        prof.addView(Ui.text(this, "Sex", 12, Ui.TEXT_3, Ui.REGULAR));
        final LinearLayout sexRow = Ui.hbox(this);
        fillSex(sexRow);
        prof.addView(sexRow, Ui.matchWrap());
        final EditText target = num(prof, "Daily active calorie goal (0 = automatic)", p.targetKcal());
        action(prof, "Save and re analyse", Ui.ACTIVE, new Runnable() {
            @Override
            public void run() {
                int kg = SetupActivity.num(weight, 72, 30, 250);
                if (kg != p.weightKg() && !p.demo()) app.openring.data.Weights.add(SettingsActivity.this, java.time.LocalDate.now(), kg); // so the Mac knows too
                p.setProfile(SetupActivity.num(age, 35, 10, 100), sexChoice, kg,
                        SetupActivity.num(height, 175, 100, 230), SetupActivity.num(target, 0, 0, 3000));
                kept(age, weight, height, target);
                reanalyse();
            }
        });
        addPressure(prof, p);
        add(PROFILE, prof, "me body kilos calories gender hypotension dizzy");

        // ---- sleep stage detail ----
        stagesCard = stageDetailCard(p);
        add(SLEEP, stagesCard, "rem deep light stages night");

        // ---- morning appointments ----
        morningsCard = Ui.card(this);
        fillMornings(morningsCard);
        add(SLEEP, morningsCard, "wake up alarm meeting");

        // ---- bedtime reminder ----
        bedCard = Ui.card(this);
        fillBed(bedCard);
        add(SLEEP, bedCard, "notification alert night");

        // ---- screen time ----
        screenCard = Ui.card(this);
        fillScreenCard(p);
        add(SCREEN, screenCard, "limit usage minutes app video music");

        // ---- ring games (issue #15) ----
        gamesCard = app.openring.ui.games.GamesActivity.settingsCard(this);
        add(GAMES, gamesCard, "play");

        // ---- measurements ----
        LinearLayout feat = Ui.card(this);
        feat.addView(Ui.caption(this, "Measurements on the ring"));
        feat.addView(Ui.body(this, "A ring paired outside the official app starts with daytime heart rate and blood oxygen switched off. "
                + "The button shows whether each one is on now; tap it to switch. ? means not read yet: tap it, or Read from ring."));
        final String[] names = {"Daytime heart rate", "Blood oxygen (SpO2) at night", "Resting heart rate"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            LinearLayout row = Ui.hbox(this);
            row.setPadding(0, Ui.dp(this, 8), 0, 0);
            row.addView(Ui.text(this, names[i], 14, Ui.TEXT, Ui.REGULAR), Ui.weight(1));
            String state = featureModes[i] < 0 ? "?" : featureModes[i] == 0 ? "Off" : "On";
            TextView t = Ui.smallButton(this, state, featureModes[i] > 0 ? Ui.GOOD : Ui.TEXT_2);
            t.setMinWidth(Ui.dp(this, 64));
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (featureModes[k] < 0) {
                        readFromRing(); // state unknown: read it first instead of guessing
                        return;
                    }
                    final int mode = featureModes[k] > 0 ? Protocol.MODE_OFF : Protocol.MODE_AUTOMATIC;
                    RingManager.get(SettingsActivity.this).setFeature(RingManager.FEATURES[k], mode, new RingManager.Callback() {
                        @Override
                        public void done(boolean ok, String message) {
                            if (!ok) {
                                problem(message);
                                return;
                            }
                            say(message);
                            featureModes[k] = mode;
                            build();
                        }
                    });
                }
            });
            row.addView(t);
            feat.addView(row, Ui.matchWrap());
        }
        small(feat, "Read from ring", Ui.GOOD, new Runnable() {
            @Override
            public void run() {
                readFromRing();
            }
        });
        add(RING, feat, "sensor oxygen spo2 pulse");

        // ---- key ----
        LinearLayout key = Ui.card(this);
        key.addView(Ui.caption(this, "Key and backup"));
        key.addView(Ui.body(this, "Keep a copy of the key. Without it you would have to factory reset the ring to connect again. "
                + "A backup file restores the app on a new phone from the setup screen (Restore from a backup)."));
        key.addView(Ui.gap(this, 6));
        final TextView kt = Ui.text(this, "•••• tap Show key ••••", 15, Ui.TEXT, android.graphics.Typeface.MONOSPACE);
        kt.setTextIsSelectable(true);
        key.addView(kt);
        pair(key, "Show key", Ui.TEXT_2, new Runnable() {
            @Override
            public void run() {
                kt.setText(Hex.encode(p.loadKey()));
            }
        }, "Copy key", Ui.TEXT_2, new Runnable() {
            @Override
            public void run() {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Ring key", Hex.encode(p.loadKey())));
                say("Copied");
            }
        });
        key.addView(Ui.gap(this, 10));
        key.addView(Ui.text(this, "Save a backup file", 12, Ui.TEXT_3, Ui.REGULAR));
        pair(key, "Key and settings only", Ui.SLEEP, new Runnable() {
            @Override
            public void run() {
                create("open-ring-backup.zip", "application/zip", BACKUP_KEY);
            }
        }, "Everything, with history", Ui.SLEEP, new Runnable() {
            @Override
            public void run() {
                create("open-ring-full-backup.zip", "application/zip", BACKUP_FULL);
            }
        });
        key.addView(Ui.gap(this, 6));
        key.addView(Ui.text(this, "The backup holds your ring key in readable form. Keep it as private as the key itself.", 12, Ui.TEXT_3, Ui.REGULAR));
        add(DATA, key, "restore password secret new phone save");

        // ---- data ----
        LinearLayout data = Ui.card(this);
        data.addView(Ui.caption(this, "Export"));
        data.addView(Ui.body(this, "For spreadsheets or your own analysis. These files hold no key."));
        pair(data, "Daily summaries (CSV)", Ui.TEXT_2, new Runnable() {
            @Override
            public void run() {
                create("open-ring-daily.csv", "text/csv", EXPORT_CSV);
            }
        }, "Full database", Ui.TEXT_2, new Runnable() {
            @Override
            public void run() {
                create("open-ring.db", "application/octet-stream", EXPORT_DB);
            }
        });
        add(DATA, data, "download spreadsheet excel save");

        // ---- sync folder (healthbase) ----
        LinearLayout sync = Ui.card(this);
        sync.addView(Ui.caption(this, "Sync folder"));
        sync.addView(Ui.body(this, "After every ring sync the daily CSV and the database are written into this folder. Share it with your computer (for example with Syncthing) and put the dashboard.html it builds back in the same folder: the All page shows it. Profile, goals and the screen time switches are kept the same in Healthbase on your Mac, and the newest change wins. Syncing also wakes Syncthing, once Service Control by Broadcast is on in its settings, under Experimental."));
        final String dir = Prefs.of(this).syncDir();
        sync.addView(Ui.text(this, dir == null ? "No folder chosen" : "Folder: " + android.net.Uri.parse(dir).getLastPathSegment(), 12, Ui.TEXT_3, Ui.REGULAR));
        if (dir != null && !Prefs.of(this).demo()) {
            final android.widget.TextView got = Ui.text(this, "Asking which logs your computer has\u2026", 14, Ui.TEXT, Ui.REGULAR);
            got.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
            sync.addView(got);
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final String s = app.openring.data.AutoExport.received(SettingsActivity.this);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            got.setText(s);
                        }
                    });
                }
            }).start();
        }
        sync.addView(Ui.gap(this, 6));
        pair(sync, "Choose folder", Ui.TEXT_2, new Runnable() {
            @Override
            public void run() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(i, SYNC_DIR);
            }
        }, "Export now", Ui.TEXT_2, new Runnable() {
            @Override
            public void run() {
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final String err = app.openring.data.AutoExport.run(SettingsActivity.this);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                boolean none = Prefs.of(SettingsActivity.this).syncDir() == null;
                                Snack.show(SettingsActivity.this, err != null ? Snack.ERROR : none ? Snack.WARN : Snack.OK, err != null ? err : none ? "Choose a folder first" : "Exported to the sync folder");
                            }
                        });
                    }
                }).start();
            }
        });
        add(DATA, sync, "syncthing mac computer dashboard healthbase");

        // ---- help ----
        LinearLayout help = Ui.card(this);
        help.addView(Ui.caption(this, "Help and diagnostics"));
        help.addView(Ui.body(this, "Data check follows your data from the ring to the screens and shows where it stops. Safe to share. "
                + "Re analyse works out all nights and days again from the stored ring data. With a long history this can take a few minutes."));
        pair(help, "Data check and log", Ui.GOOD, new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(SettingsActivity.this, LogActivity.class));
            }
        }, "Re analyse all", Ui.TEXT_2, new Runnable() {
            @Override
            public void run() {
                reanalyse();
            }
        });
        add(APP, help, "problem error support log");

        // ---- danger ----
        LinearLayout danger = Ui.card(this);
        danger.addView(Ui.caption(this, "Careful"));
        danger.addView(Ui.text(this, "Each of these asks before it does anything.", 12, Ui.TEXT_3, Ui.REGULAR));
        small(danger, "Use a different key or ring", Ui.WARN, new Runnable() {
            @Override
            public void run() {
                confirm("Forget this ring?", "The saved key is removed from this phone. Your synced history stays. If you restore a full backup later, the app asks before it replaces this history.", new Runnable() {
                    @Override
                    public void run() {
                        p.clearKey();
                        p.setSetupDone(false);
                        startActivity(new Intent(SettingsActivity.this, SetupActivity.class));
                        finish();
                    }
                });
            }
        });
        small(danger, "Factory reset the ring", Ui.WARN, new Runnable() {
            @Override
            public void run() {
                factoryReset();
            }
        });
        small(danger, "Delete all local data", Ui.WARN, new Runnable() {
            @Override
            public void run() {
                confirm("Delete everything?", "All synced events and results on this phone are erased. The ring keeps its key.", new Runnable() {
                    @Override
                    public void run() {
                        Db.get(SettingsActivity.this).resetAll();
                        say("Deleted");
                        build();
                    }
                });
            }
        });
        add(DATA, danger, "remove erase reset forget new ring delete");

        LinearLayout about = Ui.card(this);
        about.addView(Ui.caption(this, "About"));
        about.addView(Ui.body(this, "Healthbase " + version() + ". A local first companion for Oura Ring 3, 4 and 5. Built on the open source app Open Ring by busssard. Protocol and algorithms ported from open_oura and open_health "
                + "(MIT, Thomas Marchand), with notes from ringverse, OpenStrap, BrightOura and the Gadgetbridge Ring 4 work. The Screen tab follows the idea of ScreenTime by Markus Fisch. Not affiliated with Oura Health. "
                + "Not a medical device."));
        add(APP, about, "version licence privacy medical");
        areaChips();
        scrollToSection();
    }

    private static final String APP = "App", RING = "Ring", WATCH = "Watch", PROFILE = "Profile", SLEEP = "Sleep", SCREEN = "Screen time", GAMES = "Games", DATA = "Backup and data";
    private static final String[] AREAS = {APP, RING, WATCH, PROFILE, SLEEP, SCREEN, GAMES, DATA};
    /** The area that shows, and what is typed into the search. Both stay when the page is built again. */
    private String area = APP, typed = "";
    private EditText search;
    private TextView nothing;
    private final List<Found> cards = new ArrayList<Found>();

    /** A card, its area and other words people may look for it with. */
    private static final class Found {
        final String area, words;
        final View card;

        Found(String area, View card, String words) {
            this.area = area;
            this.card = card;
            this.words = words;
        }
    }

    private void add(String area, View card, String words) {
        cards.add(new Found(area, card, words));
        root.addView(card);
    }

    private View searchField() {
        LinearLayout box = Ui.hbox(this);
        box.setGravity(android.view.Gravity.CENTER_VERTICAL);
        box.setBackground(Ui.input(this));
        android.widget.ImageView glass = new android.widget.ImageView(this);
        glass.setImageResource(app.openring.R.drawable.ic_search);
        glass.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT_2));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22));
        gl.setMargins(Ui.dp(this, 14), 0, 0, 0);
        box.addView(glass, gl);
        search = new EditText(this);
        search.setText(typed);
        search.setHint("Search settings");
        search.setHintTextColor(Ui.TEXT_3);
        search.setTextColor(Ui.TEXT);
        search.setSingleLine(true);
        search.setBackground(null);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        int pd = Ui.dp(this, 12);
        search.setPadding(pd, pd, pd, pd);
        box.addView(search, Ui.weight(1));
        final android.widget.ImageView x = new android.widget.ImageView(this);
        x.setImageResource(app.openring.R.drawable.ic_close);
        x.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT_2));
        x.setContentDescription("Clear search");
        x.setPadding(pd, pd, pd, pd);
        x.setVisibility(typed.isEmpty() ? View.GONE : View.VISIBLE);
        x.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                search.setText("");
            }
        });
        box.addView(x, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                typed = s.toString();
                x.setVisibility(typed.isEmpty() ? View.GONE : View.VISIBLE);
                areaChips();
            }
        });
        return box;
    }

    /** Everything a card says. What was typed into its fields is left out. */
    private static void read(View v, StringBuilder out) {
        if (v instanceof EditText) return;
        if (v instanceof TextView) out.append(((TextView) v).getText()).append(' ');
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) read(g.getChildAt(i), out);
        }
    }

    /** Shows the picked area, or every card the search finds, and draws the chips to match. */
    private void areaChips() {
        boolean finding = !typed.trim().isEmpty();
        List<String> texts = new ArrayList<String>();
        for (Found f : cards) {
            StringBuilder s = new StringBuilder(f.area).append(' ').append(f.words).append(' ');
            if (finding) read(f.card, s);
            texts.add(s.toString());
        }
        boolean[] fits = SettingsFind.match(typed, texts);
        boolean any = false;
        chips.removeAllViews();
        for (final String name : AREAS) {
            int count = 0;
            boolean there = false;
            for (int i = 0; i < fits.length; i++) {
                Found f = cards.get(i);
                if (!f.area.equals(name)) continue;
                there = true;
                boolean shown = finding ? fits[i] : name.equals(area);
                f.card.setVisibility(shown ? View.VISIBLE : View.GONE);
                if (shown) count++;
            }
            if (!there) continue; // the demo has no ring
            any |= count > 0;
            boolean on = !finding && name.equals(area);
            TextView chip = Ui.button(this, finding && count > 0 ? name + "  " + count : name, on ? Ui.ACTIVE : Ui.TEXT_2, false);
            if (on) chip.setBackground(Ui.rounded(Ui.alpha(Ui.ACTIVE, 0.18f), Ui.dp(this, 24)));
            chip.setSelected(on);
            chip.setAlpha(finding && count == 0 ? 0.35f : 1);
            chip.setTextSize(13);
            int ph = Ui.dp(this, 14), pv = Ui.dp(this, 9);
            chip.setPadding(ph, pv, ph, pv);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openArea(name);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(0, 0, Ui.dp(this, 8), 0);
            chips.addView(chip, lp);
        }
        nothing.setVisibility(finding && !any ? View.VISIBLE : View.GONE);
        nothing.setText("Nothing in Settings matches \u201c" + typed.trim() + "\u201d.");
    }

    private void openArea(String name) {
        area = name;
        if (typed.isEmpty()) areaChips();
        else search.setText(""); // draws the chips too
        ((android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
        scroll.scrollTo(0, 0);
    }

    @Override
    public void onBackPressed() {
        if (typed.isEmpty()) leave();
        else search.setText("");
    }

    /** Back to the app, after a question when a number here is changed but not saved. */
    private void leave() {
        if (sexChoice < 0 || sexChoice == Prefs.of(this).sex()) {
            if (!changed(root)) {
                finish();
                return;
            }
        }
        Sheet.discard(this, new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
    }

    static boolean changed(View v) {
        if (v instanceof EditText && v.getTag() instanceof String) return !v.getTag().equals(((EditText) v).getText().toString().trim());
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) if (changed(((android.view.ViewGroup) v).getChildAt(i))) return true;
        return false;
    }

    /** These fields are saved as they stand. */
    static void kept(EditText... fields) {
        for (EditText e : fields) e.setTag(e.getText().toString().trim());
    }

    private void addPressure(LinearLayout card, final Prefs p) {
        LinearLayout.LayoutParams swl = Ui.matchWrap();
        swl.setMargins(0, Ui.dp(this, 14), 0, 0);
        Switch pressure = new Switch(this);
        pressure.setText("I tend to have low blood pressure");
        pressure.setTextColor(Ui.TEXT);
        pressure.setChecked(p.lowBp());
        pressure.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                p.setLowBp(on);
            }
        });
        card.addView(pressure, swl);
        card.addView(Ui.text(this, "Adds water and a snack before morning training, a note on standing up slowly, and smaller meals to your advice.", 12, Ui.TEXT_3, Ui.REGULAR));
    }

    private LinearLayout screenCard, gamesCard;
    /** Usage access as shown in the Screen time card, to refresh it only when it changed. */
    private boolean screenAllowedShown;
    /** The first read of the screen log was started (once per app run, even if the log was empty). */
    private static boolean screenRead;

    /**
     * Screen time (issue #13): usage access, the daily goal and whether phone use counts as awake
     * in the sleep analysis. Filled again when coming back from Android's usage access page.
     */
    void fillScreenCard(final Prefs p) {
        final LinearLayout card = screenCard;
        if (card == null) return;
        card.removeAllViews();
        card.addView(Ui.caption(this, "Screen time"));
        card.addView(Ui.body(this, "When you used this phone (from unlocking until the screen goes off). It has its own tab (Screen) and helps the sleep analysis. "
                + "Android only shares this after you switch on Healthbase under usage access in Android's settings. "
                + "It stays on this phone like everything else."));
        if (!p.demo() && !ScreenUse.supported()) {
            card.addView(Ui.gap(this, 6));
            card.addView(Ui.text(this, "Needs Android 9 or newer.", 13, Ui.WARN, Ui.REGULAR));
            return;
        }
        if (p.demo()) {
            card.addView(line("Usage access", "demo data"));
        } else {
            boolean ok = ScreenUse.allowed(this);
            screenAllowedShown = ok;
            card.addView(line("Usage access", ok ? "allowed" : "not allowed yet"));
            small(card, ok ? "Change usage access" : "Allow usage access", Ui.OXY, new Runnable() {
                @Override
                public void run() {
                    ScreenUse.openAccessSettings(SettingsActivity.this);
                }
            });
        }
        final EditText goal = num(card, "Daily goal in minutes (0 for no goal, the score then uses 3 hours)", p.screenGoalMin());
        small(card, "Save goal", Ui.OXY, new Runnable() {
            @Override
            public void run() {
                p.setScreenGoalMin(SetupActivity.num(goal, 180, 0, 1440));
                kept(goal);
                say("Goal saved");
            }
        });
        Switch sw = new Switch(this);
        sw.setText("Count phone use as awake");
        sw.setTextColor(Ui.TEXT);
        sw.setChecked(p.screenAwake());
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                p.setScreenAwake(on);
                updateNights("Updating the nights with phone use");
            }
        });
        LinearLayout.LayoutParams swl = Ui.matchWrap();
        swl.setMargins(0, Ui.dp(this, 14), 0, 0);
        card.addView(sw, swl);
        card.addView(Ui.text(this, "When the screen is on during a night, that time counts as awake, and a night does not start while "
                + "you use the phone.", 12, Ui.TEXT_3, Ui.REGULAR));
        Switch sounds = new Switch(this);
        sounds.setText("Recognise sleep sounds");
        sounds.setTextColor(Ui.TEXT);
        sounds.setChecked(p.sleepSounds());
        sounds.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                p.setSleepSounds(on);
                updateNights("Updating the nights with sleep sounds");
            }
        });
        card.addView(sounds, swl);
        card.addView(Ui.text(this, "A video or music app that plays for an hour or more without a touch, starts between 8 pm and 5 am, and is followed by an hour of "
                + "leaving the phone alone, counts as sleep sounds. It is not screen time and not time awake.", 12, Ui.TEXT_3, Ui.REGULAR));
    }

    /** Reads new screen time and analyses the nights it touches, in the background. */
    void updateNights(final String message) {
        if (message != null) say(message);
        new AsyncTask<Void, Void, Void>() {
            @Override
            protected Void doInBackground(Void... v) {
                try {
                    ScreenUse.collect(SettingsActivity.this, true);
                    Analyzer.run(SettingsActivity.this, null);
                } catch (RuntimeException ignored) {
                    // the analysis stores its own error for the data check
                }
                return null;
            }
        }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }

    /** Reads which measurements are switched on and shows them. */
    void readFromRing() {
        RingManager.get(this).readFeatures(new RingManager.Callback() {
            @Override
            public void done(boolean ok, String message) {
                if (!ok) {
                    problem(message);
                    return;
                }
                for (String part : message.split(",")) {
                    String[] kv = part.split(":");
                    int f = Integer.parseInt(kv[0]), m = Integer.parseInt(kv[1]);
                    for (int i = 0; i < 3; i++) if (RingManager.FEATURES[i] == f) featureModes[i] = m;
                }
                build();
            }
        });
    }

    /** Sex picked in the profile card (0 male, 1 female, 2 not set), saved with its button. */
    private int sexChoice = -1;
    static final String[] SEXES = {"Male", "Female", "Not set"};

    void fillSex(final LinearLayout row) {
        row.removeAllViews();
        for (int i = 0; i < SEXES.length; i++) {
            final int k = i;
            TextView chip = Ui.smallButton(this, SEXES[i], i == sexChoice ? Ui.ACTIVE : Ui.TEXT_3);
            if (i == sexChoice) chip.setBackground(Ui.rounded(Ui.alpha(Ui.ACTIVE, 0.18f), Ui.dp(this, 24))); // filled, not only colored
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sexChoice = k;
                    fillSex(row);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMargins(i == 0 ? 0 : Ui.dp(this, 4), Ui.dp(this, 4), i == SEXES.length - 1 ? 0 : Ui.dp(this, 4), 0);
            row.addView(chip, lp);
        }
    }

    /** One of three equal columns in a row of inputs. */
    LinearLayout column(LinearLayout row, int index) {
        LinearLayout col = Ui.vbox(this);
        LinearLayout.LayoutParams lp = Ui.weight(1);
        lp.setMargins(index == 0 ? 0 : Ui.dp(this, 4), 0, index == 2 ? 0 : Ui.dp(this, 4), 0);
        row.addView(col, lp);
        return col;
    }

    /** The microphone without opening the app first. */
    private LinearLayout carCard;

    /** Tell Healthbase on the car's screen. Android Auto only lets an app like this one in as a message that can be answered. */
    private void fillCar(final LinearLayout card) {
        card.removeAllViews();
        final Prefs p = Prefs.of(this);
        card.addView(Ui.caption(this, "In the car"));
        if (!app.openring.sync.Car.possible()) {
            card.addView(Ui.body(this, "Android Auto needs Android 9 or newer for this."));
            return;
        }
        card.addView(Ui.body(this, "With Android Auto, Healthbase is an app on the car's screen. Open it from the car's list of apps: North Stars reads out what to focus on today, and Tell Healthbase has the microphone, one tap logs and Take that back."));
        card.addView(Ui.text(this, "Nothing comes up by itself when you get into the car. If the microphone in the app cannot listen in your car, it brings up a Healthbase message that you tap and answer by voice. You can also say to the assistant: play same breakfast on Healthbase.\n", 12, Ui.TEXT_3, Ui.REGULAR));
        card.addView(Ui.text(this, "Say what you ate, drank or did: it is saved as a note. A double espresso, a pre-workout, your weight, a blood pressure, the same breakfast, lunch or dinner as usual, and your last coffee are logged at once. "
                + "Say take that back to undo the last one.\n\nAsk about your score, sleep, steps, fibre, food, caffeine, weight, heart rate, blood pressure, workout or next goal, for today or for the week, and the answer is read out.", 12, Ui.TEXT_3, Ui.REGULAR));
        Switch sw = new Switch(this);
        sw.setText("Healthbase in Android Auto");
        sw.setTextColor(Ui.TEXT);
        sw.setChecked(p.car());
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                p.setCar(on);
                if (!on) app.openring.sync.Car.hide(SettingsActivity.this);
                fillCar(card);
            }
        });
        LinearLayout.LayoutParams l = Ui.matchWrap();
        l.setMargins(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
        card.addView(sw, l);
        if (!p.car()) return;
        Switch rem = new Switch(this);
        rem.setText("Reminders in the car (the ones of your watch, at the same times)");
        rem.setTextColor(Ui.TEXT);
        rem.setChecked(p.carReminders());
        rem.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                p.setCarReminders(on);
            }
        });
        card.addView(rem, Ui.matchWrap());
        Switch brief = new Switch(this);
        brief.setText("Morning briefing: last night's sleep, today's goal and your workout, once when you start driving before 11 am");
        brief.setTextColor(Ui.TEXT);
        brief.setChecked(p.carBrief());
        brief.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                p.setCarBrief(on);
                p.setCarBriefDay(0);
            }
        });
        LinearLayout.LayoutParams bl = Ui.matchWrap();
        bl.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        card.addView(brief, bl);
        card.addView(Ui.text(this, "The briefing is off until you switch it on, because it shows on the car's screen for everyone in the car.", 12, Ui.TEXT_3, Ui.REGULAR));
        if (!app.openring.sync.Car.allowed(this)) {
            card.addView(line("Notifications", "blocked by Android"));
            action(card, "Allow notifications", Dictation.COLOR, new Runnable() {
                @Override
                public void run() {
                    startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName()));
                }
            });
        }
        card.addView(Ui.text(this, "Once, because Healthbase does not come from the Play Store: open Android Auto's settings on this phone, tap Version at the bottom, then tap Version and permission info 10 times and say OK. "
                + "Then open the menu with the three dots, Developer settings, and switch on Unknown sources.", 12, Ui.TEXT_3, Ui.REGULAR));
        small(card, "Show me the message now", Ui.OXY, new Runnable() {
            @Override
            public void run() {
                if (Cards.demo(SettingsActivity.this)) return;
                if (!app.openring.sync.Car.allowed(SettingsActivity.this)) Snack.show(SettingsActivity.this, Snack.WARN, "Allow notifications first");
                else {
                    app.openring.sync.Car.show(SettingsActivity.this, null, app.openring.core.CarNote.ASK);
                    Snack.show(SettingsActivity.this, Snack.OK, "Swipe down from the top and answer it");
                }
            }
        });
    }

    private LinearLayout speakCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.caption(this, "Speak from anywhere"));
        card.addView(Ui.body(this, "The round microphone is on every page. Outside the app, press and hold the app icon and drag Speak onto your home screen"
                + (android.os.Build.VERSION.SDK_INT >= 33 ? ", or add it to the panel that comes down from the top of the screen." : ".")));
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            action(card, "Add Speak to the top panel", Dictation.COLOR, new Runnable() {
                @Override
                public void run() {
                    SpeakTile.add(SettingsActivity.this);
                }
            });
        }
        return card;
    }

    /** Small card at the top: installed version and a button that opens the releases page (issues #7, #14). */
    LinearLayout updatesCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.caption(this, "Updates"));
        card.addView(Ui.gap(this, 4));
        addUpdateRow(card);
        return card;
    }

    /** Opens at a card when started with the extra {@code section} ("stages", "screen" or "games"), used by the screen test. */
    private LinearLayout morningsCard, watchCard;

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == Dictation.ASK) Dictation.answered(this, results);
        if (code == Permissions.CALENDAR && results.length > 0) morningsAnswered();
    }

    private void morningsAnswered() {
        Permissions.answered(this, new Runnable() {
            @Override
            public void run() {
                fillMornings(morningsCard);
            }
        });
    }

    /** Whether the first appointment of the morning counts, from which calendars, and how long getting ready takes. */
    private void fillMornings(LinearLayout card) {
        morningsCard = card;
        card.removeAllViews();
        final Prefs p = Prefs.of(this);
        boolean on = app.openring.data.Mornings.on(this);
        card.addView(Ui.caption(this, "Morning appointments"));
        Switch sw = new Switch(this);
        sw.setText("Get up in time for my calendar");
        sw.setTextColor(Ui.TEXT);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean yes) {
                if (!yes) {
                    p.setMornings(false);
                    fillMornings(morningsCard);
                } else if (Permissions.mornings(SettingsActivity.this)) {
                    morningsAnswered();
                }
            }
        });
        card.addView(sw, Ui.matchWrap());
        card.addView(Ui.text(this, "Healthbase reads the first appointment between 4 am and noon from the calendars on this phone and moves your wake up time and bedtime. All day events, events you declined and "
                + "events marked as free do not count. It only reads, and only the time and name of that appointment go to your sync folder.", 12, Ui.TEXT_3, Ui.REGULAR));
        if (!on) return;
        int n = 0;
        java.util.List<app.openring.data.Mornings.Cal> all = app.openring.data.Mornings.calendars(this);
        for (app.openring.data.Mornings.Cal k : all) if (k.on) n++;
        card.addView(line("Calendars", n + " of " + all.size()));
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now().minusHours(4); // before 4 am the coming morning is today's
        app.openring.core.analysis.NorthStar.Morning m = app.openring.data.Mornings.first(this, now.toLocalDate().plusDays(1));
        card.addView(line("Next morning", m == null ? "nothing" : app.openring.core.analysis.NorthStar.clock(m.start) + " " + m.title));
        small(card, "Choose calendars", Ui.OXY, new Runnable() {
            @Override
            public void run() {
                morningsAnswered();
            }
        });
        final EditText lead = num(card, "Minutes from getting up to the appointment, travel included", p.morningLead());
        small(card, "Save minutes", Ui.OXY, new Runnable() {
            @Override
            public void run() {
                p.setMorningLead(SetupActivity.num(lead, 60, 0, 240));
                fillMornings(morningsCard);
                say("Saved");
            }
        });
    }

    private LinearLayout bedCard;

    @Override
    protected void onRestart() {
        super.onRestart();
        if (watchCard != null) WatchCard.link(this, watchCard);
        if (bedCard != null) fillBed(bedCard); // back from Android's page for notifications
        if (carCard != null) fillCar(carCard);
    }

    private void fillBed(final LinearLayout card) {
        card.removeAllViews();
        final Prefs p = Prefs.of(this);
        card.addView(Ui.caption(this, "Bedtime reminder"));
        card.addView(Ui.text(this, "One notification a night, before the bedtime of your sleep goal. It reminds you to put your ring on and when to set your alarm.", 12, Ui.TEXT_3, Ui.REGULAR));
        if (p.bedLead() > 0 && !app.openring.sync.BedReminder.allowed(this)) {
            card.addView(line("Notifications", "blocked by Android"));
            action(card, "Allow notifications", Ui.SLEEP, new Runnable() {
                @Override
                public void run() {
                    startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName()));
                }
            });
        }
        final EditText lead = num(card, "Minutes before bedtime, 0 for no reminder", p.bedLead());
        small(card, "Save reminder", Ui.OXY, new Runnable() {
            @Override
            public void run() {
                p.setBedLead(SetupActivity.num(lead, 30, 0, 120));
                p.setBedShown("");
                fillBed(card);
                say("Saved");
                app.openring.data.AutoExport.logsSoon(SettingsActivity.this);
                bedtime(false);
            }
        });
        small(card, "Show me the reminder now", Ui.OXY, new Runnable() {
            @Override
            public void run() {
                if (app.openring.sync.BedReminder.allowed(SettingsActivity.this)) bedtime(true);
                else Snack.show(SettingsActivity.this, Snack.WARN, "Allow notifications first");
            }
        });
    }

    /** Plans the reminder again, or shows tonight's at once. */
    private void bedtime(final boolean show) {
        final android.content.Context c = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (show) app.openring.sync.BedReminder.show(c, DayData.load(c, java.time.LocalDate.now()).facts, 10 * 60000);
                    else app.openring.sync.BedReminder.refresh(c);
                } catch (RuntimeException e) {
                    app.openring.ble.RingManager.get(c).log("bedtime reminder: " + e.getMessage());
                }
            }
        }).start();
    }

    void scrollToSection() {
        String section = getIntent().getStringExtra("section");
        final View card = "stages".equals(section) ? stagesCard : "screen".equals(section) ? screenCard : "games".equals(section) ? gamesCard : "calendar".equals(section) ? morningsCard : "bed".equals(section) ? bedCard : "car".equals(section) ? carCard : "watch".equals(section) ? watchCard : null;
        if (card == null) return;
        for (Found f : cards) if (f.card == card) area = f.area;
        areaChips();
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.scrollTo(0, card.getTop() - Ui.dp(SettingsActivity.this, 8));
            }
        });
    }

    /**
     * Sleep stage detail (issue #9): three levels, a preview of the last night with the picked level
     * (from the unfiltered stages kept with each night) and a button that saves and re analyses.
     */
    LinearLayout stageDetailCard(final Prefs p) {
        LinearLayout card = Ui.card(this);
        if (detailChoice < 0) detailChoice = p.stageDetail();
        fillStageDetail(card, p);
        return card;
    }

    void fillStageDetail(LinearLayout card, final Prefs p) {
        card.removeAllViews();
        card.addView(Ui.caption(this, "Sleep stage detail"));
        card.addView(Ui.body(this, "How much detail the sleep depth chart keeps. This changes how finely the night is drawn and counted, "
                + "not how accurate the stages are."));
        card.addView(Ui.gap(this, 10));
        LinearLayout row = Ui.hbox(this);
        for (int i = 0; i < StageFilter.NAMES.length; i++) {
            final int k = i;
            TextView chip = Ui.button(this, StageFilter.NAMES[i], i == detailChoice ? Ui.SLEEP : Ui.TEXT_3, false);
            chip.setTextSize(13);
            int ph = Ui.dp(this, 10), pv = Ui.dp(this, 7);
            chip.setPadding(ph, pv, ph, pv);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    detailChoice = k;
                    refreshStageDetail(p);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMargins(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
            row.addView(chip, lp);
        }
        card.addView(row);
        card.addView(Ui.gap(this, 8));
        card.addView(Ui.body(this, DETAIL_TEXTS[detailChoice]));
        JSONObject night = lastNight();
        card.addView(Ui.gap(this, 12));
        if (night == null) {
            card.addView(Ui.text(this, "A preview of your last night appears here after the first night with the ring.", 12, Ui.TEXT_3, Ui.REGULAR));
        } else {
            int[] st = StageFilter.filter(Json.stagesRaw(night), detailChoice);
            card.addView(Ui.text(this, "Your last night with this setting", 11, Ui.TEXT_3, Ui.MEDIUM));
            card.addView(Ui.gap(this, 6));
            card.addView(new Charts.Hypnogram(this, st, Json.d(night, "start"), Json.d(night, "end")).zone(Json.zone(night, java.time.ZoneId.systemDefault())), Ui.sized(this, -1, 150));
            card.addView(Ui.gap(this, 4));
            // wake ups counted exactly as on the Sleep page (issue #70)
            double stepS = st.length == 0 ? 30 : (Json.d(night, "end") - Json.d(night, "start")) / st.length;
            int wakes = app.openring.core.analysis.WakeUps.count(st, stepS);
            int brief = app.openring.core.analysis.WakeUps.shortOnes(st, stepS);
            card.addView(Ui.text(this, Texts.count(StageFilter.changes(st), "stage change", "stage changes") + ", "
                    + Texts.count(wakes, "wake up", "wake ups") + " on this chart.", 13, Ui.TEXT, Ui.MEDIUM));
            card.addView(Ui.text(this, "Stage changes: how often the chart switches between deep, light, REM and awake. "
                    + "Wake ups: awake for a minute or more between falling asleep and waking up, counted as on the Sleep page."
                    + (brief > 0 ? " Awake under a minute (" + Texts.count(brief, "time", "times") + " here) is drawn but not counted." : ""),
                    11, Ui.TEXT_3, Ui.REGULAR));
        }
        final boolean changed = detailChoice != p.stageDetail();
        action(card, changed ? "Save and update all nights" : "Saved: " + StageFilter.NAMES[p.stageDetail()],
                changed ? Ui.SLEEP : Ui.TEXT_3, new Runnable() {
            @Override
            public void run() {
                if (detailChoice == p.stageDetail()) return;
                p.setStageDetail(detailChoice);
                refreshStageDetail(p);
                reanalyse();
            }
        });
    }

    static final String[] DETAIL_TEXTS = {
        "Detailed: every stage change the estimate finds, even short ones. Many thin lines.",
        "Balanced (recommended): sleep stages shorter than 3 minutes join the sleep stage next to them. "
            + "Being awake for 30 seconds between sleep joins the sleep around it, 1 minute or more always stays, "
            + "and short sleep is never turned into awake.",
        "Calm: sleep stages shorter than 5 minutes join the sleep stage next to them, being awake needs 2 minutes to stay. "
            + "Long, calm blocks, similar in style to the official app. Wake ups shorter than 2 minutes are no longer shown or counted. "
            + "Short sleep is never turned into awake."
    };

    void refreshStageDetail(Prefs p) {
        if (stagesCard != null) fillStageDetail(stagesCard, p);
    }

    /** The newest main night, or null. */
    JSONObject lastNight() {
        Db db = Db.get(this);
        String day = db.latestDay();
        if (day == null) return null;
        java.util.List<String> n = db.nightsJson(java.time.LocalDate.parse(day).minusDays(2).toString(), day, true);
        return n.isEmpty() ? null : Json.parse(n.get(n.size() - 1));
    }

    /** Version line and a button that opens the releases page in the browser (issue #7). */
    void addUpdateRow(LinearLayout parent) {
        LinearLayout row = Ui.hbox(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout t = Ui.vbox(this);
        t.addView(Ui.text(this, "Installed version", 12, Ui.TEXT_3, Ui.REGULAR));
        t.addView(Ui.text(this, "Healthbase " + version(), 18, Ui.TEXT, Ui.MEDIUM));
        LinearLayout.LayoutParams tl = Ui.weight(1);
        tl.setMargins(0, 0, Ui.dp(this, 8), 0);
        row.addView(t, tl);
        parent.addView(row);
        parent.addView(Ui.gap(this, 6));
        boolean samsung = "samsung".equalsIgnoreCase(android.os.Build.MANUFACTURER);
        if (samsung) {
            // its Auto Blocker stops the installation, so it comes first
            action(parent, "1. Turn off Auto Blocker", Ui.SLEEP, new Runnable() {
                @Override
                public void run() {
                    openAutoBlocker();
                }
            });
        }
        action(parent, (samsung ? "2. " : "") + "Check for updates", Ui.SLEEP, new Runnable() {
            @Override
            public void run() {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES)));
                } catch (android.content.ActivityNotFoundException e) {
                    Snack.show(SettingsActivity.this, Snack.ERROR, "No browser found. The releases are at " + RELEASES);
                }
            }
        });
        parent.addView(Ui.gap(this, 8));
        parent.addView(Ui.text(this, "Opens the releases page in your browser, because this app has no internet access. "
                + "A higher version number there means an update; installing it keeps your data."
                + (samsung ? " Afterwards, open Auto Blocker again and turn it back on." : ""), 12, Ui.TEXT_3, Ui.REGULAR));
    }

    static final String BLOCKER = "com.samsung.android.rampart";

    /** Samsung documents no address for this page: look for it on the phone, else open the security settings that hold it. */
    void openAutoBlocker() {
        java.util.List<String> names = new java.util.ArrayList<String>();
        try {
            android.content.pm.ActivityInfo[] all = getPackageManager().getPackageInfo(BLOCKER, android.content.pm.PackageManager.GET_ACTIVITIES).activities;
            if (all != null) for (android.content.pm.ActivityInfo a : all) if (a.exported && a.permission == null) names.add(a.name);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            // an older phone without it: the security settings below
        }
        String screen = app.openring.core.SettingsScreen.pick(names);
        if (screen != null && opened(new Intent().setClassName(BLOCKER, screen))) return;
        if (opened(new Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) || opened(new Intent(android.provider.Settings.ACTION_SETTINGS))) {
            toast("Tap Auto Blocker, or search for it at the top.");
        } else {
            toast("Open your phone's settings and search for Auto Blocker.");
        }
    }

    private boolean opened(Intent i) {
        try {
            startActivity(i);
            return true;
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    static final String RELEASES = "https://github.com/dylanhru/Healthbase/releases/latest";

    String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    View line(String k, String v) {
        LinearLayout r = Ui.hbox(this);
        r.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        r.addView(Ui.text(this, k, 14, Ui.TEXT_2, Ui.REGULAR), Ui.weight(1));
        r.addView(Ui.text(this, v, 14, Ui.TEXT, Ui.REGULAR));
        return r;
    }

    EditText num(LinearLayout parent, String label, int value) {
        parent.addView(Ui.gap(this, 8));
        parent.addView(Ui.text(this, label, 12, Ui.TEXT_3, Ui.REGULAR));
        EditText e = new EditText(this);
        e.setText(String.valueOf(value));
        kept(e);
        e.setTextColor(Ui.TEXT);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setBackground(Ui.input(this));
        int pd = Ui.dp(this, 10);
        e.setPadding(pd, pd, pd, pd);
        parent.addView(e, Ui.matchWrap());
        return e;
    }

    void action(LinearLayout parent, String label, int color, final Runnable r) {
        TextView b = Ui.button(this, label, color, false);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                r.run();
            }
        });
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.setMargins(0, Ui.dp(this, 10), 0, 0);
        parent.addView(b, lp);
    }

    /** A small full width button for secondary actions. */
    void small(LinearLayout parent, String label, int color, final Runnable r) {
        TextView b = Ui.smallButton(this, label, color);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                r.run();
            }
        });
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.setMargins(0, Ui.dp(this, 8), 0, 0);
        parent.addView(b, lp);
    }

    /** Two small buttons side by side with equal widths; long labels wrap instead of overlapping. */
    void pair(LinearLayout parent, String l1, int c1, final Runnable r1, String l2, int c2, final Runnable r2) {
        LinearLayout row = Ui.hbox(this);
        row.setGravity(android.view.Gravity.TOP);
        TextView a = Ui.smallButton(this, l1, c1), b = Ui.smallButton(this, l2, c2);
        a.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                r1.run();
            }
        });
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                r2.run();
            }
        });
        LinearLayout.LayoutParams la = new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1);
        la.setMargins(0, 0, Ui.dp(this, 4), 0);
        LinearLayout.LayoutParams lb = new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lb.setMargins(Ui.dp(this, 4), 0, 0, 0);
        row.addView(a, la);
        row.addView(b, lb);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.setMargins(0, Ui.dp(this, 8), 0, 0);
        parent.addView(row, lp);
    }

    static String nz(String s) {
        return s == null ? "--" : s;
    }

    static String model(String hw) {
        if (hw == null) return "--";
        if (hw.startsWith("BLB")) return "Gen 3 Horizon (" + hw + ")";
        if (hw.startsWith("ORE") || hw.endsWith("_04") || hw.endsWith("_06")) return "Ring 4 (" + hw + ")";
        if (hw.endsWith("_05")) return "Ring 5 (" + hw + ")";
        return hw;
    }

    static String ago(long unix) {
        if (unix <= 0) return "--";
        return DateUtils.getRelativeTimeSpanString(unix * 1000, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString();
    }

    /**
     * A toast, with the application context so it still shows when Settings was closed or turned meanwhile.
     * Only for short texts: Android 12 and newer cut toasts after two lines (issue #89), use {@link #say}.
     */
    void toast(String m) {
        Toast.makeText(getApplicationContext(), m, Toast.LENGTH_LONG).show();
    }

    /** A note in a snackbar, which shows long texts in full too (issue #89). */
    void say(String m) {
        Snack.show(this, Snack.OK, m);
    }

    /** A failed action: its plain sentence says what to do, which a toast would cut after two lines (issues #60, #89). */
    void problem(String m) {
        dialog("Not done", m);
    }

    void dialog(String title, String m) {
        if (isFinishing() || isDestroyed()) {
            toast(m); // Settings was closed or recreated meanwhile: a toast rather than nothing (code review of #82)
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this).setMessage(m).setPositiveButton("OK", null);
        if (title != null) b.setTitle(title);
        b.show();
    }

    void confirm(String title, String msg, final Runnable yes) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg)
                .setPositiveButton("Yes", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        yes.run();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    void reanalyse() {
        Snack.show(this, Snack.INFO, "Re analysing all nights, this can take a few minutes.");
        new AsyncTask<Void, Void, Boolean>() {
            @Override
            protected Boolean doInBackground(Void... v) {
                try {
                    Analyzer.runAll(SettingsActivity.this, null);
                    return true;
                } catch (RuntimeException e) {
                    return false; // the analysis stores its own error for the data check
                }
            }

            @Override
            protected void onPostExecute(Boolean ok) {
                if (ok) say("Analysis updated");
                else problem("The analysis failed. " + app.openring.core.SyncError.DETAILS);
            }
        }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }

    void factoryReset() {
        final Prefs p = Prefs.of(this);
        final EditText e = new EditText(this);
        e.setHint(nz(p.serial()));
        new AlertDialog.Builder(this).setTitle("Factory reset the ring")
                .setMessage("This erases the ring's key, its Bluetooth bonds and any data not yet synced. Sync first. Type the ring serial ("
                        + nz(p.serial()) + ") to confirm.")
                .setView(e)
                .setPositiveButton("Reset", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        RingManager.get(SettingsActivity.this).factoryReset(e.getText().toString(), new RingManager.Callback() {
                            @Override
                            public void done(boolean ok, String message) {
                                if (!ok) {
                                    problem(message);
                                    return;
                                }
                                // Settings closes now, so a dialog would vanish: a short toast, Setup is where it is paired again
                                toast(message);
                                startActivity(new Intent(SettingsActivity.this, SetupActivity.class));
                                finish();
                            }
                        });
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    void create(String name, String mime, int code) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        i.putExtra(Intent.EXTRA_TITLE, name);
        startActivityForResult(i, code);
    }

    @Override
    protected void onActivityResult(final int code, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (code == SYNC_DIR) {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            Prefs.of(this).setSyncDir(uri.toString());
            recreate();
            return;
        }
        final boolean backup = code == BACKUP_KEY || code == BACKUP_FULL;
        new AsyncTask<Void, Void, String>() {
            @Override
            protected String doInBackground(Void... v) {
                try {
                    OutputStream os = getContentResolver().openOutputStream(uri);
                    if (os == null) throw new java.io.IOException("Android gave no file to write to");
                    try {
                        if (code == EXPORT_CSV) Exporter.dailyCsv(SettingsActivity.this, os);
                        else if (code == BACKUP_KEY || code == BACKUP_FULL) app.openring.data.Backup.write(SettingsActivity.this, os, code == BACKUP_FULL);
                        else Exporter.database(SettingsActivity.this, os);
                    } finally {
                        os.close();
                    }
                    return backup ? "Backup saved" : "Exported";
                } catch (Exception e) {
                    // the raw reason goes to the log, the screen gets a sentence that says what to do (issue #89)
                    RingManager.get(SettingsActivity.this).log((backup ? "backup" : "export") + " failed: " + android.util.Log.getStackTraceString(e));
                    return null;
                }
            }

            @Override
            protected void onPostExecute(String r) {
                if (r == null) problem(Texts.saveFailed(backup));
                else say(r);
            }
        }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }
}
