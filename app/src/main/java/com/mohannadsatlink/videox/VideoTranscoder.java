package com.mohannadsatlink.videox;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.view.Surface;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

final class VideoTranscoder {
    interface Listener { void onProgress(int percent); }
    static final class Options {
        long startMs;
        long endMs;
        boolean keepAudio = true;
        String outputFormat = "MP4_AVC";
        long targetBytes;
        int audioBitrateBps;
        String aspect = "الأصلي";
        /** 0 = الدقة الأصلية. */
        int shortEdge;
        /** 0 = تلقائي حسب ratio من معدل بت الأصل. */
        int videoBitrate;
        float ratio = 1f;
        int frameRate;
        /** يبقي HDR بترميز H.265 10-bit. إذا false يُحوَّل HDR إلى ألوان SDR صحيحة. */
        boolean keepHdr;
    }

    static boolean isHdr(MediaFormat format) {
        int transfer = format.containsKey(MediaFormat.KEY_COLOR_TRANSFER) ? format.getInteger(MediaFormat.KEY_COLOR_TRANSFER) : 0;
        return transfer == MediaFormat.COLOR_TRANSFER_HLG || transfer == MediaFormat.COLOR_TRANSFER_ST2084 || "video/dolby-vision".equals(format.getString(MediaFormat.KEY_MIME));
    }

    /** الإبقاء على HDR يحتاج أندرويد 13 ومشفّراً يعلن دعمه له. */
    static boolean canKeepHdr() {
        if (Build.VERSION.SDK_INT < 33) return false;
        MediaCodec codec = null;
        try { codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_HEVC); return codec.getCodecInfo().getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC).isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_HdrEditing); }
        catch (Exception e) { return false; } finally { if (codec != null) codec.release(); }
    }

    private final Context context;
    private final AtomicBoolean cancelled;

    VideoTranscoder(Context context, AtomicBoolean cancelled) {
        this.context = context.getApplicationContext();
        this.cancelled = cancelled;
    }

    void transcode(Uri input, File output, Options options, Listener listener) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaExtractor audioExtractor = null;
        MediaCodec decoder = null, encoder = null;
        MediaMuxer muxer = null;
        CodecSurface codecSurface = null;
        Surface encoderInput = null;
        boolean muxerStarted = false;
        try {
            setSource(extractor, input);
            int videoTrack = findTrack(extractor, "video/");
            if (videoTrack < 0) throw new IllegalArgumentException("لا يوجد مسار فيديو صالح");
            MediaFormat in = extractor.getTrackFormat(videoTrack);
            String mime = in.getString(MediaFormat.KEY_MIME);
            int srcW = in.getInteger(MediaFormat.KEY_WIDTH), srcH = in.getInteger(MediaFormat.KEY_HEIGHT);
            long durationUs = in.containsKey(MediaFormat.KEY_DURATION) ? in.getLong(MediaFormat.KEY_DURATION) : Math.max(1, options.endMs * 1000);
            long startUs = Math.max(0, options.startMs * 1000);
            long endUs = options.endMs <= 0 ? durationUs : Math.min(durationUs, options.endMs * 1000);
            if (endUs <= startUs) throw new IllegalArgumentException("نطاق القص غير صالح");

            String profile = options.outputFormat == null ? "MP4_AVC" : options.outputFormat;
            boolean hdr = isHdr(in);
            int transfer = in.containsKey(MediaFormat.KEY_COLOR_TRANSFER) ? in.getInteger(MediaFormat.KEY_COLOR_TRANSFER) : MediaFormat.COLOR_TRANSFER_HLG;
            boolean keepHdr = hdr && options.keepHdr && profile.endsWith("HEVC") && canKeepHdr();
            int rotation = rotation(input);
            // هذه الحاويات لا تحفظ اتجاه الفيديو، فنثبّت التدوير داخل الصورة نفسها.
            boolean bakeRotation = rotation != 0 && (profile.startsWith("WEBM") || profile.startsWith("FFMPEG"));
            boolean swapped = rotation == 90 || rotation == 270;
            int[] display = FrameMath.displaySize(srcW, srcH, rotation, options.aspect, options.shortEdge);
            int outW = swapped && !bakeRotation ? display[1] : display[0], outH = swapped && !bakeRotation ? display[0] : display[1];

            long sourceBitrate = in.containsKey(MediaFormat.KEY_BIT_RATE) ? in.getInteger(MediaFormat.KEY_BIT_RATE) : sourceLength(input) * 8_000_000L / Math.max(1, durationUs);
            int bitrate = options.targetBytes > 0 ? FrameMath.targetBitrate(options.targetBytes, (endUs - startUs) / 1000, options.keepAudio ? options.audioBitrateBps : 0)
                    : options.videoBitrate > 0 ? options.videoBitrate
                    : FrameMath.autoBitrate(options.ratio, sourceBitrate, (long) srcW * srcH, (long) outW * outH);

            String outputMime = profile.endsWith("HEVC") ? MediaFormat.MIMETYPE_VIDEO_HEVC
                    : profile.endsWith("VP9") ? MediaFormat.MIMETYPE_VIDEO_VP9
                    : profile.endsWith("VP8") ? MediaFormat.MIMETYPE_VIDEO_VP8
                    : MediaFormat.MIMETYPE_VIDEO_AVC;
            encoder = MediaCodec.createEncoderByType(outputMime);
            MediaCodecInfo.CodecCapabilities codecCapabilities = encoder.getCodecInfo().getCapabilitiesForType(outputMime);
            MediaCodecInfo.VideoCapabilities video = codecCapabilities.getVideoCapabilities();
            if (video != null) {
                outW = Math.max(video.getWidthAlignment(), outW / video.getWidthAlignment() * video.getWidthAlignment());
                outH = Math.max(video.getHeightAlignment(), outH / video.getHeightAlignment() * video.getHeightAlignment());
                if (!video.isSizeSupported(outW, outH)) throw new IllegalArgumentException("مشفّر هاتفك لا يدعم الدقة " + outW + "×" + outH + ". اختر دقة أقل أو صيغة أخرى");
                bitrate = video.getBitrateRange().clamp(bitrate);
            }
            MediaFormat out = MediaFormat.createVideoFormat(outputMime, outW, outH);
            out.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            out.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
            int sourceFps = in.containsKey(MediaFormat.KEY_FRAME_RATE) ? Math.max(1, in.getInteger(MediaFormat.KEY_FRAME_RATE)) : 0;
            // خفض الفريمات فقط: اختيار 60 لمصدر 30 لا يخلق فريمات جديدة.
            boolean dropFrames = options.frameRate > 0 && (sourceFps == 0 || options.frameRate < sourceFps);
            int outputFps = dropFrames ? options.frameRate : sourceFps > 0 ? sourceFps : 30;
            out.setInteger(MediaFormat.KEY_FRAME_RATE, outputFps);
            out.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);

            try {
                MediaCodecInfo.EncoderCapabilities capabilities = codecCapabilities.getEncoderCapabilities();
                if ((options.targetBytes > 0 || options.videoBitrate > 0) && capabilities.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR))
                    out.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
                else if (capabilities.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR))
                    out.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
            } catch (Exception ignored) {}
            if (keepHdr) {
                out.setInteger(MediaFormat.KEY_PROFILE, transfer == MediaFormat.COLOR_TRANSFER_ST2084 ? MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 : MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10);
                setColor(out, MediaFormat.COLOR_STANDARD_BT2020, transfer);
                if (in.containsKey(MediaFormat.KEY_HDR_STATIC_INFO)) out.setByteBuffer(MediaFormat.KEY_HDR_STATIC_INFO, in.getByteBuffer(MediaFormat.KEY_HDR_STATIC_INFO));
            } else if (hdr) setColor(out, MediaFormat.COLOR_STANDARD_BT709, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
            encoder.configure(out, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoderInput = encoder.createInputSurface();
            codecSurface = new CodecSurface(encoderInput, outW, outH, srcW, srcH, bakeRotation ? rotation : 0,
                    !hdr ? CodecSurface.SDR : keepHdr ? CodecSurface.KEEP_HDR : transfer == MediaFormat.COLOR_TRANSFER_ST2084 ? CodecSurface.PQ_TO_SDR : CodecSurface.HLG_TO_SDR);
            encoder.start();

            try { decoder = MediaCodec.createDecoderByType(mime); }
            catch (Exception unsupported) {
                // Dolby Vision من الآيفون طبقته الأساسية HEVC عادية يقدر أي هاتف يفكها.
                if (!"video/dolby-vision".equals(mime)) throw unsupported;
                in.setString(MediaFormat.KEY_MIME, MediaFormat.MIMETYPE_VIDEO_HEVC); decoder = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_HEVC);
            }
            // أندرويد يدوّر الصورة تلقائياً عند فك الترميز؛ نلغيه حتى لا يتكرر التدوير مع setOrientationHint.
            in.setInteger(MediaFormat.KEY_ROTATION, 0);
            decoder.configure(in, codecSurface.decoderSurface(), null, 0);
            decoder.start();

            int muxerType = profile.startsWith("WEBM") ? MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
                    : profile.startsWith("3GP") ? MediaMuxer.OutputFormat.MUXER_OUTPUT_3GPP
                    : MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4;
            muxer = new MediaMuxer(output.getAbsolutePath(), muxerType);
            if (rotation != 0 && !bakeRotation) muxer.setOrientationHint(rotation);

            int audioOutTrack = -1;
            if (options.keepAudio) {
                audioExtractor = new MediaExtractor(); setSource(audioExtractor, input);
                int at = findTrack(audioExtractor, "audio/");
                if (at >= 0) {
                    MediaFormat audioFormat = audioExtractor.getTrackFormat(at);
                    String audioMime = audioFormat.getString(MediaFormat.KEY_MIME);
                    boolean webmAudio = audioMime != null && (audioMime.equals("audio/opus") || audioMime.equals("audio/vorbis"));
                    if (profile.startsWith("WEBM") ? webmAudio : "audio/mp4a-latm".equals(audioMime) || "audio/3gpp".equals(audioMime) || "audio/amr-wb".equals(audioMime)) {
                        audioExtractor.selectTrack(at);
                        audioOutTrack = muxer.addTrack(audioFormat);
                    }
                }
            }

            extractor.selectTrack(videoTrack);
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            MediaCodec.BufferInfo decInfo = new MediaCodec.BufferInfo();
            MediaCodec.BufferInfo encInfo = new MediaCodec.BufferInfo();
            boolean inputDone = false, decoderDone = false, encoderDone = false;
            int videoOutTrack = -1;
            long rangeUs = Math.max(1, endUs - startUs), lastProgress = -1;
            long nextFrameUs=0, frameIntervalUs=dropFrames?1_000_000L/options.frameRate:0;

            while (!encoderDone) {
                if (cancelled.get()) throw new InterruptedException("تم إلغاء العملية");

                int encStatus = encoder.dequeueOutputBuffer(encInfo, decoderDone ? 10_000 : 0);
                if (encStatus == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (muxerStarted) throw new IllegalStateException("تغير تنسيق الإخراج مرتين");
                    videoOutTrack = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start(); muxerStarted = true;
                } else if (encStatus >= 0) {
                    ByteBuffer data = encoder.getOutputBuffer(encStatus);
                    if ((encInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) encInfo.size = 0;
                    if (encInfo.size > 0) {
                        if (!muxerStarted) throw new IllegalStateException("لم يبدأ ملف الإخراج");
                        data.position(encInfo.offset); data.limit(encInfo.offset + encInfo.size);
                        muxer.writeSampleData(videoOutTrack, data, encInfo);
                    }
                    encoderDone = (encInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    encoder.releaseOutputBuffer(encStatus, false);
                }

                if (!inputDone) {
                    int index = decoder.dequeueInputBuffer(10_000);
                    if (index >= 0) {
                        ByteBuffer buffer = decoder.getInputBuffer(index);
                        int size = extractor.readSampleData(buffer, 0);
                        long pts = extractor.getSampleTime();
                        if (size < 0 || pts > endUs) {
                            decoder.queueInputBuffer(index, 0, 0, Math.max(startUs, endUs), MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            decoder.queueInputBuffer(index, 0, size, pts, 0);
                            extractor.advance();
                        }
                    }
                }

                if (!decoderDone) {
                    int decStatus = decoder.dequeueOutputBuffer(decInfo, 10_000);
                    if (decStatus >= 0) {
                        boolean eos = (decInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                        boolean render = decInfo.size > 0 && decInfo.presentationTimeUs >= startUs && decInfo.presentationTimeUs <= endUs;
                        long adjusted = Math.max(0, decInfo.presentationTimeUs - startUs);
                        if(render&&frameIntervalUs>0){if(!FrameMath.frameDue(adjusted,nextFrameUs))render=false;else nextFrameUs=FrameMath.nextDue(adjusted,nextFrameUs,frameIntervalUs);}
                        decoder.releaseOutputBuffer(decStatus, render);
                        if (render) {
                            codecSurface.awaitAndDraw();
                            codecSurface.setPresentationTime(adjusted * 1000);
                            codecSurface.swap();
                            int p = (int)Math.min(94, adjusted * 94 / rangeUs);
                            if (p != lastProgress) { lastProgress = p; listener.onProgress(p); }
                        }
                        if (eos) { decoderDone = true; encoder.signalEndOfInputStream(); }
                    }
                }
            }

            if (options.keepAudio && audioExtractor != null && audioOutTrack >= 0 && muxerStarted) {
                copyAudio(audioExtractor, muxer, audioOutTrack, startUs, endUs, cancelled);
            }
            if (cancelled.get()) throw new InterruptedException("تم إلغاء العملية");
            if (!muxerStarted) throw new IllegalStateException("لم يتم العثور على فريمات في الجزء المحدد");
            // الإغلاق هنا وليس في finally: فشله يعني ملفاً تالفاً ويجب أن يظهر كخطأ.
            muxerStarted = false; muxer.stop();
            listener.onProgress(100);
        } catch (Exception | Error e) {
            if (output.exists()) output.delete();
            throw e;
        } finally {
            try { if (decoder != null) { decoder.stop(); decoder.release(); } } catch (Exception ignored) {}
            try { if (encoder != null) { encoder.stop(); encoder.release(); } } catch (Exception ignored) {}
            try { if (codecSurface != null) codecSurface.release(); } catch (Exception ignored) {}
            try { if (encoderInput != null) encoderInput.release(); } catch (Exception ignored) {}
            try { extractor.release(); } catch (Exception ignored) {}
            try { if (audioExtractor != null) audioExtractor.release(); } catch (Exception ignored) {}
            try { if (muxer != null) { if (muxerStarted) muxer.stop(); muxer.release(); } } catch (Exception ignored) {}
        }
    }

    private void copyAudio(MediaExtractor ex, MediaMuxer muxer, int outTrack, long startUs, long endUs,
                           AtomicBoolean cancel) {
        ex.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
        ByteBuffer buffer = ByteBuffer.allocateDirect(1024 * 1024);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (!cancel.get()) {
            long time = ex.getSampleTime();
            if (ex.getSampleTrackIndex() < 0 || time > endUs) break;
            // أول عينة صوت توقيتها سالب بملفات كثيرة، وهذا ليس نهاية الملف.
            if (time < startUs) { ex.advance(); continue; }
            buffer.clear(); int size = ex.readSampleData(buffer, 0); if (size < 0) break;
            info.set(0, size, Math.max(0, time - startUs), MediaCodec.BUFFER_FLAG_KEY_FRAME);
            muxer.writeSampleData(outTrack, buffer, info); ex.advance();
        }
    }

    private void setSource(MediaExtractor ex, Uri uri) throws Exception {
        try (AssetFileDescriptor afd = context.getContentResolver().openAssetFileDescriptor(uri, "r")) {
            if (afd == null) throw new IllegalArgumentException("تعذر فتح الفيديو");
            if (afd.getDeclaredLength() < 0) ex.setDataSource(afd.getFileDescriptor());
            else ex.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getDeclaredLength());
        }
    }
    private int findTrack(MediaExtractor ex, String prefix) {
        for (int i = 0; i < ex.getTrackCount(); i++) {
            String mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(prefix)) return i;
        }
        return -1;
    }
    private int rotation(Uri uri) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try { r.setDataSource(context, uri); String v = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION); return v == null ? 0 : Integer.parseInt(v); }
        catch (Exception e) { return 0; } finally { try { r.release(); } catch (Exception ignored) {} }
    }
    private static void setColor(MediaFormat format, int standard, int transfer) {
        format.setInteger(MediaFormat.KEY_COLOR_STANDARD, standard);
        format.setInteger(MediaFormat.KEY_COLOR_TRANSFER, transfer);
        format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
    }
    private long sourceLength(Uri uri) {
        try (AssetFileDescriptor afd = context.getContentResolver().openAssetFileDescriptor(uri, "r")) { return afd == null ? 0 : Math.max(0, afd.getLength()); }
        catch (Exception e) { return 0; }
    }
}
