package com.olro.worklog;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;

/** Arrival / finish state shared by the widget and the app. Events wait in a queue until the page reads them. */
final class WorkStore {
    private static final String FILE = "WorkStore";

    private WorkStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static String hm(long ts) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(ts);
        return String.format(Locale.US, "%02d:%02d", k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE));
    }

    static String dur(long ms) {
        long m = Math.max(0, ms / 60000);
        return String.format(Locale.US, "%d:%02d", m / 60, m % 60);
    }

    private static boolean sameDay(long a, long b) {
        Calendar x = Calendar.getInstance();
        x.setTimeInMillis(a);
        Calendar y = Calendar.getInstance();
        y.setTimeInMillis(b);
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR);
    }

    /** type is "in" or "out". Returns the message to show. */
    static synchronized String press(Context c, String type) {
        SharedPreferences p = sp(c);
        long now = System.currentTimeMillis();
        long in = p.getLong("in", 0);
        JSONArray q;
        try {
            q = new JSONArray(p.getString("q", "[]"));
        } catch (Exception e) {
            q = new JSONArray();
        }
        try {
            JSONObject o = new JSONObject();
            long lastTap = p.getLong("lastTap", 0);
            if (now - lastTap >= 0 && now - lastTap < 3000) {
                // a second tap within 3 seconds is an accidental double tap
                return in > 0 ? Tr.t(c, "נרשמה הגעה ב-") + hm(in) + Tr.t(c, " · לסיום לחצו שוב") : Tr.t(c, "הסיום כבר נרשם");
            }
            if ("in".equals(type)) {
                if (in > 0) return Tr.t(c, "כבר נרשמה הגעה ב-") + hm(in);
                o.put("t", "in");
                o.put("ts", now);
                q.put(o);
                p.edit().putLong("in", now).putLong("lastTap", now).putString("q", q.toString()).commit();
                Reminder.sync(c);
                return Tr.t(c, "נרשמה הגעה ") + hm(now);
            } else {
                o.put("t", "out");
                o.put("ts", now);
                o.put("since", in);
                q.put(o);
                p.edit().putLong("in", 0).putLong("last", now).putLong("lastTap", now).putLong("lastDur", in > 0 ? now - in : 0).putString("q", q.toString()).commit();
                Reminder.sync(c);
                return in > 0 ? Tr.t(c, "נרשם סיום ") + hm(now) + " · " + dur(now - in) + Tr.t(c, " שעות") : Tr.t(c, "נרשם סיום ") + hm(now);
            }
        } catch (Exception e) {
            return Tr.t(c, "שגיאה");
        }
    }

    static synchronized String drain(Context c) {
        SharedPreferences p = sp(c);
        String s = p.getString("q", "[]");
        p.edit().putString("q", "[]").apply();
        return s;
    }

    static String state(Context c) {
        SharedPreferences p = sp(c);
        return "{\"in\":" + p.getLong("in", 0) + ",\"last\":" + p.getLong("last", 0) + "}";
    }

    static void setState(Context c, long in, long last) {
        SharedPreferences p = sp(c);
        long oldIn = p.getLong("in", 0);
        SharedPreferences.Editor e = p.edit().putLong("in", Math.max(0, in)).putLong("last", Math.max(0, last));
        if (in <= 0 && last > 0 && oldIn > 0 && last > oldIn) e.putLong("lastDur", last - oldIn);
        e.commit();
        Reminder.sync(c);
    }

    // ---------- reminder settings ----------

    /** Hours of work after which the "did you forget to finish?" reminder comes. 0 = off. */
    static float remindAfterHours(Context c) {
        return sp(c).getFloat("remH", 8f);
    }

    static void setRemindAfterHours(Context c, float h) {
        sp(c).edit().putFloat("remH", Math.max(0f, Math.min(24f, h))).commit();
        Reminder.sync(c);
    }

    static SharedPreferences prefs(Context c) {
        return sp(c);
    }

    static long inSince(Context c) {
        return sp(c).getLong("in", 0);
    }

    static boolean isWorking(Context c) {
        return sp(c).getLong("in", 0) > 0;
    }

    static String status(Context c) {
        SharedPreferences p = sp(c);
        long in = p.getLong("in", 0);
        long last = p.getLong("last", 0);
        long now = System.currentTimeMillis();
        if (in > 0) return Tr.t(c, "בעבודה מ-") + hm(in);
        if (last > 0 && sameDay(last, now)) {
            long d = p.getLong("lastDur", 0);
            return Tr.t(c, "סיימת ב-") + hm(last) + (d > 0 ? " · " + dur(d) + Tr.t(c, " ש'") : "");
        }
        return Tr.t(c, "לא בעבודה");
    }
}
