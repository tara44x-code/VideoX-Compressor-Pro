package com.mohannadsatlink.videox;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.util.Locale;

final class Storage {
    private Storage() {}

    static File outputDir(Context context) {
        File dir = context.getExternalFilesDir("Movies");
        if (dir == null) dir = new File(context.getFilesDir(), "Movies");
        dir.mkdirs();
        return dir;
    }

    static final class Meta { String name = "ملف"; long size; }

    static Meta meta(Context context, Uri uri) {
        Meta meta = new Meta();
        if ("file".equals(uri.getScheme())) { File file = new File(uri.getPath()); meta.name = file.getName(); meta.size = file.length(); return meta; }
        try (Cursor c = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) { int n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME), s = c.getColumnIndex(OpenableColumns.SIZE); if (n >= 0 && c.getString(n) != null) meta.name = c.getString(n); if (s >= 0) meta.size = c.getLong(s); }
        } catch (Exception ignored) { /* الاسم للعرض فقط */ }
        return meta;
    }

    /** اسم يكتبه المستخدم أو اسم فولدر: يبقى كما هو، عدا الرموز التي ترفضها أنظمة الملفات. */
    static String cleanName(String name) {
        String clean = (name == null ? "" : name).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim().replaceAll("^\\.+", "").replaceAll("[. ]+$", "");
        if (clean.length() > 60) clean = clean.substring(0, 60).trim();
        return clean.isEmpty() ? "VideoX" : clean;
    }
    static String withoutExtension(String name) { return name.replaceAll("(?i)\\.[a-z0-9]{2,5}$", ""); }

    static String safeName(String name) { return name.replaceAll("(?i)\\.[a-z0-9]{2,5}$", "").replaceAll("[^a-zA-Z0-9._\u0600-\u06ff-]+", "_"); }

    /** يحذف بقايا العمليات التي أُغلق التطبيق أثناءها. تُستدعى فقط عندما لا توجد معالجة شغالة. */
    static void deleteLeftovers(Context context) {
        File[] files = outputDir(context).listFiles((dir, name) -> name.startsWith(".videox_") || name.startsWith(".normalize_") || name.startsWith(".transition_"));
        if (files != null) for (File file : files) file.delete();
    }

    static String mime(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.US);
        return n.endsWith(".jpg") ? "image/jpeg" : n.endsWith(".webp") ? "image/webp" : n.endsWith(".gif") ? "image/gif" : n.endsWith(".apk") ? "application/vnd.android.package-archive" : n.endsWith(".webm") ? "video/webm" : n.endsWith(".3gp") ? "video/3gpp" : n.endsWith(".mkv") ? "video/x-matroska" : n.endsWith(".mov") ? "video/quicktime" : n.endsWith(".avi") ? "video/x-msvideo"
                : n.endsWith(".mp3") ? "audio/mpeg" : n.endsWith(".wav") ? "audio/wav" : n.endsWith(".aac") ? "audio/aac" : n.endsWith(".m4a") ? "audio/mp4" : n.endsWith(".ogg") ? "audio/ogg" : "video/mp4";
    }
}
