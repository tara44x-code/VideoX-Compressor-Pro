package com.mohannadsatlink.videox;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** يشغّل كل أدوات التطبيق على مقاطع حقيقية عبر خدمة الخلفية نفسها، ثم يفحص الملفات الناتجة. بدون مكتبات خارجية. */
public final class SelfTest extends Instrumentation {
    private interface Check { void run(File output) throws Exception; }
    private final StringBuilder report = new StringBuilder();
    private int passed, failed;
    private Context app;

    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    @Override public void onStart() {
        super.onStart();
        app = getTargetContext();
        Bundle result = new Bundle();
        try {
            for (String name : new String[]{"land.mp4", "port.mp4", "silent.mp4", "hdr.mp4"}) copy(name);
            startActivitySync(new Intent().setClassName(app.getPackageName(), MainActivity.class.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            shots();
            all();
        } catch (Throwable e) { failed++; line("CRASH " + Log.getStackTraceString(e)); }
        result.putString("stream", "\n" + report + "\nSELFTEST passed=" + passed + " failed=" + failed + "\n");
        finish(failed == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    /** صور للشاشات حتى تُراجع الواجهة بالعين. */
    private void shots() throws Exception {
        Thread.sleep(2500); shot("home");
        for (String name : new String[]{"land.mp4", "hdr.mp4"}) {
            app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(uri(name))).setClassName(app.getPackageName(), MainActivity.class.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Thread.sleep(4000); getUiAutomation().executeShellCommand("input swipe 500 1700 500 500 300").close(); Thread.sleep(1500); shot(name.replace(".mp4", ""));
        }
    }
    private void shot(String name) throws Exception {
        Bitmap b = getUiAutomation().takeScreenshot(); if (b == null) return;
        try (FileOutputStream out = new FileOutputStream(new File(app.getExternalFilesDir(null), "shot_" + name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }

    private void all() throws Exception {
        VideoInfo land = info(input("land.mp4"));
        for (FrameMath.Level level : FrameMath.Level.values()) {
            FrameMath.Plan plan = FrameMath.plan(level, land.size, land.durationMs, land.width, land.height, land.frameRate, 128);
            job("compress " + level, video("land.mp4", "MP4_AVC").putExtra("target", plan.targetBytes).putExtra("shortEdge", plan.shortEdge).putExtra("frameRate", plan.frameRate), ".mp4", f -> {
                line("   size " + f.length() + " / target " + plan.targetBytes + " / original " + land.size);
                near("size vs target", f.length(), plan.targetBytes, plan.targetBytes * .15); media(f, 6000, true, true);
            });
        }
        job("compress portrait", video("port.mp4", "MP4_AVC").putExtra("ratio", .5f), ".mp4", f -> { media(f, 3000, true, true); upright(f, 720, 1280); });
        job("portrait to WebM", video("port.mp4", "WEBM_VP8").putExtra("ratio", .5f), ".webm", f -> { media(f, 3000, true, true); upright(f, 720, 1280); });
        job("portrait to MKV", video("port.mp4", "FFMPEG_MKV").putExtra("ratio", .5f), ".mkv", f -> { media(f, 3000, true, true); upright(f, 720, 1280); });
        job("trim keeps resolution", video("land.mp4", "MP4_AVC").putExtra("start", 1000L).putExtra("end", 3000L), ".mp4", f -> { media(f, 2000, true, true); is(info(f).height == 720, "height " + info(f).height); });
        job("24 fps", video("land.mp4", "MP4_AVC").putExtra("frameRate", 24).putExtra("ratio", .5f), ".mp4", f -> near("frames", frames(f), 144, 4));
        job("mute", video("land.mp4", "MP4_AVC").putExtra("audio", false).putExtra("ratio", .5f), ".mp4", f -> media(f, 6000, true, false));
        for (String[] format : new String[][]{{"3GP_AVC", ".3gp"}, {"FFMPEG_MOV", ".mov"}}) job("convert " + format[0], video("land.mp4", format[0]).putExtra("ratio", .5f), format[1], f -> media(f, 6000, true, true));
        job("convert AVI", video("land.mp4", "FFMPEG_AVI").putExtra("ratio", .5f), ".avi", f -> is(f.length() > 100_000, "size " + f.length()));
        for (String format : new String[]{"MP3", "WAV", "AAC", "M4A", "OGG"}) job("extract " + format, audio("land.mp4", format), "." + format.toLowerCase(), f -> media(f, format.equals("AAC") ? -1 : 6000, false, true));
        job("extract MP3 part, louder", audio("land.mp4", "MP3").putExtra("start", 1000L).putExtra("end", 4000L).putExtra("gain", 2f), ".mp3", f -> media(f, 3000, false, true));
        fails("MP3 from silent video", audio("silent.mp4", "MP3"), ".mp3");
        String[] mixed = {uri("land.mp4"), uri("silent.mp4"), uri("port.mp4")};
        job("merge mixed", new Intent().putExtra("jobKind", "merge").putExtra("inputs", mixed), ".mp4", f -> { media(f, 12000, true, true); is(info(f).width == 1280, "width " + info(f).width); });
        job("merge fade", new Intent().putExtra("jobKind", "merge").putExtra("inputs", mixed).putExtra("fade", true), ".mp4", f -> media(f, 10000, true, true));
        job("merge same", new Intent().putExtra("jobKind", "merge").putExtra("inputs", new String[]{uri("port.mp4"), uri("port.mp4")}), ".mp4", f -> { media(f, 6000, true, true); upright(f, 720, 1280); });
        for (int visual = 1; visual <= 3; visual++) job("studio visual " + visual, studio().putExtra("visual", visual).putExtra("studioAudio", visual), ".mp4", f -> { media(f, 3000, true, null); upright(f, 720, 1280); });
        job("studio slow", studio().putExtra("speed", .5f), ".mp4", f -> media(f, 6000, true, true));
        line("HDR detected: " + info(input("hdr.mp4")).hdr + ", device can keep HDR: " + VideoTranscoder.canKeepHdr());
        is(info(input("hdr.mp4")).hdr, "hdr.mp4 not detected as HDR");
        job("HDR to SDR", video("hdr.mp4", "MP4_AVC").putExtra("ratio", .8f), ".mp4", f -> { media(f, 2000, true, true); is(!info(f).hdr, "still HDR"); colors(f); });
        toneMapFallback();
        legacy();
        batch();
    }

    private void toneMapFallback() throws Exception {
        File f = new File(Storage.outputDir(app), "selftest_tonemap.mp4");
        try {
            VideoTranscoder.Options o = new VideoTranscoder.Options(); VideoInfo i = info(input("hdr.mp4"));
            new FfmpegTranscoder(app, new java.util.concurrent.atomic.AtomicBoolean()).hdrVideo(Uri.parse(uri("hdr.mp4")), f, o, i, i.durationMs, p -> {});
            media(f, 2000, true, false); colors(f); passed++; line("PASS HDR software fallback");
        } catch (Throwable e) { failed++; line("FAIL HDR software fallback: " + e); }
        f.delete();
    }

    /** مسار هواتف 32-bit: بدون FFmpeg، يُستدعى مباشرة لأن المحاكي 64-bit. */
    private void legacy() {
        java.util.concurrent.atomic.AtomicBoolean go = new java.util.concurrent.atomic.AtomicBoolean(); Uri land = Uri.parse(uri("land.mp4"));
        for (String kind : new String[]{"mp3", "wav", "mp4"}) {
            File f = new File(Storage.outputDir(app), "selftest_legacy." + kind);
            try {
                if (kind.equals("mp3")) new Mp3Transcoder(app, go).convert(land, f, 128, 0, 0, 6000, 1f, p -> {});
                else if (kind.equals("wav")) new WavTranscoder(app, go).convert(land, f, 48000, 0, 6000, 1f, p -> {});
                else { VideoTranscoder.Options o = new VideoTranscoder.Options(); o.ratio = .5f; new VideoTranscoder(app, go).transcode(land, f, o, p -> {}); }
                media(f, 6000, kind.equals("mp4"), true); passed++; line("PASS 32-bit path " + kind);
            } catch (Throwable e) { failed++; line("FAIL 32-bit path " + kind + ": " + e); }
            f.delete();
        }
    }

    private void batch() throws Exception {
        File dir = new File(Storage.outputDir(app), "selftest_batch"); dir.mkdirs();
        run(new Intent().putExtra("jobKind", "batch").putExtra("inputs", new String[]{uri("land.mp4"), "content://missing/file.mp4", uri("port.mp4")}).putExtra("outputDir", dir.getPath()).putExtra("level", "HIGH"));
        File[] files = dir.listFiles(); boolean ok = files != null && files.length == 2;
        if (ok) passed++; else failed++; line((ok ? "PASS" : "FAIL") + " batch keeps good files when one fails: " + (files == null ? 0 : files.length));
        if (files != null) for (File f : files) f.delete(); dir.delete();
    }

    private Intent video(String input, String format) { return new Intent().putExtra("jobKind", "video").putExtra("input", uri(input)).putExtra("outputFormat", format).putExtra("aspect", "الأصلي"); }
    private Intent audio(String input, String format) throws Exception { return new Intent().putExtra("jobKind", "audio").putExtra("input", uri(input)).putExtra("audioFormat", format).putExtra("end", info(input(input)).durationMs); }
    private Intent studio() { return new Intent().putExtra("jobKind", "studio").putExtra("input", uri("port.mp4")).putExtra("end", 3000L); }

    private void job(String name, Intent intent, String extension, Check check) {
        File output = new File(Storage.outputDir(app), "selftest_out" + extension); output.delete(); long began = System.currentTimeMillis();
        try { run(intent.putExtra("output", output.getPath())); is(output.isFile() && output.length() > 0, "no output, see logcat"); check.run(output); passed++; line("PASS " + name + " (" + (System.currentTimeMillis() - began) / 1000 + "s)"); }
        catch (Throwable e) { failed++; line("FAIL " + name + ": " + e.getMessage()); }
        output.delete();
    }
    private void fails(String name, Intent intent, String extension) {
        File output = new File(Storage.outputDir(app), "selftest_out" + extension); output.delete();
        try { run(intent.putExtra("output", output.getPath())); is(!output.exists(), "file should not exist"); passed++; line("PASS " + name + " reports an error"); }
        catch (Throwable e) { failed++; line("FAIL " + name + ": " + e.getMessage()); }
    }
    private void run(Intent intent) throws Exception {
        ProcessingService.running = false; long before = ProcessingService.startedAt;
        app.startForegroundService(intent.setClass(app, ProcessingService.class).setAction(ProcessingService.ACTION_START));
        long limit = System.currentTimeMillis() + 240_000;
        while (ProcessingService.startedAt == before || ProcessingService.running) { if (System.currentTimeMillis() > limit) throw new Exception("timeout at " + ProcessingService.currentProgress + "%"); Thread.sleep(50); }
        Thread.sleep(400);
    }

    private void media(File f, long durationMs, boolean video, Boolean audio) throws Exception {
        MediaExtractor e = new MediaExtractor(); boolean hasVideo = false, hasAudio = false; long longest = 0;
        try { e.setDataSource(f.getPath()); for (int i = 0; i < e.getTrackCount(); i++) { MediaFormat m = e.getTrackFormat(i); String mime = m.getString(MediaFormat.KEY_MIME); hasVideo |= mime.startsWith("video/"); hasAudio |= mime.startsWith("audio/"); if (m.containsKey(MediaFormat.KEY_DURATION)) longest = Math.max(longest, m.getLong(MediaFormat.KEY_DURATION) / 1000); } }
        finally { e.release(); }
        is(hasVideo == video, "video track=" + hasVideo); if (audio != null) is(hasAudio == audio, "audio track=" + hasAudio);
        if (durationMs > 0) near("duration", longest, durationMs, 250);
    }
    private int frames(File f) throws Exception {
        MediaExtractor e = new MediaExtractor(); int count = 0;
        try { e.setDataSource(f.getPath()); for (int i = 0; i < e.getTrackCount(); i++) if (e.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("video/")) e.selectTrack(i); while (e.getSampleTime() >= 0) { count++; if (!e.advance()) break; } }
        finally { e.release(); }
        return count;
    }
    /** المقطع الطولي نصفه الأعلى أحمر والأسفل أزرق، فأي تدوير غلط ينكشف. */
    private void upright(File f, int w, int h) throws Exception {
        Bitmap b = frame(f); is(b.getWidth() < b.getHeight(), "frame " + b.getWidth() + "x" + b.getHeight()); VideoInfo i = info(f); is(Math.abs(i.width - w) <= 16 && Math.abs(i.height - h) <= 16, "size " + i.width + "x" + i.height);
        int top = b.getPixel(b.getWidth() / 2, b.getHeight() / 5), bottom = b.getPixel(b.getWidth() / 2, b.getHeight() * 4 / 5);
        is(Color.red(top) > 150 && Color.blue(top) < 100 && Color.blue(bottom) > 150 && Color.red(bottom) < 100, "orientation top=" + Integer.toHexString(top) + " bottom=" + Integer.toHexString(bottom));
    }
    /** مقطع HDR: ثلث أحمر وثلث أخضر وثلث أبيض بمستوى أبيض مرجعي. */
    private void colors(File f) throws Exception {
        Bitmap b = frame(f); int y = b.getHeight() / 2, r = b.getPixel(b.getWidth() / 6, y), g = b.getPixel(b.getWidth() / 2, y), w = b.getPixel(b.getWidth() * 5 / 6, y);
        line("   colors red=" + Integer.toHexString(r) + " green=" + Integer.toHexString(g) + " white=" + Integer.toHexString(w));
        is(Color.red(r) > Color.green(r) + 60 && Color.green(g) > Color.red(g) + 40, "wrong hues"); is(Color.red(w) > 170 && Math.abs(Color.red(w) - Color.blue(w)) < 25 && Math.abs(Color.red(w) - Color.green(w)) < 25, "white not neutral");
    }
    private Bitmap frame(File f) throws Exception { MediaMetadataRetriever r = new MediaMetadataRetriever(); try { r.setDataSource(f.getPath()); Bitmap b = r.getFrameAtTime(500_000); is(b != null, "cannot decode a frame"); return b; } finally { r.release(); } }

    private File input(String name) { return new File(Storage.outputDir(app), name); }
    private String uri(String name) { return "content://" + app.getPackageName() + ".files/files/" + name; }
    private VideoInfo info(File f) throws Exception { return new VideoInfo(app, Uri.fromFile(f)); }
    private void copy(String name) throws Exception { try (InputStream in = getContext().getAssets().open(name); FileOutputStream out = new FileOutputStream(input(name))) { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); } }
    private static void is(boolean ok, String message) throws Exception { if (!ok) throw new Exception(message); }
    private static void near(String name, double value, double expected, double tolerance) throws Exception { is(Math.abs(value - expected) <= tolerance, name + " " + value + " expected " + expected); }
    private void line(String text) { report.append(text).append('\n'); Log.i("SelfTest", text); }
}
