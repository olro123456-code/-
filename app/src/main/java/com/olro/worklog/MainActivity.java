package com.olro.worklog;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.pdf.PdfDocument;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.speech.RecognizerIntent;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import androidx.webkit.WebViewAssetLoader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final String HOME = "https://appassets.androidplatform.net/assets/index.html";
    /** true in the work hours app, false in the delivery notes app (same code, two builds). */
    static final boolean HOURS = "hours".equals(BuildConfig.APP);
    private static final int REQ_FILE = 7;
    private static final int REQ_VOICE = 8;
    private static final int REQ_LOC = 9;
    private static final int REQ_OCR = 10;
    private static final int REQ_NOTIF = 11;
    /** Set by the reminder notification: open today's day sheet to fix the finish time. */
    static final String EXTRA_OPEN_DAY = "openDay";

    private static MainActivity current;
    private WebView web;
    private WebViewAssetLoader loader;
    private ValueCallback<Uri[]> fileCb;
    private Uri camUri;
    private String voiceId;
    private String cityId;
    private String ocrId;
    private Uri ocrUri;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean pageReady;
    private boolean openDayPending;

    /** Called by the widget when a button was pressed, so an open page refreshes. */
    public static void ping() {
        final MainActivity a = current;
        if (a == null) return;
        a.ui.post(() -> a.js("window.androidPing&&window.androidPing()"));
    }

    private void js(String code) {
        if (web != null) web.evaluateJavascript(code, null);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        current = this;

        loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);

        web.addJavascriptInterface(new Bridge(), "AndroidBridge");

        openDayPending = getIntent() != null && getIntent().getBooleanExtra(EXTRA_OPEN_DAY, false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                pageReady = true;
                if (openDayPending) openDaySoon();
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return loader.shouldInterceptRequest(r.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("appassets.androidplatform.net".equals(u.getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (Exception ignored) {
                }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onJsAlert(WebView v, String url, String message, final JsResult r) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setPositiveButton(android.R.string.ok, (d, w) -> r.confirm())
                        .setOnCancelListener(d -> r.cancel())
                        .show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView v, String url, String message, final JsResult r) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setPositiveButton(android.R.string.ok, (d, w) -> r.confirm())
                        .setNegativeButton(android.R.string.cancel, (d, w) -> r.cancel())
                        .setOnCancelListener(d -> r.cancel())
                        .show();
                return true;
            }

            @Override
            public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                camUri = null;
                boolean wantsImage = false;
                String[] acc = p.getAcceptTypes();
                if (acc != null) for (String a : acc) if (a != null && a.startsWith("image")) wantsImage = true;
                Intent cam = null;
                try {
                    if (!wantsImage) throw new Exception("no camera");
                    File dir = new File(getCacheDir(), "cam");
                    dir.mkdirs();
                    File f = File.createTempFile("cap", ".jpg", dir);
                    camUri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fp", f);
                    cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    cam.putExtra(MediaStore.EXTRA_OUTPUT, camUri);
                    cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception e) {
                    cam = null;
                    camUri = null;
                }
                try {
                    Intent go;
                    if (p.isCaptureEnabled() && cam != null) {
                        go = cam;
                    } else {
                        camUri = null;
                        Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                        pick.addCategory(Intent.CATEGORY_OPENABLE);
                        pick.setType(wantsImage ? "image/*" : "*/*");
                        if (p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        go = Intent.createChooser(pick, "");
                    }
                    startActivityForResult(go, REQ_FILE);
                } catch (Exception e) {
                    fileCb = null;
                    cb.onReceiveValue(null);
                    return false;
                }
                return true;
            }
        });

        Guard.start(this, web);
        if (HOURS) {
            askNotificationPermission();
            Reminder.sync(this);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_DAY, false)) {
            openDayPending = true;
            if (pageReady) openDaySoon();
        }
    }

    private void openDaySoon() {
        // the page needs a moment after load to read its data
        ui.postDelayed(() -> {
            if (!openDayPending) return;
            openDayPending = false;
            js("window.androidOpenDay&&window.androidOpenDay()");
        }, 700);
    }

    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 || WorkStore.remindAfterHours(this) <= 0) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        try {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VOICE) {
            String id = voiceId;
            voiceId = null;
            if (id == null) return;
            String text = "";
            if (res == RESULT_OK && data != null) {
                ArrayList<String> l = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (l != null && !l.isEmpty()) text = l.get(0);
            }
            js("window.voiceDone&&window.voiceDone(" + JSONObject.quote(id) + "," + JSONObject.quote(text) + ")");
            return;
        }
        if (req == REQ_OCR) {
            final String id = ocrId;
            ocrId = null;
            if (id == null) return;
            if (res != RESULT_OK || ocrUri == null) {
                ocrDone(id, "", "cancel");
                return;
            }
            try {
                InputImage img = InputImage.fromFilePath(this, ocrUri);
                TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                rec.process(img)
                        .addOnSuccessListener(t -> ocrDone(id, t.getText(), ""))
                        .addOnFailureListener(e -> ocrDone(id, "", "fail"));
            } catch (Exception e) {
                ocrDone(id, "", "fail");
            }
            return;
        }
        if (req != REQ_FILE || fileCb == null) return;
        Uri[] out = null;
        if (res == RESULT_OK) {
            if (data != null && data.getClipData() != null) {
                ClipData cd = data.getClipData();
                out = new Uri[cd.getItemCount()];
                for (int i = 0; i < cd.getItemCount(); i++) out[i] = cd.getItemAt(i).getUri();
            } else if (data != null && data.getData() != null) {
                out = new Uri[]{data.getData()};
            } else if (camUri != null) {
                out = new Uri[]{camUri};
            }
        }
        fileCb.onReceiveValue(out);
        fileCb = null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) {
            web.onResume();
            js("window.androidPing&&window.androidPing()");
        }
        WorkWidget.push(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.onPause();
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (web == null) {
            super.onBackPressed();
            return;
        }
        web.evaluateJavascript("(window.androidBack?window.androidBack():false)", v -> {
            if (!"true".equals(v)) MainActivity.super.onBackPressed();
        });
    }

    private void toast(final String m) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, m, Toast.LENGTH_LONG).show());
    }

    private void ocrDone(String id, String text, String err) {
        final String code = "window.ocrDone&&window.ocrDone(" + JSONObject.quote(id) + "," + JSONObject.quote(text)
                + "," + JSONObject.quote(err) + ")";
        ui.post(() -> js(code));
    }

    // ---------- location ----------

    private void cityDone(String id, String city, String err) {
        cityDone(id, city, err, 0, 0);
    }

    private void cityDone(String id, String city, String err, double lat, double lon) {
        final String code = "window.cityDone&&window.cityDone(" + JSONObject.quote(id) + "," + JSONObject.quote(city)
                + "," + JSONObject.quote(err) + "," + lat + "," + lon + ")";
        ui.post(() -> js(code));
    }

    private boolean hasLoc() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_LOC || cityId == null) return;
        String id = cityId;
        cityId = null;
        if (hasLoc()) fetchLocation(id);
        else cityDone(id, "", "denied");
    }

    private Location lastKnown(LocationManager lm) {
        Location best = null;
        try {
            for (String p : lm.getAllProviders()) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
        } catch (SecurityException ignored) {
        } catch (IllegalArgumentException ignored) {
        }
        return best;
    }

    /** a position this recent is good enough to name the city, so no need to wait for a new fix */
    private static final long FRESH_MS = 3 * 60 * 1000L;
    /** how long to wait for a new fix before falling back to the last known position */
    private static final long WAIT_MS = 10000L;

    /*
     * Fast location for the city name:
     * 1. a recent last-known position (any provider) is used at once;
     * 2. otherwise network (cell/Wi-Fi, a few seconds), fused and GPS are asked together
     *    and the first answer wins (GPS alone can take a minute from cold, e.g. inside a truck);
     * 3. after WAIT_MS the last known position is used, however old.
     */
    private void fetchLocation(final String id) {
        final LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (lm == null) {
            cityDone(id, "", "gps_off");
            return;
        }
        Location last = lastKnown(lm);
        if (last != null && System.currentTimeMillis() - last.getTime() < FRESH_MS) {
            geocode(id, last);
            return;
        }
        final java.util.List<String> provs = new java.util.ArrayList<>();
        for (String p : new String[]{LocationManager.NETWORK_PROVIDER, "fused", LocationManager.GPS_PROVIDER}) {
            try {
                if (lm.getAllProviders().contains(p) && lm.isProviderEnabled(p)) provs.add(p);
            } catch (Exception ignored) {
            }
        }
        if (provs.isEmpty()) {
            if (last != null) geocode(id, last);
            else cityDone(id, "", "gps_off");
            return;
        }
        final boolean[] done = {false};
        final android.os.CancellationSignal cancel = new android.os.CancellationSignal();
        final java.util.List<LocationListener> listeners = new java.util.ArrayList<>();
        final Runnable stop = () -> {
            cancel.cancel();
            for (LocationListener li : listeners) {
                try {
                    lm.removeUpdates(li);
                } catch (Exception ignored) {
                }
            }
        };
        final Runnable timeout = () -> {
            if (done[0]) return;
            done[0] = true;
            stop.run();
            Location l = lastKnown(lm);
            if (l != null) geocode(id, l);
            else cityDone(id, "", "timeout");
        };
        final java.util.function.Consumer<Location> got = l -> {
            if (l == null || done[0]) return;
            done[0] = true;
            ui.removeCallbacks(timeout);
            stop.run();
            geocode(id, l);
        };
        ui.postDelayed(timeout, WAIT_MS);
        int asked = 0;
        for (String prov : provs) {
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    lm.getCurrentLocation(prov, cancel, getMainExecutor(), got::accept);
                } else {
                    LocationListener li = new LocationListener() {
                        @Override
                        public void onLocationChanged(Location l) {
                            got.accept(l);
                        }

                        @Override
                        public void onStatusChanged(String p, int st, Bundle e) {
                        }

                        @Override
                        public void onProviderEnabled(String p) {
                        }

                        @Override
                        public void onProviderDisabled(String p) {
                        }
                    };
                    listeners.add(li);
                    lm.requestSingleUpdate(prov, li, Looper.getMainLooper());
                }
                asked++;
            } catch (SecurityException e) {
                // e.g. only coarse permission: GPS refused, network still works
            } catch (Exception ignored) {
            }
        }
        if (asked == 0 && !done[0]) {
            done[0] = true;
            ui.removeCallbacks(timeout);
            if (last != null) geocode(id, last);
            else cityDone(id, "", "denied");
        }
    }

    /** city names already looked up, by position rounded to about 1 km */
    private final java.util.Map<String, String> cityCache = new java.util.concurrent.ConcurrentHashMap<>();

    private void geocode(final String id, final Location l) {
        final String ck = Math.round(l.getLatitude() * 100) + "," + Math.round(l.getLongitude() * 100);
        String cached = cityCache.get(ck);
        if (cached != null) {
            cityDone(id, cached, "", l.getLatitude(), l.getLongitude());
            return;
        }
        new Thread(() -> {
            try {
                if (!Geocoder.isPresent()) throw new Exception("no geocoder");
                Geocoder g = new Geocoder(MainActivity.this, new Locale("he", "IL"));
                @SuppressWarnings("deprecation")
                List<Address> a = g.getFromLocation(l.getLatitude(), l.getLongitude(), 1);
                String city = "";
                if (a != null && !a.isEmpty()) {
                    Address x = a.get(0);
                    if (x.getLocality() != null) city = x.getLocality();
                    else if (x.getSubLocality() != null) city = x.getSubLocality();
                    else if (x.getSubAdminArea() != null) city = x.getSubAdminArea();
                    else if (x.getFeatureName() != null) city = x.getFeatureName();
                }
                if (city.isEmpty()) cityDone(id, "", "geocode", l.getLatitude(), l.getLongitude());
                else {
                    cityCache.put(ck, city);
                    cityDone(id, city, "", l.getLatitude(), l.getLongitude());
                }
            } catch (Exception e) {
                cityDone(id, "", "geocode", l.getLatitude(), l.getLongitude());
            }
        }).start();
    }

    // ---------- gallery ----------

    private boolean saveImageToGallery(String name, String b64, String mime) {
        try {
            String fn = safe(name);
            String rel = Environment.DIRECTORY_PICTURES + ("teudot".equals(BuildConfig.APP) ? "/Tudot" : "/WorkLog");
            byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
            android.content.ContentResolver cr = getContentResolver();
            Uri coll = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            Uri uri = null;
            // replace our own earlier copy of the same teuda instead of piling up copies
            try (android.database.Cursor cur = cr.query(coll, new String[]{MediaStore.Images.Media._ID},
                    MediaStore.Images.Media.DISPLAY_NAME + "=? AND " + MediaStore.Images.Media.RELATIVE_PATH + " LIKE ?",
                    new String[]{fn, rel + "%"}, null)) {
                if (cur != null && cur.moveToFirst()) uri = android.content.ContentUris.withAppendedId(coll, cur.getLong(0));
            } catch (Exception ignored) {
            }
            OutputStream os = null;
            if (uri != null) {
                try {
                    os = cr.openOutputStream(uri, "wt");
                } catch (Exception e) {
                    os = null;
                }
            }
            if (os == null) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, fn);
                v.put(MediaStore.Images.Media.MIME_TYPE, mime == null || mime.isEmpty() ? "image/jpeg" : mime);
                v.put(MediaStore.Images.Media.RELATIVE_PATH, rel);
                uri = cr.insert(coll, v);
                if (uri == null) return false;
                os = cr.openOutputStream(uri);
                if (os == null) return false;
            }
            os.write(bytes);
            os.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------- sharing ----------

    private File shareDir() {
        File d = new File(getCacheDir(), "share");
        if (d.exists()) {
            File[] old = d.listFiles();
            if (old != null) for (File f : old) f.delete();
        }
        d.mkdirs();
        return d;
    }

    private static String safe(String n) {
        String s = n == null ? "file" : n.replaceAll("[\\\\/:*?\"<>|]", "_");
        return s.isEmpty() ? "file" : s;
    }

    private void send(ArrayList<Uri> uris, String mime, String title) {
        send(uris, mime, title, null);
    }

    private void send(ArrayList<Uri> uris, String mime, String title, String pkg) {
        Intent i;
        if (uris.size() == 1) {
            i = new Intent(Intent.ACTION_SEND);
            i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        }
        i.setType(mime);
        if (title != null && !title.isEmpty()) {
            i.putExtra(Intent.EXTRA_SUBJECT, title);
            i.putExtra(Intent.EXTRA_TEXT, title);
        }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ClipData cd = ClipData.newRawUri("", uris.get(0));
        for (int k = 1; k < uris.size(); k++) cd.addItem(new ClipData.Item(uris.get(k)));
        i.setClipData(cd);
        if (pkg != null && !pkg.isEmpty()) {
            String[] pk = pkg.split(",");
            for (String one : pk) {
                if (getPackageManager().getLaunchIntentForPackage(one.trim()) != null) {
                    i.setPackage(one.trim());
                    try {
                        startActivity(i);
                        return;
                    } catch (Exception ignored) {
                        i.setPackage(null);
                    }
                }
            }
            MainActivity.this.toast(Tr.t(MainActivity.this, "WhatsApp לא נמצא — בחרו אפליקציה אחרת"));
        }
        Intent ch = Intent.createChooser(i, Tr.t(MainActivity.this, "שליחה"));
        ch.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(ch);
    }

    /** Functions the page can call. */
    public class Bridge {
        @JavascriptInterface
        public String workPress(String type) {
            String msg = WorkStore.press(MainActivity.this, "in".equals(type) ? "in" : "out");
            WorkWidget.push(MainActivity.this);
            return msg;
        }

        @JavascriptInterface
        public String drainWork() {
            return WorkStore.drain(MainActivity.this);
        }

        @JavascriptInterface
        public String getWorkState() {
            return WorkStore.state(MainActivity.this);
        }

        @JavascriptInterface
        public String getDriverInfo() {
            return Guard.driverJson(MainActivity.this);
        }

        @JavascriptInterface
        public void setWorkState(String in, String last) {
            try {
                WorkStore.setState(MainActivity.this, Long.parseLong(in), Long.parseLong(last));
                WorkWidget.push(MainActivity.this);
            } catch (Exception ignored) {
            }
        }

        /** Hours after arrival for the "forgot to finish?" reminder. 0 = off. */
        @JavascriptInterface
        public String getRemindHours() {
            return String.valueOf(WorkStore.remindAfterHours(MainActivity.this));
        }

        @JavascriptInterface
        public void setLang(String l) {
            if (l == null || l.equals(Tr.lang(MainActivity.this))) return;
            Tr.setLang(MainActivity.this, l);
            WorkWidget.push(MainActivity.this);
        }

        @JavascriptInterface
        public void setRemindHours(String h) {
            float v;
            try {
                v = Float.parseFloat(h);
            } catch (Exception e) {
                return;
            }
            if (!HOURS) return;
            WorkStore.setRemindAfterHours(MainActivity.this, v);
            WorkWidget.push(MainActivity.this);
            if (v > 0) runOnUiThread(MainActivity.this::askNotificationPermission);
        }

        /** Saves a JPEG/PNG (base64) into the phone's gallery, folder Pictures/WorkLog. Same name = replaced. */
        @JavascriptInterface
        public boolean saveImage(String name, String b64, String mime) {
            return saveImageToGallery(name, b64, mime);
        }

        @JavascriptInterface
        public void toast(String m) {
            MainActivity.this.toast(m);
        }

        @JavascriptInterface
        public void getCity(final String id) {
            runOnUiThread(() -> {
                if (hasLoc()) {
                    fetchLocation(id);
                } else {
                    cityId = id;
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
                }
            });
        }

        @JavascriptInterface
        public void scanText(final String id) {
            runOnUiThread(() -> {
                try {
                    File dir = new File(getCacheDir(), "cam");
                    dir.mkdirs();
                    File f = File.createTempFile("ocr", ".jpg", dir);
                    ocrUri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fp", f);
                    ocrId = id;
                    Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    cam.putExtra(MediaStore.EXTRA_OUTPUT, ocrUri);
                    cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivityForResult(cam, REQ_OCR);
                } catch (Exception e) {
                    ocrId = null;
                    ocrDone(id, "", "camera");
                }
            });
        }

        @JavascriptInterface
        public void voice(final String id) {
            runOnUiThread(() -> {
                try {
                    voiceId = id;
                    Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                    i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                    i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL");
                    i.putExtra(RecognizerIntent.EXTRA_PROMPT, Tr.t(MainActivity.this, "דברו עכשיו"));
                    startActivityForResult(i, REQ_VOICE);
                } catch (Exception e) {
                    voiceId = null;
                    js("window.voiceDone&&window.voiceDone(" + JSONObject.quote(id) + ",'','none')");
                }
            });
        }

        /** files: JSON array of {name, mime, b64}. */
        @JavascriptInterface
        public boolean shareFiles(String files, final String title) {
            return shareFilesTo(files, title, "");
        }

        @JavascriptInterface
        public boolean sharePdf(String name, String pages, final String title) {
            return sharePdfTo(name, pages, title, "");
        }

        @JavascriptInterface
        public boolean shareFilesTo(String files, final String title, final String pkg) {
            try {
                JSONArray a = new JSONArray(files);
                File dir = shareDir();
                final ArrayList<Uri> uris = new ArrayList<>();
                String mime = null;
                for (int k = 0; k < a.length(); k++) {
                    JSONObject o = a.getJSONObject(k);
                    File f = new File(dir, safe(o.optString("name", "file" + k)));
                    FileOutputStream os = new FileOutputStream(f);
                    os.write(Base64.decode(o.getString("b64"), Base64.DEFAULT));
                    os.close();
                    uris.add(FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fp", f));
                    String m = o.optString("mime", "image/jpeg");
                    mime = mime == null || mime.equals(m) ? m : "*/*";
                }
                if (uris.isEmpty()) return false;
                final String mm = mime;
                runOnUiThread(() -> send(uris, mm, title, pkg));
                return true;
            } catch (Exception e) {
                MainActivity.this.toast(Tr.t(MainActivity.this, "השליחה נכשלה"));
                return false;
            }
        }

        /** pages: JSON array of base64 images; each becomes one A4 page. */
        @JavascriptInterface
        public boolean sharePdfTo(String name, String pages, final String title, final String pkg) {
            try {
                JSONArray a = new JSONArray(pages);
                PdfDocument doc = new PdfDocument();
                Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
                for (int k = 0; k < a.length(); k++) {
                    byte[] bytes = Base64.decode(a.getString(k), Base64.DEFAULT);
                    Bitmap bm = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    if (bm == null) continue;
                    int pw = 595, ph = 842, m = 18;
                    PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder(pw, ph, k + 1).create());
                    Canvas c = page.getCanvas();
                    c.drawColor(Color.WHITE);
                    float sc = Math.min((pw - 2f * m) / bm.getWidth(), (ph - 2f * m) / bm.getHeight());
                    int w = Math.round(bm.getWidth() * sc), h = Math.round(bm.getHeight() * sc);
                    int x = (pw - w) / 2, y = m;
                    c.drawBitmap(bm, null, new Rect(x, y, x + w, y + h), paint);
                    doc.finishPage(page);
                    bm.recycle();
                }
                File f = new File(shareDir(), safe(name));
                FileOutputStream os = new FileOutputStream(f);
                doc.writeTo(os);
                os.close();
                doc.close();
                final ArrayList<Uri> uris = new ArrayList<>();
                uris.add(FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fp", f));
                runOnUiThread(() -> send(uris, "application/pdf", title, pkg));
                return true;
            } catch (Exception e) {
                MainActivity.this.toast(Tr.t(MainActivity.this, "יצירת PDF נכשלה"));
                return false;
            }
        }

        /** Work hours app: keeps a copy of the old delivery notes for the delivery notes app to read once. */
        @JavascriptInterface
        public boolean writeExport(String text) {
            if (!HOURS) return false;
            try {
                File f = new File(getFilesDir(), ExportProvider.FILE);
                File dir = f.getParentFile();
                if (dir != null && !dir.exists() && !dir.mkdirs()) return false;
                File tmp = new File(dir, "teudot.json.tmp");
                FileOutputStream os = new FileOutputStream(tmp);
                os.write(text.getBytes(StandardCharsets.UTF_8));
                os.close();
                return tmp.renameTo(f);
            } catch (Exception e) {
                return false;
            }
        }

        /** Delivery notes app: reads that copy from the work hours app. "" when it isn't there (yet). */
        @JavascriptInterface
        public String readImport() {
            if (HOURS) return "";
            try {
                InputStream in = getContentResolver().openInputStream(Uri.parse("content://com.olro.worklog.export/teudot.json"));
                if (in == null) return "";
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                in.close();
                return out.toString("UTF-8");
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public boolean saveFile(String name, String text) {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(MediaStore.Downloads.MIME_TYPE, "application/json");
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return false;
                OutputStream os = getContentResolver().openOutputStream(uri);
                if (os == null) return false;
                os.write(text.getBytes(StandardCharsets.UTF_8));
                os.close();
                MainActivity.this.toast(Tr.t(MainActivity.this, "הגיבוי נשמר בתיקיית ההורדות: ") + name);
                return true;
            } catch (Exception e) {
                MainActivity.this.toast(Tr.t(MainActivity.this, "שמירת הגיבוי נכשלה"));
                return false;
            }
        }
    }
}
