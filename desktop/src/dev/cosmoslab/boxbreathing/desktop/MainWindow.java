package dev.cosmoslab.boxbreathing.desktop;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Image;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * The window: the box, the session's round and time, Start/Pause and Reset. The session runs on the
 * same clock as the phone app ({@link Clock}): a beat thread sounds each whole second on time, and a
 * 60 fps timer redraws the box from the same clock.
 */
final class MainWindow extends JFrame {
    private enum State { IDLE, RUNNING, PAUSED, DONE }

    private static final String[] FEEL_ITEMS = {"5 · Calm", "4 · Settled", "3 · Okay", "2 · Uneasy", "1 · Tense"};

    private final Prefs prefs;
    private final Sounds sounds;
    private final SessionLog log;
    private final BoxPanel box = new BoxPanel();
    private final JLabel pattern = Theme.label("", 14, Theme.MUTED);
    private final JLabel stats = Theme.label("", 15, Theme.MUTED);
    private final JButton start = Theme.pill("Start", true);
    private final JButton reset = Theme.pill("Reset", false);
    private final ScheduledExecutorService beats = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "beat");
        t.setDaemon(true);
        return t;
    });
    private final Timer frames = new Timer(16, e -> frame());

    private volatile State state = State.IDLE;
    private volatile Clock clock;
    private volatile long t0;            // ms on the monotonic clock when breathing starts
    private long pausedAt, wallStart;
    private volatile long lastKey = Long.MIN_VALUE;
    private ScheduledFuture<?> nextBeat;
    private int feelBefore;

    MainWindow(Prefs prefs, Sounds sounds, SessionLog log, List<Image> icons) {
        super("Box Breathing+");
        this.prefs = prefs;
        this.sounds = sounds;
        this.log = log;
        setIconImages(icons);
        setContentPane(buildUi());
        setMinimumSize(new Dimension(Theme.px(360), Theme.px(520)));
        setSize(Theme.px(460), Theme.px(680));
        setLocationRelativeTo(null);
        keys();
        loadConfig();
    }

    private JPanel buildUi() {
        JPanel root = new JPanel(new BorderLayout());
        Theme.dark(root);

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.setBorder(BorderFactory.createEmptyBorder(Theme.px(12), Theme.px(20), 0, Theme.px(8)));
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(Theme.label("Box Breathing+", 22, Theme.TEXT));
        titles.add(pattern);
        top.add(titles, BorderLayout.CENTER);
        JPanel actions = new JPanel();
        actions.setOpaque(false);
        JButton history = Theme.link("Log", 16);
        history.setToolTipText("Session log");
        history.addActionListener(e -> {
            stop(false);
            new HistoryDialog(this, log).setVisible(true);
        });
        JButton settings = Theme.link("⚙", 22);
        settings.setToolTipText("Settings");
        settings.getAccessibleContext().setAccessibleName("Settings");
        settings.addActionListener(e -> {
            stop(false);
            new SettingsDialog(this, prefs).setVisible(true);
            loadConfig();
            Reminder.reschedule();
        });
        actions.add(history);
        actions.add(settings);
        top.add(actions, BorderLayout.EAST);
        root.add(top, BorderLayout.NORTH);

        root.add(box, BorderLayout.CENTER);

        JPanel bottom = new JPanel();
        bottom.setOpaque(false);
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        stats.setHorizontalAlignment(SwingConstants.CENTER);
        stats.setAlignmentX(0.5f);
        bottom.add(stats);
        JPanel buttons = new JPanel(new GridLayout(1, 0, Theme.px(12), 0));
        buttons.setOpaque(false);
        buttons.setBorder(BorderFactory.createEmptyBorder(Theme.px(16), Theme.px(20), Theme.px(24), Theme.px(20)));
        buttons.setPreferredSize(new Dimension(Theme.px(400), Theme.px(56 + 40)));
        reset.addActionListener(e -> stop(true));
        start.addActionListener(e -> toggle());
        buttons.add(reset);
        buttons.add(start);
        bottom.add(buttons);
        root.add(bottom, BorderLayout.SOUTH);
        return root;
    }

    /** Space starts or pauses, R resets: the box can be run without the mouse. */
    private void keys() {
        JComponent c = getRootPane();
        c.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("SPACE"), "toggle");
        c.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("R"), "reset");
        c.getActionMap().put("toggle", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                toggle();
            }
        });
        c.getActionMap().put("reset", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (state == State.RUNNING || state == State.PAUSED) stop(true);
            }
        });
        start.setToolTipText("Space");
        reset.setToolTipText("R");
    }

    void loadConfig() {
        int[] secs = prefs.phases();
        clock = new Clock(secs, prefs.get(Prefs.MINUTES));
        pattern.setText(Prefs.pattern(secs) + " seconds");
        box.setDurations(secs);
        state = State.IDLE;
        box.rest("Ready", "");
        stats.setText(clock.rounds == 0 ? "Until you stop" : clock.rounds + " rounds · " + Clock.clock(clock.total()));
        refreshButtons();
    }

    boolean sessionActive() {
        return state == State.RUNNING || state == State.PAUSED;
    }

    // ---- session control ----

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    void toggle() {
        switch (state) {
            case RUNNING -> pause();
            case PAUSED -> resume();
            default -> begin();
        }
    }

    /** A fresh session: asks how you feel first (if that's on), then starts. */
    private void begin() {
        feelBefore = 0;
        if (prefs.flag(Prefs.ASK_FEEL)) {
            Object[] options = new Object[FEEL_ITEMS.length + 1];
            System.arraycopy(FEEL_ITEMS, 0, options, 0, FEEL_ITEMS.length);
            options[FEEL_ITEMS.length] = "Skip";
            int which = JOptionPane.showOptionDialog(this, "How do you feel right now?", "Before you start",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[FEEL_ITEMS.length]);
            if (which == JOptionPane.CLOSED_OPTION) return; // closed: don't start
            if (which < FEEL_ITEMS.length) feelBefore = 5 - which;
        }
        loadConfig();
        long lead = prefs.get(Prefs.LEAD) * 1000L;
        t0 = now() + lead;
        wallStart = System.currentTimeMillis() + lead;
        lastKey = Long.MIN_VALUE;
        state = State.RUNNING;
        startLoops();
        refreshButtons();
    }

    private void startLoops() {
        if (nextBeat != null) nextBeat.cancel(false);
        nextBeat = beats.schedule(this::beat, 0, TimeUnit.MILLISECONDS);
        frames.restart();
    }

    private void pause() {
        pausedAt = now();
        state = State.PAUSED;
        if (nextBeat != null) nextBeat.cancel(false);
        frames.stop();
        stats.setText("Paused · " + stats.getText());
        refreshButtons();
    }

    private void resume() {
        t0 += now() - pausedAt;
        state = State.RUNNING;
        startLoops();
        refreshButtons();
    }

    /** Ends the session early; logs it if it ran long enough. {@code ask} offers the after-session questions. */
    void stop(boolean ask) {
        if (sessionActive()) {
            long end = state == State.PAUSED ? pausedAt : now();
            State was = state;
            state = State.IDLE;
            if (nextBeat != null) nextBeat.cancel(false);
            frames.stop();
            // an open-ended session is meant to be ended by hand, so that still counts as complete
            if (was != State.IDLE) record(Math.max(0, end - t0), clock.rounds == 0, ask);
        }
        loadConfig();
    }

    private void complete() {
        state = State.DONE;
        if (nextBeat != null) nextBeat.cancel(false);
        frames.stop();
        sounds.play(Sounds.GONG, prefs.gain());
        box.rest("Well done", "✓");
        stats.setText(clock.rounds + " rounds · " + Clock.clock(clock.total()));
        refreshButtons();
        record(clock.total(), true, true);
    }

    // ---- the clock ----

    /** Runs on the beat thread at each whole second: sounds that second once, then books the next. */
    private void beat() {
        if (state != State.RUNNING) return;
        Clock c = clock;
        long e = now() - t0;
        Clock.Snap s = c.at(e);
        if (s.done) return; // the frame timer finishes the session
        long key = Clock.key(s);
        if (key != lastKey) {
            lastKey = key;
            announce(c, s);
        }
        long wait = Clock.nextBeat(e) - e;
        if (state == State.RUNNING) nextBeat = beats.schedule(this::beat, wait, TimeUnit.MILLISECONDS);
    }

    private void frame() {
        if (state != State.RUNNING) return;
        Clock c = clock;
        Clock.Snap s = c.at(now() - t0);
        if (s.done) {
            complete();
            return;
        }
        if (s.leadIn) {
            box.rest("Get ready", String.valueOf(s.leadSec));
            stats.setText(c.rounds == 0 ? "Round 1" : "Round 1 of " + c.rounds);
        } else {
            int sec = (int) (s.phaseElapsed / 1000);
            box.show(s.phase, (float) s.phaseElapsed / c.durMs[s.phase], Prefs.PHASE_NAMES[s.phase],
                    String.valueOf(shown(c, s.phase, sec)));
            stats.setText((c.rounds == 0 ? "Round " + s.round : "Round " + s.round + " of " + c.rounds)
                    + " · " + Clock.clock(s.elapsed) + (c.rounds == 0 ? "" : " / " + Clock.clock(c.total())));
        }
    }

    private int shown(Clock c, int phase, int sec) {
        return prefs.str(Prefs.COUNT).equals("down") ? c.secs[phase] - sec : sec + 1;
    }

    // ---- sound ----

    private void announce(Clock c, Clock.Snap s) {
        if (s.leadIn) {
            second(false);
            return;
        }
        int sec = (int) (s.phaseElapsed / 1000);
        if (sec > 0) {
            second(false);
            return;
        }
        if (prefs.str(Prefs.CUE).equals("chime"))
            sounds.play(s.phase == 0 ? Sounds.CHIME_IN : s.phase == 2 ? Sounds.CHIME_OUT : Sounds.CHIME_HOLD, prefs.gain());
        second(true);
    }

    /** The every-second sound; accent marks the first second of a phase. */
    private void second(boolean accent) {
        float g = prefs.gain();
        switch (prefs.str(Prefs.SECOND)) {
            case "tick" -> sounds.play(accent ? Sounds.TICK_ACCENT : Sounds.TICK, g);
            case "beep" -> sounds.play(accent ? Sounds.BEEP_ACCENT : Sounds.BEEP, g);
            default -> { }
        }
    }

    // ---- the log ----

    private void record(long activeMs, boolean completed, boolean ask) {
        if (activeMs < SessionLog.MIN_SEC * 1000L) return;
        SessionLog.Entry e = new SessionLog.Entry();
        e.start = wallStart;
        e.activeSec = (int) (activeMs / 1000);
        e.rounds = (int) (activeMs / clock.cycleMs);
        e.pattern = clock.secs.clone();
        e.completed = completed;
        e.feelBefore = feelBefore;
        log.add(e);
        if (ask && prefs.flag(Prefs.ASK_FEEL)) javax.swing.SwingUtilities.invokeLater(() -> askAfter(e));
    }

    /** "How do you feel now?" plus optional heart rates; saved over the entry just logged. */
    private void askAfter(SessionLog.Entry e) {
        JPanel col = new JPanel();
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        JPanel row = new JPanel(new GridLayout(1, 5, Theme.px(6), 0));
        javax.swing.ButtonGroup group = new javax.swing.ButtonGroup();
        for (int i = 1; i <= 5; i++) {
            int rating = i;
            JToggleButton b = new JToggleButton(String.valueOf(i));
            b.setFont(Theme.font(16, Font.BOLD));
            b.getAccessibleContext().setAccessibleName(FEEL_ITEMS[5 - rating]);
            b.addActionListener(ev -> e.feelAfter = rating);
            group.add(b);
            row.add(b);
        }
        row.setAlignmentX(0f);
        col.add(row);
        JPanel ends = new JPanel(new BorderLayout());
        ends.add(Theme.label("Tense", 12, Theme.MUTED), BorderLayout.WEST);
        ends.add(Theme.label("Calm", 12, Theme.MUTED), BorderLayout.EAST);
        ends.setAlignmentX(0f);
        col.add(ends);
        col.add(Box.createVerticalStrut(Theme.px(12)));
        JTextField hrBefore = new JTextField(6), hrAfter = new JTextField(6);
        col.add(field("Heart rate before (bpm, optional)", hrBefore));
        col.add(field("Heart rate after (bpm, optional)", hrAfter));
        int ok = JOptionPane.showOptionDialog(this, col, "How do you feel now?", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new Object[]{"Save", "Skip"}, "Save");
        if (ok == 0) {
            e.hrBefore = bpm(hrBefore.getText());
            e.hrAfter = bpm(hrAfter.getText());
            log.replaceLast(e);
        }
    }

    private static JPanel field(String label, JTextField f) {
        JPanel p = new JPanel(new BorderLayout(Theme.px(8), 0));
        p.add(Theme.label(label, 13, Theme.TEXT), BorderLayout.CENTER);
        p.add(f, BorderLayout.EAST);
        p.setAlignmentX(0f);
        p.setBorder(BorderFactory.createEmptyBorder(Theme.px(4), 0, Theme.px(4), 0));
        return p;
    }

    /** A plausible bpm, or 0 for empty or nonsense. */
    static int bpm(String s) {
        try {
            int v = Integer.parseInt(s.trim());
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
        reset.setEnabled(sessionActive());
    }
}
