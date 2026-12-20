package dev.cosmoslab.boxbreathing.desktop;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

/**
 * The phone app's sounds, synthesised the same way, played through one small mixer: a single audio
 * line that a background thread keeps fed, so a tick and a chime can overlap and every sound starts
 * with the same short, steady delay. With no audio device the app still runs, silently.
 */
final class Sounds {
    static final int TICK = 0, TICK_ACCENT = 1, BEEP = 2, BEEP_ACCENT = 3;
    static final int CHIME_IN = 4, CHIME_HOLD = 5, CHIME_OUT = 6, GONG = 7;
    static final int RATE = 44100;
    private static final int BLOCK = 512;          // ~12 ms per block
    private static final int MAX_VOICES = 8;

    final float[][] takes = new float[8][];
    private final float[][] voice = new float[MAX_VOICES][];
    private final int[] pos = new int[MAX_VOICES];
    private final float[] gain = new float[MAX_VOICES];
    private SourceDataLine line;
    private volatile boolean running;

    Sounds() {
        takes[TICK] = click(1100);
        takes[TICK_ACCENT] = click(1650);
        takes[BEEP] = beep(660);
        takes[BEEP_ACCENT] = beep(990);
        takes[CHIME_IN] = bell(784, 1.4);   // G5: rising on the in-breath
        takes[CHIME_HOLD] = bell(659, 1.4); // E5
        takes[CHIME_OUT] = bell(523, 1.4);  // C5: falling on the out-breath
        takes[GONG] = bell(392, 3.5);
    }

    /** Opens the audio line and starts the mixer thread. False if there is no audio device. */
    boolean start() {
        try {
            AudioFormat f = new AudioFormat(RATE, 16, 1, true, false);
            line = AudioSystem.getSourceDataLine(f);
            line.open(f, BLOCK * 2 * 4);
            line.start();
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            line = null;
            return false;
        }
        running = true;
        Thread t = new Thread(this::mixLoop, "sounds");
        t.setDaemon(true);
        t.setPriority(Thread.MAX_PRIORITY);
        t.start();
        return true;
    }

    void play(int sound, float g) {
        if (g <= 0 || line == null) return;
        synchronized (voice) {
            int slot = -1;
            for (int v = 0; v < MAX_VOICES; v++) if (voice[v] == null) { slot = v; break; }
            if (slot < 0) { // all busy: replace the one nearest its end
                int best = 0;
                for (int v = 1; v < MAX_VOICES; v++)
                    if (voice[v].length - pos[v] < voice[best].length - pos[best]) best = v;
                slot = best;
            }
            voice[slot] = takes[sound];
            pos[slot] = 0;
            gain[slot] = g;
        }
    }

    void close() {
        running = false;
        if (line != null) line.close();
    }

    private void mixLoop() {
        float[] mix = new float[BLOCK];
        byte[] out = new byte[BLOCK * 2];
        while (running) {
            java.util.Arrays.fill(mix, 0f);
            synchronized (voice) {
                for (int v = 0; v < MAX_VOICES; v++) {
                    float[] s = voice[v];
                    if (s == null) continue;
                    int p = pos[v];
                    int n = Math.min(BLOCK, s.length - p);
                    for (int i = 0; i < n; i++) mix[i] += s[p + i] * gain[v];
                    pos[v] = p + n;
                    if (pos[v] >= s.length) voice[v] = null;
                }
            }
            for (int i = 0; i < BLOCK; i++) {
                float x = Math.max(-1f, Math.min(1f, mix[i]));
                int v = Math.round(x * Short.MAX_VALUE);
                out[2 * i] = (byte) v;
                out[2 * i + 1] = (byte) (v >> 8);
            }
            line.write(out, 0, out.length); // blocks until the device takes it: this paces the loop
        }
    }

    /** A short woodblock-ish click: two inharmonic partials with a ~12 ms decay. */
    static float[] click(double f) {
        int n = (int) (RATE * 0.08);
        float[] s = new float[n];
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            double env = Math.min(1, t / 0.001) * Math.exp(-t / 0.012);
            double v = 0.7 * Math.sin(2 * Math.PI * f * t) + 0.3 * Math.sin(2 * Math.PI * f * 2.31 * t);
            s[i] = (float) (v * env * 0.9);
        }
        return s;
    }

    /** A soft sine beep with smooth edges so it doesn't pop. */
    static float[] beep(double f) {
        double len = 0.11;
        int n = (int) (RATE * len);
        float[] s = new float[n];
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            double env = Math.min(1, t / 0.01) * Math.min(1, (len - t) / 0.04);
            s[i] = (float) (Math.sin(2 * Math.PI * f * t) * env * 0.6);
        }
        return s;
    }

    /** A bell: bell-like partial ratios, each decaying faster the higher it is. */
    static float[] bell(double f, double len) {
        double[] ratio = {1, 2, 2.76, 5.4};
        double[] amp = {1, 0.45, 0.3, 0.12};
        double[] decay = {len * 0.4, len * 0.25, len * 0.15, len * 0.07};
        int n = (int) (RATE * len);
        float[] s = new float[n];
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            double v = 0;
            for (int k = 0; k < ratio.length; k++)
                v += amp[k] * Math.exp(-t / decay[k]) * Math.sin(2 * Math.PI * f * ratio[k] * t);
            double edge = Math.min(1, t / 0.003) * Math.min(1, (len - t) / 0.05);
            s[i] = (float) (v / 1.87 * edge * 0.8);
        }
        return s;
    }
}
