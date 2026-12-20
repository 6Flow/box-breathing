package dev.cosmoslab.boxbreathing.desktop;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * "Open at login": starts the app hidden in the tray when you log in. On Linux an XDG autostart entry
 * (~/.config/autostart); on Windows the per-user Run key. Works for the installed app, whose launcher
 * path jpackage provides; not for a bare jar.
 */
final class Autostart {
    private static final String NAME = "box-breathing-plus";

    private Autostart() {
    }

    /** Turns it on or off; false if it couldn't be changed. */
    static boolean set(boolean on) {
        String app = System.getProperty("jpackage.app-path");
        if (on && (app == null || app.isEmpty())) return false;
        try {
            return windows() ? windows(on, app) : linux(on, app);
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static boolean linux(boolean on, String app) throws IOException {
        String config = System.getenv("XDG_CONFIG_HOME");
        File dir = new File(config != null && !config.isEmpty() ? new File(config) : new File(System.getProperty("user.home"), ".config"), "autostart");
        File entry = new File(dir, NAME + ".desktop");
        if (!on) return !entry.exists() || entry.delete();
        if (!dir.isDirectory() && !dir.mkdirs()) return false;
        String desktop = "[Desktop Entry]\nType=Application\nName=Box Breathing+\nComment=Daily breathing reminder\n"
                + "Exec=\"" + app.replace("\"", "\\\"") + "\" --tray\nTerminal=false\nX-GNOME-Autostart-enabled=true\n";
        Files.writeString(entry.toPath(), desktop, StandardCharsets.UTF_8);
        return true;
    }

    private static boolean windows(boolean on, String app) throws IOException, InterruptedException {
        String key = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
        ProcessBuilder pb = on
                ? new ProcessBuilder("reg", "add", key, "/v", "Box Breathing+", "/t", "REG_SZ", "/d", "\"" + app + "\" --tray", "/f")
                : new ProcessBuilder("reg", "delete", key, "/v", "Box Breathing+", "/f");
        Process p = pb.redirectErrorStream(true).start();
        if (!p.waitFor(10, TimeUnit.SECONDS)) {
            p.destroy();
            return false;
        }
        return p.exitValue() == 0 || !on; // deleting a value that isn't there is fine
    }
}
