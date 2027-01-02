package com.mohannadsatlink.videox;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ProcessingService extends Service {
    static final String ACTION_START="com.mohannadsatlink.videox.START";
    static final String ACTION_CANCEL="com.mohannadsatlink.videox.CANCEL";
    static final String ACTION_STATUS="com.mohannadsatlink.videox.STATUS";
    static volatile boolean running;
    static volatile int currentProgress;
    static volatile String completedPath;
    static volatile ArrayList<String> completedPaths;
    static volatile long completedOriginalSize;
    /** يبقى محفوظاً حتى تفتح الواجهة، لأن البث لا يصل وهي مغلقة. */
    static volatile String[] pendingInputs, pendingPlaces;
    /** مسار الملف داخل التطبيق ← اسمه ومكانه عند الحفظ. */
    static final java.util.Map<String, String> PLACES = new java.util.concurrent.ConcurrentHashMap<>();
    static volatile String lastError;
    static volatile int batchFailed;
    static volatile boolean previewJob;
    private volatile boolean timedOut;
    private volatile int lastStartId;
    static volatile String currentLabel="جاري معالجة الفيديو…";
    static volatile long startedAt;
    private static final String CHANNEL="videox_processing";
    private final AtomicBoolean cancelled=new AtomicBoolean(false);
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private PowerManager.WakeLock wakeLock;

    @Override public void onCreate(){super.onCreate();if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel(CHANNEL,"معالجة الفيديو",NotificationManager.IMPORTANCE_LOW);c.setDescription("تقدم ضغط وتحويل الفيديو");c.setLightColor(Color.rgb(90,120,255));getSystemService(NotificationManager.class).createNotificationChannel(c);}PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);wakeLock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"VideoX:Processing");wakeLock.setReferenceCounted(false);}
    @Override public int onStartCommand(Intent i,int flags,int id){if(i==null)return START_NOT_STICKY;lastStartId=id;if(ACTION_CANCEL.equals(i.getAction())){cancelled.set(true);if(!running)stopSelf(id);return START_NOT_STICKY;}if(running)return START_NOT_STICKY;running=true;cancelled.set(false);currentProgress=0;startedAt=System.currentTimeMillis();completedPath=null;completedPaths=null;lastError=null;batchFailed=0;timedOut=false;previewJob=i.getBooleanExtra("preview",false);completedOriginalSize=i.getLongExtra("original",0);currentLabel=i.getStringExtra("label");if(currentLabel==null)currentLabel="جاري معالجة الفيديو…";startInForeground(notification(currentLabel,0,false));if(wakeLock!=null&&!wakeLock.isHeld())wakeLock.acquire(6L*60*60*1000);executor.execute(()->start(i));return START_NOT_STICKY;}
    /** نوع mediaProcessing موجود من أندرويد 15 فقط، وقبله نستخدم dataSync. */
    private void startInForeground(Notification n) {
        if (Build.VERSION.SDK_INT >= 35) startForeground(71, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING);
        else if (Build.VERSION.SDK_INT >= 29) startForeground(71, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(71, n);
    }

    /** أندرويد 15 يحدد 6 ساعات للخدمة، وعدم التوقف بعدها يسقط التطبيق. */
    @Override public void onTimeout(int startId, int fgsType) { timedOut = true; cancelled.set(true); stopForeground(true); stopSelf(); }

    private interface Job { void run() throws Exception; }

    /** غلاف واحد لكل المهام: يلتقط حتى أخطاء المكتبات والذاكرة، ويحفظ النتيجة لو كانت الواجهة مغلقة. */
    private void execute(String doneText, File output, Job job) {
        // إيقاف هذا التشغيل فقط، حتى لا نلغي عملية جديدة بدأها المستخدم فوراً بعد النتيجة.
        int finishedId = lastStartId;
        try {
            job.run();
            finishedId = lastStartId;
            if (completedPaths == null && completedPath == null) completedPath = output.getAbsolutePath();
            running = false; progress(100); notifyDone(completedPaths == null ? doneText : "اكتملت معالجة " + completedPaths.size() + " ملفات"); broadcast("done", 100, null);
        } catch (Throwable e) {
            Log.e("VideoX", "job failed", e);
            if (output != null) output.delete();
            boolean stopped = cancelled.get(); finishedId = lastStartId;
            lastError = timedOut ? "أوقف أندرويد العملية لأنها تجاوزت الوقت المسموح بالخلفية" : stopped ? "تم إلغاء العملية" : e.getMessage() == null ? "فشلت المعالجة" : e.getMessage();
            running = false;
            stopForeground(true);
            if (!stopped || timedOut) getSystemService(NotificationManager.class).notify(72, notification("لم تكتمل العملية", 0, true));
            broadcast(stopped ? "cancelled" : "error", currentProgress, lastError);
        } finally { stopSelf(finishedId); }
    }

    private void start(Intent intent) {
        String kind = intent.getStringExtra("jobKind"), outputPath = intent.getStringExtra("output"), input = intent.getStringExtra("input");
        File output = outputPath == null ? null : new File(outputPath);
        Uri source = input == null ? null : Uri.parse(input);
        long start = intent.getLongExtra("start", 0), end = intent.getLongExtra("end", 0);
        if ("studio".equals(kind)) execute("اكتملت تعديلات Pro", output, () -> new FfmpegTranscoder(this, cancelled).studioEdit(source, output, start, end, intent.getIntExtra("rotation", 0), intent.getBooleanExtra("mirror", false), intent.getFloatExtra("speed", 1f), intent.getIntExtra("visual", 0), intent.getIntExtra("studioAudio", 0), intent.getBooleanExtra("stripMetadata", true), this::progress));
        else if ("audio".equals(kind)) execute("اكتمل استخراج الصوت", null, () -> convertAudio(source, intent, start, end));
        else if ("images".equals(kind)) execute("اكتمل ضغط الصورة", null, () -> images(intent));
        else if ("split".equals(kind)) execute("اكتمل تقسيم الفيديو", null, () -> split(source, intent));
        else if ("gif".equals(kind)) execute("اكتمل إنشاء GIF", output, () -> new FfmpegTranscoder(this, cancelled).gif(source, output, start, end, intent.getIntExtra("width", 480), intent.getIntExtra("fps", 12), this::progress));
        else if ("trim".equals(kind)) execute("اكتمل القص", output, () -> trimFast(source, output, start, end, intent.getBooleanExtra("audio", true)));
        else if ("merge".equals(kind)) execute("اكتمل دمج المقاطع", output, () -> merge(intent.getStringArrayExtra("inputs"), output, intent.getBooleanExtra("fade", false)));
        else if ("batch".equals(kind)) execute("اكتملت معالجة الفيديو", null, () -> batch(intent));
        else execute("اكتملت معالجة الفيديو", output, () -> {
            VideoTranscoder.Options o = new VideoTranscoder.Options();
            o.startMs = start; o.endMs = end; o.keepAudio = intent.getBooleanExtra("audio", true); o.outputFormat = intent.getStringExtra("outputFormat"); o.targetBytes = intent.getLongExtra("target", 0); o.aspect = intent.getStringExtra("aspect"); o.shortEdge = intent.getIntExtra("shortEdge", 0); o.videoBitrate = intent.getIntExtra("videoBitrate", 0); o.ratio = intent.getFloatExtra("ratio", 1f); o.frameRate = intent.getIntExtra("frameRate", 0); o.keepHdr = intent.getBooleanExtra("keepHdr", false);
            video(source, output, o, intent.getIntExtra("audioBitrate", 128), intent.getIntExtra("audioSampleRate", 0), this::progress);
        });
    }

    private void video(Uri source, File output, VideoTranscoder.Options o, int audioKbps, int sampleRate, VideoTranscoder.Listener listener) throws Exception {
        String format = o.outputFormat; boolean container = format.startsWith("FFMPEG");
        if (container) FfmpegTranscoder.requireAvailable();
        VideoInfo info = new VideoInfo(this, source);
        if (!info.hasAudio) o.keepAudio = false;
        o.audioBitrateBps = audioKbps * 1000;
        if (!FfmpegTranscoder.available()) { new VideoTranscoder(this, cancelled).transcode(source, output, o, listener); return; }
        // الفيديو أولاً بدون صوت، ثم يؤخذ الصوت من الملف الأصلي مباشرة. هكذا يشتغل مع أي ترميز صوت وأي حاوية.
        boolean audio = o.keepAudio; o.keepAudio = false;
        long end = o.endMs > 0 ? o.endMs : info.durationMs, duration = end - o.startMs;
        if (audio && o.targetBytes > 0) o.targetBytes = Math.max(1, o.targetBytes - audioKbps * 1000L * duration / 8000);
        File temp = new File(output.getParentFile(), ".videox_temp_" + System.currentTimeMillis() + (format.startsWith("WEBM") ? ".webm" : format.startsWith("3GP") ? ".3gp" : ".mp4"));
        try {
            long target = o.targetBytes; int first = target > 0 ? 55 : 85;
            encodeVideo(source, temp, o, info, end, p -> listener.onProgress(p * first / 100));
            // بعض المشفّرات تتجاهل معدل البت وتطلع ملفاً أكبر من المطلوب. نقيس الناتج ونعيد مرة واحدة بمعدل مصحح.
            if (target > 0 && temp.length() > target * 1.06) {
                o.targetBytes = Math.max(1, (long) (target * .97 * target / temp.length()));
                encodeVideo(source, temp, o, info, end, p -> listener.onProgress(first + p * (85 - first) / 100));
            }
            FfmpegTranscoder ffmpeg = new FfmpegTranscoder(this, cancelled); FfmpegTranscoder.Listener rest = p -> listener.onProgress(85 + p * 15 / 100);
            if (audio) ffmpeg.muxAudio(temp, source, output, format, o.startMs, end, audioKbps, sampleRate, duration, rest); else ffmpeg.remuxSilent(temp, output, format, duration, rest);
        } finally { temp.delete(); }
    }

    private void encodeVideo(Uri source, File temp, VideoTranscoder.Options o, VideoInfo info, long end, VideoTranscoder.Listener listener) throws Exception {
        try { new VideoTranscoder(this, cancelled).transcode(source, temp, o, listener); }
        catch (Exception e) {
            Log.w("VideoX", "device encoder failed", e);
            if (!info.hdr || cancelled.get() || o.outputFormat.startsWith("WEBM") || !FfmpegTranscoder.available()) throw e;
            new FfmpegTranscoder(this, cancelled).hdrVideo(source, temp, o, info, end, listener::onProgress);
        }
    }

    private void convertAudio(Uri source, Intent intent, long start, long end) throws Exception {
        String[] formats = intent.getStringArrayExtra("audioFormats"), outputs = intent.getStringArrayExtra("outputs"); int kbps = intent.getIntExtra("audioBitrate", 128), rate = intent.getIntExtra("audioSampleRate", 0); float gain = intent.getFloatExtra("gain", 1f);
        if (!new VideoInfo(this, source).hasAudio) throw new IllegalArgumentException("هذا الملف لا يحتوي على صوت");
        File cover = cover(source, intent.getStringExtra("cover"), start);
        try {
            each(outputs.length, i -> {
                File output = new File(outputs[i]); String format = formats[i]; VideoTranscoder.Listener part = p -> progress((i * 100 + p) / outputs.length);
                try {
                    boolean cut = intent.hasExtra("total"), remove = intent.getBooleanExtra("remove", false); long fadeIn = intent.getLongExtra("fadeIn", 0), fadeOut = intent.getLongExtra("fadeOut", 0);
                    if (cut && (remove || fadeIn > 0 || fadeOut > 0)) FfmpegTranscoder.requireAvailable();
                    if (cut && FfmpegTranscoder.available()) new FfmpegTranscoder(this, cancelled).cutAudio(source, output, format, kbps, intent.getLongExtra("total", end), start, end, remove, gain, fadeIn, fadeOut, intent.getStringExtra("title"), intent.getStringExtra("artist"), cover, part::onProgress);
                    else if (FfmpegTranscoder.available()) new FfmpegTranscoder(this, cancelled).convertAudio(source, output, format, kbps, rate, start, end, gain, intent.getStringExtra("title"), intent.getStringExtra("artist"), cover, part::onProgress);
                    else if ("MP3".equals(format)) new Mp3Transcoder(this, cancelled).convert(source, output, kbps, rate, start, end, gain, part::onProgress);
                    else if ("WAV".equals(format)) new WavTranscoder(this, cancelled).convert(source, output, rate, start, end, gain, part::onProgress);
                    else FfmpegTranscoder.requireAvailable();
                } catch (Exception e) { output.delete(); throw e; }
                return output;
            });
        } finally { if (cover != null) cover.delete(); }
    }

    /** الغلاف تحسين إضافي، وفشله لا يوقف استخراج الصوت. */
    private File cover(Uri video, String choice, long atMs) {
        if (choice == null || choice.isEmpty()) return null;
        File file = new File(Storage.outputDir(this), ".videox_cover_" + System.currentTimeMillis() + ".jpg");
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            Bitmap image; if ("frame".equals(choice)) { retriever.setDataSource(this, video); image = retriever.getFrameAtTime(atMs * 1000); }
            else if ("embedded".equals(choice)) { retriever.setDataSource(this, video); byte[] data = retriever.getEmbeddedPicture(); image = data == null ? null : BitmapFactory.decodeByteArray(data, 0, data.length); }
            else image = ImageCompressor.load(this, Uri.parse(choice), 1400);
            if (image == null) return null;
            ImageCompressor.cover(image, file); return file;
        } catch (Exception e) { Log.w("VideoX", "cover failed", e); file.delete(); return null; }
        finally { try { retriever.release(); } catch (Exception ignored) {} }
    }

    private interface Item { File run(int index) throws Exception; }

    /** ينفذ عدة ملفات بالتتابع. المكتمل يبقى للمستخدم حتى لو فشل بعضها أو ألغى البقية. */
    private void each(int count, Item item) throws Exception {
        ArrayList<String> results = new ArrayList<>(); Exception failure = null; int failed = 0;
        for (int i = 0; i < count && !cancelled.get(); i++) {
            try { results.add(item.run(i).getAbsolutePath()); }
            catch (Exception e) { if (!cancelled.get()) { failed++; failure = e; Log.w("VideoX", "item " + i + " failed", e); } }
        }
        if (results.isEmpty()) { if (cancelled.get()) throw new InterruptedException("تم إلغاء العملية"); throw failure != null ? failure : new IllegalStateException("لا توجد ملفات للمعالجة"); }
        batchFailed = failed;
        if (count == 1) completedPath = results.get(0); else completedPaths = results;
    }

    private void images(Intent intent) throws Exception {
        // فولدر كامل قد يحوي آلاف الصور، وهذا أكبر من حد رسائل أندرويد، لذلك تمر القائمة بالذاكرة.
        String[] given = intent.getStringArrayExtra("inputs"), inputs = given != null ? given : pendingInputs, places = given != null ? null : pendingPlaces; pendingInputs = null; pendingPlaces = null; if (inputs == null) throw new IllegalStateException("لا توجد صور للمعالجة");
        FrameMath.Level level = FrameMath.Level.valueOf(intent.getStringExtra("level")); boolean webp = intent.getBooleanExtra("webp", false);
        String asked = intent.getStringExtra("name"), name = asked == null || asked.trim().isEmpty() ? "" : Storage.cleanName(asked); int digits = Math.max(3, String.valueOf(inputs.length).length());
        each(inputs.length, i -> {
            Uri source = Uri.parse(inputs[i]); File file = ImageCompressor.compress(this, source, Storage.outputDir(this), level, webp); String end = webp ? ".webp" : ".jpg";
            String title = name.isEmpty() ? Storage.cleanName(Storage.withoutExtension(Storage.meta(this, source).name)) : name + "_" + String.format(java.util.Locale.US, "%0" + digits + "d", i + 1);
            if (!name.isEmpty()) { File named = new File(file.getParentFile(), Storage.safeName(title) + "_VideoX_" + System.currentTimeMillis() + end); if (file.renameTo(named)) file = named; }
            String place = places == null || places[i].isEmpty() ? "" : places[i] + "/"; PLACES.put(file.getAbsolutePath(), place + title + end); progress((i + 1) * 100 / inputs.length); return file;
        });
    }

    private void split(Uri source, Intent intent) throws Exception {
        long part = intent.getLongExtra("partMs", 30_000), total = new VideoInfo(this, source).durationMs; int count = FrameMath.parts(total, part); String base = intent.getStringExtra("base");
        each(count, i -> {
            VideoTranscoder.Options o = new VideoTranscoder.Options(); o.outputFormat = "MP4_AVC"; o.startMs = i * part; o.endMs = i == count - 1 ? total : (i + 1) * part;
            File output = new File(Storage.outputDir(this), String.format(java.util.Locale.US, "%s_VideoX_Part%02d_%d.mp4", base, i + 1, System.currentTimeMillis()));
            try { video(source, output, o, 160, 0, p -> progress((i * 100 + p) / count)); } catch (Exception e) { output.delete(); throw e; }
            return output;
        });
    }

    private long keyframeBefore(Uri source, long atMs) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(this, source, null);
            for (int i = 0; i < extractor.getTrackCount(); i++) { String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME); if (mime != null && mime.startsWith("video/")) { extractor.selectTrack(i); extractor.seekTo(atMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); return Math.max(0, extractor.getSampleTime() / 1000); } }
            return 0;
        } finally { extractor.release(); }
    }

    private void trimFast(Uri source, File output, long start, long end, boolean audio) throws Exception {
        // النسخ بلا ضغط يبدأ من فريم أساسي فقط. فيديوهات كثيرة فيها فريم أساسي واحد بأولها، فكان القص يرجع لبداية الفيديو.
        // لذلك ننسخ فقط إذا وقعت البداية على فريم أساسي، ونتأكد من مدة الناتج، وإلا نقص بدقة مع إعادة ضغط بمعدل الأصل.
        try {
            long gap = start - keyframeBefore(source, start);
            if (gap > 60) throw new IllegalStateException("nearest keyframe is " + gap + " ms earlier");
            new FfmpegTranscoder(this, cancelled).trimCopy(source, output, start, end, audio, this::progress);
            long made = new VideoInfo(this, Uri.fromFile(output)).durationMs; if (Math.abs(made - (end - start)) > Math.min(200, Math.max(60, (end - start) / 10))) throw new IllegalStateException("copy gave " + made + " ms instead of " + (end - start));
        }
        catch (InterruptedException stopped) { throw stopped; }
        catch (Exception inexact) {
            if (cancelled.get()) throw new InterruptedException("تم إلغاء العملية");
            Log.i("VideoX", "encoding an exact trim: " + inexact.getMessage()); output.delete(); currentProgress = 0;
            VideoTranscoder.Options o = new VideoTranscoder.Options(); o.outputFormat = "MP4_AVC"; o.startMs = start; o.endMs = end; o.keepAudio = audio;
            video(source, output, o, 192, 0, this::progress);
        }
    }

    private void merge(String[] values, File output, boolean fade) throws Exception {
        ArrayList<Uri> inputs = new ArrayList<>(); for (String value : values) inputs.add(Uri.parse(value));
        if (!fade) try { new VideoMerger(this, cancelled).merge(inputs, output, this::progress); return; }
        catch (InterruptedException stopped) { throw stopped; }
        catch (Exception mismatch) { if (cancelled.get()) throw mismatch; Log.w("VideoX", "quick merge not possible: " + mismatch.getMessage()); /* المقاطع مختلفة: نوحّدها بالمسار التالي */ }
        new FfmpegTranscoder(this, cancelled).merge(inputs, output, output.getParentFile(), fade, this::progress);
    }

    private void batch(Intent intent) throws Exception {
        String[] inputs = intent.getStringArrayExtra("inputs"); File dir = new File(intent.getStringExtra("outputDir")); FrameMath.Level level = FrameMath.Level.valueOf(intent.getStringExtra("level"));
        each(inputs.length, i -> {
            Uri source = Uri.parse(inputs[i]); File output = new File(dir, "VideoX_Batch_" + (i + 1) + "_" + System.currentTimeMillis() + ".mp4");
            VideoTranscoder.Options o = new VideoTranscoder.Options(); VideoInfo info = new VideoInfo(this, source);
            FrameMath.Plan plan = FrameMath.plan(level, info.size, info.durationMs, info.width, info.height, info.frameRate, 128);
            if (plan == null) o.ratio = level.ratio; else { o.targetBytes = plan.targetBytes; o.shortEdge = plan.shortEdge; o.frameRate = plan.frameRate; }
            try { video(source, output, o, 128, 0, p -> progress((i * 100 + p) / inputs.length)); } catch (Exception e) { output.delete(); throw e; }
            return output;
        });
    }

    private void progress(int p){if(cancelled.get()||(p==currentProgress&&p>0))return;currentProgress=p;getSystemService(NotificationManager.class).notify(71,notification(currentLabel,p,false));broadcast("running",p,null);}
    private void notifyDone(String text){getSystemService(NotificationManager.class).notify(71,notification(text,100,true));stopForeground(false);}
    private Notification notification(String title,int p,boolean done){Intent open=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);PendingIntent pi=PendingIntent.getActivity(this,7,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);b.setSmallIcon(R.drawable.ic_stat_videox).setContentTitle(title).setContentText(done?(lastError==null?"اضغط لعرض الملف":lastError):p+"%").setAutoCancel(done).setOnlyAlertOnce(true).setOngoing(!done).setContentIntent(pi);if(!done){b.setProgress(100,p,false);PendingIntent stop=PendingIntent.getService(this,8,new Intent(this,ProcessingService.class).setAction(ACTION_CANCEL),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);b.addAction(new Notification.Action.Builder(Icon.createWithResource(this,R.drawable.ic_stat_videox),"إلغاء",stop).build());}return b.build();}
    private void broadcast(String state,int p,String error){Intent b=new Intent(ACTION_STATUS).setPackage(getPackageName()).putExtra("state",state).putExtra("progress",p);if(error!=null)b.putExtra("error",error);sendBroadcast(b);}
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){if(wakeLock!=null&&wakeLock.isHeld())wakeLock.release();cancelled.set(true);executor.shutdown();super.onDestroy();}
}
