package dev.cosmoslab.boxbreathing;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The session log: streak and totals, the last 14 days as bars, then every session, newest first. */
public class HistoryActivity extends Activity {
    private static final int DAYS = 14, LIST_MAX = 200;

    private SessionLog log;
    private LinearLayout col;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        log = new SessionLog(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(MainActivity.BG);
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in;
        });
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(8), dp(20), dp(32));
        scroll.addView(col);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
    }

    private void build() {
        col.removeAllViews();
        List<SessionLog.Entry> all = log.all();

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("‹", 34, BoxView.TEXT);
        back.setPadding(0, 0, dp(16), dp(4));
        back.setContentDescription("Back");
        MainActivity.asButton(back);
        back.setOnClickListener(v -> finish());
        top.addView(back);
        top.addView(text("Session log", 22, BoxView.TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        if (!all.isEmpty()) {
            TextView export = text("Export", 15, BoxView.ACCENT);
            export.setPadding(dp(12), dp(10), 0, dp(10));
            export.setContentDescription("Export log as CSV");
            MainActivity.asButton(export);
            export.setOnClickListener(v -> export(all));
            top.addView(export);
        }
        col.addView(top);

        if (all.isEmpty()) {
            TextView none = text("No sessions yet. Sessions of 30 seconds or more are saved here "
                    + "automatically, on this phone only.", 15, BoxView.MUTED);
            none.setPadding(0, dp(24), 0, 0);
            col.addView(none);
            return;
        }

        // totals
        float[] days = SessionLog.minutesPerDay(all, DAYS);
        float week = 0;
        for (int i = DAYS - 7; i < DAYS; i++) week += days[i];
        int streak = SessionLog.streak(all);
        LinearLayout tiles = new LinearLayout(this);
        tiles.setPadding(0, dp(16), 0, 0);
        tile(tiles, String.valueOf(streak), streak == 1 ? "day streak" : "days streak", true);
        tile(tiles, String.valueOf(Math.round(week)), "min last 7 days", false);
        tile(tiles, String.valueOf(all.size()), all.size() == 1 ? "session" : "sessions", false);
        col.addView(tiles);

        heading("Last 14 days · minutes");
        DaysView chart = new DaysView(this, days);
        chart.setContentDescription(String.format(Locale.US, "%d minutes today, %d in the last 7 days",
                Math.round(days[DAYS - 1]), Math.round(week)));
        col.addView(chart, new LinearLayout.LayoutParams(-1, dp(140)));

        // average change in feeling, when there are rated sessions
        int rated = 0, change = 0;
        for (SessionLog.Entry e : all)
            if (e.feelBefore > 0 && e.feelAfter > 0) {
                rated++;
                change += e.feelAfter - e.feelBefore;
            }
        if (rated > 0) {
            TextView feel = text(String.format(Locale.US, "Feeling: %+.1f on average across %d rated session%s (1 tense … 5 calm)",
                    (float) change / rated, rated, rated == 1 ? "" : "s"), 14, BoxView.MUTED);
            feel.setPadding(0, dp(12), 0, 0);
            col.addView(feel);
        }

        heading("Sessions");
        java.text.DateFormat date = DateFormat.getMediumDateFormat(this), time = DateFormat.getTimeFormat(this);
        int shown = 0;
        for (int i = all.size() - 1; i >= 0 && shown < LIST_MAX; i--, shown++) col.addView(row(all.get(i), date, time));

        TextView clear = text("Clear log", 14, BoxView.MUTED);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(0, dp(28), 0, dp(8));
        MainActivity.asButton(clear);
        clear.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Clear the whole log?")
                .setMessage("This deletes every saved session from this phone. Export first if you want a copy.")
                .setPositiveButton("Clear", (d, w) -> {
                    log.clear();
                    build();
                })
                .setNegativeButton("Cancel", null)
                .show());
        col.addView(clear);
    }

    private View row(SessionLog.Entry e, java.text.DateFormat date, java.text.DateFormat time) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(MainActivity.SURFACE);
        r.setBackground(bg);
        Date d = new Date(e.start);
        String head = date.format(d) + " · " + time.format(d);
        String body = String.format(Locale.US, "%d:%02d · %s · %d round%s%s", e.activeSec / 60, e.activeSec % 60,
                Prefs.pattern(e.pattern), e.rounds, e.rounds == 1 ? "" : "s", e.completed ? "" : " · stopped early");
        StringBuilder extra = new StringBuilder();
        if (e.feelBefore > 0 || e.feelAfter > 0)
            extra.append("Feel ").append(e.feelBefore > 0 ? e.feelBefore : "–").append(" → ")
                    .append(e.feelAfter > 0 ? e.feelAfter : "–");
        if (e.hrBefore > 0 || e.hrAfter > 0) {
            if (extra.length() > 0) extra.append(" · ");
            extra.append("HR ").append(e.hrBefore > 0 ? e.hrBefore : "–").append(" → ")
                    .append(e.hrAfter > 0 ? e.hrAfter : "–").append(" bpm");
        }
        r.addView(text(head, 15, BoxView.TEXT));
        r.addView(text(body, 13, BoxView.MUTED));
        if (extra.length() > 0) r.addView(text(extra.toString(), 13, BoxView.ACCENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        r.setLayoutParams(lp);
        return r;
    }

    private void export(List<SessionLog.Entry> all) {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Box Breathing log")
                .putExtra(Intent.EXTRA_TEXT, SessionLog.csv(all));
        try {
            startActivity(Intent.createChooser(send, "Export log (CSV)"));
        } catch (ActivityNotFoundException ignored) {
            // nothing on the phone can receive text
        }
    }

    private void tile(LinearLayout parent, String value, String label, boolean first) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(6), dp(12), dp(6), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(MainActivity.SURFACE);
        t.setBackground(bg);
        TextView v = text(value, 26, BoxView.TEXT);
        v.setGravity(Gravity.CENTER);
        TextView l = text(label, 12, BoxView.MUTED);
        l.setGravity(Gravity.CENTER);
        t.addView(v);
        t.addView(l);
        t.setContentDescription(value + " " + label);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (!first) lp.leftMargin = dp(8);
        parent.addView(t, lp);
    }

    private void heading(String s) {
        TextView h = text(s.toUpperCase(Locale.ROOT), 12, BoxView.ACCENT);
        h.setLetterSpacing(0.12f);
        h.setPadding(0, dp(24), 0, dp(10));
        col.addView(h);
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    /** Minutes per day as rounded bars, today last and highlighted, with weekday initials underneath. */
    static final class DaysView extends View {
        private final float[] minutes;
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        DaysView(Context c, float[] minutes) {
            super(c);
            this.minutes = minutes;
            label.setTextAlign(Paint.Align.CENTER);
            label.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11, c.getResources().getDisplayMetrics()));
            label.setColor(BoxView.MUTED);
        }

        @Override
        protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            float w = getWidth(), h = getHeight(), labelH = 18 * d, top = 4 * d;
            int n = minutes.length;
            float slot = w / n, bw = slot * 0.6f, max = 1;
            for (float m : minutes) max = Math.max(max, m);
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DAY_OF_YEAR, -(n - 1));
            for (int i = 0; i < n; i++) {
                float x = i * slot + (slot - bw) / 2;
                float full = h - labelH - top;
                float bh = minutes[i] <= 0 ? 0 : Math.max(3 * d, full * minutes[i] / max);
                // empty days show a faint stub so the run of days stays readable
                bar.setColor(minutes[i] <= 0 ? BoxView.TRACK : i == n - 1 ? BoxView.ACCENT : 0xAA6FD3C1);
                float y = h - labelH - (bh == 0 ? 2 * d : bh);
                r.set(x, y, x + bw, h - labelH);
                c.drawRoundRect(r, 3 * d, 3 * d, bar);
                String day = cal.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault());
                c.drawText(day == null ? "" : day.substring(0, 1), x + bw / 2, h - 4 * d, label);
                cal.add(Calendar.DAY_OF_YEAR, 1);
            }
        }
    }
}
