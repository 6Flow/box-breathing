package dev.cosmoslab.boxbreathing.desktop;

import java.io.File;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * The desktop app's checks, without a test framework (the build needs nothing but a JDK): run the
 * session clock through many sessions with jitter, stalls and pauses; the log and its summaries; the
 * reminder's timing; the sounds. Exits non-zero on any failure.
 */
public final class Checks {
    private static int failed, passed;

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL " + what);
        }
    }

    public static void main(String[] a) throws Exception {
        clockNeverDriftsOrSkips();
        zeroHoldsFallThrough();
        sessionLog();
        reminder();
        sounds();
        System.out.println(passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** Every second of every session is sounded once, on time, through jitter, stalls and pauses. */
    private static void clockNeverDriftsOrSkips() {
        int[][] pats = {{4, 4, 4, 4}, {6, 6, 6, 6}, {4, 7, 8, 0}, {5, 0, 5, 0}, {1, 0, 1, 0}, {3, 3, 3, 3}, {4, 0, 8, 0}, {30, 30, 30, 30}};
        Random rnd = new Random(7);
        int runs = 0, bad = 0;
        for (int[] p : pats)
            for (int minutes : new int[]{1, 5, 17})
                for (int lead : new int[]{0, 3, 10})
                    for (boolean pauses : new boolean[]{false, true}) {
                        runs++;
                        if (!session(p, minutes, lead, pauses, rnd)) bad++;
                    }
        check(bad == 0, "clock: " + bad + " of " + runs + " sessions went wrong");
    }

    private static boolean session(int[] p, int minutes, int lead, boolean pauses, Random rnd) {
        Clock c = new Clock(p, minutes);
        long now = 1_000_000, t0 = now + lead * 1000L, next = now, last = Long.MIN_VALUE;
        List<String> got = new ArrayList<>();
        while (true) {
            long jitter = rnd.nextInt(100) < 98 ? rnd.nextInt(25) : 200 + rnd.nextInt(600);
            now = Math.max(now, next) + jitter;
            if (pauses && rnd.nextInt(40) == 0) {
                long d = 300 + rnd.nextInt(5000);
                now += d;
                t0 += d;
                next = now;
                continue;
            }
            Clock.Snap s = c.at(now - t0);
            if (s.done) {
                if (now - t0 - c.total() > 1000) return false; // the end came late
                break;
            }
            long key = Clock.key(s);
            if (key != last) {
                last = key;
                got.add(s.leadIn ? "lead" + s.leadSec : "r" + s.round + "p" + s.phase + "s" + s.phaseElapsed / 1000);
            }
            next = t0 + Clock.nextBeat(now - t0);
        }
        List<String> want = new ArrayList<>();
        for (int i = lead; i >= 1; i--) want.add("lead" + i);
        for (int r = 1; r <= c.rounds; r++) for (int ph = 0; ph < 4; ph++) for (int k = 0; k < p[ph]; k++) want.add("r" + r + "p" + ph + "s" + k);
        return want.equals(got);
    }

    private static void zeroHoldsFallThrough() {
        Clock c = new Clock(new int[]{5, 0, 5, 0}, 1);
        check(c.at(5_000).phase == 2, "a zero hold after the in-breath is skipped");
        check(c.at(9_999).phase == 2 && c.at(10_000).round == 2 && c.at(10_000).phase == 0, "a zero hold after the out-breath is skipped");
        check(new Clock(new int[]{4, 4, 4, 4}, 5).rounds == 19, "5 minutes of 16 s rounds is 19 rounds");
        check(new Clock(new int[]{4, 4, 4, 4}, 0).rounds == 0 && !new Clock(new int[]{4, 4, 4, 4}, 0).at(10_000_000).done, "open-ended never ends");
        check(Clock.clock(125_000).equals("2:05"), "clock format");
    }

    private static void sessionLog() throws Exception {
        File dir = Files.createTempDirectory("bbp").toFile();
        SessionLog log = new SessionLog(dir);
        long now = System.currentTimeMillis(), d = 86_400_000L;
        for (long ago : new long[]{5, 3, 2, 1, 0}) {
            SessionLog.Entry e = new SessionLog.Entry();
            e.start = now - ago * d;
            e.activeSec = 300;
            e.rounds = 18;
            e.pattern = new int[]{4, 4, 4, 4};
            e.completed = true;
            e.feelBefore = 2;
            log.add(e);
        }
        List<SessionLog.Entry> l = log.all();
        SessionLog.Entry last = l.get(l.size() - 1);
        last.feelAfter = 5;
        last.hrAfter = 62;
        log.replaceLast(last);
        l = log.all();
        check(l.size() == 5, "log keeps every session");
        check(l.get(4).feelAfter == 5 && l.get(4).hrAfter == 62, "after-session ratings are saved over the last entry");
        check(SessionLog.streak(l) == 4, "streak counts today back to the gap");
        check(SessionLog.streak(l.subList(0, 4)) == 3, "streak survives until today's session");
        check(SessionLog.breathedToday(l) && !SessionLog.breathedToday(l.subList(0, 4)), "breathed today");
        float[] m = SessionLog.minutesPerDay(l, 7);
        check(m[6] == 5f && m[5] == 5f && m[4] == 5f && m[1] == 5f && m[0] == 0f, "minutes per day: " + Arrays.toString(m));
        String csv = SessionLog.csv(l);
        check(csv.startsWith("date,time,minutes") && csv.trim().split("\n").length == 6 && csv.contains(",yes,2,5,,62"), "CSV export");
        check(SessionLog.Entry.parse("garbage") == null && SessionLog.Entry.parse("1\t2") == null, "bad lines are skipped");
        log.clear();
        check(log.all().isEmpty(), "clear empties the log");
        check(MainWindow.bpm(" 64 ") == 64 && MainWindow.bpm("7") == 0 && MainWindow.bpm("x") == 0, "heart rate input");
    }

    private static void reminder() {
        LocalDateTime morning = LocalDateTime.of(2026, 6, 10, 7, 0);
        check(Reminder.millisUntil(7, 30, morning) == 30 * 60_000L, "reminder later today");
        check(Reminder.millisUntil(7, 0, morning) == 24 * 3_600_000L, "reminder at this exact minute goes to tomorrow");
        check(Reminder.millisUntil(6, 0, morning) == 23 * 3_600_000L, "an earlier time goes to tomorrow");
    }

    private static void sounds() {
        Sounds s = new Sounds();
        check(s.takes[Sounds.TICK].length == (int) (Sounds.RATE * 0.08), "tick length");
        check(s.takes[Sounds.GONG].length == (int) (Sounds.RATE * 3.5), "gong length");
        boolean inRange = true;
        for (float[] t : s.takes) for (float v : t) if (Float.isNaN(v) || Math.abs(v) > 1f) inRange = false;
        check(inRange, "every sound stays within full scale");
        check(Math.abs(s.takes[Sounds.CHIME_IN][0]) < 0.01f, "sounds start silent, no click");
    }
}
