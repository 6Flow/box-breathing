package dev.cosmoslab.boxbreathing.desktop;

import java.util.prefs.Preferences;

/** Every user setting, with its default, in one place (the same keys and defaults as the phone app). */
final class Prefs {
    static final String IN = "in", HOLD_IN = "hold_in", OUT = "out", HOLD_OUT = "hold_out";
    static final String[] PHASE_KEYS = {IN, HOLD_IN, OUT, HOLD_OUT};
    static final String[] PHASE_NAMES = {"Breathe in", "Hold", "Breathe out", "Hold"};
    static final String[] SIDE_LABELS = {"IN", "HOLD", "OUT", "HOLD"};

    static final String MINUTES = "minutes", LEAD = "lead", VOLUME = "volume";
    static final String COUNT = "count", SECOND = "second", CUE = "cue";
    static final String ASK_FEEL = "ask_feel";
    static final String REMIND = "remind", REMIND_SKIP_DONE = "remind_skip_done";
    static final String REMIND_HOUR = "remind_hour", REMIND_MINUTE = "remind_minute";
    static final String AUTOSTART = "autostart";

    private final Preferences p;

    Prefs() {
        this(Preferences.userRoot().node("dev/cosmoslab/boxbreathing/desktop"));
    }

    Prefs(Preferences node) {
        p = node;
    }

    int get(String k) {
        return p.getInt(k, switch (k) {
            case MINUTES -> 5;
            case LEAD -> 3;
            case VOLUME -> 70;
            case REMIND_HOUR -> 7;
            case REMIND_MINUTE -> 30;
            default -> 4;
        });
    }

    String str(String k) {
        return p.get(k, switch (k) {
            case COUNT -> "up";
            case SECOND -> "tick";
            case CUE -> "chime";
            default -> "";
        });
    }

    boolean flag(String k) {
        return p.getBoolean(k, switch (k) {
            case ASK_FEEL, REMIND_SKIP_DONE -> true;
            default -> false;
        });
    }

    void put(String k, int v) {
        p.putInt(k, v);
    }

    void put(String k, String v) {
        p.put(k, v);
    }

    void putFlag(String k, boolean v) {
        p.putBoolean(k, v);
    }

    boolean disclaimerAccepted() {
        return p.getBoolean("disclaimer", false);
    }

    void acceptDisclaimer() {
        p.putBoolean("disclaimer", true);
    }

    /** Seconds for in, hold, out, hold. */
    int[] phases() {
        int[] s = new int[4];
        for (int i = 0; i < 4; i++) s[i] = get(PHASE_KEYS[i]);
        return s;
    }

    void putPhases(int[] s) {
        for (int i = 0; i < 4; i++) put(PHASE_KEYS[i], s[i]);
    }

    /** Volume as a perceptual 0..1 gain, so the slider's middle sounds like the middle. */
    float gain() {
        return (float) Math.pow(get(VOLUME) / 100.0, 1.6);
    }

    static String pattern(int[] s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 4; i++) b.append(i == 0 ? "" : " · ").append(s[i]);
        return b.toString();
    }

    static final String DISCLAIMER = "Box Breathing is a breathing timer for general relaxation. "
            + "It is not medical advice, diagnosis or treatment, and is no substitute for a doctor.\n\n"
            + "Holding your breath can cause dizziness, lightheadedness or fainting. Breathe gently, "
            + "stop at once if you feel unwell, and never use it while driving, operating machinery, "
            + "swimming or anywhere fainting could be dangerous. If you are pregnant or have a heart, "
            + "lung, blood pressure, seizure or other medical condition, ask a doctor first.\n\n"
            + "You use this app at your own risk. It is provided as is, without warranty of any kind, "
            + "and its author accepts no liability for any injury, loss or harm arising from its use.";
}
