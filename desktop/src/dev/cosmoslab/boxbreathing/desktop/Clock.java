package dev.cosmoslab.boxbreathing.desktop;

/**
 * The session clock, the same as the phone app's: anchored at t0, every phase a whole number of
 * seconds, so each tick lands on a whole-second boundary from t0 and the schedule never drifts.
 * Pausing shifts t0 forward by the time spent paused. Pure arithmetic, tested without a window.
 */
final class Clock {
    static final class Snap {
        boolean leadIn, done;
        int leadSec, round, phase;
        long phaseElapsed, elapsed;
    }

    final int[] secs;
    final long[] durMs = new long[4];
    final long cycleMs;
    final int rounds; // 0 = until stopped

    Clock(int[] secs, int minutes) {
        this.secs = secs.clone();
        long c = 0;
        for (int i = 0; i < 4; i++) {
            durMs[i] = secs[i] * 1000L;
            c += durMs[i];
        }
        cycleMs = Math.max(1000, c);
        rounds = minutes == 0 ? 0 : (int) Math.ceil(minutes * 60000.0 / cycleMs);
    }

    /** Where the session is [elapsed] ms after t0 (negative: still in the get-ready countdown). */
    Snap at(long e) {
        Snap s = new Snap();
        if (e < 0) {
            s.leadIn = true;
            s.leadSec = (int) ((-e + 999) / 1000);
            return s;
        }
        s.elapsed = e;
        long n = e / cycleMs;
        if (rounds > 0 && n >= rounds) {
            s.done = true;
            return s;
        }
        long off = e % cycleMs;
        int p = 0;
        while (p < 3 && off >= durMs[p]) off -= durMs[p++]; // zero-length holds fall straight through
        s.round = (int) n + 1;
        s.phase = p;
        s.phaseElapsed = off;
        return s;
    }

    /** A key that changes exactly once per announced second, so each second sounds once. */
    static long key(Snap s) {
        return s.leadIn ? -s.leadSec : ((long) s.round * 4 + s.phase) * 1000 + s.phaseElapsed / 1000;
    }

    /** The next whole second after [e] ms from t0, plus a few ms so that second is the one computed. */
    static long nextBeat(long e) {
        return (Math.floorDiv(e, 1000) + 1) * 1000 + 5;
    }

    long total() {
        return rounds * cycleMs;
    }

    static String clock(long ms) {
        long s = ms / 1000;
        return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }
}
