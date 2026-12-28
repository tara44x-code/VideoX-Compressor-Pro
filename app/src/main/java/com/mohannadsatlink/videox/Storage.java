package com.mohannadsatlink.videox;

import android.content.Context;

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

    /** يحذف بقايا العمليات التي أُغلق التطبيق أثناءها. تُستدعى فقط عندما لا توجد معالجة شغالة. */
    static void deleteLeftovers(Context context) {
        File[] files = outputDir(context).listFiles((dir, name) -> name.startsWith(".videox_") || name.startsWith(".normalize_") || name.startsWith(".transition_"));
        if (files != null) for (File file : files) file.delete();
    }

    static String mime(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.US);
        return n.endsWith(".webm") ? "video/webm" : n.endsWith(".3gp") ? "video/3gpp" : n.endsWith(".mkv") ? "video/x-matroska" : n.endsWith(".mov") ? "video/quicktime" : n.endsWith(".avi") ? "video/x-msvideo"
                : n.endsWith(".mp3") ? "audio/mpeg" : n.endsWith(".wav") ? "audio/wav" : n.endsWith(".aac") ? "audio/aac" : n.endsWith(".m4a") ? "audio/mp4" : n.endsWith(".ogg") ? "audio/ogg" : "video/mp4";
    }
}
