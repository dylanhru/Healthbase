package app.openring.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

import app.openring.R;
import app.openring.core.analysis.Heard;

/**
 * The microphone under a field. One tap listens with the speech recognition of this phone until you tap again, send or say
 * nothing for a minute. It is red only while the phone really listens: a pause starts the next stretch and never ends the note. The words appear in the field, and typing takes over.
 */
final class Dictation extends LinearLayout implements RecognitionListener {
    static final int COLOR = 0xFF3EF0C4, INK = 0xFF04231B, ASK = 6;
    /** Words of this app that speech recognition easily mistakes for others. */
    private static final String[] WORDS = {"Healthbase", "Pixel Watch", "readiness", "North Star", "footer", "snackbar", "double espresso", "pre-workout", "full cream milk", "fibre",
            "planche", "handstand", "ring muscle up", "iron cross", "L-sit", "pseudo planche push-up", "front lever", "chin-up", "Romanian deadlift"};
    private static final long SILENCE = 60000;
    private static final String KEYBOARD = "Tap the microphone on your keyboard instead.";
    /** Waits for Android's question about the microphone. */
    private static java.lang.ref.WeakReference<Dictation> asking = new java.lang.ref.WeakReference<Dictation>(null);

    private final EditText in;
    private final ImageView mic;
    private final TextView say;
    private final Heard heard = new Heard();
    private SpeechRecognizer ears;
    /** Pauses music and podcasts of other apps while the microphone is on; they go on by themselves afterwards. */
    private android.media.AudioFocusRequest quiet;
    private boolean on, ready, ending, writing, plain;
    private int failed;
    private long spoke;
    private Runnable then;
    private final Runnable again = new Runnable() {
        @Override
        public void run() {
            if (on) listen();
        }
    }, late = new Runnable() {
        @Override
        public void run() {
            finished();
        }
    }, mute = new Runnable() {
        @Override
        public void run() {
            if (!on || ready || ending) return;
            failed += 2; // no answer at all: the other recogniser, or the truth
            onError(SpeechRecognizer.ERROR_CLIENT);
        }
    };

    Dictation(Context c, EditText field) {
        super(c);
        in = field;
        setGravity(Gravity.CENTER_VERTICAL);
        mic = button(c, 56);
        mic.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (on) stop(null);
                else start();
            }
        });
        addView(mic);
        say = Ui.text(c, "Tap to talk", 13, Ui.TEXT_2, Ui.REGULAR);
        say.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        LayoutParams p = Ui.weight(1);
        p.leftMargin = Ui.dp(c, 14);
        addView(say, p);
        face();
        in.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (writing || !on) return;
                // corrected by hand: that counts, and nothing said earlier may write over it
                quit();
                say.setText("Stopped, because you are typing. Tap to talk on.");
            }
        });
    }

    /** The round microphone, the same on every page. */
    static ImageView button(Context c, int dp) {
        ImageView b = new ImageView(c);
        int pad = Ui.dp(c, dp * 0.27f);
        b.setPadding(pad, pad, pad, pad);
        b.setImageResource(R.drawable.ic_mic);
        b.setLayoutParams(new LayoutParams(Ui.dp(c, dp), Ui.dp(c, dp)));
        colour(b, false);
        return b;
    }

    /** Asked for the microphone, but the phone does not listen yet. */
    private static void waiting(ImageView b) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Ui.alpha(0xFFFFFFFF, 0.16f));
        b.setBackground(g);
        b.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
    }

    private static void colour(ImageView b, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(on ? Ui.HEART : COLOR);
        g.setStroke(Ui.dp(b.getContext(), 1), Ui.alpha(0xFFFFFFFF, 0.4f));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(0xFFFFFFFF, 0.35f)), g, null));
        b.setImageTintList(ColorStateList.valueOf(on ? 0xFFFFFFFF : INK));
    }

    /** The microphone over a page that has no buttons of its own, such as Settings. */
    static void over(final Activity a) {
        ImageView b = button(a, 60);
        b.setElevation(Ui.dp(a, 10));
        b.setContentDescription("Speak");
        b.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                TellCard.open(a, NOWHERE, true);
            }
        });
        android.widget.FrameLayout.LayoutParams p = new android.widget.FrameLayout.LayoutParams(Ui.dp(a, 60), Ui.dp(a, 60), Gravity.BOTTOM | Gravity.END);
        p.setMargins(0, 0, Ui.dp(a, 16), Ui.dp(a, 20));
        a.addContentView(b, p);
    }

    /** For a page that shows nothing of what was said. */
    private static final Pages.Nav NOWHERE = new Pages.Nav() {
        @Override
        public void go(int tab) {}

        @Override
        public void live() {}

        @Override
        public void sync() {}

        @Override
        public void showDay(java.time.LocalDate day) {}

        @Override
        public void reload() {}

        @Override
        public void redraw() {}
    };

    boolean listening() {
        return on;
    }

    void start() {
        if (on) return;
        Context c = getContext();
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Activity a = activity(c);
            if (a == null) return;
            asking = new java.lang.ref.WeakReference<Dictation>(this);
            a.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, ASK);
            return;
        }
        if (!device() && !SpeechRecognizer.isRecognitionAvailable(c)) {
            give("This phone has no speech recognition for apps. " + KEYBOARD);
            return;
        }
        on = true;
        ready = false;
        ending = false;
        failed = 0;
        spoke = SystemClock.elapsedRealtime();
        heard.begin(in.getText().toString());
        // the keyboard would cover half of the note
        ((android.view.inputmethod.InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(in.getWindowToken(), 0);
        say.setText("Starting\u2026");
        face();
        hush(true);
        listen();
    }

    /** After Android's question. */
    static void answered(Activity a, int[] results) {
        Dictation d = asking.get();
        asking.clear();
        if (d == null || !d.isAttachedToWindow() || results.length == 0) return;
        if (results[0] == PackageManager.PERMISSION_GRANTED) d.start();
        else d.give(a.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) ? "Android has to allow the microphone. Tap to be asked again."
                : "The microphone is off for Healthbase. Allow it in Android under Apps, Healthbase, Permissions. Until then: " + Character.toLowerCase(KEYBOARD.charAt(0)) + KEYBOARD.substring(1));
    }

    /** Ends the note: the last words are written first, then {@code after} runs. */
    void stop(Runnable after) {
        if (!on) {
            if (after != null) after.run();
            return;
        }
        then = after;
        ending = true;
        removeCallbacks(again);
        say.setText("Writing the last words\u2026");
        if (ears != null) ears.stopListening();
        removeCallbacks(late);
        postDelayed(late, 1500); // some recognisers never answer when nothing more was said
    }

    private void finished() {
        heard.sure(null);
        write();
        quit();
        say.setText(in.length() == 0 ? "Nothing heard. Tap to try again." : "Tap to add more");
        Runnable r = then;
        then = null;
        if (r != null) r.run();
    }

    private void hush(boolean now) {
        android.media.AudioManager m = (android.media.AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        if (m == null) return;
        if (quiet != null) m.abandonAudioFocusRequest(quiet);
        quiet = null;
        if (!now) return;
        quiet = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANT).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build()).build();
        m.requestAudioFocus(quiet);
    }

    private void quit() {
        hush(false);
        on = ready = ending = false;
        removeCallbacks(mute);
        removeCallbacks(again);
        removeCallbacks(late);
        if (ears != null) ears.destroy();
        ears = null;
        face();
    }

    private void give(String why) {
        quit();
        say.setText(why);
        Runnable r = then;
        then = null;
        if (r != null) r.run();
    }

    private void face() {
        if (on && !ready) waiting(mic);
        else colour(mic, on);
        mic.setScaleX(1);
        mic.setScaleY(1);
        mic.setContentDescription(on ? "Stop listening" : "Dictate");
        setKeepScreenOn(on);
    }

    private boolean device() {
        return Build.VERSION.SDK_INT >= 31 && !plain && SpeechRecognizer.isOnDeviceRecognitionAvailable(getContext());
    }

    private void listen() {
        if (ears == null) {
            // on the phone itself where it can, so nothing said leaves it
            ears = device() ? SpeechRecognizer.createOnDeviceSpeechRecognizer(getContext()) : SpeechRecognizer.createSpeechRecognizer(getContext());
            ears.setRecognitionListener(this);
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 10000L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 10000L);
        if (Build.VERSION.SDK_INT >= 33) {
            i.putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY);
            i.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, new java.util.ArrayList<String>(java.util.Arrays.asList(WORDS)));
        }
        ears.startListening(i);
        removeCallbacks(mute);
        if (!ready) postDelayed(mute, 6000);
    }

    private void write() {
        String t = heard.text();
        if (t.contentEquals(in.getText())) return;
        writing = true;
        in.setText(t);
        in.setSelection(in.length());
        writing = false;
    }

    private static String best(Bundle b) {
        List<String> l = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return l == null || l.isEmpty() ? null : l.get(0);
    }

    @Override
    public void onReadyForSpeech(Bundle b) {
        if (!on) return;
        removeCallbacks(mute);
        if (!ready) {
            ready = true;
            face();
        }
        if (!ending) say.setText("Listening. Pause as long as you like, and tap when you are done.");
    }

    @Override
    public void onPartialResults(Bundle b) {
        if (!on) return;
        String s = best(b);
        if (s != null && !s.trim().isEmpty()) {
            spoke = SystemClock.elapsedRealtime();
            failed = 0;
        }
        heard.maybe(s);
        write();
    }

    @Override
    public void onResults(Bundle b) {
        if (!on) return;
        String s = best(b);
        if (s != null && !s.trim().isEmpty()) spoke = SystemClock.elapsedRealtime();
        failed = 0;
        heard.sure(s);
        write();
        next(0);
    }

    /** The next stretch, unless you are done or nobody is talking any more. */
    private void next(long wait) {
        if (ending) {
            finished();
            return;
        }
        if (SystemClock.elapsedRealtime() - spoke > SILENCE) {
            give("Stopped after a minute of silence. Tap to talk on.");
            return;
        }
        removeCallbacks(again);
        postDelayed(again, wait);
    }

    @Override
    public void onError(int e) {
        if (!on) return;
        heard.sure(null); // what was heard before the error stays
        write();
        if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || ending) {
            next(100);
            return;
        }
        if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            give("Android has to allow the microphone. " + KEYBOARD);
            return;
        }
        if (ears != null) ears.destroy();
        ears = null;
        ready = false;
        face();
        say.setText("Starting\u2026");
        // 12 and 13: this language is not on the phone, so its ordinary recogniser takes over
        if (device() && (e == 12 || e == 13 || failed > 0)) {
            plain = true;
            failed = 0;
            next(0);
        } else if (++failed < 4) next(300L * failed);
        else give((e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "The phone's speech recognition needs the internet here. " : "The phone's speech recognition does not answer. ") + KEYBOARD);
    }

    @Override
    public void onRmsChanged(float db) {
        if (!on) return;
        float s = 1 + Math.max(0, Math.min(1, db / 10)) * 0.14f;
        mic.animate().scaleX(s).scaleY(s).setDuration(80).start();
    }

    @Override
    public void onBeginningOfSpeech() {}

    @Override
    public void onBufferReceived(byte[] b) {}

    @Override
    public void onEndOfSpeech() {}

    @Override
    public void onEvent(int type, Bundle b) {}

    /** Closed, or another app is in front: the microphone is never left on. */
    @Override
    protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        if (v == VISIBLE || !on) return;
        heard.sure(null);
        write();
        quit();
        say.setText("Tap to talk on");
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        then = null;
        if (on) quit();
    }

    static Activity activity(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
