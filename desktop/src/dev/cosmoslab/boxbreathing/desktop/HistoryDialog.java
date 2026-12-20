package dev.cosmoslab.boxbreathing.desktop;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.DateFormat;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The session log: streak and totals, the last 14 days as bars, then every session, newest first. */
final class HistoryDialog extends JDialog {
    private static final int DAYS = 14, LIST_MAX = 200;
    private final SessionLog log;
    private final JPanel col = new JPanel();

    HistoryDialog(JFrame owner, SessionLog log) {
        super(owner, "Session log", true);
        this.log = log;
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setBorder(BorderFactory.createEmptyBorder(Theme.px(8), Theme.px(20), Theme.px(24), Theme.px(20)));
        Theme.dark(col);
        JScrollPane scroll = new JScrollPane(col);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(Theme.px(24));
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        setContentPane(scroll);
        build();
        setSize(Theme.px(480), Theme.px(720));
        setLocationRelativeTo(owner);
    }

    private void build() {
        col.removeAll();
        List<SessionLog.Entry> all = log.all();
        if (all.isEmpty()) {
            add(Theme.label("<html>No sessions yet. Sessions of 30 seconds or more are saved here "
                    + "automatically, on this computer only.</html>", 15, Theme.MUTED));
            revalidate();
            repaint();
            return;
        }
        float[] days = SessionLog.minutesPerDay(all, DAYS);
        float week = 0;
        for (int i = DAYS - 7; i < DAYS; i++) week += days[i];
        int streak = SessionLog.streak(all);
        JPanel tiles = new JPanel(new GridLayout(1, 3, Theme.px(8), 0));
        tiles.setOpaque(false);
        tiles.add(tile(String.valueOf(streak), streak == 1 ? "day streak" : "days streak"));
        tiles.add(tile(String.valueOf(Math.round(week)), "min last 7 days"));
        tiles.add(tile(String.valueOf(all.size()), all.size() == 1 ? "session" : "sessions"));
        tiles.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(84)));
        tiles.setBorder(BorderFactory.createEmptyBorder(Theme.px(12), 0, 0, 0));
        add(tiles);

        heading("Last 14 days · minutes");
        DaysChart chart = new DaysChart(days);
        chart.setPreferredSize(new Dimension(Theme.px(400), Theme.px(140)));
        chart.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(140)));
        chart.getAccessibleContext().setAccessibleName(String.format(Locale.US,
                "%d minutes today, %d in the last 7 days", Math.round(days[DAYS - 1]), Math.round(week)));
        add(chart);

        int rated = 0, change = 0;
        for (SessionLog.Entry e : all)
            if (e.feelBefore > 0 && e.feelAfter > 0) {
                rated++;
                change += e.feelAfter - e.feelBefore;
            }
        if (rated > 0) {
            JLabel feel = Theme.label(String.format(Locale.US, "Feeling: %+.1f on average across %d rated session%s (1 tense … 5 calm)",
                    (float) change / rated, rated, rated == 1 ? "" : "s"), 13, Theme.MUTED);
            feel.setBorder(BorderFactory.createEmptyBorder(Theme.px(12), 0, 0, 0));
            add(feel);
        }

        JPanel tools = new JPanel(new GridLayout(1, 2, Theme.px(8), 0));
        tools.setOpaque(false);
        JButton export = Theme.pill("Export CSV", true);
        export.addActionListener(e -> export(all));
        JButton clear = Theme.pill("Clear log", false);
        clear.addActionListener(e -> {
            int ok = JOptionPane.showConfirmDialog(this, "This deletes every saved session from this computer. "
                    + "Export first if you want a copy.", "Clear the whole log?", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok == JOptionPane.OK_OPTION) {
                log.clear();
                build();
            }
        });
        tools.add(export);
        tools.add(clear);
        tools.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(60)));
        tools.setBorder(BorderFactory.createEmptyBorder(Theme.px(16), 0, 0, 0));
        add(tools);

        heading("Sessions");
        DateFormat date = DateFormat.getDateInstance(DateFormat.MEDIUM), time = DateFormat.getTimeInstance(DateFormat.SHORT);
        List<SessionLog.Entry> newest = new java.util.ArrayList<>(all);
        newest.sort((x, y) -> Long.compare(y.start, x.start));
        for (int i = 0; i < newest.size() && i < LIST_MAX; i++) add(row(newest.get(i), date, time));
        revalidate();
        repaint();
    }

    private JComponent row(SessionLog.Entry e, DateFormat date, DateFormat time) {
        JPanel r = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.SURFACE);
                g2.fill(new RoundRectangle2D.Float(0, Theme.px(4), getWidth(), getHeight() - Theme.px(4), Theme.px(24), Theme.px(24)));
                g2.dispose();
            }
        };
        r.setOpaque(false);
        r.setLayout(new BoxLayout(r, BoxLayout.Y_AXIS));
        r.setBorder(BorderFactory.createEmptyBorder(Theme.px(14), Theme.px(14), Theme.px(10), Theme.px(14)));
        Date d = new Date(e.start);
        r.add(Theme.label(date.format(d) + " · " + time.format(d), 15, Theme.TEXT));
        r.add(Theme.label(String.format(Locale.US, "%d:%02d · %s · %d round%s%s", e.activeSec / 60, e.activeSec % 60,
                Prefs.pattern(e.pattern), e.rounds, e.rounds == 1 ? "" : "s", e.completed ? "" : " · stopped early"), 13, Theme.MUTED));
        StringBuilder extra = new StringBuilder();
        if (e.feelBefore > 0 || e.feelAfter > 0)
            extra.append("Feel ").append(e.feelBefore > 0 ? e.feelBefore : "–").append(" → ").append(e.feelAfter > 0 ? e.feelAfter : "–");
        if (e.hrBefore > 0 || e.hrAfter > 0) {
            if (extra.length() > 0) extra.append(" · ");
            extra.append("HR ").append(e.hrBefore > 0 ? e.hrBefore : "–").append(" → ").append(e.hrAfter > 0 ? e.hrAfter : "–").append(" bpm");
        }
        if (extra.length() > 0) r.add(Theme.label(extra.toString(), 13, Theme.ACCENT));
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, r.getPreferredSize().height));
        return r;
    }

    private void export(List<SessionLog.Entry> all) {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File(System.getProperty("user.home"), "box-breathing-log.csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            Files.writeString(chooser.getSelectedFile().toPath(), SessionLog.csv(all), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Couldn't save the file: " + ex.getMessage(), "Export", JOptionPane.ERROR_MESSAGE);
        }
    }

    private JPanel tile(String value, String label) {
        JPanel t = new JPanel(new GridLayout(2, 1)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.SURFACE);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), Theme.px(24), Theme.px(24)));
                g2.dispose();
            }
        };
        t.setOpaque(false);
        t.setBorder(BorderFactory.createEmptyBorder(Theme.px(8), Theme.px(6), Theme.px(8), Theme.px(6)));
        JLabel v = Theme.label(value, 24, Theme.TEXT);
        v.setHorizontalAlignment(JLabel.CENTER);
        JLabel l = Theme.label(label, 12, Theme.MUTED);
        l.setHorizontalAlignment(JLabel.CENTER);
        t.add(v);
        t.add(l);
        t.getAccessibleContext().setAccessibleName(value + " " + label);
        return t;
    }

    private void heading(String s) {
        JLabel h = Theme.label(s.toUpperCase(Locale.ROOT), 12, Theme.ACCENT);
        h.setFont(Theme.font(12, Font.BOLD));
        h.setBorder(BorderFactory.createEmptyBorder(Theme.px(20), 0, Theme.px(10), 0));
        add(h);
    }

    private void add(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        col.add(c);
    }

    /**
     * Minutes per day as rounded bars, today last and highlighted, with weekday initials underneath.
     * A JPanel (not a bare JComponent) so it has an accessible context to describe it.
     */
    static final class DaysChart extends JPanel {
        private final float[] minutes;

        DaysChart(float[] minutes) {
            this.minutes = minutes;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            float w = getWidth(), h = getHeight(), labelH = Theme.px(18), top = Theme.px(4);
            int n = minutes.length;
            float slot = w / n, bw = slot * 0.6f, max = 1;
            for (float m : minutes) max = Math.max(max, m);
            g.setFont(Theme.font(11, Font.PLAIN));
            LocalDate day = LocalDate.now().minusDays(n - 1);
            for (int i = 0; i < n; i++, day = day.plusDays(1)) {
                float x = i * slot + (slot - bw) / 2;
                float full = h - labelH - top;
                float bh = minutes[i] <= 0 ? Theme.px(2) : Math.max(Theme.px(3), full * minutes[i] / max);
                g.setColor(minutes[i] <= 0 ? Theme.TRACK : i == n - 1 ? Theme.ACCENT : new Color(0x6F, 0xD3, 0xC1, 0xAA));
                g.fill(new RoundRectangle2D.Float(x, h - labelH - bh, bw, bh, Theme.px(6), Theme.px(6)));
                DayOfWeek dow = day.getDayOfWeek();
                String s = dow.getDisplayName(TextStyle.NARROW, Locale.getDefault());
                g.setColor(Theme.MUTED);
                g.drawString(s, x + bw / 2 - g.getFontMetrics().stringWidth(s) / 2f, h - Theme.px(4));
            }
            g.dispose();
        }
    }
}
