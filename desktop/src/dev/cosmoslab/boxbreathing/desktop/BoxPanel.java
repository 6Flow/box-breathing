package dev.cosmoslab.boxbreathing.desktop;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * The box: a dot travels clockwise from the bottom-left corner, one side per phase (up = in, across
 * the top = hold, down = out, along the bottom = hold), leaving a trail for the current round. An
 * inner square swells on the in-breath and shrinks on the out-breath. Everything scales with the
 * window.
 */
final class BoxPanel extends JPanel {
    private int[] durations = {4, 4, 4, 4};
    private int phase = -1;     // -1 = not in a breathing phase (idle, lead-in, done)
    private float fraction;     // 0..1 through the current phase
    private String title = "Ready", big = "";

    BoxPanel() {
        setBackground(Theme.BG);
        getAccessibleContext().setAccessibleName("Breathing box");
    }

    void setDurations(int[] d) {
        durations = d.clone();
        repaint();
    }

    void show(int phase, float fraction, String title, String big) {
        if (!title.equals(this.title) || !big.equals(this.big)) getAccessibleContext().setAccessibleDescription(title + " " + big);
        this.phase = phase;
        this.fraction = fraction;
        this.title = title;
        this.big = big;
        repaint();
    }

    void rest(String title, String big) {
        show(-1, 0, title, big);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        float w = getWidth(), h = getHeight();
        float u = Math.min(w, h) / 400f; // one "dp" at a 400 px box area
        float size = Math.min(w, h) - 2 * 40 * u;
        float l = (w - size) / 2, t = (h - size) / 2, r = l + size, b = t + size;
        float cx = w / 2, cy = h / 2;
        float[][] corner = {{l, b}, {l, t}, {r, t}, {r, b}};

        // inner square: the breath itself
        float lo = 0.30f, hi = 0.86f, e = ease(fraction);
        float scale = switch (phase) {
            case 0 -> lo + (hi - lo) * e;
            case 1 -> hi;
            case 2 -> hi - (hi - lo) * e;
            default -> lo;
        };
        float half = size * scale / 2;
        g.setColor(new Color(0x6F, 0xD3, 0xC1, 36));
        g.fill(new RoundRectangle2D.Float(cx - half, cy - half, 2 * half, 2 * half, 36 * u, 36 * u));

        g.setStroke(new BasicStroke(6 * u, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(Theme.TRACK);
        g.draw(new java.awt.geom.Rectangle2D.Float(l, t, size, size));

        float px = l, py = b;
        if (phase >= 0) {
            Path2D.Float path = new Path2D.Float();
            path.moveTo(l, b);
            for (int i = 0; i < phase; i++) path.lineTo(corner[(i + 1) % 4][0], corner[(i + 1) % 4][1]);
            float[] from = corner[phase], to = corner[(phase + 1) % 4];
            px = from[0] + (to[0] - from[0]) * fraction;
            py = from[1] + (to[1] - from[1]) * fraction;
            path.lineTo(px, py);
            g.setColor(Theme.ACCENT);
            g.draw(path);
        }
        g.setColor(new Color(0x6F, 0xD3, 0xC1, 80));
        g.fill(new Ellipse2D.Float(px - 16 * u, py - 16 * u, 32 * u, 32 * u));
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(px - 8 * u, py - 8 * u, 16 * u, 16 * u));

        // side labels, rotated to run along their side
        Font side = new Font(Font.SANS_SERIF, Font.BOLD, Math.max(9, Math.round(13 * u)));
        g.setFont(side);
        FontMetrics fm = g.getFontMetrics();
        float gap = 18 * u;
        float[][] at = {{l - gap, cy, -90}, {cx, t - gap, 0}, {r + gap, cy, 90}, {cx, b + gap, 0}};
        for (int i = 0; i < 4; i++) {
            g.setColor(i == phase ? Theme.ACCENT : durations[i] == 0 ? Theme.FAINT : Theme.MUTED);
            String s = Prefs.SIDE_LABELS[i] + "  " + durations[i];
            AffineTransform keep = g.getTransform();
            g.rotate(Math.toRadians(at[i][2]), at[i][0], at[i][1]);
            g.drawString(s, at[i][0] - fm.stringWidth(s) / 2f, at[i][1] + fm.getAscent() / 2f - fm.getDescent() / 2f);
            g.setTransform(keep);
        }

        g.setColor(Theme.TEXT);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(12, Math.round(24 * u))));
        centre(g, title, cx, cy - 44 * u);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(28, Math.round(88 * u))));
        centre(g, big, cx, cy + 52 * u);
        g.dispose();
    }

    private static void centre(Graphics2D g, String s, float x, float baseline) {
        g.drawString(s, x - g.getFontMetrics().stringWidth(s) / 2f, baseline);
    }

    private static float ease(float f) {
        return (float) (1 - Math.cos(Math.PI * f)) / 2;
    }
}
