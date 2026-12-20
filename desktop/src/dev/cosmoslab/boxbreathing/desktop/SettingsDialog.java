package dev.cosmoslab.boxbreathing.desktop;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.function.IntConsumer;

/** Every setting on one scrolling page, saved as it changes, the same as the phone app's settings. */
final class SettingsDialog extends JDialog {
    // Second row: gentler or exhale-led patterns. A longer out-breath than in-breath is the calming one.
    private static final int[][] PRESETS = {
            {4, 4, 4, 4}, {6, 6, 6, 6}, {4, 7, 8, 0}, {5, 0, 5, 0},
            {3, 3, 3, 3}, {4, 4, 4, 0}, {4, 0, 6, 0}, {4, 0, 8, 0}};
    private static final String[] PRESET_NAMES = {
            "Box", "Long box", "4-7-8", "Coherent",
            "Gentle", "Triangle", "Calm", "Unwind"};
    private static final String[] PHASE_LABELS = {"Breathe in", "Hold (full)", "Breathe out", "Hold (empty)"};

    private final Prefs prefs;
    private final JSpinner[] phase = new JSpinner[4];
    private final JPanel col = new JPanel();

    SettingsDialog(JFrame owner, Prefs prefs) {
        super(owner, "Settings", true);
        this.prefs = prefs;
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setBorder(BorderFactory.createEmptyBorder(Theme.px(8), Theme.px(20), Theme.px(24), Theme.px(20)));
        Theme.dark(col);
        build();
        JScrollPane scroll = new JScrollPane(col);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(Theme.px(24));
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        JPanel root = new JPanel(new BorderLayout());
        root.add(scroll, BorderLayout.CENTER);
        JButton done = Theme.pill("Done", true);
        done.setPreferredSize(new Dimension(Theme.px(140), Theme.px(44)));
        done.addActionListener(e -> dispose());
        JPanel bottom = new JPanel();
        bottom.setBorder(BorderFactory.createEmptyBorder(Theme.px(8), 0, Theme.px(12), 0));
        bottom.add(done);
        root.add(bottom, BorderLayout.SOUTH);
        setContentPane(root);
        setSize(Theme.px(480), Theme.px(720));
        setLocationRelativeTo(owner);
    }

    private void build() {
        heading("Pattern");
        JPanel presets = new JPanel(new GridLayout(2, 4, Theme.px(8), Theme.px(8)));
        presets.setOpaque(false);
        for (int i = 0; i < PRESETS.length; i++) {
            int[] p = PRESETS[i];
            JButton b = new JButton("<html><center>" + PRESET_NAMES[i] + "<br><small>" + Prefs.pattern(p).replace(" · ", "·") + "</small></center></html>");
            b.setFocusPainted(false);
            b.addActionListener(e -> {
                prefs.putPhases(p);
                for (int k = 0; k < 4; k++) phase[k].setValue(p[k]);
            });
            presets.add(b);
        }
        add(presets);
        for (int i = 0; i < 4; i++) {
            int k = i;
            phase[i] = spinner(PHASE_LABELS[i], prefs.get(Prefs.PHASE_KEYS[i]), i % 2 == 0 ? 1 : 0, 30, "s",
                    v -> prefs.put(Prefs.PHASE_KEYS[k], v));
        }

        heading("Session");
        spinner("Length (0 = until you stop)", prefs.get(Prefs.MINUTES), 0, 60, "min", v -> prefs.put(Prefs.MINUTES, v));
        spinner("Get-ready countdown", prefs.get(Prefs.LEAD), 0, 10, "s", v -> prefs.put(Prefs.LEAD, v));
        choice("Count", Prefs.COUNT, new String[]{"up", "down"}, new String[]{"1 → 4", "4 → 1"});

        heading("Sound");
        choice("Every second", Prefs.SECOND, new String[]{"tick", "beep", "none"}, new String[]{"Tick", "Beep", "Silent"});
        choice("Phase change", Prefs.CUE, new String[]{"chime", "none"}, new String[]{"Chime", "Accent only"});
        JSlider volume = new JSlider(0, 100, prefs.get(Prefs.VOLUME));
        volume.setOpaque(false);
        volume.addChangeListener(e -> {
            prefs.put(Prefs.VOLUME, volume.getValue());
            if (!volume.getValueIsAdjusting()) Main.sounds().play(Sounds.CHIME_IN, prefs.gain());
        });
        volume.getAccessibleContext().setAccessibleName("Volume");
        line("Volume", volume);

        heading("Tracking");
        check("Ask how I feel before and after", Prefs.ASK_FEEL, null);
        note("A 1 to 5 rating, plus optional heart rate, saved with each session in the log. "
                + "Sessions are kept on this computer only.");

        heading("Daily reminder");
        check("Remind me to breathe", Prefs.REMIND, on -> Reminder.reschedule());
        SpinnerNumberModel hm = new SpinnerNumberModel(prefs.get(Prefs.REMIND_HOUR), 0, 23, 1);
        SpinnerNumberModel mm = new SpinnerNumberModel(prefs.get(Prefs.REMIND_MINUTE), 0, 59, 1);
        JSpinner hour = new JSpinner(hm), minute = new JSpinner(mm);
        minute.setEditor(new JSpinner.NumberEditor(minute, "00"));
        hour.setEditor(new JSpinner.NumberEditor(hour, "00"));
        hour.addChangeListener(e -> {
            prefs.put(Prefs.REMIND_HOUR, (Integer) hour.getValue());
            Reminder.reschedule();
        });
        minute.addChangeListener(e -> {
            prefs.put(Prefs.REMIND_MINUTE, (Integer) minute.getValue());
            Reminder.reschedule();
        });
        JPanel time = new JPanel();
        time.setOpaque(false);
        time.add(hour);
        time.add(Theme.label(":", 16, Theme.TEXT));
        time.add(minute);
        line("Time", time);
        check("Skip if I've already breathed today", Prefs.REMIND_SKIP_DONE, null);
        check("Open at login, in the tray", Prefs.AUTOSTART, on -> {
            if (!Autostart.set(on)) {
                JOptionPane.showMessageDialog(this, "Couldn't change the login setting on this system.",
                        "Open at login", JOptionPane.WARNING_MESSAGE);
            }
        });
        note("The reminder comes from the tray while the app is open. With \"Open at login\" on, closing "
                + "the window keeps it in the tray, so the reminder arrives every day.");

        heading("Safety");
        JButton safety = Theme.link("Read the safety notice", 14);
        safety.setForeground(Theme.ACCENT);
        safety.addActionListener(e -> Main.showDisclaimer(this, false));
        add(safety);

        heading("About");
        note("Box Breathing by Cosmos Lab (MIT License). This desktop port and the session log are "
                + "6Flow's additions, built with Claude by Anthropic.");
    }

    // ---- rows ----

    private void heading(String s) {
        JLabel h = Theme.label(s.toUpperCase(), 12, Theme.ACCENT);
        h.setFont(Theme.font(12, Font.BOLD));
        h.setBorder(BorderFactory.createEmptyBorder(Theme.px(20), 0, Theme.px(8), 0));
        add(h);
    }

    private void add(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        col.add(c);
    }

    private void line(String title, JComponent control) {
        JPanel row = new JPanel(new BorderLayout(Theme.px(12), 0));
        row.setOpaque(false);
        row.add(Theme.label(title, 15, Theme.TEXT), BorderLayout.CENTER);
        row.add(control, BorderLayout.EAST);
        row.setBorder(BorderFactory.createEmptyBorder(Theme.px(6), 0, Theme.px(6), 0));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(48)));
        add(row);
    }

    private JSpinner spinner(String title, int value, int min, int max, String unit, IntConsumer save) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(Math.max(min, Math.min(max, value)), min, max, 1));
        s.addChangeListener(e -> save.accept((Integer) s.getValue()));
        s.getAccessibleContext().setAccessibleName(title);
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.add(s);
        p.add(Theme.label(unit, 13, Theme.MUTED));
        line(title, p);
        return s;
    }

    private void choice(String title, String key, String[] values, String[] labels) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        ButtonGroup g = new ButtonGroup();
        String current = prefs.str(key);
        for (int i = 0; i < values.length; i++) {
            String v = values[i];
            JRadioButton r = new JRadioButton(labels[i], v.equals(current));
            r.setOpaque(false);
            r.addActionListener(e -> prefs.put(key, v));
            g.add(r);
            p.add(r);
        }
        line(title, p);
    }

    private void check(String title, String key, IntConsumerBool then) {
        JCheckBox c = new JCheckBox(title, prefs.flag(key));
        c.setOpaque(false);
        c.setBorder(BorderFactory.createEmptyBorder(Theme.px(6), 0, Theme.px(6), 0));
        c.addActionListener(e -> {
            prefs.putFlag(key, c.isSelected());
            if (then != null) then.accept(c.isSelected());
        });
        add(c);
    }

    private void note(String s) {
        JTextArea t = new JTextArea(s);
        t.setLineWrap(true);
        t.setWrapStyleWord(true);
        t.setEditable(false);
        t.setFocusable(false);
        t.setOpaque(false);
        t.setForeground(Theme.MUTED);
        t.setFont(Theme.font(13, Font.PLAIN));
        t.setBorder(BorderFactory.createEmptyBorder(Theme.px(2), 0, Theme.px(4), 0));
        add(t);
        col.add(Box.createVerticalStrut(Theme.px(2)));
    }

    @FunctionalInterface
    interface IntConsumerBool {
        void accept(boolean on);
    }
}
