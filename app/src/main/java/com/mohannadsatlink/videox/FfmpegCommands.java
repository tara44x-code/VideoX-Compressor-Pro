package com.mohannadsatlink.videox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** بناء أوامر FFmpeg فقط. منفصل عن أندرويد حتى تُجرَّب الأوامر نفسها على الحاسبة. */
final class FfmpegCommands {
    /** بالترتيب: مشفّر الهاتف، ثم OpenH264 المدمج، ثم MPEG-4 كحل أخير. libx264 غير موجود في المكتبة المضمنة. */
    static final String[] VIDEO_ENCODERS = {"h264_mediacodec", "libopenh264", "mpeg4"};
    /** يوحّد ألوان أي مصدر إلى BT.709 مع كتابة بياناتها بالملف، ويحوّل HDR إلى SDR. */
    static String color(VideoInfoColor c) {
        String done = "setparams=range=tv:color_primaries=bt709:color_trc=bt709:colorspace=bt709";
        if (c.hdr) return "zscale=min=bt2020nc:pin=bt2020:rin=tv:tin=" + (c.pq ? "smpte2084" : "arib-std-b67") + ":t=linear:npl=203,format=gbrpf32le,zscale=p=bt709,tonemap=mobius:param=0.5:desat=0:peak=5,zscale=t=bt709:m=bt709:r=tv,format=yuv420p," + done;
        if ("bt709".equals(c.matrix) && "tv".equals(c.range)) return done;
        return "scale=in_color_matrix=" + c.matrix + ":out_color_matrix=bt709:in_range=" + c.range + ":out_range=tv,format=yuv420p," + done;
    }

    static final class VideoInfoColor {
        final boolean hdr, pq; final String matrix, range;
        VideoInfoColor(boolean hdr, boolean pq, String matrix, String range) { this.hdr = hdr; this.pq = pq; this.matrix = matrix; this.range = range; }
    }

    /** ثانية واحدة سوداء لمعرفة هل المشفّر يشتغل فعلاً على هذا الهاتف. */
    static List<String> probe(String encoder, String output) {
        List<String> a = list("-y", "-filter_complex", "color=black:s=640x360:r=30:d=1,format=yuv420p[v]", "-map", "[v]");
        videoEncoder(a, encoder, 1_000_000); add(a, "-f", "mp4", output); return a;
    }
    private FfmpegCommands() {}

    /** مسار احتياطي لفيديو HDR عندما لا يقدر الهاتف يفك 10-bit. أبطأ لكنه لا يعتمد على العتاد. */
    static List<String> hdrVideo(String source, String output, String encoder, int bitrate, long startMs, long endMs, int width, int height, int fps, VideoInfoColor color) {
        List<String> a = list("-y", "-ss", seconds(startMs), "-t", seconds(endMs - startMs), "-i", source, "-map", "0:v:0", "-an", "-vf",
                "scale=" + width + ":" + height + ":force_original_aspect_ratio=increase,crop=" + width + ":" + height + "," + color(color) + (fps > 0 ? ",fps=" + fps : ""));
        videoEncoder(a, encoder, bitrate); add(a, "-map_metadata", "-1", "-f", "mp4", output);
        return a;
    }

    /** يركّب صوت المصدر الأصلي على فيديو جاهز بدون صوت. */
    static List<String> muxAudio(String video, String source, String output, String format, long startMs, long endMs, int audioKbps, int sampleRate) {
        List<String> a = list("-y", "-i", video, "-ss", seconds(startMs));
        if (endMs > startMs) add(a, "-t", seconds(endMs - startMs));
        add(a, "-i", source, "-map", "0:v:0", "-map", "1:a:0?", "-map_metadata", "-1", "-map_chapters", "-1");
        boolean avi = format.endsWith("AVI"), webm = format.startsWith("WEBM");
        if (avi) add(a, "-c:v", "mpeg4", "-q:v", "4"); else add(a, "-c:v", "copy");
        add(a, "-c:a", webm ? "libopus" : avi ? "libmp3lame" : "aac", "-b:a", Math.max(64, audioKbps) + "k", "-ac", "2");
        if (webm) add(a, "-ar", "48000"); else if (sampleRate > 0) add(a, "-ar", String.valueOf(sampleRate));
        if (format.endsWith("HEVC")) add(a, "-tag:v", "hvc1");
        String container = webm ? "webm" : avi ? "avi" : format.endsWith("MKV") ? "matroska" : format.endsWith("MOV") ? "mov" : format.startsWith("3GP") ? "3gp" : "mp4";
        if ("mp4".equals(container) || "mov".equals(container)) add(a, "-movflags", "+faststart");
        add(a, "-f", container, output);
        return a;
    }

    /** تغيير الحاوية فقط لفيديو بدون صوت. */
    static List<String> remuxSilent(String video, String output, String format) {
        boolean avi = format.endsWith("AVI");
        List<String> a = list("-y", "-i", video, "-map", "0:v:0", "-an");
        if (avi) add(a, "-c:v", "mpeg4", "-q:v", "4"); else add(a, "-c:v", "copy");
        if (format.endsWith("HEVC")) add(a, "-tag:v", "hvc1");
        add(a, "-f", avi ? "avi" : format.endsWith("MOV") ? "mov" : format.endsWith("MKV") ? "matroska" : format.startsWith("WEBM") ? "webm" : format.startsWith("3GP") ? "3gp" : "mp4", output);
        return a;
    }

    static List<String> audio(String source, String output, String format, int kbps, int sampleRate, long startMs, long endMs, float gain, String title, String artist, String cover) {
        List<String> a = list("-y", "-ss", seconds(startMs));
        if (endMs > startMs) add(a, "-t", seconds(endMs - startMs));
        add(a, "-i", source);
        if (gain != 1f) return finishAudio(a, "0:a:0", String.join(",", volume(gain)), output, format, kbps, sampleRate, title, artist, cover);
        return finishAudio(a, "0:a:0", "", output, format, kbps, sampleRate, title, artist, cover);
    }

    /** قاطع الصوت: يحتفظ بالجزء المحدد، أو يحذفه ويوصل ما قبله بما بعده. */
    static List<String> cutAudio(String source, String output, String format, int kbps, long totalMs, long startMs, long endMs, boolean remove, float gain, long fadeInMs, long fadeOutMs, String title, String artist, String cover) {
        boolean fromStart = startMs <= 50, toEnd = endMs >= totalMs - 50;
        if (remove && fromStart) { remove = false; startMs = endMs; endMs = totalMs; toEnd = true; }
        else if (remove && toEnd) { remove = false; endMs = startMs; startMs = 0; toEnd = false; }
        long length = remove ? totalMs - (endMs - startMs) : endMs - startMs; List<String> filters = volume(gain), a = list("-y");
        fadeInMs = Math.min(fadeInMs, length); fadeOutMs = Math.min(fadeOutMs, length);
        if (fadeInMs > 0) filters.add("afade=t=in:st=0:d=" + seconds(fadeInMs));
        if (fadeOutMs > 0) filters.add("afade=t=out:st=" + seconds(length - fadeOutMs) + ":d=" + seconds(fadeOutMs));
        String chain = String.join(",", filters);
        if (!remove) {
            if (startMs > 0) add(a, "-ss", seconds(startMs));
            if (!toEnd) add(a, "-t", seconds(endMs - startMs));
            add(a, "-i", source); return finishAudio(a, "0:a:0", chain, output, format, kbps, 0, title, artist, cover);
        }
        add(a, "-i", source); if (picture(format, cover)) add(a, "-i", cover);
        add(a, "-filter_complex", "[0:a:0]asplit=2[x][y];[x]atrim=end=" + seconds(startMs) + ",asetpts=PTS-STARTPTS[p];[y]atrim=start=" + seconds(endMs) + ",asetpts=PTS-STARTPTS[q];[p][q]concat=n=2:v=0:a=1" + (chain.isEmpty() ? "" : "," + chain) + "[cut]");
        return finishAudio(a, "[cut]", null, output, format, kbps, 0, title, artist, cover);
    }

    static List<String> pcm(String source, String output, int rate) { return list("-y", "-i", source, "-map", "0:a:0", "-vn", "-ac", "1", "-ar", String.valueOf(rate), "-c:a", "pcm_s16le", "-flush_packets", "1", "-f", "s16le", output); }

    private static boolean picture(String format, String cover) { return cover != null && ("MP3".equals(format) || "M4A".equals(format)); }
    private static List<String> volume(float gain) {
        List<String> filters = new ArrayList<>(); if (Math.abs(gain - 1f) <= .001f) return filters;
        filters.add(String.format(Locale.US, "volume=%.2f", gain)); if (gain > 1f) filters.add("alimiter=limit=0.97:level=0"); return filters;
    }

    /** chain=null: المدخلات والفلاتر أضيفت مسبقاً. */
    private static List<String> finishAudio(List<String> a, String stream, String chain, String output, String format, int kbps, int sampleRate, String title, String artist, String cover) {
        boolean picture = picture(format, cover);
        if (picture && chain != null) add(a, "-i", cover);
        add(a, "-map", stream);
        if (picture) add(a, "-map", "1:v:0", "-c:v", "copy", "-disposition:v:0", "attached_pic", "-metadata:s:v", "title=Album cover", "-metadata:s:v", "comment=Cover (front)");
        else a.add("-vn");
        add(a, "-sn", "-dn", "-ac", "2", "-map_metadata", "-1");
        if (title != null && !title.isEmpty()) add(a, "-metadata", "title=" + title);
        if (artist != null && !artist.isEmpty()) add(a, "-metadata", "artist=" + artist);
        if (chain != null && !chain.isEmpty()) add(a, "-af", chain);
        if (sampleRate > 0) add(a, "-ar", String.valueOf(sampleRate));
        switch (format) {
            case "MP3": add(a, "-c:a", "libmp3lame", "-b:a", kbps + "k", "-id3v2_version", "3", "-f", "mp3"); break;
            case "WAV": add(a, "-c:a", "pcm_s16le", "-f", "wav"); break;
            case "AAC": add(a, "-c:a", "aac", "-b:a", kbps + "k", "-f", "adts"); break;
            case "M4A": add(a, "-c:a", "aac", "-b:a", kbps + "k", "-movflags", "+faststart", "-f", "mp4"); break;
            // Vorbis يرفض بعض معدلات البت (مثل 320 مع 32000Hz)، لذلك يُضبط بمقياس الجودة.
            default: add(a, "-c:a", "libvorbis", "-q:a", vorbisQuality(kbps), "-f", "ogg");
        }
        a.add(output);
        return a;
    }

    static List<String> studio(String source, String output, String encoder, int videoBitrate, long startMs, long endMs, int rotation, boolean mirror, float speed, int visual, int audioMode, boolean stripMetadata, VideoInfoColor color) {
        // ‎-t قبل ‎-i: يحدد الجزء المقروء من الأصل. بعده كان يقطع الناتج عند تغيير السرعة.
        List<String> a = list("-y", "-ss", seconds(startMs), "-t", seconds(endMs - startMs), "-i", source, "-map", "0:v:0");
        if (audioMode != 3) add(a, "-map", "0:a:0?");
        List<String> vf = new ArrayList<>();
        vf.add(color(color));
        if (rotation == 90) vf.add("transpose=1"); else if (rotation == -90) vf.add("transpose=2"); else if (rotation == 180) { vf.add("hflip"); vf.add("vflip"); }
        if (mirror) vf.add("hflip");
        // مرشح eq غير موجود في المكتبة المضمنة (نسخة LGPL)، والبديل lutyuv مع hue.
        if (visual == 1) vf.add("lutyuv=y=clip((val-128)*1.06+141\\,16\\,235)");
        else if (visual == 2) { vf.add("lutyuv=y=clip((val-128)*1.08+128\\,16\\,235)"); vf.add("hue=s=1.28"); }
        else if (visual == 3) { vf.add("atadenoise=0a=0.02:0b=0.04"); vf.add("unsharp=5:5:0.6"); }
        boolean retime = Math.abs(speed - 1f) > .001f;
        if (retime) vf.add(String.format(Locale.US, "setpts=PTS/%.3f", speed));
        vf.add("scale=trunc(iw/2)*2:trunc(ih/2)*2"); vf.add("format=yuv420p");
        add(a, "-vf", String.join(",", vf));
        videoEncoder(a, encoder, videoBitrate);
        if (audioMode == 3) a.add("-an");
        else {
            List<String> af = new ArrayList<>();
            if (audioMode == 1) af.add("afftdn=nf=-25"); else if (audioMode == 2) { af.add("highpass=f=100"); af.add("lowpass=f=8000"); af.add("dynaudnorm"); }
            if (retime) af.add(String.format(Locale.US, "atempo=%.3f", speed));
            if (!af.isEmpty()) add(a, "-af", String.join(",", af));
            add(a, "-c:a", "aac", "-b:a", "192k", "-ac", "2");
        }
        if (stripMetadata) add(a, "-map_metadata", "-1", "-map_chapters", "-1");
        add(a, "-movflags", "+faststart", "-f", "mp4", output);
        return a;
    }

    /** يوحّد المقطع: نفس الأبعاد و30 فريم وصوت ستيريو 48kHz، ويضيف صمتاً إذا المقطع بلا صوت. */
    static List<String> normalizeClip(String source, String output, String encoder, int width, int height, long durationMs, boolean hasAudio, VideoInfoColor color) {
        String length = seconds(durationMs);
        String filter = "[0:v:0]scale=" + width + ":" + height + ":force_original_aspect_ratio=decrease," + color(color) + ",pad=" + width + ":" + height
                + ":(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30,tpad=stop=-1:stop_mode=clone,format=yuv420p[v];"
                + (hasAudio ? "[0:a:0]aresample=48000,aformat=channel_layouts=stereo,apad[a]" : "anullsrc=r=48000:cl=stereo[a]");
        List<String> a = list("-y", "-i", source, "-filter_complex", filter, "-map", "[v]", "-map", "[a]", "-t", length);
        videoEncoder(a, encoder, FrameMath.even(width * (double) height * 30 * .13));
        add(a, "-c:a", "aac", "-b:a", "192k", "-map_metadata", "-1", "-f", "mp4", output);
        return a;
    }

    /** قص بدون إعادة ضغط. البداية تقع على أقرب فريم أساسي قبل الوقت المختار. */
    static List<String> trimCopy(String source, String output, long startMs, long endMs, boolean audio) {
        List<String> a = list("-y", "-ss", seconds(startMs), "-i", source, "-t", seconds(endMs - startMs), "-map", "0:v:0");
        if (audio) add(a, "-map", "0:a:0?");
        add(a, "-c", "copy", "-avoid_negative_ts", "make_zero", "-movflags", "+faststart", "-f", "mp4", output);
        return a;
    }

    static List<String> gif(String source, String output, long startMs, long endMs, int width, int fps, VideoInfoColor color) {
        String filter = "[0:v:0]" + (color.hdr ? color(color) + "," : "") + "fps=" + fps + ",scale=w='min(" + width + "\\,iw)':h=-2:flags=lanczos,split[a][b];[a]palettegen=stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle";
        return list("-y", "-ss", seconds(startMs), "-t", seconds(endMs - startMs), "-i", source, "-filter_complex", filter, "-an", "-loop", "0", "-f", "gif", output);
    }

    static List<String> concat(String listFile, String output) {
        return list("-y", "-f", "concat", "-safe", "0", "-i", listFile, "-c", "copy", "-movflags", "+faststart", "-f", "mp4", output);
    }

    static List<String> fade(List<String> clips, long[] durationsMs, double fade, String encoder, int videoBitrate, String output) {
        List<String> a = list("-y"); for (String clip : clips) add(a, "-i", clip);
        StringBuilder f = new StringBuilder();
        for (int i = 0; i < clips.size(); i++) f.append('[').append(i).append(":v]settb=AVTB,fps=30,setparams=range=tv:color_primaries=bt709:color_trc=bt709:colorspace=bt709[c").append(i).append("];");
        String video = "c0", audio = "0:a"; double offset = 0;
        for (int i = 1; i < clips.size(); i++) {
            offset += durationsMs[i - 1] / 1000d - fade;
            f.append(String.format(Locale.US, "[%s][c%d]xfade=transition=fade:duration=%.3f:offset=%.3f[v%d];[%s][%d:a]acrossfade=d=%.3f[a%d];", video, i, fade, offset, i, audio, i, fade, i));
            video = "v" + i; audio = "a" + i;
        }
        f.append('[').append(video).append("]format=yuv420p[vout]");
        add(a, "-filter_complex", f.toString(), "-map", "[vout]", "-map", "[" + audio + "]");
        videoEncoder(a, encoder, videoBitrate);
        add(a, "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", "-f", "mp4", output);
        return a;
    }

    private static void videoEncoder(List<String> a, String encoder, int bitrate) { add(a, "-c:v", encoder, "-b:v", String.valueOf(bitrate), "-g", "60"); }
    private static String vorbisQuality(int kbps) { return kbps <= 64 ? "0" : kbps <= 96 ? "2" : kbps <= 128 ? "4" : kbps <= 160 ? "5" : kbps <= 192 ? "6" : kbps <= 256 ? "8" : "9"; }
    static String seconds(long ms) { return String.format(Locale.US, "%.3f", Math.max(0, ms) / 1000d); }
    private static List<String> list(String... values) { return new ArrayList<>(Arrays.asList(values)); }
    private static void add(List<String> target, String... values) { target.addAll(Arrays.asList(values)); }
}
