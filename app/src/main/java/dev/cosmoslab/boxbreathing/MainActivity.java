package dev.cosmoslab.boxbreathing;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * The session runs on a clock anchored at t0: every phase length is whole seconds, so each
 * tick lands on a whole-second boundary from t0 and the schedule never drifts. A Handler fires
 * the audio at those boundaries; the box redraws every frame from the same clock. Pausing
 * shifts t0 forward by the time spent paused.
 */
public class MainActivity extends Activity {
    static final int BG = 0xFF0E1A22, SURFACE = 0xFF1A2B36;

    private enum State { IDLE, RUNNING, PAUSED, DONE }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Prefs prefs;
    private Sounds sounds;
    private TextToSpeech tts;
    private boolean ttsReady;
    private Vibrator vibrator;

    private BoxView box;
    private TextView pattern, stats, start, reset, settings;

    private State state = State.IDLE;
    private int[] secs;
    private long[] durMs = new long[4];
    private long cycleMs, t0, pausedAt, lastKey = Long.MIN_VALUE;
    private int rounds; // 0 = until stopped

    private SessionLog log;
    private long wallStart;      // wall-clock time breathing starts, for the log
    private int feelBefore;      // 0 = not asked or skipped

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        // draw edge to edge on every version, as targetSdk 35 forces on Android 15; insets pad the content
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        prefs = new Prefs(this);
        log = new SessionLog(this);
        sounds = new Sounds(this);
        vibrator = getSystemService(Vibrator.class);
        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            tts.setLanguage(Locale.getDefault());
            tts.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            ttsReady = true;
        });
        setContentView(buildUi());
        Reminder.schedule(this); // re-book in case the system dropped it (e.g. after a force stop)
        if (!prefs.disclaimerAccepted()) {
            new AlertDialog.Builder(this)
                    .setTitle("Before you start")
                    .setMessage(Prefs.DISCLAIMER)
                    .setCancelable(false)
                    .setPositiveButton("I understand", (d, w) -> prefs.acceptDisclaimer())
                    .show();
        }
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        // targetSdk 35 draws edge to edge, so keep content clear of the system bars ourselves
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in;
        });

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(20), dp(12), dp(8), 0);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView name = text("Box Breathing", 22, BoxView.TEXT);
        pattern = text("", 14, BoxView.MUTED);
        titles.addView(name);
        titles.addView(pattern);
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        TextView history = text("Log", 17, BoxView.MUTED);
        history.setPadding(dp(14), dp(10), dp(6), dp(10));
        history.setContentDescription("Session log");
        asButton(history);
        history.setOnClickListener(v -> {
            stop(false);
            startActivity(new Intent(this, HistoryActivity.class));
        });
        top.addView(history);
        settings = text("⚙", 26, BoxView.MUTED);
        settings.setPadding(dp(14), dp(6), dp(14), dp(6));
        settings.setContentDescription("Settings");
        asButton(settings);
        settings.setOnClickListener(v -> {
            stop(false);
            startActivity(new Intent(this, SettingsActivity.class));
        });
        top.addView(settings);
        root.addView(top);

        box = new BoxView(this);
        root.addView(box, new LinearLayout.LayoutParams(-1, 0, 1));

        stats = text("", 15, BoxView.MUTED);
        stats.setGravity(Gravity.CENTER);
        root.addView(stats, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(dp(20), dp(16), dp(20), dp(24));
        reset = button("Reset", false);
        reset.setOnClickListener(v -> stop(true));
        start = button("Start", true);
        start.setOnClickListener(v -> toggle());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(56), 1);
        buttons.addView(reset, lp);
        View gap = new View(this);
        buttons.addView(gap, new LinearLayout.LayoutParams(dp(12), 1));
        buttons.addView(start, new LinearLayout.LayoutParams(0, dp(56), 2));
        root.addView(buttons);
        return root;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (state == State.IDLE || state == State.DONE) loadConfig();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Without the screen-off option there is no foreground service, so leaving the app pauses
        // rather than ticking unreliably in the background. With it, SessionService keeps us running.
        if (state == State.RUNNING && !prefs.background()) pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        SessionService.stop(this);
        handler.removeCallbacksAndMessages(null);
        sounds.release();
        tts.shutdown();
    }

    private void loadConfig() {
        secs = prefs.phases();
        cycleMs = 0;
        for (int i = 0; i < 4; i++) {
            durMs[i] = secs[i] * 1000L;
            cycleMs += durMs[i];
        }
        int minutes = prefs.get(Prefs.MINUTES);
        rounds = minutes == 0 ? 0 : (int) Math.ceil(minutes * 60000.0 / cycleMs);
        pattern.setText(Prefs.pattern(secs) + " seconds");
        box.setDurations(secs);
        state = State.IDLE;
        box.rest("Ready", "");
        stats.setText(rounds == 0 ? "Until you stop" : rounds + " rounds · " + clock(rounds * cycleMs));
        refreshButtons();
    }

    // ---- session control ----

    private void toggle() {
        switch (state) {
            case RUNNING -> pause();
            case PAUSED -> resume();
            default -> begin();
        }
    }

    /** A fresh session: asks how you feel first (if that's on), then starts. */
    private void begin() {
        feelBefore = 0;
        if (!prefs.flag(Prefs.ASK_FEEL)) {
            go();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("How do you feel right now?")
                .setItems(FEEL_ITEMS, (d, which) -> {
                    feelBefore = 5 - which;
                    go();
                })
                .setNegativeButton("Skip", (d, w) -> go())
                .setOnCancelListener(d -> { }) // back or tap outside: don't start
                .show();
    }

    /** Listed calm-first; item i is rating 5 - i. */
    private static final String[] FEEL_ITEMS = {"5 · Calm", "4 · Settled", "3 · Okay", "2 · Uneasy", "1 · Tense"};

    private void go() {
        loadConfig();
        long lead = prefs.get(Prefs.LEAD) * 1000L;
        t0 = SystemClock.uptimeMillis() + lead;
        wallStart = System.currentTimeMillis() + lead;
        lastKey = Long.MIN_VALUE;
        state = State.RUNNING;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (prefs.background()) SessionService.start(this);
        startLoops();
        refreshButtons();
    }

    /**
     * Starts the audio beat and the frame loop, first dropping any still-queued run of either, so a
     * fast Reset → Start or Pause → Resume can never leave two loops running side by side.
     */
    private void startLoops() {
        handler.removeCallbacks(beat);
        box.removeCallbacks(frame); // also drops a pending postOnAnimation
        handler.post(beat);
        box.postOnAnimation(frame);
    }

    private void pause() {
        pausedAt = SystemClock.uptimeMillis();
        state = State.PAUSED;
        handler.removeCallbacks(beat);
        tts.stop();
        SessionService.stop(this);
        stats.setText("Paused · " + stats.getText());
        refreshButtons();
    }

    private void resume() {
        t0 += SystemClock.uptimeMillis() - pausedAt;
        state = State.RUNNING;
        if (prefs.background()) SessionService.start(this);
        startLoops();
        refreshButtons();
    }

    /**
     * Ends the session early. Logs it if it ran long enough; {@code ask} offers the after-session
     * questions (Reset), but not when we're leaving for another screen.
     */
    private void stop(boolean ask) {
        if (state == State.RUNNING || state == State.PAUSED) {
            long end = state == State.PAUSED ? pausedAt : SystemClock.uptimeMillis();
            // an open-ended session is meant to be ended by hand, so that still counts as complete
            record(Math.max(0, end - t0), rounds == 0, ask);
        }
        handler.removeCallbacks(beat);
        tts.stop();
        SessionService.stop(this);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        loadConfig();
    }

    private void complete() {
        state = State.DONE;
        handler.removeCallbacks(beat);
        SessionService.stop(this);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sounds.play(Sounds.GONG, prefs.gain());
        if (prefs.str(Prefs.CUE).equals("voice")) say("Well done");
        buzz(300);
        box.rest("Well done", "✓");
        stats.setText(rounds + " rounds · " + clock(rounds * cycleMs));
        refreshButtons();
        record(rounds * cycleMs, true, true);
    }

    // ---- the log ----

    private void record(long activeMs, boolean completed, boolean ask) {
        if (activeMs < SessionLog.MIN_SEC * 1000L) return;
        SessionLog.Entry e = new SessionLog.Entry();
        e.start = wallStart;
        e.activeSec = (int) (activeMs / 1000);
        e.rounds = (int) (activeMs / cycleMs);
        e.pattern = secs.clone();
        e.completed = completed;
        e.feelBefore = feelBefore;
        log.add(e);
        if (ask && prefs.flag(Prefs.ASK_FEEL)) askAfter(e);
    }

    /** "How do you feel now?" plus optional heart rates; saved over the entry just logged. */
    private void askAfter(SessionLog.Entry e) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(8), dp(24), 0);
        LinearLayout row = new LinearLayout(this);
        TextView[] chips = new TextView[5];
        for (int i = 0; i < 5; i++) {
            int rating = i + 1;
            TextView c = text(String.valueOf(rating), 18, BoxView.TEXT);
            c.setGravity(Gravity.CENTER);
            c.setContentDescription(FEEL_ITEMS[5 - rating]);
            asButton(c);
            chips[i] = c;
            c.setOnClickListener(v -> {
                e.feelAfter = rating;
                for (int k = 0; k < 5; k++) chip(chips[k], k + 1 == rating);
            });
            chip(c, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
            if (i > 0) lp.leftMargin = dp(6);
            row.addView(c, lp);
        }
        col.addView(row);
        LinearLayout ends = new LinearLayout(this);
        TextView tense = text("Tense", 12, BoxView.MUTED), calm = text("Calm", 12, BoxView.MUTED);
        calm.setGravity(Gravity.END);
        ends.addView(tense, new LinearLayout.LayoutParams(0, -2, 1));
        ends.addView(calm, new LinearLayout.LayoutParams(0, -2, 1));
        ends.setPadding(0, dp(4), 0, dp(12));
        col.addView(ends);
        EditText hrBefore = number("Heart rate before (bpm, optional)");
        EditText hrAfter = number("Heart rate after (bpm, optional)");
        col.addView(hrBefore);
        col.addView(hrAfter);
        new AlertDialog.Builder(this)
                .setTitle("How do you feel now?")
                .setView(col)
                .setPositiveButton("Save", (d, w) -> {
                    e.hrBefore = bpm(hrBefore);
                    e.hrAfter = bpm(hrAfter);
                    log.replaceLast(e);
                })
                .setNegativeButton("Skip", null)
                .show();
    }

    private void chip(TextView c, boolean on) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(on ? BoxView.ACCENT : SURFACE);
        c.setBackground(bg);
        c.setTextColor(on ? BG : BoxView.TEXT);
        c.setSelected(on);
    }

    private EditText number(String hint) {
        EditText t = new EditText(this);
        t.setInputType(InputType.TYPE_CLASS_NUMBER);
        t.setHint(hint);
        t.setTextColor(BoxView.TEXT);
        t.setHintTextColor(BoxView.MUTED);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        return t;
    }

    /** A plausible bpm, or 0 for empty or nonsense. */
    private static int bpm(EditText t) {
        try {
            int v = Integer.parseInt(t.getText().toString().trim());
            return v >= 25 && v <= 250 ? v : 0;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private void refreshButtons() {
        start.setText(switch (state) {
            case RUNNING -> "Pause";
            case PAUSED -> "Resume";
            case DONE -> "Again";
            default -> "Start";
        });
        boolean active = state == State.RUNNING || state == State.PAUSED;
        reset.setEnabled(active);
        reset.setAlpha(active ? 1f : 0.4f);
    }

    // ---- the clock ----

    private static final class Snap {
        boolean leadIn, done;
        int leadSec, round, phase;
        long phaseElapsed, elapsed;
    }

    private Snap snap(long now) {
        Snap s = new Snap();
        long e = now - t0;
        if (e < 0) {
            s.leadIn = true;
            s.leadSec = (int) ((-e + 999) / 1000);
            return s;
        }
        s.elapsed = e;
        long n = e / cycleMs;
        if (rounds > 0 && n >= rounds) {
            s.done = true;
            return s;
        }
        long off = e % cycleMs;
        int p = 0;
        while (off >= durMs[p]) off -= durMs[p++]; // zero-length holds fall straight through
        s.round = (int) n + 1;
        s.phase = p;
        s.phaseElapsed = off;
        return s;
    }

    private final Runnable beat = new Runnable() {
        @Override
        public void run() {
            if (state != State.RUNNING) return;
            long now = SystemClock.uptimeMillis();
            Snap s = snap(now);
            if (s.done) {
                complete();
                return;
            }
            long key = s.leadIn ? -s.leadSec : ((long) s.round * 4 + s.phase) * 1000 + s.phaseElapsed / 1000;
            if (key != lastKey) {
                lastKey = key;
                announce(s);
            }
            // a few ms past the next whole second, so that second is the one we compute
            handler.postAtTime(this, t0 + (Math.floorDiv(now - t0, 1000) + 1) * 1000 + 5);
        }
    };

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (state != State.RUNNING) return;
            Snap s = snap(SystemClock.uptimeMillis());
            if (s.done) return; // beat finishes the session
            if (s.leadIn) {
                box.rest("Get ready", String.valueOf(s.leadSec));
                stats.setText(rounds == 0 ? "Round 1" : "Round 1 of " + rounds);
            } else {
                int sec = (int) (s.phaseElapsed / 1000);
                box.show(s.phase, (float) s.phaseElapsed / durMs[s.phase],
                        Prefs.PHASE_NAMES[s.phase], String.valueOf(shown(s.phase, sec)));
                stats.setText((rounds == 0 ? "Round " + s.round : "Round " + s.round + " of " + rounds)
                        + " · " + clock(s.elapsed) + (rounds == 0 ? "" : " / " + clock(rounds * cycleMs)));
            }
            box.postOnAnimation(this);
        }
    };

    private int shown(int phase, int sec) {
        return prefs.str(Prefs.COUNT).equals("down") ? secs[phase] - sec : sec + 1;
    }

    // ---- sound ----

    private void announce(Snap s) {
        if (s.leadIn) {
            second(s.leadSec, false);
            return;
        }
        int sec = (int) (s.phaseElapsed / 1000);
        int n = shown(s.phase, sec);
        if (sec > 0) {
            second(n, false);
            return;
        }
        if (prefs.vibrate()) buzz(70);
        switch (prefs.str(Prefs.CUE)) {
            case "voice" -> say(Prefs.PHASE_NAMES[s.phase]);
            case "chime" -> {
                sounds.play(s.phase == 0 ? Sounds.CHIME_IN : s.phase == 2 ? Sounds.CHIME_OUT : Sounds.CHIME_HOLD,
                        prefs.gain());
                second(n, true);
            }
            default -> second(n, true);
        }
    }

    /** The every-second sound; accent marks the first second of a phase. */
    private void second(int n, boolean accent) {
        float g = prefs.gain();
        switch (prefs.str(Prefs.SECOND)) {
            case "tick" -> sounds.play(accent ? Sounds.TICK_ACCENT : Sounds.TICK, g);
            case "beep" -> sounds.play(accent ? Sounds.BEEP_ACCENT : Sounds.BEEP, g);
            case "voice" -> say(String.valueOf(n));
            default -> { }
        }
    }

    private void say(String words) {
        if (!ttsReady) return;
        Bundle b = new Bundle();
        b.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, Math.max(0.05f, prefs.gain()));
        tts.speak(words, TextToSpeech.QUEUE_FLUSH, b, "box");
    }

    /**
     * Vibrates as an alarm-type cue. Without a usage, Android treats it as touch feedback and drops it
     * whenever "Vibrate on touch" is off (issue #1).
     */
    private void buzz(long ms) {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        VibrationEffect effect = VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE);
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM));
        } else {
            vibrator.vibrate(effect, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
        }
    }

    // ---- helpers ----

    private static String clock(long ms) {
        long s = ms / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    private TextView button(String s, boolean primary) {
        TextView b = text(s, 17, primary ? BG : BoxView.TEXT);
        b.setGravity(Gravity.CENTER);
        b.setAllCaps(false);
        b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(28));
        bg.setColor(primary ? BoxView.ACCENT : SURFACE);
        b.setBackground(bg);
        asButton(b);
        return b;
    }

    /** Clickable, and announced by screen readers as a button (TextView alone reads as plain text). */
    static void asButton(View v) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
    }

    int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
