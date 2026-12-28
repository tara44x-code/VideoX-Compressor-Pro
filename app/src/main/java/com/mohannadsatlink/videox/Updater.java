package com.mohannadsatlink.videox;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** يفحص آخر إصدار منشور على GitHub وينزله. أندرويد نفسه يرفض التثبيت إذا اختلف مفتاح التوقيع. */
final class Updater {
    private static final String API = "https://api.github.com/repos/tara44x-code/VideoX-Compressor-Pro/releases/latest";
    private static final String DOWNLOADS = MainActivity.PROJECT_URL + "/releases/download/";
    private static volatile boolean busy;
    private Updater() {}

    static boolean automatic(MainActivity a) { return a.getPreferences(MainActivity.MODE_PRIVATE).getBoolean("auto_update", true); }
    static void setAutomatic(MainActivity a, boolean on) { a.getPreferences(MainActivity.MODE_PRIVATE).edit().putBoolean("auto_update", on).apply(); }

    /** مرة كل يوم كحد أقصى، وبصمت إذا لا يوجد إنترنت أو تحديث. */
    static void checkDaily(MainActivity a) {
        SharedPreferences prefs = a.getPreferences(MainActivity.MODE_PRIVATE); long now = System.currentTimeMillis();
        if (!automatic(a) || now - prefs.getLong("last_update_check", 0) < 24L * 60 * 60 * 1000) return;
        prefs.edit().putLong("last_update_check", now).apply(); check(a, false);
    }

    static void check(MainActivity a, boolean manual) {
        if (busy) return; busy = true; if (manual) a.toast("جاري التحقق من التحديثات…");
        new Thread(() -> {
            String message = null; String[] found = null;
            try {
                HttpURLConnection c = connect(API); int code = c.getResponseCode();
                if (code == 404) message = "لا يوجد إصدار منشور بعد";
                else if (code != 200) message = "تعذر التحقق الآن (رمز " + code + ")";
                else {
                    ByteArrayOutputStream text = new ByteArrayOutputStream(); try (InputStream in = c.getInputStream()) { copy(in, text, 0, null); }
                    JSONObject release = new JSONObject(new String(text.toByteArray(), StandardCharsets.UTF_8)); String tag = release.getString("tag_name"), url = null; JSONArray assets = release.getJSONArray("assets");
                    for (int i = 0; i < assets.length(); i++) { String link = assets.getJSONObject(i).getString("browser_download_url"); if (link.endsWith(".apk") && link.startsWith(DOWNLOADS)) url = link; }
                    if (!FrameMath.newer(tag, a.appVersion())) message = "تطبيقك على آخر إصدار";
                    else if (url == null) message = "الإصدار " + tag + " منشور لكن بدون ملف APK";
                    else { String notes = release.optString("body", ""); found = new String[]{tag, url, notes.length() > 500 ? notes.substring(0, 500) + "…" : notes}; }
                }
                c.disconnect();
            } catch (Exception e) { Log.w("VideoX", "update check failed", e); message = "تعذر التحقق. تأكد من الإنترنت"; }
            busy = false; String text = message; String[] release = found;
            a.ui.post(() -> { if (a.isFinishing() || a.isDestroyed()) return; if (release != null) offer(a, release); else if (manual) a.toast(text); });
        }).start();
    }

    private static void offer(MainActivity a, String[] release) {
        if (ProcessingService.running) return;
        new AlertDialog.Builder(a).setTitle("تحديث جديد " + VideoInfo.ltr(release[0])).setMessage(release[2].isEmpty() ? "يتوفر إصدار أحدث من التطبيق." : release[2])
                .setPositiveButton("تحديث الآن", (d, w) -> download(a, release[1])).setNegativeButton("لاحقاً", null).show();
    }

    private static void download(MainActivity a, String url) {
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            a.toast("اسمح للتطبيق بتثبيت التحديثات، ثم ارجع واضغط تحديث");
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))); return;
        }
        boolean[] stop = {false}; AlertDialog dialog = new AlertDialog.Builder(a).setTitle("تنزيل التحديث").setMessage("0%").setCancelable(false).setNegativeButton("إلغاء", (d, w) -> stop[0] = true).create(); dialog.show();
        new Thread(() -> {
            File apk = new File(Storage.outputDir(a), ".videox_update.apk"); String error = null;
            try {
                HttpURLConnection c = connect(url); if (c.getResponseCode() != 200) throw new Exception("رمز " + c.getResponseCode()); long total = c.getContentLengthLong();
                try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(apk)) { copy(in, out, total, p -> { if (stop[0]) throw new InterruptedException(); a.ui.post(() -> dialog.setMessage(VideoInfo.ltr(p + "%"))); }); }
                if (total > 0 && apk.length() != total) throw new Exception("الملف ناقص");
                PackageInfo info = a.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
                if (info == null || !"com.mohannadsatlink.videox".equals(info.packageName)) throw new Exception("الملف ليس تحديثاً لهذا التطبيق");
            } catch (InterruptedException cancelled) { apk.delete(); error = "تم إلغاء التنزيل"; }
            catch (Exception e) { apk.delete(); error = "تعذر تنزيل التحديث: " + a.clean(e); }
            String result = error;
            a.ui.post(() -> { if (a.isFinishing() || a.isDestroyed()) return; dialog.dismiss(); if (result != null) a.toast(result); else a.open(apk); });
        }).start();
    }

    private interface Percent { void at(int percent) throws InterruptedException; }
    private static HttpURLConnection connect(String url) throws Exception { HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(); c.setConnectTimeout(12_000); c.setReadTimeout(20_000); c.setRequestProperty("User-Agent", "VideoX-Compressor-Pro"); return c; }
    private static void copy(InputStream in, OutputStream out, long total, Percent percent) throws Exception {
        byte[] buffer = new byte[65536]; long done = 0; int n, last = -1;
        while ((n = in.read(buffer)) > 0) { out.write(buffer, 0, n); done += n; int p = total > 0 ? (int) (done * 100 / total) : 0; if (percent != null && p != last) { last = p; percent.at(p); } }
    }
}
