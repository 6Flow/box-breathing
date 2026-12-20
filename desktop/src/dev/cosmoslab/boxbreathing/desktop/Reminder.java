package dev.cosmoslab.boxbreathing.desktop;

import javax.swing.SwingUtilities;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** The daily reminder, while the app runs (in the tray or open): fires at the chosen time, then books tomorrow. */
final class Reminder {
    private static final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "reminder");
        t.setDaemon(true);
        return t;
    });
    private static Prefs prefs;
    private static SessionLog log;
    private static Runnable remind;
    private static ScheduledFuture<?> next;

    private Reminder() {
    }

    static void start(Prefs p, SessionLog l, Runnable onRemind) {
        prefs = p;
        log = l;
        remind = onRemind;
        reschedule();
    }

    /** Books the next reminder, or cancels it when reminders are off. Safe to call any time. */
    static synchronized void reschedule() {
        if (prefs == null) return;
        if (next != null) next.cancel(false);
        next = null;
        if (!prefs.flag(Prefs.REMIND)) return;
        long delay = millisUntil(prefs.get(Prefs.REMIND_HOUR), prefs.get(Prefs.REMIND_MINUTE), LocalDateTime.now());
        next = timer.schedule(Reminder::fire, delay, TimeUnit.MILLISECONDS);
    }

    private static void fire() {
        boolean done = SessionLog.breathedToday(log.all());
        if (prefs.flag(Prefs.REMIND) && !(done && prefs.flag(Prefs.REMIND_SKIP_DONE))) SwingUtilities.invokeLater(remind);
        // a minute later, so the same minute can't fire twice
        timer.schedule(Reminder::reschedule, 61, TimeUnit.SECONDS);
    }

    /** Milliseconds from [now] until the clock next reads hour:minute (today if still ahead, else tomorrow). */
    static long millisUntil(int hour, int minute, LocalDateTime now) {
        LocalDateTime at = now.toLocalDate().atTime(LocalTime.of(hour, minute));
        if (!at.isAfter(now)) at = at.plusDays(1);
        ZoneId z = ZoneId.systemDefault();
        return at.atZone(z).toInstant().toEpochMilli() - now.atZone(z).toInstant().toEpochMilli();
    }
}
