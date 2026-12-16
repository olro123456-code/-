package com.olro.worklog;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.Toast;

/**
 * "Did you forget to press finish?" reminder.
 * While a work session is open, an alarm is set for (arrival + N hours). When it fires and the session
 * is still open, a notification with a "finish now" button is shown. It repeats every hour, 3 times at most.
 */
public class Reminder extends BroadcastReceiver {

    static final String A_FIRE = "com.olro.worklog.REMIND";
    static final String A_OUT = "com.olro.worklog.REMIND_OUT";
    private static final String CHANNEL = "remind_out";
    private static final int NOTIF_ID = 41;
    private static final int MAX_SHOWN = 3;
    private static final long REPEAT_MS = 60L * 60 * 1000;

    private static PendingIntent bc(Context c, String action, int code) {
        Intent i = new Intent(c, Reminder.class);
        i.setAction(action);
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Arrival time + reminder hours, or 0 when there is nothing to remind about. */
    static long dueAt(Context c) {
        long in = WorkStore.inSince(c);
        float h = WorkStore.remindAfterHours(c);
        if (in <= 0 || h <= 0) return 0;
        return in + Math.round(h * 3600_000.0);
    }

    /** Set, move or cancel the alarm so it matches the current state. Safe to call often. */
    static void sync(Context ctx) {
        if (!"hours".equals(BuildConfig.APP)) return; // only the work hours app reminds
        try {
            Context c = ctx.getApplicationContext();
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            SharedPreferences p = WorkStore.prefs(c);
            long in = WorkStore.inSince(c);
            if (p.getLong("remFor", -1) != in) p.edit().putLong("remFor", in).putInt("remN", 0).commit();
            long due = dueAt(c);
            int shown = p.getInt("remN", 0);
            PendingIntent fire = bc(c, A_FIRE, 31);
            if (due <= 0 || shown >= MAX_SHOWN) {
                if (am != null) am.cancel(fire);
                if (due <= 0) cancelNotification(c);
                return;
            }
            long at = due + shown * REPEAT_MS;
            long now = System.currentTimeMillis();
            if (at < now) at = now + 30_000; // e.g. after a reboot, or the setting was made shorter
            if (am != null) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire);
        } catch (Throwable ignored) {
        }
    }

    static void cancelNotification(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_ID);
    }

    private static void show(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        {
            NotificationChannel ch = new NotificationChannel(CHANNEL, Tr.t(c, "תזכורת ללחוץ סיימתי"), NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription(Tr.t(c, "מופיעה אם עברו הרבה שעות מאז \"הגעתי\" ועדיין לא נלחץ \"סיימתי\""));
            nm.createNotificationChannel(ch);
        }
        long in = WorkStore.inSince(c);
        long now = System.currentTimeMillis();
        Intent open = new Intent(c, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        open.putExtra(MainActivity.EXTRA_OPEN_DAY, true);
        PendingIntent openPi = PendingIntent.getActivity(c, 32, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_w_out)
                .setContentTitle(Tr.t(c, "עדיין בעבודה? ") + WorkStore.dur(now - in) + Tr.t(c, " שעות"))
                .setContentText(Tr.t(c, "נרשמה הגעה ב-") + WorkStore.hm(in) + Tr.t(c, ". שכחת ללחוץ \"סיימתי\"?"))
                .setStyle(new Notification.BigTextStyle().bigText(Tr.t(c, "נרשמה הגעה ב-") + WorkStore.hm(in)
                        + Tr.t(c, ". שכחת ללחוץ \"סיימתי\"?") + Tr.t(c, "\nאם סיימת מוקדם יותר, לחצו על ההודעה ותקנו את שעת הסיום.")))
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(null, Tr.t(c, "סיימתי עכשיו"), bc(c, A_OUT, 33)).build())
                .addAction(new Notification.Action.Builder(null, Tr.t(c, "תיקון שעה"), openPi).build())
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(NOTIF_ID, n);
        } catch (SecurityException ignored) {
            // notifications not allowed on this phone
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        Context c = context.getApplicationContext();
        String a = intent.getAction();
        if (A_FIRE.equals(a)) {
            long due = dueAt(c);
            if (due > 0 && System.currentTimeMillis() >= due - 60_000) {
                show(c);
                SharedPreferences p = WorkStore.prefs(c);
                p.edit().putInt("remN", p.getInt("remN", 0) + 1).commit();
            }
            sync(c);
            WorkWidget.push(c);
        } else if (A_OUT.equals(a)) {
            cancelNotification(c);
            String msg = WorkStore.press(c, "out");
            Toast.makeText(c, msg, Toast.LENGTH_LONG).show();
            WorkWidget.push(c);
            MainActivity.ping();
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            sync(c);
            WorkWidget.push(c);
        }
    }
}
