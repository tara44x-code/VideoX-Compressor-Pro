package com.mohannadsatlink.videox;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Process;
import android.util.Log;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

final class FfmpegTranscoder {
    interface Listener { void onProgress(int percent); }
    private interface Command { List<String> build(String encoder) throws Exception; }

    private final Context context;
    private final AtomicBoolean cancelled;
    /** أول مشفّر ثبت أنه يشتغل على هذا الهاتف؛ يُفحص مرة واحدة لكل تشغيل. */
    private static volatile int workingEncoder = -1;
    private int encoderIndex;

    FfmpegTranscoder(Context context, AtomicBoolean cancelled) { this.context = context.getApplicationContext(); this.cancelled = cancelled; }

    /** مكتبة FFmpeg المضمنة مبنية لـ arm64-v8a و x86_64 فقط، وتشغيلها على جهاز 32-bit يسقط التطبيق. */
    static boolean available() { return Process.is64Bit(); }
    static void requireAvailable() {
        if (!available()) throw new IllegalStateException("هذه الأداة تحتاج هاتفاً بمعالج 64-bit. الضغط والقص وMP3 تعمل على جهازك.");
    }

    void muxAudio(File video, Uri source, File output, String format, long startMs, long endMs, int audioKbps, int sampleRate, long durationMs, Listener listener) throws Exception {
        run(FfmpegCommands.muxAudio(video.getAbsolutePath(), path(source), output.getAbsolutePath(), format, startMs, endMs, audioKbps, sampleRate), durationMs, listener, "فشل تجهيز الصوت");
    }

    void remuxSilent(File video, File output, String format, long durationMs, Listener listener) throws Exception {
        run(FfmpegCommands.remuxSilent(video.getAbsolutePath(), output.getAbsolutePath(), format), durationMs, listener, "فشل تحويل الصيغة");
    }

    void convertAudio(Uri input, File output, String format, int kbps, int sampleRate, long startMs, long endMs, float gain, String title, String artist, File cover, Listener listener) throws Exception {
        run(FfmpegCommands.audio(path(input), output.getAbsolutePath(), format, kbps, sampleRate, startMs, endMs, gain, title, artist, cover == null ? null : cover.getAbsolutePath()), endMs - startMs, listener, "فشل تحويل الصوت");
    }

    void cutAudio(Uri input, File output, String format, int kbps, long totalMs, long startMs, long endMs, boolean remove, float gain, long fadeIn, long fadeOut, String title, String artist, File cover, Listener listener) throws Exception {
        run(FfmpegCommands.cutAudio(path(input), output.getAbsolutePath(), format, kbps, totalMs, startMs, endMs, remove, gain, fadeIn, fadeOut, title, artist, cover == null ? null : cover.getAbsolutePath()), remove ? totalMs - (endMs - startMs) : endMs - startMs, listener, "فشل قص الصوت");
    }

    void decodePcm(Uri input, File output, int rate, long durationMs) throws Exception { run(FfmpegCommands.pcm(path(input), output.getAbsolutePath(), rate), durationMs, p -> {}, "فشل قراءة الصوت"); }

    void trimCopy(Uri input, File output, long startMs, long endMs, boolean audio, Listener listener) throws Exception {
        run(FfmpegCommands.trimCopy(path(input), output.getAbsolutePath(), startMs, endMs, audio), endMs - startMs, listener, "فشل القص الفوري");
        if (!hasVideo(output)) throw new IllegalStateException("القص الفوري لم ينتج صورة");
    }

    void gif(Uri input, File output, long startMs, long endMs, int width, int fps, Listener listener) throws Exception {
        run(FfmpegCommands.gif(path(input), output.getAbsolutePath(), startMs, endMs, width, fps, color(new VideoInfo(context, input))), endMs - startMs, listener, "فشل إنشاء GIF");
    }

    void studioEdit(Uri input, File output, long startMs, long endMs, int rotation, boolean mirror, float speed, int visual, int audioMode, boolean stripMetadata, Listener listener) throws Exception {
        VideoInfo info = new VideoInfo(context, input);
        float safeSpeed = Math.max(.5f, Math.min(2f, speed));
        int bitrate = (int) Math.max(1_500_000, Math.min(20_000_000, info.bitrateKbps * 1100L));
        long duration = (long) ((endMs - startMs) / safeSpeed);
        encode(encoder -> FfmpegCommands.studio(path(input), output.getAbsolutePath(), encoder, bitrate, startMs, endMs, rotation, mirror, safeSpeed, visual, audioMode, stripMetadata, color(info)), output, duration, listener, "فشل تطبيق تعديلات Pro");
    }

    void hdrVideo(Uri input, File output, VideoTranscoder.Options o, VideoInfo info, long endMs, Listener listener) throws Exception {
        int[] size = FrameMath.displaySize(info.width, info.height, 0, o.aspect, o.shortEdge); long duration = endMs - o.startMs;
        int bitrate = o.targetBytes > 0 ? FrameMath.targetBitrate(o.targetBytes, duration, 0) : o.videoBitrate > 0 ? o.videoBitrate
                : FrameMath.autoBitrate(o.ratio, info.bitrateKbps * 1000L, (long) info.width * info.height, (long) size[0] * size[1]);
        int fps = o.frameRate > 0 && (info.frameRate <= 0 || o.frameRate < info.frameRate) ? o.frameRate : 0;
        encode(encoder -> FfmpegCommands.hdrVideo(path(input), output.getAbsolutePath(), encoder, bitrate, o.startMs, endMs, size[0], size[1], fps, color(info)), output, duration, listener, "فشل تحويل فيديو HDR");
    }

    /** يدمج أي مقاطع مهما اختلفت دقتها أو اتجاهها أو صوتها. */
    void merge(List<Uri> inputs, File output, File workDir, boolean fade, Listener listener) throws Exception {
        List<File> temps = new ArrayList<>();
        try {
            int count = inputs.size(), share = fade ? 65 : 95; long[] durations = new long[count]; List<String> clips = new ArrayList<>();
            int width = 1280, height = 720; long shortest = Long.MAX_VALUE, total = 0;
            for (int i = 0; i < count; i++) {
                VideoInfo info = new VideoInfo(context, inputs.get(i)); durations[i] = info.durationMs;
                if (info.durationMs <= 0) throw new IllegalArgumentException("تعذر قراءة مدة المقطع: " + info.name);
                if (i == 0) { boolean full = Math.min(info.width, info.height) >= 1080; int longEdge = full ? 1920 : 1280, shortEdge = full ? 1080 : 720; boolean portrait = info.height > info.width; width = portrait ? shortEdge : longEdge; height = portrait ? longEdge : shortEdge; }
                shortest = Math.min(shortest, info.durationMs); total += info.durationMs;
                File clip = new File(workDir, ".videox_clip_" + System.currentTimeMillis() + "_" + i + ".mp4"); temps.add(clip); clips.add(clip.getAbsolutePath());
                Uri source = inputs.get(i); int w = width, h = height, index = i;
                encode(encoder -> FfmpegCommands.normalizeClip(path(source), clip.getAbsolutePath(), encoder, w, h, info.durationMs, info.hasAudio, color(info)), clip, info.durationMs, p -> listener.onProgress((index * share + p * share / 100) / count), "فشل تجهيز المقطع " + (i + 1));
            }
            if (fade) {
                double seconds = Math.min(1d, shortest / 1000d / 2.5d); int bitrate = width >= 1920 || height >= 1920 ? 8_000_000 : 4_000_000; long finalDuration = total - Math.round((count - 1) * seconds * 1000);
                encode(encoder -> FfmpegCommands.fade(clips, durations, seconds, encoder, bitrate, output.getAbsolutePath()), output, finalDuration, p -> listener.onProgress(share + p * (100 - share) / 100), "فشل الدمج الانتقالي");
            } else {
                File list = new File(workDir, ".videox_list_" + System.currentTimeMillis() + ".txt"); temps.add(list);
                StringBuilder text = new StringBuilder(); for (String clip : clips) text.append("file '").append(clip).append("'\n");
                try (FileOutputStream stream = new FileOutputStream(list)) { stream.write(text.toString().getBytes(StandardCharsets.UTF_8)); }
                run(FfmpegCommands.concat(list.getAbsolutePath(), output.getAbsolutePath()), total, p -> listener.onProgress(share + p * (100 - share) / 100), "فشل دمج المقاطع");
            }
        } finally { for (File temp : temps) temp.delete(); }
    }

    /** يجرب مشفّر الهاتف أولاً، وإذا رفض ينتقل للمشفّرات المدمجة ويبقى عليها لبقية المقاطع. */
    private void encode(Command command, File output, long durationMs, Listener listener, String error) throws Exception {
        encoderIndex = Math.max(encoderIndex, workingEncoder());
        while (true) {
            try {
                run(command.build(FfmpegCommands.VIDEO_ENCODERS[encoderIndex]), durationMs, listener, error);
                // بعض المشفّرات ترجع «نجاح» مع ملف بلا صورة، فلا نثق برمز النجاح وحده.
                if (!hasVideo(output)) throw new IllegalStateException(error + " — المشفّر لم ينتج صورة");
                return;
            }
            catch (IllegalStateException failed) { output.delete(); if (encoderIndex >= FfmpegCommands.VIDEO_ENCODERS.length - 1) throw failed; encoderIndex++; }
        }
    }

    private static FfmpegCommands.VideoInfoColor color(VideoInfo info) { return new FfmpegCommands.VideoInfoColor(info.hdr, info.pq, info.matrix, info.range); }

    private int workingEncoder() throws Exception {
        if (workingEncoder >= 0) return workingEncoder;
        File sample = new File(context.getCacheDir(), "videox_probe.mp4");
        for (int i = 0; i < FfmpegCommands.VIDEO_ENCODERS.length; i++) {
            try { run(FfmpegCommands.probe(FfmpegCommands.VIDEO_ENCODERS[i], sample.getAbsolutePath()), 1000, p -> {}, "probe"); if (hasVideo(sample)) { workingEncoder = i; break; } }
            catch (IllegalStateException unsupported) { /* التالي */ } finally { sample.delete(); }
        }
        if (workingEncoder < 0) workingEncoder = FfmpegCommands.VIDEO_ENCODERS.length - 1;
        Log.i("VideoX", "software pipeline encoder: " + FfmpegCommands.VIDEO_ENCODERS[workingEncoder]);
        return workingEncoder;
    }

    private static boolean hasVideo(File file) {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            for (int i = 0; i < extractor.getTrackCount(); i++) { String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME); if (mime != null && mime.startsWith("video/")) return true; }
            return false;
        } catch (Exception e) { return false; } finally { extractor.release(); }
    }

    private String path(Uri input) { return "file".equals(input.getScheme()) ? input.getPath() : FFmpegKitConfig.getSafParameterForRead(context, input); }

    private void run(List<String> args, long durationMs, Listener listener, String error) throws Exception {
        requireAvailable();
        if (cancelled.get()) throw new InterruptedException("تم إلغاء العملية");
        CountDownLatch done = new CountDownLatch(1);
        FFmpegSession session = FFmpegKit.executeWithArgumentsAsync(args.toArray(new String[0]), s -> done.countDown(), null,
                statistics -> listener.onProgress((int) Math.max(0, Math.min(99, statistics.getTime() * 100 / Math.max(1, durationMs)))));
        boolean stopping = false;
        while (!done.await(300, TimeUnit.MILLISECONDS)) if (cancelled.get() && !stopping) { stopping = true; FFmpegKit.cancel(session.getSessionId()); }
        if (cancelled.get()) throw new InterruptedException("تم إلغاء العملية");
        if (!ReturnCode.isSuccess(session.getReturnCode())) { String reason = lastLine(session.getAllLogsAsString()); throw new IllegalStateException(error + (reason.isEmpty() ? "" : " — " + reason)); }
        listener.onProgress(100);
    }

    private static String lastLine(String log) {
        if (log == null) return "";
        String[] lines = log.split("\\r?\\n");
        for (int i = lines.length - 1; i >= 0; i--) { String line = lines[i].trim(); if (!line.isEmpty()) return line.length() > 180 ? line.substring(0, 180) : line; }
        return "";
    }
}
