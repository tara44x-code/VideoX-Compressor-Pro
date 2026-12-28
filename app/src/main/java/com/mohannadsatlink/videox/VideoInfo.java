package com.mohannadsatlink.videox;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.util.Locale;

final class VideoInfo {
    final Uri uri;
    String name = "video";
    long size;
    long durationMs;
    int width;
    int height;
    int bitrateKbps;
    float frameRate;
    boolean hasAudio;
    boolean hdr;
    boolean pq;
    /** مصفوفة الألوان ومداها بأسماء FFmpeg. */
    String matrix = "bt709", range = "tv";
    String mime = "video";

    VideoInfo(Context context, Uri uri) throws Exception {
        this.uri = uri;
        ContentResolver cr = context.getContentResolver();
        try (Cursor c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int si = c.getColumnIndex(OpenableColumns.SIZE);
                if (ni >= 0 && c.getString(ni) != null) name = c.getString(ni);
                if (si >= 0 && !c.isNull(si)) size = c.getLong(si);
            }
        }
        if ("file".equals(uri.getScheme())) { java.io.File file = new java.io.File(uri.getPath()); name = file.getName(); size = file.length(); }
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(context, uri);
            durationMs = parse(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            width = (int) parse(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            height = (int) parse(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            bitrateKbps = (int)(parse(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)) / 1000);
            hasAudio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null;
            String detected=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE); if(detected!=null)mime=detected;
            int rotation = (int) parse(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
            if (rotation == 90 || rotation == 270) { int t = width; width = height; height = t; }
        } finally { r.release(); }
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context, uri, null);
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String type = format.getString(MediaFormat.KEY_MIME);
                if (type == null || !type.startsWith("video/")) continue;
                hdr = VideoTranscoder.isHdr(format);
                pq = format.containsKey(MediaFormat.KEY_COLOR_TRANSFER) && format.getInteger(MediaFormat.KEY_COLOR_TRANSFER) == MediaFormat.COLOR_TRANSFER_ST2084;
                int standard = format.containsKey(MediaFormat.KEY_COLOR_STANDARD) ? format.getInteger(MediaFormat.KEY_COLOR_STANDARD) : 0;
                if (standard == MediaFormat.COLOR_STANDARD_BT601_NTSC || standard == MediaFormat.COLOR_STANDARD_BT601_PAL || standard == 0 && Math.max(width, height) < 1280) matrix = "bt601";
                if (format.containsKey(MediaFormat.KEY_COLOR_RANGE) && format.getInteger(MediaFormat.KEY_COLOR_RANGE) == MediaFormat.COLOR_RANGE_FULL) range = "pc";
                if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) frameRate = format.getInteger(MediaFormat.KEY_FRAME_RATE);
                break;
            }
        } catch (Exception ignored) { /* الفريمات للعرض فقط */ } finally { extractor.release(); }
    }

    private static long parse(String value) {
        try { return value == null ? 0 : Long.parseLong(value); }
        catch (NumberFormatException e) { return 0; }
    }

    String details() {
        return width + " × " + height + "  •  " + time(durationMs) + "  •  " + bytes(size);
    }

    String technicalDetails(){String fps=frameRate>0?String.format(Locale.US,"%.1f FPS",frameRate):"FPS تلقائي";String kb=bitrateKbps>0?bitrateKbps+" kbps":"kbps تلقائي";return kb+"  •  "+fps+"  •  "+mime.replace("video/","").toUpperCase(Locale.US)+(hdr?"  •  HDR":"");}

    /** يعزل الأرقام اللاتينية حتى لا ينعكس ترتيبها داخل جملة عربية. */
    static String ltr(String text) { return "\u2066" + text + "\u2069"; }

    static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    static String timePrecise(long ms) {
        long safe = Math.max(0, ms);
        long totalSeconds = safe / 1000;
        return String.format(Locale.US, "%02d:%02d.%03d", totalSeconds / 60, totalSeconds % 60, safe % 1000);
    }

    static String bytes(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format(Locale.US, "%.1f KB", n / 1024f);
        if (n < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", n / 1048576f);
        return String.format(Locale.US, "%.2f GB", n / 1073741824f);
    }
}
