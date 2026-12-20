package dev.cosmoslab.boxbreathing.desktop;

import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.AWTException;
import java.awt.Component;
import java.awt.Frame;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Box Breathing+ for the desktop (Linux and Windows): the phone app's breathing box, sounds, presets
 * and session log, with a tray icon that brings the daily reminder. {@code --tray} starts it hidden
 * in the tray, as "Open at login" does.
 */
public final class Main {
    private static Sounds sounds;
    private static Prefs prefs;
    private static MainWindow window;
    private static TrayIcon tray;

    private Main() {
    }

    static Sounds sounds() {
        return sounds;
    }

    public static void main(String[] args) {
        boolean hidden = Arrays.asList(args).contains("--tray");
        System.setProperty("awt.useSystemAAFontSettings", "on");
        if (SingleInstance.handOver()) return; // already open: it shows its window instead
        SwingUtilities.invokeLater(() -> start(hidden));
    }

    private static void start(boolean hidden) {
        Theme.install();
        prefs = new Prefs();
        sounds = new Sounds();
        sounds.start();
        SessionLog log = new SessionLog(SessionLog.dataDir());
        List<Image> icons = icons();
        window = new MainWindow(prefs, sounds, log, icons);
        window.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        window.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }
        });
        tray(icons);
        SingleInstance.listen(Main::showWindow);
        Reminder.start(prefs, log, Main::remind);
        if (!hidden || tray == null) showWindow();
    }

    /** Closing the window keeps the app in the tray when a reminder or "Open at login" needs it; otherwise it quits. */
    private static void close() {
        boolean stay = tray != null && (prefs.flag(Prefs.REMIND) || prefs.flag(Prefs.AUTOSTART));
        if (stay && !window.sessionActive()) {
            window.setVisible(false);
        } else if (stay) {
            window.setState(Frame.ICONIFIED); // a session is running: keep it audible, just out of the way
        } else {
            quit();
        }
    }

    private static void quit() {
        window.stop(false);
        sounds.close();
        if (tray != null) SystemTray.getSystemTray().remove(tray);
        System.exit(0);
    }

    static void showWindow() {
        SwingUtilities.invokeLater(() -> {
            window.setVisible(true);
            window.setState(Frame.NORMAL);
            window.toFront();
            window.requestFocus();
            if (!prefs.disclaimerAccepted()) showDisclaimer(window, true);
        });
    }

    private static void remind() {
        sounds.play(Sounds.CHIME_IN, prefs.gain());
        if (tray != null) {
            tray.displayMessage("Time to breathe", "A few calm minutes of box breathing", TrayIcon.MessageType.INFO);
        } else {
            showWindow();
        }
    }

    static void showDisclaimer(Component parent, boolean firstRun) {
        JTextArea text = new JTextArea(Prefs.DISCLAIMER, 14, 36);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setEditable(false);
        JScrollPane scroll = new JScrollPane(text);
        scroll.setBorder(null);
        JOptionPane.showOptionDialog(parent, scroll, firstRun ? "Before you start" : "Safety", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new Object[]{"I understand"}, "I understand");
        if (firstRun) prefs.acceptDisclaimer();
    }

    private static void tray(List<Image> icons) {
        if (!SystemTray.isSupported() || icons.isEmpty()) return;
        PopupMenu menu = new PopupMenu();
        MenuItem open = new MenuItem("Open Box Breathing+");
        open.addActionListener(e -> showWindow());
        MenuItem startPause = new MenuItem("Start or pause");
        startPause.addActionListener(e -> SwingUtilities.invokeLater(() -> {
            showWindow();
            window.toggle();
        }));
        MenuItem exit = new MenuItem("Quit");
        exit.addActionListener(e -> SwingUtilities.invokeLater(Main::quit));
        menu.add(open);
        menu.add(startPause);
        menu.addSeparator();
        menu.add(exit);
        TrayIcon t = new TrayIcon(icons.get(0), "Box Breathing+", menu);
        t.setImageAutoSize(true);
        t.addActionListener(e -> showWindow()); // double-click, or clicking the reminder
        try {
            SystemTray.getSystemTray().add(t);
            tray = t;
        } catch (AWTException e) {
            tray = null;
        }
    }

    /** The app icon at several sizes, from the jar. */
    private static List<Image> icons() {
        List<Image> out = new ArrayList<>();
        for (int s : new int[]{32, 16, 48, 64, 128, 256}) {
            try (InputStream in = Main.class.getResourceAsStream("/icons/icon-" + s + ".png")) {
                if (in != null) out.add(ImageIO.read(in));
            } catch (IOException ignored) {
                // a missing size is fine
            }
        }
        return out;
    }
}
