package app.openring.watch;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import org.json.JSONObject;

/** Listens at once, shows what was heard, and sends it by itself after a few seconds. */
public final class Talk extends Activity {
    static final String FEEDBACK = "Feedback on the app: ";
    private final Handler h = new Handler(Looper.getMainLooper());
    private String kind = "tell", said = "";
    private boolean listening, over;
    private int left;
    private TextView send;
    private EditText typing;
    private final Runnable tick = this::tick;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String k = getIntent().getStringExtra("kind");
        if (k != null) kind = k;
        if (b != null) { // the watch closed this page while the microphone was open
            kind = b.getString("kind", kind);
            said = b.getString("said", "");
            listening = b.getBoolean("listening");
            if (!listening) heard();
            return;
        }
        JSONObject kept = Queue.parse(Box.sp(this).getString("draft", null));
        if (!kept.optString("said").isEmpty()) { // not sent last time, because sending waits for a tap
            kind = kept.optString("kind", kind);
            said = kept.optString("said");
            heard();
        } else listen();
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        if (typing != null && !over) said = typing.getText().toString().trim();
        b.putString("kind", kind);
        b.putString("said", said);
        b.putBoolean("listening", listening);
    }

    private String ask() {
        return kind.equals("food") ? "What did you have?" : kind.equals("feedback") ? "What should change in the app?" : "Tell Healthbase";
    }

    private void listen() {
        h.removeCallbacks(tick);
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, ask())
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L).putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L);
        try {
            listening = true;
            startActivityForResult(i, 1);
        } catch (ActivityNotFoundException | SecurityException e) {
            listening = false;
            type();
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent d) {
        listening = false;
        ArrayList<String> words = d == null ? null : d.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (result == RESULT_OK && words != null && !words.isEmpty() && !words.get(0).trim().isEmpty()) add(words.get(0));
        else if (said.isEmpty()) nothing();
        else heard();
    }

    private void add(String more) {
        said = (said.isEmpty() ? "" : said + ". ") + more.trim();
        keep();
        heard();
    }

    private void keep() {
        Box.sp(this).edit().putString("draft", said.isEmpty() ? null : Queue.of("kind", kind, "said", said).toString()).commit();
    }

    private void nothing() {
        LinearLayout p = Look.page(this);
        Look.title(p, "Nothing heard");
        Look.button(p, "Listen again", Look.MINT, true, this::listen);
        Look.button(p, "Type instead", Look.TEXT, false, this::type);
        Look.button(p, "Close", Look.SOFT, false, this::finish);
    }

    private void heard() {
        LinearLayout p = Look.page(this);
        Look.text(p, kind.equals("food") ? "Food" : kind.equals("feedback") ? "Feedback" : "You said", 12, Look.SOFT, false);
        Look.text(p, said, said.length() > 90 ? 14 : 16, Look.TEXT, true);
        send = Look.button(p, "Send", Look.MINT, true, this::send);
        LinearLayout two = Look.pair(p);
        Look.button(two, "Say more", Look.TEXT, false, this::listen);
        Look.button(two, "Edit", Look.TEXT, false, this::type);
        Look.button(p, "Discard", Look.WARN, false, this::discard);
        left = Box.set(this, "w_send");
        h.removeCallbacks(tick);
        if (left > 0) tick();
    }

    /** Nothing said is thrown away by one tap: the countdown waits for the answer, and swiping the page away keeps the words. */
    private void discard() {
        h.removeCallbacks(tick);
        send = null;
        LinearLayout p = Look.page(this);
        Look.title(p, "Discard this?");
        Look.text(p, said, 13, Look.SOFT, false);
        Look.button(p, "Keep", Look.MINT, true, () -> {
            heard();
            hold();
        });
        Look.button(p, "Discard", Look.WARN, false, () -> {
            said = "";
            over = true;
            keep();
            finish();
        });
    }

    private void tick() {
        if (send == null || over) return;
        if (left <= 0) {
            send();
            return;
        }
        send.setText("Send \u00b7 " + left);
        left--;
        h.postDelayed(tick, 1000);
    }

    /** Touching the screen or turning the crown means reading: then it waits for a tap. */
    private void hold() {
        if (send == null || over) return;
        h.removeCallbacks(tick);
        send.setText("Send");
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        hold();
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {
        if (e.getAction() == android.view.MotionEvent.ACTION_SCROLL) hold();
        return super.dispatchGenericMotionEvent(e);
    }

    private void type() {
        h.removeCallbacks(tick);
        send = null;
        LinearLayout p = Look.page(this);
        Look.title(p, ask());
        EditText e = new EditText(this);
        e.setText(said);
        e.setSelection(said.length());
        e.setTextSize(16);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        typing = e;
        p.addView(e, new LinearLayout.LayoutParams(-1, -2));
        Runnable done = () -> {
            typing = null;
            said = e.getText().toString().trim();
            keep();
            if (said.isEmpty()) nothing();
            else heard();
        };
        e.setOnEditorActionListener((v, a, k) -> {
            done.run();
            return true;
        });
        Look.button(p, "Done", Look.MINT, true, done);
        e.requestFocus();
        e.postDelayed(() -> getSystemService(InputMethodManager.class).showSoftInput(e, 0), 300);
    }

    private void send() {
        if (over || said.isEmpty()) return;
        over = true;
        h.removeCallbacks(tick);
        String id = post(this, kind, said);
        if (id == null) {
            over = false;
            nothingFits();
            return;
        }
        said = "";
        keep();
        Notes.feel(this, false);
        LinearLayout p = Look.page(this);
        Look.round(p, R.drawable.ic_mic, Look.INK, Look.MINT, 56, "Kept", () -> {});
        Look.title(p, "Got it");
        Look.text(p, kind.equals("feedback") ? "On its way to your feedback list" : "Your Mac sorts it, and this watch tells you what was logged", 13, Look.SOFT, false);
        h.postDelayed(this::finish, 1600);
    }

    private void nothingFits() {
        LinearLayout p = Look.page(this);
        Look.title(p, "Too much is waiting");
        Look.text(p, "Bring your phone near, so the watch can send what it kept.", 13, Look.SOFT, false);
        Look.button(p, "Close", Look.TEXT, false, this::finish);
    }

    static String post(android.content.Context c, String kind, String said) {
        return Box.add(c, Queue.of("op", kind.equals("food") ? "food" : "tell", "said", kind.equals("feedback") ? FEEDBACK + said : said));
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (typing != null && !over) { // left without Done: the words wait here for the next time
            said = typing.getText().toString().trim();
            keep();
        }
        // the wrist went down before the countdown ended: it is sent all the same, unless sending waits for a tap
        if (!listening && !over && send != null && !said.isEmpty() && Box.set(this, "w_send") > 0 && !isChangingConfigurations()) {
            over = true;
            if (post(this, kind, said) != null) {
                said = "";
                keep();
            }
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
