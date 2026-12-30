package app.openring.sync;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser.MediaItem;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.service.media.MediaBrowserService;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.openring.R;
import app.openring.core.CarAsk;
import app.openring.core.CarNote;
import app.openring.core.analysis.NorthStar;
import app.openring.data.CarLog;
import app.openring.data.Prefs;
import app.openring.ui.WatchDay;

/**
 * Healthbase as an app on the car's screen. Android Auto takes an app from outside the Play Store only when it is built like
 * a music app: lists to browse and items to play. So the lists are the North Stars and Tell Healthbase, and playing an item
 * reads a North Star out or logs something. Only Android Auto and the phone's assistant may open it.
 */
public final class CarApp extends MediaBrowserService {
    private static final String ROOT = "root", STARS = "stars", TELL = "tell";
    private static final String SPEAK = "speak", BACK = "back", ALL = "all", STAR = "star:", SAY = "say:", FOOD = "food:";
    /** How Android Auto is told to draw lists and to put a heading over a group of rows. */
    private static final String BROWSABLE = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", PLAYABLE = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", GROUP = "android.media.browse.CONTENT_STYLE_GROUP_TITLE_HINT";
    private static final int LIST = 1, FOODS = 6, BADGE = 96;
    /** The colours of the pages on the phone. */
    private static final int MINT = 0xFF3EF0C4, INK = 0xFF06231C, COFFEE = 0xFFC9A27A, FOOD_COLOR = 0xFFFF8F6B, GREY = 0xFFAEAEB4;
    private final java.util.Map<Long, Bitmap> badges = new java.util.HashMap<Long, Bitmap>();
    private static final String[] MAY_OPEN = {"com.google.android.projection.gearhead", "com.google.android.googlequicksearchbox", "com.google.android.carassistant"};

    private final Handler main = new Handler(Looper.getMainLooper());
    private MediaSession session;
    private TextToSpeech voice;
    private boolean voiceReady;
    private String waiting;
    private SpeechRecognizer ears;
    private final AudioFocusRequest focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build();

    @Override
    public void onCreate() {
        super.onCreate();
        session = new MediaSession(this, "Healthbase");
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                tapped(ALL);
            }

            @Override
            public void onPlayFromMediaId(String id, Bundle extras) {
                tapped(id);
            }

            @Override
            public void onPlayFromSearch(String query, Bundle extras) {
                tapped(query == null || query.trim().isEmpty() ? ALL : SAY + query); // "play ... on Healthbase", said to the assistant
            }

            @Override
            public void onPause() {
                quiet();
            }

            @Override
            public void onStop() {
                quiet();
            }
        });
        setSessionToken(session.getSessionToken());
        state(PlaybackState.STATE_PAUSED, null);
        voice = new TextToSpeech(getApplicationContext(), new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                voiceReady = status == TextToSpeech.SUCCESS;
                if (!voiceReady) return;
                voice.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                voice.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String id) {}

                    @Override
                    public void onDone(String id) {
                        ((AudioManager) getSystemService(AUDIO_SERVICE)).abandonAudioFocusRequest(focus);
                        state(PlaybackState.STATE_PAUSED, null);
                    }

                    @Override
                    public void onError(String id) {
                        state(PlaybackState.STATE_PAUSED, null);
                    }
                });
                if (waiting != null) say(waiting);
            }
        });
    }

    @Override
    public void onDestroy() {
        if (ears != null) ears.destroy();
        voice.shutdown();
        session.release();
        super.onDestroy();
    }

    // ---- who may look, and the lists ----

    /** The lists hold health goals, so every other app gets nothing. The caller's name is checked against its number, which Android itself supplies. */
    @Override
    public BrowserRoot onGetRoot(String pkg, int uid, Bundle hints) {
        boolean ok = uid == Process.myUid() || uid == Process.SYSTEM_UID;
        for (String p : MAY_OPEN) {
            try {
                ok |= p.equals(pkg) && getPackageManager().getPackageUid(p, 0) == uid;
            } catch (PackageManager.NameNotFoundException e) {
                // not installed, so it cannot be the caller
            }
        }
        if (!ok || !Car.possible() || !Prefs.of(this).car() || Prefs.of(this).demo()) return null;
        Bundle style = new Bundle();
        style.putInt(BROWSABLE, LIST);
        style.putInt(PLAYABLE, LIST);
        return new BrowserRoot(ROOT, style);
    }

    @Override
    public void onLoadChildren(final String parent, final Result<List<MediaItem>> result) {
        result.detach(); // the goals come from the database
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<MediaItem> out = new ArrayList<MediaItem>();
                try {
                    if (ROOT.equals(parent)) {
                        out.add(folder(TELL, "Tell Healthbase", "Speak a note, or log with one tap", R.drawable.ic_mic));
                        out.add(folder(STARS, "North Stars", "What to focus on today", R.drawable.ic_stat_ring));
                    } else if (STARS.equals(parent)) stars(out);
                    else if (TELL.equals(parent)) tell(out);
                } catch (RuntimeException e) {
                    out.clear();
                }
                result.sendResult(out);
            }
        }, "car app").start();
    }

    private JSONObject day() {
        JSONObject d = WatchDay.json(getApplicationContext()).optJSONObject("day");
        return d == null ? new JSONObject() : d;
    }

    private void stars(List<MediaItem> out) {
        JSONArray s = day().optJSONArray("stars");
        if (s == null || s.length() == 0) {
            out.add(row(ALL, "No North Stars yet today", "They come with your first numbers", null, R.drawable.ns_star, 0));
            return;
        }
        out.add(row(ALL, "Read them all to me", s.length() + " for today", null, R.drawable.ic_play, MINT));
        for (int i = 0; i < s.length(); i++) {
            JSONObject x = s.optJSONObject(i);
            String name = x.optString("name");
            out.add(row(STAR + i, x.optString("goal"), name.isEmpty() ? x.optString("why") : name, name.isEmpty() ? "First today" : "By area", picture(x.optInt("about", -1)), 0));
        }
    }

    private void tell(List<MediaItem> out) {
        out.add(row(SPEAK, "Speak a note or a question", "What you ate, drank or did, or ask about your day", null, R.drawable.ic_mic, MINT));
        out.add(row(BACK, "Take that back", "Removes the last thing you logged on this drive", null, R.drawable.ic_back, GREY));
        out.add(row(SAY + "double espresso", "Double espresso", "126 mg of caffeine", "Log at once", R.drawable.ic_caffeine, COFFEE));
        out.add(row(SAY + "pre workout", "Pre-workout", "272 mg of caffeine", "Log at once", R.drawable.ns_power, 0));
        out.add(row(SAY + "that was my last coffee", "That was my last coffee", "No more caffeine today", "Log at once", R.drawable.ns_nocoffee, 0));
        JSONArray usual = day().optJSONArray("usual");
        for (int i = 0; usual != null && i < Math.min(FOODS, usual.length()); i++) out.add(row(FOOD + usual.optString(i), usual.optString(i), "Logs it as eaten now", "Same again", R.drawable.ic_food, FOOD_COLOR));
    }

    private MediaItem folder(String id, String title, String sub, int icon) {
        return new MediaItem(new MediaDescription.Builder().setMediaId(id).setTitle(title).setSubtitle(sub).setIconUri(uri(icon)).build(), MediaItem.FLAG_BROWSABLE);
    }

    private MediaItem row(String id, String title, String sub, String group, int icon, int color) {
        Bundle b = new Bundle();
        if (group != null) b.putString(GROUP, group);
        return new MediaItem(new MediaDescription.Builder().setMediaId(id).setTitle(title).setSubtitle(sub).setIconBitmap(badge(icon, color)).setExtras(b).build(), MediaItem.FLAG_PLAYABLE);
    }

    /** A round badge in the colour of its page with the sign in dark on it, so a row is known at a glance. Small, because a whole list has to fit in one answer to the car. */
    private synchronized Bitmap badge(int icon, int color) {
        long key = ((long) icon << 32) | (color & 0xFFFFFFFFL);
        Bitmap m = badges.get(key);
        if (m != null) return m;
        m = Bitmap.createBitmap(BADGE, BADGE, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(m);
        Drawable d = getDrawable(icon).mutate();
        if (color == 0) d.setBounds(0, 0, BADGE, BADGE); // a North Star picture is round and coloured already
        else {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(color);
            k.drawCircle(BADGE / 2f, BADGE / 2f, BADGE / 2f, p);
            d.setTint(INK);
            int pad = BADGE * 22 / 100;
            d.setBounds(pad, pad, BADGE - pad, BADGE - pad);
        }
        d.draw(k);
        badges.put(key, m);
        return m;
    }

    /** The picture of a North Star, by what it is about: the same ones as on the phone. */
    private static int picture(int about) {
        switch (about) {
            case NorthStar.SLEEP: return R.drawable.ns_bed;
            case NorthStar.FOOD: return R.drawable.ns_lunch;
            case NorthStar.FIBRE: return R.drawable.ns_fibre;
            case NorthStar.TRAIN: return R.drawable.ns_barbell;
            case NorthStar.READY: return R.drawable.ns_gauge;
            case NorthStar.CAFFEINE: return R.drawable.ns_coffee;
            case NorthStar.SCREEN: return R.drawable.ns_phone;
            case NorthStar.ACTIVITY: return R.drawable.ns_steps;
            case NorthStar.WEIGHT: return R.drawable.ns_scale;
            default: return R.drawable.ns_star;
        }
    }

    private android.net.Uri uri(int res) {
        return android.net.Uri.parse("android.resource://" + getPackageName() + "/" + res);
    }

    // ---- a row was tapped ----

    private void tapped(final String id) {
        quiet();
        if (SPEAK.equals(id)) {
            listen();
            return;
        }
        final Context c = getApplicationContext();
        show("Healthbase", "One moment");
        new Thread(new Runnable() {
            @Override
            public void run() {
                String title = "Healthbase", text;
                try {
                    if (ALL.equals(id) || id.startsWith(STAR)) {
                        JSONArray s = day().optJSONArray("stars");
                        StringBuilder all = new StringBuilder();
                        for (int i = 0; s != null && i < s.length(); i++) {
                            if (!ALL.equals(id) && !id.equals(STAR + i)) continue;
                            JSONObject x = s.optJSONObject(i);
                            if (!ALL.equals(id)) title = x.optString("name").isEmpty() ? "First today" : x.optString("name");
                            all.append(x.optString("name").isEmpty() || !ALL.equals(id) ? "" : x.optString("name") + ": ").append(CarAsk.goal(x.optString("goal"), ALL.equals(id) ? "" : x.optString("why"))).append(' ');
                        }
                        if (ALL.equals(id)) title = "North Stars";
                        text = all.length() == 0 ? CarAsk.goal(null, null) : all.toString().trim();
                    } else if (BACK.equals(id)) text = Car.reply(c, "take that back");
                    else if (id.startsWith(FOOD)) text = CarLog.food(c, id.substring(FOOD.length()));
                    else if (id.startsWith(SAY)) text = Car.reply(c, id.substring(SAY.length()));
                    else text = CarAsk.HELP;
                } catch (RuntimeException e) {
                    text = "That did not work just now. Nothing was saved.";
                }
                final String t = title, x = text;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        show(t, x);
                        say(x);
                    }
                });
            }
        }, "car app").start();
    }

    // ---- the microphone ----

    /** Listens with the phone's own speech recognition. Where Android does not let it listen from the car, the message with the voice answer is brought up. */
    private void listen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED || !SpeechRecognizer.isRecognitionAvailable(this)) {
            message();
            return;
        }
        try {
            if (ears != null) ears.destroy();
            ears = SpeechRecognizer.createSpeechRecognizer(this);
            ears.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onResults(Bundle b) {
                    List<String> l = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (l == null || l.isEmpty() || l.get(0).trim().isEmpty()) onError(SpeechRecognizer.ERROR_NO_MATCH);
                    else tapped(SAY + l.get(0));
                }

                @Override
                public void onError(int e) {
                    if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        show("Tell Healthbase", CarNote.answer(""));
                        say(CarNote.answer(""));
                    } else message();
                }

                @Override
                public void onReadyForSpeech(Bundle b) {
                    show("Listening", "Say a note or ask about your day");
                }

                @Override
                public void onBeginningOfSpeech() {}

                @Override
                public void onRmsChanged(float v) {}

                @Override
                public void onBufferReceived(byte[] b) {}

                @Override
                public void onEndOfSpeech() {}

                @Override
                public void onPartialResults(Bundle b) {}

                @Override
                public void onEvent(int t, Bundle b) {}
            });
            state(PlaybackState.STATE_PLAYING, null);
            show("Tell Healthbase", "Getting ready to listen");
            ears.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag()));
        } catch (RuntimeException e) {
            message();
        }
    }

    /** The other way to speak: the Healthbase message, which Android Auto answers by voice. */
    private void message() {
        Car.show(getApplicationContext(), null, CarNote.ASK);
        show("Tell Healthbase", CarNote.VIA_MESSAGE);
        say(CarNote.VIA_MESSAGE);
    }

    // ---- what the car shows and says ----

    private void show(String title, String text) {
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, text).putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, text)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, title).putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, title).putLong(MediaMetadata.METADATA_KEY_DURATION, -1).build());
        if (!session.isActive()) session.setActive(true);
    }

    private void say(String text) {
        if (!voiceReady) {
            waiting = text; // the voice is still starting
            return;
        }
        waiting = null;
        state(PlaybackState.STATE_PLAYING, null);
        ((AudioManager) getSystemService(AUDIO_SERVICE)).requestAudioFocus(focus); // music gets quieter while Healthbase speaks
        voice.speak(text, TextToSpeech.QUEUE_FLUSH, null, "healthbase");
    }

    private void quiet() {
        waiting = null;
        if (voiceReady) voice.stop();
        ((AudioManager) getSystemService(AUDIO_SERVICE)).abandonAudioFocusRequest(focus);
        if (ears != null) ears.cancel();
        state(PlaybackState.STATE_PAUSED, null);
    }

    private void state(int s, String error) {
        PlaybackState.Builder b = new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_PLAY_FROM_SEARCH)
                .setState(s, PlaybackState.PLAYBACK_POSITION_UNKNOWN, s == PlaybackState.STATE_PLAYING ? 1f : 0f);
        if (error != null) b.setErrorMessage(error);
        session.setPlaybackState(b.build());
    }
}
