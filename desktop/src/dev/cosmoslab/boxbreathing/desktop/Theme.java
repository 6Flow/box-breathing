package dev.cosmoslab.boxbreathing.desktop;

import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;

/** The phone app's dark teal look, for Swing: colours, a scaled base font, and the pill buttons. */
final class Theme {
    static final Color BG = new Color(0x0E1A22), SURFACE = new Color(0x1A2B36);
    static final Color ACCENT = new Color(0x6FD3C1), TEXT = new Color(0xE8F1F2), MUTED = new Color(0x8AA1AA);
    static final Color TRACK = new Color(255, 255, 255, 0x33), FAINT = new Color(255, 255, 255, 0x40);

    /** Desktop scale: 1.0 at 96 dpi, more on a high-density screen (Java already scales on Windows). */
    static final float SCALE = scale();

    private Theme() {
    }

    private static float scale() {
        try {
            String s = System.getenv("GDK_SCALE");
            if (s != null) return Math.max(1f, Float.parseFloat(s));
        } catch (NumberFormatException ignored) {
            // fall through
        }
        if (System.getProperty("os.name", "").toLowerCase().contains("win")) return 1f;
        try {
            return Math.max(1f, Toolkit.getDefaultToolkit().getScreenResolution() / 96f);
        } catch (java.awt.HeadlessException e) {
            return 1f;
        }
    }

    static int px(float v) {
        return Math.round(v * SCALE);
    }

    static Font font(float size, int style) {
        return new Font(Font.SANS_SERIF, style, px(size));
    }

    /** Dark option panes, file choosers and spinners, so dialogs match the window. */
    static void install() {
        Object[][] colours = {
                {"Panel.background", BG}, {"OptionPane.background", BG}, {"OptionPane.messageForeground", TEXT},
                {"Label.foreground", TEXT}, {"CheckBox.background", BG}, {"CheckBox.foreground", TEXT},
                {"RadioButton.background", BG}, {"RadioButton.foreground", TEXT},
                {"TextField.background", SURFACE}, {"TextField.foreground", TEXT}, {"TextField.caretForeground", TEXT},
                {"FormattedTextField.background", SURFACE}, {"FormattedTextField.foreground", TEXT},
                {"FormattedTextField.caretForeground", TEXT}, {"Spinner.background", SURFACE},
                {"Slider.background", BG}, {"Slider.foreground", ACCENT}, {"ScrollPane.background", BG},
                {"Viewport.background", BG}, {"TextArea.background", BG}, {"TextArea.foreground", TEXT},
                {"Button.background", SURFACE}, {"Button.foreground", TEXT}, {"ComboBox.background", SURFACE},
                {"ComboBox.foreground", TEXT}, {"Table.background", BG}, {"Table.foreground", TEXT},
                {"TableHeader.background", SURFACE}, {"TableHeader.foreground", TEXT},
        };
        for (Object[] c : colours) UIManager.put(c[0], c[1]);
        Font base = font(14, Font.PLAIN);
        for (String k : new String[]{"Label.font", "Button.font", "CheckBox.font", "RadioButton.font", "TextField.font",
                "FormattedTextField.font", "Spinner.font", "OptionPane.messageFont", "OptionPane.buttonFont",
                "TextArea.font", "ComboBox.font", "Table.font", "TableHeader.font", "List.font", "ToolTip.font"})
            UIManager.put(k, base);
    }

    static JLabel label(String s, float size, Color c) {
        JLabel l = new JLabel(s);
        l.setFont(font(size, Font.PLAIN));
        l.setForeground(c);
        return l;
    }

    /** A rounded pill button; primary is filled with the accent. */
    static JButton pill(String text, boolean primary) {
        JButton b = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill = primary ? ACCENT : SURFACE;
                if (getModel().isPressed()) fill = fill.darker();
                else if (getModel().isRollover()) fill = fill.brighter();
                g2.setColor(isEnabled() ? fill : SURFACE.darker());
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                if (isFocusOwner()) {
                    g2.setColor(primary ? TEXT : ACCENT);
                    g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, getHeight() - 2, getHeight() - 2);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        flat(b);
        b.setForeground(primary ? BG : TEXT);
        b.setFont(font(16, Font.BOLD));
        return b;
    }

    /** A plain text button for the top bar and dialogs. */
    static JButton link(String text, float size) {
        JButton b = new JButton(text);
        flat(b);
        b.setForeground(MUTED);
        b.setFont(font(size, Font.PLAIN));
        b.setBorder(BorderFactory.createEmptyBorder(px(6), px(10), px(6), px(10)));
        return b;
    }

    static void flat(AbstractButton b) {
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setOpaque(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    static void dark(Component c) {
        c.setBackground(BG);
        c.setForeground(TEXT);
        if (c instanceof JComponent j) j.setOpaque(true);
    }
}
