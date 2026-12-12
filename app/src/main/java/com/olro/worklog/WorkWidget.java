package com.olro.worklog;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;

/** Home-screen widget: one round button. Tap = arrived (timer runs), tap again = finished. Records without opening the app. */
public class WorkWidget extends AppWidgetProvider {

    static final String A_IN = "com.olro.worklog.IN";
    static final String A_OUT = "com.olro.worklog.OUT";

    private static PendingIntent bc(Context c, String action, int code) {
        Intent i = new Intent(c, WorkWidget.class);
        i.setAction(action);
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void push(Context c) {
        try {
            Context app = c.getApplicationContext();
            AppWidgetManager m = AppWidgetManager.getInstance(app);
            ComponentName cn = new ComponentName(app, WorkWidget.class);
            int[] ids = m.getAppWidgetIds(cn);
            if (ids == null || ids.length == 0) return;
            RemoteViews v = new RemoteViews(app.getPackageName(), R.layout.widget_work);
            boolean working = WorkStore.isWorking(app);
            if (working) {
                long in = WorkStore.inSince(app);
                long due = Reminder.dueAt(app);
                boolean late = due > 0 && System.currentTimeMillis() >= due;
                v.setInt(R.id.wbtn, "setBackgroundResource", late ? R.drawable.w_btn_late : R.drawable.w_btn_on);
                v.setImageViewResource(R.id.wicon, R.drawable.ic_w_stop);
                v.setChronometer(R.id.wtimer, SystemClock.elapsedRealtime() - (System.currentTimeMillis() - in), null, true);
                v.setViewVisibility(R.id.wtimer, View.VISIBLE);
                v.setTextViewText(R.id.wlabel, app.getString(R.string.w_out));
                v.setTextViewTextSize(R.id.wlabel, android.util.TypedValue.COMPLEX_UNIT_SP, 13);
                v.setTextViewText(R.id.wsub, "מ-" + WorkStore.hm(in));
            } else {
                v.setInt(R.id.wbtn, "setBackgroundResource", R.drawable.w_btn_idle);
                v.setImageViewResource(R.id.wicon, R.drawable.ic_w_play);
                v.setChronometer(R.id.wtimer, SystemClock.elapsedRealtime(), null, false);
                v.setViewVisibility(R.id.wtimer, View.GONE);
                v.setTextViewText(R.id.wlabel, app.getString(R.string.w_in));
                v.setTextViewTextSize(R.id.wlabel, android.util.TypedValue.COMPLEX_UNIT_SP, 18);
                v.setTextViewText(R.id.wsub, WorkStore.status(app));
            }
            v.setOnClickPendingIntent(R.id.wbtn, bc(app, working ? A_OUT : A_IN, working ? 22 : 21));
            m.updateAppWidget(cn, v);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        push(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null) return;
        String a = intent.getAction();
        if (A_IN.equals(a) || A_OUT.equals(a)) {
            String msg = WorkStore.press(context, A_IN.equals(a) ? "in" : "out");
            Toast.makeText(context.getApplicationContext(), msg, Toast.LENGTH_LONG).show();
            push(context);
            MainActivity.ping();
        } else if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            push(context);
        }
    }
}
