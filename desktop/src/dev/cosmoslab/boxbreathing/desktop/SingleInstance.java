package dev.cosmoslab.boxbreathing.desktop;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * One app at a time: the first one listens on a local-only port (written to the data folder); a second
 * start (from the menu while it sits in the tray, say) asks it to show its window and exits.
 */
final class SingleInstance {
    private static final File PORT = new File(SessionLog.dataDir(), "instance.port");

    private SingleInstance() {
    }

    /** True if another copy is running and has been asked to show itself. */
    static boolean handOver() {
        try {
            int port = Integer.parseInt(Files.readString(PORT.toPath(), StandardCharsets.UTF_8).trim());
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 500);
                OutputStream out = s.getOutputStream();
                out.write("show\n".getBytes(StandardCharsets.UTF_8));
                out.flush();
                return true;
            }
        } catch (IOException | NumberFormatException e) {
            return false; // nobody listening: we are the first
        }
    }

    static void listen(Runnable onShow) {
        try {
            ServerSocket server = new ServerSocket(0, 4, InetAddress.getLoopbackAddress());
            PORT.getParentFile().mkdirs();
            Files.writeString(PORT.toPath(), String.valueOf(server.getLocalPort()), StandardCharsets.UTF_8);
            Thread t = new Thread(() -> {
                while (!server.isClosed()) {
                    try (Socket s = server.accept(); InputStream in = s.getInputStream()) {
                        byte[] b = in.readNBytes(5);
                        if (new String(b, StandardCharsets.UTF_8).equals("show\n")) onShow.run();
                    } catch (IOException ignored) {
                        // a stray connection; keep listening
                    }
                }
            }, "single-instance");
            t.setDaemon(true);
            t.start();
        } catch (IOException ignored) {
            // no local port: running twice is the worst that happens
        }
    }
}
