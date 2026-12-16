package com.olro.worklog;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.UUID;

/**
 * Пульт (kill-switch + регистрация) для Android-версии תעודות.
 *
 * Поведение:
 *  - По умолчанию приложение открывается у всех. Проверка тихая.
 *  - Нет интернета / любая ошибка -> приложение всё равно открывается (fail-open).
 *  - Первый запуск -> экран регистрации (имя, фамилия, номер грузовика — необязательно).
 *    Эти три поля уходят в пульт. Больше ничего из данных пользователя не шлём.
 *  - Отключить пользователя может только Олег через пульт. Тогда приложение
 *    перестаёт открываться (нейтральный экран без причины).
 *
 * Тот же URL, что и у веб-версии. Ключ пульта (?admin=...) здесь НЕ хранится.
 */
public class Guard {

    // Пусто -> пульт выключен, приложение работает как обычно.
    private static final String PANEL_URL =
            "https://script.google.com/macros/s/AKfycbyk6fvDc-lzW8JNrFgL9kD8X_CyBmV0cF2McxQoQm04Vp9ZFbUE0Zh4eYd1rYPfJ3jZdQ/exec";
    private static final String APP = "teudot-android";
    private static final String HOME = "https://appassets.androidplatform.net/assets/index.html?app=" + BuildConfig.APP;

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("pnl", Context.MODE_PRIVATE);
    }

    private static String dev(Context c) {
        SharedPreferences p = sp(c);
        String d = p.getString("dev", null);
        if (d == null) {
            d = "a" + UUID.randomUUID().toString().replace("-", "");
            p.edit().putString("dev", d).apply();
        }
        return d;
    }

    /** Name and truck typed in the registration dialog, as JSON, for filling the driver fields. */
    public static String driverJson(Context c) {
        SharedPreferences p = sp(c);
        try {
            JSONObject o = new JSONObject();
            o.put("fn", p.getString("fn", ""));
            o.put("ln", p.getString("ln", ""));
            o.put("tr", p.getString("tr", ""));
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    /** Точка входа. Вызывается из MainActivity.onCreate вместо web.loadUrl(HOME). */
    public static void start(final MainActivity act, final WebView web) {
        if (PANEL_URL == null || PANEL_URL.isEmpty()) {
            web.loadUrl(HOME);
            return;
        }
        final SharedPreferences p = sp(act);
        final String fn = p.getString("fn", "");
        final String ln = p.getString("ln", "");
        final String tr = p.getString("tr", "");

        if (p.getBoolean("blk", false)) {
            // Уже отключён: показываем нейтральный экран, но проверяем — вдруг Олег включил обратно.
            showBlock(act);
            new Thread(() -> {
                JSONObject r = call(act, "check", fn, ln, tr);
                if (forgotten(r)) {
                    p.edit().putBoolean("blk", false).putBoolean("reg", false).apply();
                    act.runOnUiThread(() -> {
                        act.setContentView(web);
                        web.loadUrl(HOME);
                        showReg(act, web);
                    });
                    return;
                }
                if (r != null && r.optBoolean("ok", false) && r.optBoolean("allowed", true)) {
                    p.edit().putBoolean("blk", false).apply();
                    act.runOnUiThread(() -> {
                        act.setContentView(web);
                        web.loadUrl(HOME);
                    });
                }
            }).start();
            return;
        }

        if (!p.getBoolean("reg", false)) {
            showReg(act, web);
            return;
        }

        // Зарегистрирован: открываем сразу, тихо проверяем в фоне.
        web.loadUrl(HOME);
        new Thread(() -> {
            JSONObject r = call(act, "check", fn, ln, tr);
            if (forgotten(r)) {
                p.edit().putBoolean("reg", false).apply();
                act.runOnUiThread(() -> showReg(act, web));
                return;
            }
            if (r != null && r.optBoolean("ok", false) && !r.optBoolean("allowed", true)) {
                p.edit().putBoolean("blk", true).apply();
                act.runOnUiThread(() -> showBlock(act));
            }
        }).start();
    }

    /** The control panel answered that it doesn't know this phone (Oleg erased its row). */
    private static boolean forgotten(JSONObject r) {
        return r != null && r.optBoolean("ok", false) && r.has("known") && !r.optBoolean("known", true);
    }

    private static void showReg(final MainActivity act, final WebView web) {
        LinearLayout ll = new LinearLayout(act);
        ll.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(act, 20);
        ll.setPadding(pad, pad, pad, pad);
        final EditText fn = field(act, "שם פרטי");
        final EditText ln = field(act, "שם משפחה");
        final EditText tr = field(act, "מספר רכב (לא חובה)");
        final SharedPreferences sp0 = sp(act);
        fn.setText(sp0.getString("fn", ""));
        ln.setText(sp0.getString("ln", ""));
        tr.setText(sp0.getString("tr", ""));
        ll.addView(fn);
        ll.addView(ln);
        ll.addView(tr);

        final AlertDialog d = new AlertDialog.Builder(act)
                .setTitle("תעודות")
                .setView(ll)
                .setCancelable(false)
                .setPositiveButton("המשך", null)
                .create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String f = fn.getText().toString().trim();
            String l = ln.getText().toString().trim();
            String t = tr.getText().toString().trim();
            if (f.isEmpty() || l.isEmpty()) {
                Toast.makeText(act, "נא למלא שם פרטי ושם משפחה", Toast.LENGTH_SHORT).show();
                return;
            }
            final SharedPreferences p = sp(act);
            p.edit().putString("fn", f).putString("ln", l).putString("tr", t).putBoolean("reg", true).apply();
            d.dismiss();
            web.loadUrl(HOME);
            new Thread(() -> {
                JSONObject r = call(act, "register", f, l, t);
                if (r != null && r.optBoolean("ok", false) && !r.optBoolean("allowed", true)) {
                    p.edit().putBoolean("blk", true).apply();
                    act.runOnUiThread(() -> showBlock(act));
                }
            }).start();
        }));
        d.show();
    }

    private static void showBlock(MainActivity act) {
        TextView t = new TextView(act);
        t.setText("האפליקציה אינה זמינה כעת.");
        t.setTextColor(Color.parseColor("#EAF3F8"));
        t.setTextSize(18);
        t.setGravity(Gravity.CENTER);
        int pad = dp(act, 24);
        t.setPadding(pad, pad, pad, pad);
        LinearLayout ll = new LinearLayout(act);
        ll.setGravity(Gravity.CENTER);
        ll.setBackgroundColor(Color.parseColor("#0E2131"));
        ll.addView(t);
        act.setContentView(ll);
    }

    private static EditText field(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        return e;
    }

    private static int dp(Context c, int n) {
        return Math.round(n * c.getResources().getDisplayMetrics().density);
    }

    /** Запрос к пульту. Возвращает JSON {ok, allowed} или null при любой ошибке (=> открываем). */
    private static JSONObject call(Context c, String action, String fn, String ln, String tr) {
        try {
            JSONObject o = new JSONObject();
            o.put("action", action);
            o.put("device_id", dev(c));
            o.put("first_name", fn == null ? "" : fn);
            o.put("last_name", ln == null ? "" : ln);
            o.put("truck", tr == null ? "" : tr);
            o.put("app", APP);
            byte[] body = o.toString().getBytes("UTF-8");

            String url = PANEL_URL;
            boolean post = true;
            String resp = null;
            for (int i = 0; i < 4; i++) {
                HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
                con.setInstanceFollowRedirects(false);
                con.setConnectTimeout(6000);
                con.setReadTimeout(6000);
                if (post) {
                    con.setRequestMethod("POST");
                    con.setDoOutput(true);
                    con.setRequestProperty("Content-Type", "application/json");
                    OutputStream os = con.getOutputStream();
                    os.write(body);
                    os.close();
                } else {
                    con.setRequestMethod("GET");
                }
                int code = con.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = con.getHeaderField("Location");
                    con.disconnect();
                    if (loc == null) return null;
                    url = loc;
                    post = false; // Apps Script отвечает редиректом на GET-эхо с результатом
                    continue;
                }
                if (code != 200) {
                    con.disconnect();
                    return null;
                }
                BufferedReader r = new BufferedReader(new InputStreamReader(con.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
                r.close();
                con.disconnect();
                resp = sb.toString();
                break;
            }
            if (resp == null) return null;
            return new JSONObject(resp);
        } catch (Exception e) {
            return null; // fail-open
        }
    }
}
