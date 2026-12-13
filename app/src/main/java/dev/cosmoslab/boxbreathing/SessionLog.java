package dev.cosmoslab.boxbreathing;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The session history: one tab-separated line per session in the app's private files, oldest first.
 * Nothing leaves the phone unless the user exports it. Small enough (a few dozen bytes a session)
 * that reading the whole file is fine.
 */
final class SessionLog {
    /** One breathing session. Ratings are 1..5 and heart rates are bpm; 0 means not given. */
    static final class Entry {
        long start;          // wall-clock ms when breathing began (after the get-ready countdown)
        int activeSec;       // time spent breathing, pauses excluded
        int rounds;          // whole rounds finished
        int[] pattern = new int[4];
        boolean completed;   // ran to the end of the set length (false = stopped early or open-ended)
        int feelBefore, feelAfter, hrBefore, hrAfter;

        String toLine() {
            return start + "\t" + activeSec + "\t" + rounds + "\t" + pattern[0] + "\t" + pattern[1] + "\t"
                    + pattern[2] + "\t" + pattern[3] + "\t" + (completed ? 1 : 0) + "\t" + feelBefore + "\t"
                    + feelAfter + "\t" + hrBefore + "\t" + hrAfter;
        }

        static Entry parse(String line) {
            String[] f = line.split("\t");
            if (f.length < 12) return null;
            try {
                Entry e = new Entry();
                e.start = Long.parseLong(f[0]);
                e.activeSec = Integer.parseInt(f[1]);
                e.rounds = Integer.parseInt(f[2]);
                for (int i = 0; i < 4; i++) e.pattern[i] = Integer.parseInt(f[3 + i]);
                e.completed = f[7].equals("1");
                e.feelBefore = Integer.parseInt(f[8]);
                e.feelAfter = Integer.parseInt(f[9]);
                e.hrBefore = Integer.parseInt(f[10]);
                e.hrAfter = Integer.parseInt(f[11]);
                return e;
            } catch (NumberFormatException ex) {
                return null;
            }
        }
    }

    /** Sessions shorter than this are not worth logging (a tap on Start and straight back). */
    static final int MIN_SEC = 30;

    private final File file;

    SessionLog(Context c) {
        file = new File(c.getFilesDir(), "sessions.tsv");
    }

    /** All sessions, oldest first. */
    List<Entry> all() {
        List<Entry> out = new ArrayList<>();
        if (!file.exists()) return out;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                Entry e = Entry.parse(line);
                if (e != null) out.add(e);
            }
        } catch (IOException ignored) {
            // an unreadable log shows as empty rather than crashing the app
        }
        return out;
    }

    void add(Entry e) {
        write(Collections.singletonList(e), true);
    }

    /** Replaces the newest entry, e.g. once the after-session ratings are in. */
    void replaceLast(Entry e) {
        List<Entry> list = all();
        if (list.isEmpty()) {
            add(e);
            return;
        }
        list.set(list.size() - 1, e);
        write(list, false);
    }

    void clear() {
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private void write(List<Entry> list, boolean append) {
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(file, append), StandardCharsets.UTF_8)) {
            for (Entry e : list) w.write(e.toLine() + "\n");
        } catch (IOException ignored) {
            // nothing sensible to do; the session itself already happened
        }
    }

    // ---- summaries ----

    /** Day number (days since the epoch in the phone's time zone), for grouping by calendar day. */
    static long day(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return (ms + c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET)) / 86_400_000L;
    }

    static boolean breathedToday(List<Entry> list) {
        long today = day(System.currentTimeMillis());
        for (Entry e : list) if (day(e.start) == today) return true;
        return false;
    }

    /** Consecutive days with a session, ending today (or yesterday, so the streak isn't lost before today's session). */
    static int streak(List<Entry> list) {
        Set<Long> days = new HashSet<>();
        for (Entry e : list) days.add(day(e.start));
        long d = day(System.currentTimeMillis());
        if (!days.contains(d)) d--;
        int n = 0;
        while (days.contains(d)) {
            n++;
            d--;
        }
        return n;
    }

    /** Breathing minutes per day for the last {@code count} days, oldest first, today last. */
    static float[] minutesPerDay(List<Entry> list, int count) {
        float[] m = new float[count];
        long today = day(System.currentTimeMillis());
        for (Entry e : list) {
            long ago = today - day(e.start);
            if (ago >= 0 && ago < count) m[count - 1 - (int) ago] += e.activeSec / 60f;
        }
        return m;
    }

    /** The whole log as CSV, for sharing to a spreadsheet. */
    static String csv(List<Entry> list) {
        StringBuilder b = new StringBuilder(
                "date,time,minutes,rounds,in,hold_in,out,hold_out,completed,feel_before,feel_after,hr_before,hr_after\n");
        Calendar c = Calendar.getInstance();
        for (Entry e : list) {
            c.setTimeInMillis(e.start);
            b.append(String.format(Locale.US, "%04d-%02d-%02d,%02d:%02d,%.1f,%d,%d,%d,%d,%d,%s,%s,%s,%s,%s\n",
                    c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
                    c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), e.activeSec / 60.0, e.rounds,
                    e.pattern[0], e.pattern[1], e.pattern[2], e.pattern[3], e.completed ? "yes" : "no",
                    blank(e.feelBefore), blank(e.feelAfter), blank(e.hrBefore), blank(e.hrAfter)));
        }
        return b.toString();
    }

    private static String blank(int v) {
        return v == 0 ? "" : String.valueOf(v);
    }
}
