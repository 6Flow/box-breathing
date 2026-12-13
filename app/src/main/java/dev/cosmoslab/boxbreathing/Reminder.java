package dev.cosmoslab.boxbreathing;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.Calendar;

/**
 * The daily reminder. An inexact alarm (a 10-minute window, so no exact-alarm permission and kind to
 * the battery) fires this receiver, which posts the notification and books the next day. Booting,
 * updating the app or changing the clock all re-book it, since Android forgets alarms then.
 */
public class Reminder extends BroadcastReceiver {
    static final String ACTION = "dev.cosmoslab.boxbreathing.REMIND";
    private static final String CHANNEL = "reminder";
    private static final int ID = 2; // 1 is the session notification
    private static final long WINDOW_MS = 10 * 60 * 1000L;

    @Override
    public void onReceive(Context c, Intent intent) {
        Prefs prefs = new Prefs(c);
        if (ACTION.equals(intent.getAction()) && prefs.flag(Prefs.REMIND)) {
            boolean done = SessionLog.breathedToday(new SessionLog(c).all());
            if (!(done && prefs.flag(Prefs.REMIND_SKIP_DONE))) notify(c);
        }
        schedule(c); // books tomorrow, or cancels if reminders are off
    }

    /** Books the next reminder, or cancels it when reminders are off. Safe to call any time. */
    static void schedule(Context c) {
        Prefs prefs = new Prefs(c);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 0,
                new Intent(c, Reminder.class).setAction(ACTION),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        if (!prefs.flag(Prefs.REMIND)) return;
        am.setWindow(AlarmManager.RTC_WAKEUP, next(prefs.remindTime()), WINDOW_MS, pi);
    }

    /** The next time the clock reads hour:minute, today if it's still ahead, otherwise tomorrow. */
    static long next(int[] hm) {
        Calendar now = Calendar.getInstance(), at = (Calendar) now.clone();
        at.set(Calendar.HOUR_OF_DAY, hm[0]);
        at.set(Calendar.MINUTE, hm[1]);
        at.set(Calendar.SECOND, 0);
        at.set(Calendar.MILLISECOND, 0);
        if (!at.after(now)) at.add(Calendar.DAY_OF_YEAR, 1);
        return at.getTimeInMillis();
    }

    static boolean canNotify(Context c) {
        return Build.VERSION.SDK_INT < 33
                || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private static void notify(Context c) {
        if (!canNotify(c)) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        PendingIntent open = PendingIntent.getActivity(c, 1,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("Time to breathe")
                .setContentText("A few calm minutes of box breathing")
                .setContentIntent(open)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .build();
        nm.notify(ID, n);
    }
}
