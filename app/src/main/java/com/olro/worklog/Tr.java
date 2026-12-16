package com.olro.worklog;

import android.content.Context;

import java.util.HashMap;

/** Texts shown by the native side (widget, reminder, toasts) in the language picked in the app. */
final class Tr {
    private Tr() {
    }

    private static final HashMap<String, String[]> M = new HashMap<>();

    private static void p(String he, String ru, String en) {
        M.put(he, new String[]{ru, en});
    }

    static {
        p("הגעתי", "Пришёл", "Arrived");
        p("סיימתי", "Закончил", "Finished");
        p("נרשמה הגעה ב-", "Приход отмечен в ", "Arrived at ");
        p(" · לסיום לחצו שוב", " · чтобы закончить, нажмите ещё раз", " · tap again to finish");
        p("הסיום כבר נרשם", "Уход уже отмечен", "Finish already recorded");
        p("כבר נרשמה הגעה ב-", "Приход уже отмечен в ", "Already arrived at ");
        p("נרשמה הגעה ", "Приход отмечен ", "Arrived ");
        p("נרשם סיום ", "Уход отмечен ", "Finished ");
        p(" שעות", " ч", " h");
        p("שגיאה", "Ошибка", "Error");
        p("בעבודה מ-", "На работе с ", "At work since ");
        p("סיימת ב-", "Закончил в ", "Finished at ");
        p(" ש'", " ч", " h");
        p("לא בעבודה", "Не на работе", "Not at work");
        p("מ-", "с ", "since ");
        p("תזכורת ללחוץ סיימתי", "Напоминание нажать «Закончил»", "Reminder to tap Finished");
        p("מופיעה אם עברו הרבה שעות מאז \"הגעתי\" ועדיין לא נלחץ \"סיימתי\"",
                "Появляется, если после «Пришёл» прошло много часов, а «Закончил» не нажат",
                "Shows when many hours passed since \"Arrived\" and \"Finished\" wasn't tapped");
        p("עדיין בעבודה? ", "Всё ещё на работе? ", "Still at work? ");
        p(". שכחת ללחוץ \"סיימתי\"?", ". Забыл нажать «Закончил»?", ". Forgot to tap \"Finished\"?");
        p("\nאם סיימת מוקדם יותר, לחצו על ההודעה ותקנו את שעת הסיום.",
                "\nЕсли закончил раньше, нажми на уведомление и исправь время ухода.",
                "\nIf you finished earlier, tap the notification and fix the finish time.");
        p("סיימתי עכשיו", "Закончил сейчас", "Finished now");
        p("תיקון שעה", "Исправить время", "Fix the time");
        p("WhatsApp לא נמצא — בחרו אפליקציה אחרת", "WhatsApp не найден — выберите другое приложение", "WhatsApp not found, pick another app");
        p("שליחה", "Отправить", "Send");
        p("דברו עכשיו", "Говорите", "Speak now");
        p("השליחה נכשלה", "Отправка не удалась", "Sending failed");
        p("יצירת PDF נכשלה", "Не удалось создать PDF", "Couldn't make the PDF");
        p("הגיבוי נשמר בתיקיית ההורדות: ", "Копия сохранена в папке «Загрузки»: ", "Backup saved to Downloads: ");
        p("שמירת הגיבוי נכשלה", "Не удалось сохранить копию", "Couldn't save the backup");
    }

    static String lang(Context c) {
        return c.getApplicationContext().getSharedPreferences("lang", Context.MODE_PRIVATE).getString("l", "he");
    }

    static void setLang(Context c, String l) {
        if (!"he".equals(l) && !"ru".equals(l) && !"en".equals(l)) return;
        c.getApplicationContext().getSharedPreferences("lang", Context.MODE_PRIVATE).edit().putString("l", l).apply();
    }

    static String t(Context c, String he) {
        String l = lang(c);
        if ("he".equals(l)) return he;
        String[] v = M.get(he);
        if (v == null) return he;
        return "ru".equals(l) ? v[0] : v[1];
    }
}
