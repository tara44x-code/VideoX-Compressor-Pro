package com.mohannadsatlink.videox;

/** حسابات الأبعاد والفريمات والـ bitrate. بدون أي اعتماد على أندرويد حتى يمكن اختبارها على الحاسبة. */
final class FrameMath {
    private FrameMath() {}

    /** أبعاد الناتج كما يراها المشاهد (بعد التدوير)، بدون تكبير المصدر. shortEdge=0 يعني الدقة الأصلية. */
    static int[] displaySize(int codedW, int codedH, int rotation, String aspect, int shortEdge) {
        boolean swap = rotation == 90 || rotation == 270;
        double w = swap ? codedH : codedW, h = swap ? codedW : codedH;
        double ratio = "1:1".equals(aspect) ? 1d : "9:16".equals(aspect) ? 9d / 16 : "16:9".equals(aspect) ? 16d / 9 : 0;
        if (ratio > 0) { if (w / h > ratio) w = h * ratio; else h = w / ratio; }
        double scale = shortEdge > 0 ? Math.min(1d, shortEdge / Math.min(w, h)) : 1d;
        return new int[]{even(w * scale), even(h * scale)};
    }

    /**
     * إحداثيات الخامة لزوايا الإخراج بالترتيب: أسفل يسار، أسفل يمين، أعلى يسار، أعلى يمين.
     * rotation هو التدوير المطلوب تثبيته داخل الصورة باتجاه عقارب الساعة.
     */
    static float[] textureCorners(int codedW, int codedH, int rotation, int outW, int outH) {
        boolean swap = rotation == 90 || rotation == 270;
        float source = swap ? codedH / (float) codedW : codedW / (float) codedH;
        float output = outW / (float) outH;
        float visibleX = 1f, visibleY = 1f;
        if (Math.abs(source - output) > .01f) { if (source > output) visibleX = output / source; else visibleY = source / output; }
        float[] result = new float[8];
        float[][] corners = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
        for (int i = 0; i < 4; i++) {
            float x = corners[i][0] * visibleX, y = corners[i][1] * visibleY, sx, sy;
            if (rotation == 90) { sx = -y; sy = x; }
            else if (rotation == 180) { sx = -x; sy = -y; }
            else if (rotation == 270) { sx = y; sy = -x; }
            else { sx = x; sy = y; }
            result[i * 2] = (sx + 1f) / 2f; result[i * 2 + 1] = (sy + 1f) / 2f;
        }
        return result;
    }

    /** دقائق:ثوانٍ.عُشر، ومع الساعات عند الحاجة. */
    static String clock(long ms) {
        long tenths = Math.max(0, ms + 50) / 100, s = tenths / 10;
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d.%d", s / 3600, s / 60 % 60, s % 60, tenths % 10) : String.format(java.util.Locale.US, "%02d:%02d.%d", s / 60, s % 60, tenths % 10);
    }

    /** يقبل 83.5 و1:23.5 و0:01:23. يرجع ‎-1 إذا النص غير صحيح. */
    static long parseClock(String text) {
        try {
            String[] parts = latinDigits(text).split(":"); if (parts.length > 3) return -1; double seconds = 0;
            for (int i = 0; i < parts.length; i++) { double v = Double.parseDouble(parts[i]); if (v < 0 || i > 0 && v >= 60) return -1; seconds = seconds * 60 + v; }
            return Math.round(seconds * 1000);
        } catch (NumberFormatException e) { return -1; }
    }

    /** مستوى الصوت من 0 إلى 1 عند لحظة معينة مع الدخول والخروج التدريجي. */
    static float fade(long atMs, long lengthMs, long fadeInMs, long fadeOutMs) {
        float in = fadeInMs > 0 ? atMs / (float) fadeInMs : 1f, out = fadeOutMs > 0 ? (lengthMs - atMs) / (float) fadeOutMs : 1f;
        return Math.max(0f, Math.min(1f, Math.min(in, out)));
    }

    /** عدد المقاطع عند التقسيم. باقٍ أقل من نصف ثانية ينضم للمقطع الأخير بدل ملف شبه فارغ. */
    static int parts(long totalMs, long partMs) { return (int) Math.max(1, (totalMs + partMs - 500) / partMs); }

    /** هل الإصدار المنشور أحدث؟ مثال: v5.10 أحدث من 5.9.1 */
    static boolean newer(String published, String installed) {
        String[] a = published.replaceAll("[^0-9.]", "").split("\\."), b = installed.replaceAll("[^0-9.]", "").split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length && !a[i].isEmpty() ? Integer.parseInt(a[i]) : 0, y = i < b.length && !b[i].isEmpty() ? Integer.parseInt(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    static boolean frameDue(long ptsUs, long dueUs) { return ptsUs + 1000 >= dueUs; }

    /** موعد الفريم التالي على شبكة ثابتة، حتى لا يتحول طلب 24 فريماً إلى 15. */
    static long nextDue(long ptsUs, long dueUs, long intervalUs) {
        long next = dueUs + intervalUs;
        return next <= ptsUs ? ptsUs + intervalUs : next;
    }

    /** قوة الضغط: كل مستوى يحدد حجماً من الأصل وأقصى دقة. */
    enum Level {
        HIGH(.25f, 720), MEDIUM(.50f, 1080), LOW(.75f, 0);
        final float ratio; final int maxEdge;
        Level(float ratio, int maxEdge) { this.ratio = ratio; this.maxEdge = maxEdge; }
    }

    static final class Plan {
        long targetBytes; int shortEdge, frameRate, videoBitrate;
    }

    /**
     * يختار الدقة والفريمات المناسبة للحجم المطلوب. إذا كانت البتات قليلة على الدقة تنزل الدقة درجة،
     * لأن 480p نظيفة أوضح من 720p مليئة بالمربعات.
     */
    static Plan plan(long targetBytes, int maxEdge, long durationMs, int width, int height, float fps, int audioKbps) {
        Plan p = new Plan(); p.targetBytes = targetBytes;
        p.videoBitrate = targetBitrate(targetBytes, durationMs, audioKbps * 1000);
        int source = Math.min(width, height); double rate = fps > 0 ? fps : 30;
        if (maxEdge == 0) return p;
        if (rate > 31) { p.frameRate = 30; rate = 30; }
        double pixels = (double) width * height; int edge = Math.min(source, maxEdge);
        for (int step : new int[]{edge, 1080, 720, 540, 480, 360}) {
            if (step > edge) continue;
            edge = step; double scale = step / (double) source;
            if (p.videoBitrate / (pixels * scale * scale * rate) >= .045) break;
        }
        p.shortEdge = edge < source ? edge : 0;
        return p;
    }

    /** null عندما يكون حجم الأصل غير معروف. */
    static Plan plan(Level level, long sourceBytes, long durationMs, int width, int height, float fps, int audioKbps) {
        return sourceBytes <= 0 ? null : plan((long) (sourceBytes * level.ratio), level.maxEdge, durationMs, width, height, fps, audioKbps);
    }

    /** معدل البت عندما لا يحدد المستخدم حجماً أو معدلاً: نسبة من الأصل، وتقل مع تصغير الدقة. */
    static int autoBitrate(float ratio, long sourceBitrate, long sourcePixels, long outputPixels) {
        double base = sourceBitrate > 0 ? sourceBitrate : sourcePixels * 30d * .1d;
        double shrink = sourcePixels > 0 && outputPixels > 0 ? Math.min(1d, Math.pow(outputPixels / (double) sourcePixels, .75)) : 1d;
        return (int) Math.max(300_000, Math.min(60_000_000, base * ratio * shrink));
    }

    /** معدل الفيديو للوصول لحجم محدد، بعد طرح الصوت وهامش الحاوية. */
    static int targetBitrate(long targetBytes, long durationMs, int audioBitsPerSecond) {
        long total = targetBytes * 8_000 / Math.max(1, durationMs);
        return (int) Math.max(150_000, Math.min(60_000_000, total * 97 / 100 - audioBitsPerSecond));
    }

    static int even(double value) { return Math.max(2, (int) Math.round(value) & ~1); }

    /** يحول الأرقام العربية ٠-٩ والفاصلة العربية إلى صيغة يفهمها Double.parseDouble. */
    static String latinDigits(String value) {
        StringBuilder out = new StringBuilder();
        for (char c : value.trim().toCharArray()) {
            int digit = Character.digit(c, 10);
            out.append(digit >= 0 ? (char) ('0' + digit) : c == '٫' || c == ',' || c == '،' ? '.' : c);
        }
        return out.toString();
    }
}
