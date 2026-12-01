package com.olro.worklog;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.Toast;

/** Home-screen widget with two buttons: arrived / finished. Pressing records the time without opening the app. */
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
            v.setTextViewText(R.id.wstatus, WorkStore.status(app));
            v.setOnClickPendingIntent(R.id.w_in, bc(app, A_IN, 21));
            v.setOnClickPendingIntent(R.id.w_out, bc(app, A_OUT, 22));
            Intent open = new Intent(app, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            v.setOnClickPendingIntent(R.id.wstatus,
                    PendingIntent.getActivity(app, 23, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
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
