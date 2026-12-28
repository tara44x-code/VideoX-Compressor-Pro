package com.mohannadsatlink.videox;

import android.app.Activity;
import android.Manifest;
import android.content.ClipData;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Space;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ArrayAdapter;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.view.Surface;
import android.view.TextureView;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int PICK_ONE = 201, PICK_MANY = 202, SAVE_OLD = 203;
    static final String PROJECT_URL = "https://github.com/tara44x-code/VideoX-Compressor-Pro";
    private static final int BG = Color.rgb(7, 11, 22), CARD = Color.rgb(16, 25, 44);
    private static final int BLUE = Color.rgb(35, 142, 255), VIOLET = Color.rgb(140, 65, 255);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService previewWorker = Executors.newSingleThreadExecutor();
    private FrameLayout root;
    private Uri selectedUri;
    private VideoInfo info;
    private String pendingMode = "ضغط";
    private File lastOutput;
    private File pendingExport;
    private boolean homeScreen;
    private boolean processing;
    private boolean receiverRegistered;
    private TextureView editorPreview;
    private MediaPlayer editorPlayer;
    private Surface editorSurface;
    private boolean editorPlayerReady;
    private Runnable playerTicker;
    private volatile int editorGeneration;
    private final BroadcastReceiver statusReceiver=new BroadcastReceiver(){@Override public void onReceive(Context context,Intent intent){String state=intent.getStringExtra("state");int p=intent.getIntExtra("progress",0);if("running".equals(state))updateProgress(p);else consumeFinishedJob();}};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        root = new FrameLayout(this); root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); root.setBackgroundColor(BG); setContentView(root);
        // أندرويد 15 يرسم التطبيق تحت شريط الحالة وأزرار التنقل، فنترك لهما مساحة.
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return WindowInsets.CONSUMED;});
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},501);
        Uri incoming = incomingUri(getIntent());
        if(!ProcessingService.running)Storage.deleteLeftovers(this);
        if(ProcessingService.running)showRunningJob();
        else if (incoming != null) loadVideo(incoming, "ضغط"); else showHome();
    }

    @Override protected void onStart(){super.onStart();IntentFilter f=new IntentFilter(ProcessingService.ACTION_STATUS);if(Build.VERSION.SDK_INT>=33)registerReceiver(statusReceiver,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(statusReceiver,f);receiverRegistered=true;consumeFinishedJob();}
    @Override protected void onStop(){if(isEditorPlaying())editorPlayer.pause();if(receiverRegistered){unregisterReceiver(statusReceiver);receiverRegistered=false;}super.onStop();}

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent); Uri incoming = incomingUri(intent); if(incoming!=null&&ProcessingService.running){toast("توجد عملية شغالة، انتظرها أو ألغِها أولاً");return;} if (incoming != null) loadVideo(incoming, "ضغط");
    }

    private Uri incomingUri(Intent i) {
        if (Intent.ACTION_SEND.equals(i.getAction())) return i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (Intent.ACTION_VIEW.equals(i.getAction())) return i.getData();
        return null;
    }

    private void showHome() {
        homeScreen = true; processing = false;
        pendingMode = "ضغط";
        LinearLayout page = page();
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this); icon.setImageResource(com.mohannadsatlink.videox.R.drawable.app_icon);
        header.addView(icon, size(58,58));
        LinearLayout names = column(); names.setPaddingRelative(dp(10),0,0,0);
        LinearLayout brandLine=row();brandLine.setGravity(Gravity.CENTER_VERTICAL);
        brandLine.addView(new NeonText(this,"VideoX Compressor",20,false));
        LinearLayout.LayoutParams proParams=new LinearLayout.LayoutParams(-2,-2);proParams.setMarginStart(dp(7));brandLine.addView(new NeonText(this,"PRO",12,true),proParams);names.addView(brandLine);
        TextView developer=label("المطور: مهند سات لنك",13,Color.rgb(150,170,205),false);developer.setSingleLine(true);names.addView(developer);
        header.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT,1));
        page.addView(header);
        page.addView(space(14));

        TextView hero = label("ضغط قوي مع الحفاظ على نقاوة الفيديو", 20, Color.WHITE, true);
        hero.setGravity(Gravity.CENTER); page.addView(hero);
        TextView sub = label("كل المعالجة تتم داخل جهازك بدون رفع الفيديو", 14, Color.rgb(151,170,205), false);
        sub.setGravity(Gravity.CENTER); page.addView(sub);
        page.addView(space(14));

        LinearLayout tools1 = row();
        tools1.addView(tool("◫", "ضغط الفيديو", "عالي • متوسط • خفيف", v -> pick(false,"ضغط")), weight());
        tools1.addView(tool("✂", "قص الفيديو", "شريط قص مرئي ودقيق", v -> pick(false,"قص")), weightMargin());
        page.addView(tools1); page.addView(space(12));
        LinearLayout tools2 = row();
        tools2.addView(tool("↻", "تحويل الفيديو", "MP4 • 3GP • WebM", v -> pick(false,"تحويل")), weight());
        tools2.addView(tool("▣", "دمج الفيديوهات", "ترتيب وتوحيد المقاطع", v -> pick(true,"دمج")), weightMargin());
        page.addView(tools2); page.addView(space(12));
        View audioTool = tool("♫", "استخراج الصوت MP3", "فصل الصوت عن الفيديو • MP3 • WAV • AAC • M4A • OGG", v -> pick(false,"صوت"));
        page.addView(audioTool, match()); page.addView(space(16));
        View batchTool = tool("≡", "معالجة دفعة Pro", "ضغط عدة فيديوهات بالتتابع", v -> pick(true,"دفعة"));
        page.addView(batchTool, match()); page.addView(space(16));

        View studioTool = tool("✦", "أدوات تعديل Pro", "تدوير • سرعة • تحسين • خصوصية", v -> pick(false,"تحرير"));
        page.addView(studioTool, match()); page.addView(space(16));

        Button history = secondary("سجل الملفات"); history.setOnClickListener(v -> { homeScreen=false; showHistory(); }); page.addView(history, match());
        Button settings = secondary("الإعدادات ومعلومات التطبيق"); settings.setOnClickListener(v -> { homeScreen=false; showSettings(); }); page.addView(settings, matchTop(10));
        setPage(page);
    }

    private View tool(String glyph, String title, String subtitle, View.OnClickListener click) {
        LinearLayout box = card(); box.setGravity(Gravity.CENTER); box.setMinimumHeight(dp(126)); box.setPadding(dp(10),dp(14),dp(10),dp(14)); box.setOnClickListener(click); box.setClickable(true);
        TextView g = label(glyph, 34, Color.rgb(96,175,255), true); g.setGravity(Gravity.CENTER); box.addView(g);
        TextView t = label(title, 17, Color.WHITE, true); t.setGravity(Gravity.CENTER); box.addView(t,matchTop(3));
        TextView s = label(subtitle, 13, Color.rgb(170,188,218), false); s.setGravity(Gravity.CENTER); box.addView(s,matchTop(4));
        return box;
    }

    private void pick(boolean many, String mode) {
        pendingMode = mode;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (many) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, many ? PICK_MANY : PICK_ONE);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data); if (result != RESULT_OK || data == null) return;
        if (request == SAVE_OLD) {
            Uri target = data.getData(); File source = pendingExport;
            if (target != null && source != null) copyToUri(source, target);
            return;
        }
        if (request == PICK_ONE) {
            Uri uri = data.getData(); if (uri != null) { persist(uri,data); loadVideo(uri,pendingMode); }
        } else if (request == PICK_MANY) {
            ArrayList<Uri> list = new ArrayList<>(); ClipData clip = data.getClipData();
            if (clip != null) for (int n=0;n<clip.getItemCount();n++) { Uri u=clip.getItemAt(n).getUri(); persist(u,data); list.add(u); }
            else if (data.getData()!=null) list.add(data.getData());
            if (list.isEmpty()) toast("اختر فيديو واحداً على الأقل");
            else if(list.size()<2)toast("اختر مقطعين على الأقل");
            else if("دفعة".equals(pendingMode))showBatchPage(list);else showMergeOrder(list);
        }
    }


    private void persist(Uri uri, Intent data) {
        try { getContentResolver().takePersistableUriPermission(uri, data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
    }

    void loadVideo(Uri uri, String mode) {
        if (uri == null) { toast("لم يتم اختيار فيديو"); return; }
        selectedUri = uri;
        final String requestedMode = mode == null ? "ضغط" : mode;
        pendingMode = requestedMode;
        worker.execute(() -> {
            try {
                VideoInfo loaded = new VideoInfo(getApplicationContext(), uri);
                ui.post(() -> {
                    if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                    info = loaded;
                    pendingMode = requestedMode;
                    if ("صوت".equals(requestedMode)) showAudioPageSafely();
                    else if ("تحرير".equals(requestedMode)) showStudioEditPageSafely();
                    else showEditorSafely();
                });
            } catch (Throwable e) {
                ui.post(() -> {
                    if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                    toast("تعذر قراءة الفيديو: " + clean(e));
                    showHome();
                });
            }
        });
    }

    private void showEditorSafely() {
        try {
            if (info == null || selectedUri == null) throw new IllegalStateException("بيانات الفيديو غير جاهزة");
            showEditor();
        } catch (Throwable e) {
            stopPlayerTicker();
            toast("تعذر فتح إعدادات الفيديو: " + clean(e));
            showHome();
        }
    }

    private void showAudioPageSafely() {
        try {
            if (info == null || selectedUri == null) throw new IllegalStateException("بيانات الفيديو غير جاهزة");
            showAudioPage();
        } catch (Throwable e) {
            toast("تعذر فتح إعدادات الصوت: " + clean(e));
            showHome();
        }
    }

    private void showStudioEditPageSafely() {
        try {
            if (info == null || selectedUri == null) throw new IllegalStateException("بيانات الفيديو غير جاهزة");
            showStudioEditPage();
        } catch (Throwable e) {
            toast("تعذر فتح أدوات Pro: " + clean(e));
            showHome();
        }
    }

    private void showStudioEditPage() {
        homeScreen=false; processing=false;
        LinearLayout p=page(); p.addView(titleBar("أدوات تعديل Pro",this::showHome));
        LinearLayout file=card(); file.addView(label(info.name,17,Color.WHITE,true));
        file.addView(label(info.details(),13,Color.rgb(151,170,205),false),matchTop(5));
        file.addView(label(info.technicalDetails(),13,Color.rgb(94,205,137),true),matchTop(6)); p.addView(file,matchTop(12));

        p.addView(section("الصورة والحركة"));
        String[] rotationNames={"بدون تدوير","تدوير 90° لليمين","تدوير 90° لليسار","تدوير 180°"};
        int[] rotationValues={0,90,-90,180}; Spinner rotation=styledSpinner(rotationNames); p.addView(rotation);
        CheckBox mirror=new CheckBox(this); mirror.setText("عكس الفيديو أفقياً"); mirror.setTextColor(Color.WHITE); mirror.setButtonTintList(android.content.res.ColorStateList.valueOf(BLUE)); p.addView(mirror,matchTop(8));
        String[] speedNames={"السرعة: 0.50×","السرعة: 0.75×","السرعة: 1.00× — الأصلية","السرعة: 1.25×","السرعة: 1.50×","السرعة: 2.00×"};
        float[] speedValues={.5f,.75f,1f,1.25f,1.5f,2f}; Spinner speed=styledSpinner(speedNames); speed.setSelection(2); p.addView(speed,matchTop(8));
        String[] visualNames={"الصورة: أصلية","إضاءة تلقائية","ألوان حيوية","إزالة تشويش + زيادة الحدة"};
        Spinner visual=styledSpinner(visualNames); p.addView(visual,matchTop(8));

        p.addView(section("الصوت والخصوصية"));
        String[] audioNames={"الصوت: أصلي","تنظيف الضوضاء","وضوح الحوار","كتم الصوت بالكامل"};
        Spinner audio=styledSpinner(audioNames); p.addView(audio);
        CheckBox privacy=new CheckBox(this); privacy.setText("حذف الموقع وبيانات الكاميرا والـ Metadata"); privacy.setTextColor(Color.WHITE); privacy.setChecked(true); privacy.setButtonTintList(android.content.res.ColorStateList.valueOf(BLUE)); p.addView(privacy,matchTop(8));

        p.addView(section("قص اختياري بدقة"));
        TrimPanel trim=new TrimPanel(p,"▶ تشغيل");
        p.addView(label("الناتج MP4/H.264 عالي التوافق. تُطبّق الخيارات فعلياً بمحرك FFmpeg داخل الجهاز.",12,Color.rgb(151,170,205),false),matchTop(12));
        Button go=action("✦ بدء التعديل Pro",VIOLET); go.setOnClickListener(v->{
            startStudioEdit(rotationValues[rotation.getSelectedItemPosition()],mirror.isChecked(),speedValues[speed.getSelectedItemPosition()],visual.getSelectedItemPosition(),audio.getSelectedItemPosition(),privacy.isChecked(),trim.startMs(),trim.endMs());
        }); p.addView(go,matchTop(20)); setPage(p); trim.open();
    }

    private void startStudioEdit(int rotation,boolean mirror,float speed,int visual,int audio,boolean stripMetadata,long startMs,long endMs){
        startJob(new Intent().putExtra("jobKind","studio").putExtra("input",selectedUri.toString()).putExtra("output",new File(Storage.outputDir(this),baseName()+"_VideoX_Studio_"+System.currentTimeMillis()+".mp4").getAbsolutePath()).putExtra("original",info.size).putExtra("rotation",rotation).putExtra("mirror",mirror).putExtra("speed",speed).putExtra("visual",visual).putExtra("studioAudio",audio).putExtra("stripMetadata",stripMetadata).putExtra("start",startMs).putExtra("end",endMs),"جاري تطبيق تعديلات Pro…");
    }

    private void showEditor() {
        homeScreen = false; processing = false;
        boolean trimMode = "قص".equals(pendingMode);
        boolean convertMode = "تحويل".equals(pendingMode);
        String editorTitle = trimMode ? "قص الفيديو" : convertMode ? "تحويل الفيديو" : "ضغط الفيديو";
        LinearLayout page = page(); page.addView(titleBar(editorTitle, this::showHome)); page.addView(space(10));
        FrameLayout previewFrame = new FrameLayout(this);
        previewFrame.setBackgroundColor(Color.BLACK);
        TextureView preview = new TextureView(this); preview.setOpaque(true);
        previewFrame.addView(preview, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        page.addView(previewFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(205)));
        TextView previewStatus=label("جاري تجهيز معاينة الفيديو…",13,Color.rgb(151,170,205),false);previewStatus.setGravity(Gravity.CENTER);page.addView(previewStatus,matchTop(5));

        LinearLayout playerCard=card(); TextView playTime=label("00:00 / "+VideoInfo.time(info.durationMs),14,Color.WHITE,true);playTime.setGravity(Gravity.CENTER);playerCard.addView(playTime);
        SeekBar playback=new SeekBar(this);playback.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);playback.setMax((int)Math.max(1,Math.min(Integer.MAX_VALUE,info.durationMs)));playerCard.addView(playback,matchTop(6));
        LinearLayout transport=row();transport.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);Button rewind=secondary("−10 ث");Button playPause=action("▶ تشغيل",BLUE);Button forward=secondary("+10 ث");transport.addView(rewind,weight());transport.addView(playPause,weightMargin());transport.addView(forward,weightMargin());playerCard.addView(transport,matchTop(6));
        page.addView(playerCard,matchTop(8));
        LinearLayout file = card(); TextView n = label(info.name,17,Color.WHITE,true); n.setSingleLine(); file.addView(n); file.addView(label(info.details(),13,Color.rgb(150,171,205),false));file.addView(label(info.technicalDetails(),13,Color.rgb(94,205,137),true),matchTop(6));
        page.addView(file, matchTop(12));

        LevelPicker levels=new LevelPicker(this,convertMode); if(convertMode)levels.select(FrameMath.Level.LOW);
        if (!trimMode) { page.addView(section(convertMode ? "جودة التحويل" : "اختر قوة الضغط")); page.addView(levels, match()); }

        TextView trimSection=section("نطاق القص");page.addView(trimSection);
        LinearLayout trim=card(); TextView times=label(rangeText(0,info.durationMs),15,Color.WHITE,true); times.setGravity(Gravity.CENTER); trim.addView(times);
        TextView trimHint=label("تظهر لقطات الفيديو هنا — اسحب المقبضين لتحديد الجزء",12,Color.rgb(151,170,205),false);trimHint.setGravity(Gravity.CENTER);trim.addView(trimHint,matchTop(5));
        VideoTrimBar trimBar=new VideoTrimBar(this);trim.addView(trimBar,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(104)));page.addView(trim);
        LinearLayout markButtons=row();markButtons.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);Button markStart=secondary("تعيين الحالية كبداية");Button markEnd=secondary("تعيين الحالية كنهاية");markButtons.addView(markStart,weight());markButtons.addView(markEnd,weightMargin());trim.addView(markButtons,matchTop(8));
        final long[] mediaDuration={Math.max(1,info.durationMs)};trimBar.setDuration(info.durationMs);
        trimBar.setListener((rangeStart,rangeEnd,fromUser)->{long a=(long)(mediaDuration[0]*rangeStart),b=(long)(mediaDuration[0]*rangeEnd);times.setText(rangeText(a,b));if(fromUser)seekEditor(Math.abs(editorPosition()-a)<=Math.abs(editorPosition()-b)?a:b);});
        if(!trimMode){trimSection.setVisibility(View.GONE);trim.setVisibility(View.GONE);}

        final boolean[] playbackDragging={false};
        playback.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean fromUser){if(fromUser){seekEditor(p);playTime.setText(VideoInfo.time(p)+" من "+VideoInfo.time(mediaDuration[0]));}}public void onStartTrackingTouch(SeekBar s){playbackDragging[0]=true;}public void onStopTrackingTouch(SeekBar s){playbackDragging[0]=false;seekEditor(s.getProgress());}});
        playPause.setEnabled(false);playPause.setAlpha(.55f);playPause.setOnClickListener(v->{if(!editorPlayerReady||editorPlayer==null)return;if(isEditorPlaying()){editorPlayer.pause();playPause.setText("▶ تشغيل");}else{long endMs=(long)(mediaDuration[0]*trimBar.getEnd());if(editorPosition()>=endMs-200)seekEditor((long)(mediaDuration[0]*trimBar.getStart()));editorPlayer.start();playPause.setText("❚❚ إيقاف");}});
        preview.setOnClickListener(v->playPause.performClick());
        rewind.setOnClickListener(v->seekEditor(Math.max(0,editorPosition()-10000L)));
        forward.setOnClickListener(v->seekEditor(Math.min(mediaDuration[0],editorPosition()+10000L)));
        markStart.setOnClickListener(v->trimBar.setStart(editorPosition()/(float)Math.max(1,mediaDuration[0])));
        markEnd.setOnClickListener(v->trimBar.setEnd(editorPosition()/(float)Math.max(1,mediaDuration[0])));

        CheckBox audio=new CheckBox(this); audio.setText("الاحتفاظ بالصوت الأصلي"); audio.setTextColor(Color.WHITE); audio.setChecked(true); audio.setButtonTintList(android.content.res.ColorStateList.valueOf(BLUE)); page.addView(audio,matchTop(12));
        final Runnable[] refresh={()->{}};
        Spinner hdrMode=styledSpinner(VideoTranscoder.canKeepHdr()?new String[]{"تحويل إلى SDR بألوان صحيحة","الحفاظ على HDR بترميز H.265 10-bit"}:new String[]{"تحويل إلى SDR بألوان صحيحة"});
        if(info.hdr){page.addView(section("هذا الفيديو HDR"));page.addView(hdrMode);if(!VideoTranscoder.canKeepHdr())page.addView(label("هاتفك لا يعلن دعم ترميز HDR، لذلك يتوفر التحويل إلى SDR فقط.",12,Color.rgb(151,170,205),false),matchTop(6));}
        LinearLayout adv=column();adv.setVisibility(convertMode?View.VISIBLE:View.GONE);
        if(!trimMode){Button toggle=secondary(convertMode?"إعدادات الصيغة ▴":"إعدادات متقدمة ▾");toggle.setOnClickListener(v->{boolean open=adv.getVisibility()!=View.VISIBLE;adv.setVisibility(open?View.VISIBLE:View.GONE);toggle.setText((convertMode?"إعدادات الصيغة ":"إعدادات متقدمة ")+(open?"▴":"▾"));});page.addView(toggle,matchTop(14));page.addView(adv,matchTop(10));}
        String[] formatNames={"MP4 — H.264 (توافق أعلى)","MP4 — H.265 (حجم أقل)","3GP — H.264","WebM — VP8","WebM — VP9","MKV — حاوية Matroska حقيقية","MOV — QuickTime حقيقي","AVI — MPEG-4/MP3 حقيقي"};
        String[] formatValues={"MP4_AVC","MP4_HEVC","3GP_AVC","WEBM_VP8","WEBM_VP9","FFMPEG_MKV","FFMPEG_MOV","FFMPEG_AVI"};
        Spinner outputFormat=styledSpinner(formatNames);adv.addView(outputFormat);
        adv.addView(label("حجم نهائي محدد",15,Color.WHITE,true),matchTop(12));
        EditText targetMb=new EditText(this);targetMb.setHint("اكتب الحجم المطلوب بالميغابايت — اختياري");targetMb.setHintTextColor(Color.GRAY);targetMb.setTextColor(Color.WHITE);targetMb.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);targetMb.setBackground(round(CARD,14,Color.rgb(48,72,110)));targetMb.setPadding(dp(14),dp(12),dp(14),dp(12));adv.addView(targetMb,matchTop(7));
        String[] profileNames={"PRO ذكي — إعداد يدوي","واتساب سريع — 720p","تيليغرام متوازن — 1080p","جودة عالية — 1080p/60"};Spinner profiles=styledSpinner(profileNames);adv.addView(profiles,matchTop(10));
        String autoLabel=convertMode?"تلقائية":"تلقائية حسب قوة الضغط";
        String[] resolutionNames={"الدقة: "+autoLabel,"الدقة: الأصلية","الدقة: 240p","الدقة: 360p","الدقة: 480p","الدقة: 720p","الدقة: 1080p","الدقة: 2K 1440p","الدقة: 4K 2160p"};int[] resolutionValues={-1,0,240,360,480,720,1080,1440,2160};Spinner resolution=styledSpinner(resolutionNames);adv.addView(resolution,matchTop(10));
        String[] bitrateNames={"Video Bitrate: تلقائي","Video: 500 kbps","Video: 800 kbps","Video: 1000 kbps","Video: 1500 kbps","Video: 2000 kbps","Video: 3000 kbps","Video: 4000 kbps","Video: 6000 kbps","Video: 8000 kbps","Video: 12000 kbps","Video: 20000 kbps"};int[] bitrateValues={0,500,800,1000,1500,2000,3000,4000,6000,8000,12000,20000};Spinner videoBitrate=styledSpinner(bitrateNames);adv.addView(videoBitrate,matchTop(10));
        String[] fpsNames={"الفريمات: "+autoLabel,"الفريمات: الأصلية","15 FPS","24 FPS","25 FPS","30 FPS","50 FPS","60 FPS"};int[] fpsValues={-1,0,15,24,25,30,50,60};Spinner fps=styledSpinner(fpsNames);adv.addView(fps,matchTop(10));
        String[] videoAudioBitrateNames={"جودة الصوت: 64 kbps","جودة الصوت: 96 kbps","جودة الصوت: 128 kbps","جودة الصوت: 192 kbps","جودة الصوت: 256 kbps","جودة الصوت: 320 kbps"};int[] videoAudioBitrateValues={64,96,128,192,256,320};Spinner videoAudioBitrate=styledSpinner(videoAudioBitrateNames);videoAudioBitrate.setSelection(2);adv.addView(videoAudioBitrate,matchTop(10));
        String[] videoSampleNames={"معدل عينة الصوت: الأصلي","32000 Hz","44100 Hz","48000 Hz"};int[] videoSampleValues={0,32000,44100,48000};Spinner videoSampleRate=styledSpinner(videoSampleNames);adv.addView(videoSampleRate,matchTop(10));
        profiles.setOnItemSelectedListener(selected(position->{if(position==1){resolution.setSelection(5);videoBitrate.setSelection(4);fps.setSelection(5);}else if(position==2){resolution.setSelection(6);videoBitrate.setSelection(6);fps.setSelection(5);}else if(position==3){resolution.setSelection(6);videoBitrate.setSelection(8);fps.setSelection(7);}}));
        Spinner[] saved={resolution,videoBitrate,fps,outputFormat,videoAudioBitrate,videoSampleRate};
        Button savePreset=secondary("حفظ الإعدادات الحالية كقالب");savePreset.setOnClickListener(v->{android.content.SharedPreferences.Editor edit=getPreferences(MODE_PRIVATE).edit();for(int i=0;i<saved.length;i++)edit.putInt("template_"+i,saved[i].getSelectedItemPosition());edit.apply();toast("تم حفظ القالب");});adv.addView(savePreset,matchTop(10));
        Button loadPreset=secondary("تطبيق القالب المحفوظ");loadPreset.setOnClickListener(v->{if(getPreferences(MODE_PRIVATE).getInt("template_0",-1)<0){toast("لا يوجد قالب محفوظ بعد");return;}for(int i=0;i<saved.length;i++)saved[i].setSelection(getPreferences(MODE_PRIVATE).getInt("template_"+i,0));toast("تم تطبيق القالب");});adv.addView(loadPreset,matchTop(10));
        Spinner aspect=new Spinner(this);String[] aspects={"الأصلي","16:9","9:16","1:1"};ArrayAdapter<String> aspectAdapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,aspects);aspect.setAdapter(aspectAdapter);aspect.setBackground(round(CARD,14,Color.rgb(48,72,110)));adv.addView(aspect,matchTop(10));
        TextView estimate=label("",16,Color.rgb(94,205,137),true);estimate.setGravity(Gravity.CENTER);if(!trimMode)page.addView(estimate,matchTop(14));
        refresh[0]=()->{
            int kbps=audio.isChecked()&&info.hasAudio?videoAudioBitrateValues[videoAudioBitrate.getSelectedItemPosition()]:0;
            for(FrameMath.Level level:FrameMath.Level.values()){VideoJob job=videoJob(level,null,-1,0,-1,kbps,convertMode);levels.setResult(level,info.size>0?VideoInfo.ltr("≈ "+VideoInfo.bytes(job.expectedBytes)):"",VideoInfo.ltr(job.size)+(info.size>0?"  •  توفير "+VideoInfo.ltr(Math.max(0,Math.round(100-job.expectedBytes*100d/info.size))+"%"):""));}
            Double typed=parseTargetMb(targetMb);if(typed!=null&&(typed.isNaN()||typed<=0)){estimate.setText("اكتب حجماً صحيحاً");return;}
            int manual=bitrateValues[videoBitrate.getSelectedItemPosition()]*1000;levels.setActive(typed==null&&manual==0);
            VideoJob job=videoJob(levels.level(),typed,resolutionValues[resolution.getSelectedItemPosition()],manual,fpsValues[fps.getSelectedItemPosition()],kbps,convertMode);
            estimate.setText("الناتج  "+VideoInfo.ltr("≈ "+VideoInfo.bytes(job.expectedBytes))+"  •  "+VideoInfo.ltr(job.size));
        };
        levels.setListener(level->{targetMb.setText("");videoBitrate.setSelection(0);refresh[0].run();});
        android.widget.AdapterView.OnItemSelectedListener onChange=selected(position->refresh[0].run());resolution.setOnItemSelectedListener(onChange);videoBitrate.setOnItemSelectedListener(onChange);fps.setOnItemSelectedListener(onChange);videoAudioBitrate.setOnItemSelectedListener(onChange);audio.setOnCheckedChangeListener((v,on)->refresh[0].run());
        targetMb.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(android.text.Editable e){refresh[0].run();}});
        refresh[0].run();
        Button go=action(trimMode?"✂ بدء القص":convertMode?"↻ بدء التحويل":"◫ ابدأ الضغط",VIOLET);go.setOnClickListener(v->{
            long a=(long)(info.durationMs*trimBar.getStart()),b=(long)(info.durationMs*trimBar.getEnd());boolean keepHdr=info.hdr&&hdrMode.getSelectedItemPosition()==1;
            if(trimMode){VideoJob job=new VideoJob();job.ratio=1f;startTranscode(job,a,b,audio.isChecked(),aspects[0],keepHdr?"MP4_HEVC":"MP4_AVC",192,0,keepHdr);return;}
            Double typed=parseTargetMb(targetMb);if(typed!=null&&(typed.isNaN()||typed<=0)){toast("اكتب حجماً صحيحاً أكبر من صفر");return;}
            int kbps=videoAudioBitrateValues[videoAudioBitrate.getSelectedItemPosition()];
            if(typed!=null){long target=(long)(typed*1024*1024);if(!convertMode&&info.size>0&&target>=info.size){toast("الحجم المطلوب يجب أن يكون أصغر من حجم الفيديو الأصلي");return;}if(target*8_000/Math.max(1,info.durationMs)-(audio.isChecked()?kbps*1000L:0)<150_000){toast("الحجم المطلوب صغير جداً لهذه المدة؛ اختر حجماً أكبر");return;}}
            VideoJob job=videoJob(levels.level(),typed,resolutionValues[resolution.getSelectedItemPosition()],bitrateValues[videoBitrate.getSelectedItemPosition()]*1000,fpsValues[fps.getSelectedItemPosition()],audio.isChecked()&&info.hasAudio?kbps:0,convertMode);
            String format=formatValues[outputFormat.getSelectedItemPosition()];if(keepHdr&&!format.endsWith("HEVC")){format="MP4_HEVC";toast("الحفاظ على HDR يحتاج MP4 بترميز H.265، وتم اختياره تلقائياً");}
            startTranscode(job,a,b,audio.isChecked(),aspects[aspect.getSelectedItemPosition()],format,kbps,videoSampleValues[videoSampleRate.getSelectedItemPosition()],keepHdr);
        });page.addView(go,matchTop(16));
        page.addView(label("قد يختلف الحجم النهائي حسب محتوى الفيديو وقدرات جهازك.",12,Color.GRAY,false),matchTop(10));
        setPage(page);
        int thumbnailGeneration=editorGeneration;
        if(trimMode)loadTrimThumbnails(trimBar,selectedUri,info.durationMs,thumbnailGeneration);
        editorPreview=preview;
        Runnable openPlayer=()->{if(editorPreview!=preview||!preview.isAvailable()||editorPlayer!=null)return;try{editorSurface=new Surface(preview.getSurfaceTexture());MediaPlayer mp=new MediaPlayer();editorPlayer=mp;mp.setDataSource(this,selectedUri);mp.setSurface(editorSurface);mp.setScreenOnWhilePlaying(true);mp.setOnVideoSizeChangedListener((player,w,h)->fitPreview(preview,w,h));mp.setOnPreparedListener(player->{if(editorPlayer!=player||editorPreview!=preview)return;editorPlayerReady=true;int duration=player.getDuration()>0?player.getDuration():(int)Math.min(Integer.MAX_VALUE,info.durationMs);mediaDuration[0]=Math.max(1,duration);playback.setMax((int)mediaDuration[0]);playTime.setText("00:00 من "+VideoInfo.time(mediaDuration[0]));times.setText(rangeText((long)(mediaDuration[0]*trimBar.getStart()),(long)(mediaDuration[0]*trimBar.getEnd())));previewStatus.setVisibility(View.GONE);playPause.setEnabled(true);playPause.setAlpha(1f);player.seekTo(1,MediaPlayer.SEEK_CLOSEST);playerTicker=new Runnable(){@Override public void run(){if(editorPreview!=preview||editorPlayer!=player)return;int current=editorPosition();long rangeEnd=(long)(mediaDuration[0]*trimBar.getEnd());if(isEditorPlaying()&&current>=rangeEnd){player.pause();seekEditor(rangeEnd);playPause.setText("▶ تشغيل");current=(int)rangeEnd;}if(!playbackDragging[0])playback.setProgress(Math.min(playback.getMax(),current));trimBar.setPlayhead(current/(float)Math.max(1,mediaDuration[0]));playTime.setText(VideoInfo.time(current)+" من "+VideoInfo.time(mediaDuration[0]));ui.postDelayed(this,250);}};ui.post(playerTicker);});mp.setOnCompletionListener(player->playPause.setText("▶ تشغيل"));mp.setOnErrorListener((player,what,extra)->{editorPlayerReady=false;playPause.setEnabled(false);playPause.setAlpha(.55f);previewStatus.setText("تعذر عرض المعاينة بسبب ترميز الفيديو في هذا الجهاز. يمكنك متابعة الضغط أو التحويل.");previewStatus.setTextColor(Color.rgb(255,170,80));return true;});mp.prepareAsync();}catch(Exception e){previewStatus.setText("تعذر فتح معاينة الفيديو: "+clean(e));previewStatus.setTextColor(Color.rgb(255,170,80));}};
        preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){public void onSurfaceTextureAvailable(SurfaceTexture surface,int width,int height){openPlayer.run();}public void onSurfaceTextureSizeChanged(SurfaceTexture surface,int width,int height){}public boolean onSurfaceTextureDestroyed(SurfaceTexture surface){stopPlayerTicker();return true;}public void onSurfaceTextureUpdated(SurfaceTexture surface){}});
        if(preview.isAvailable())openPlayer.run();
    }

    private static final class VideoJob { long targetBytes,expectedBytes; int shortEdge,frameRate,videoBitrate; float ratio=1f; String size=""; }
    /** مكان واحد يقرر الإعدادات: الشاشة تعرض منه الحجم المتوقع، وزر البدء ينفذ نفس القرار. ‎-1 يعني تلقائي. */
    private VideoJob videoJob(FrameMath.Level level,Double targetMb,int edge,int bitrate,int fps,int audioKbps,boolean convert){
        VideoJob job=new VideoJob();FrameMath.Plan plan=null;int w=Math.max(2,info.width),h=Math.max(2,info.height);
        if(targetMb!=null)plan=FrameMath.plan((long)(targetMb*1024*1024),1080,info.durationMs,w,h,info.frameRate,audioKbps);
        else if(bitrate>0)job.videoBitrate=bitrate;
        else if(!convert)plan=FrameMath.plan(level,info.size,info.durationMs,w,h,info.frameRate,audioKbps);
        job.ratio=convert&&level==FrameMath.Level.LOW?1f:level.ratio;
        if(plan!=null){job.targetBytes=plan.targetBytes;job.shortEdge=plan.shortEdge;job.frameRate=plan.frameRate;}
        if(edge>=0)job.shortEdge=edge;if(fps>=0)job.frameRate=fps;
        int[] size=FrameMath.displaySize(w,h,0,null,job.shortEdge);job.size=size[0]+"×"+size[1];
        long rate=bitrate>0&&targetMb==null?bitrate:FrameMath.autoBitrate(job.ratio,info.bitrateKbps*1000L,(long)w*h,(long)size[0]*size[1]);
        job.expectedBytes=job.targetBytes>0?job.targetBytes:(rate+audioKbps*1000L)*Math.max(1,info.durationMs)/8000;
        return job;
    }
    private interface Position { void changed(int position); }
    private android.widget.AdapterView.OnItemSelectedListener selected(Position action){return new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> a,View v,int position,long id){action.changed(position);}public void onNothingSelected(android.widget.AdapterView<?> a){}};}
    private static String rangeText(long startMs,long endMs){return VideoInfo.ltr(VideoInfo.timePrecise(startMs)+"  —  "+VideoInfo.timePrecise(endMs));}

    /** شريط القص نفسه الموجود في شاشة القص، مع مشغل يُسمعك الجزء المحدد فقط. */
    private final class TrimPanel {
        final VideoTrimBar bar=new VideoTrimBar(MainActivity.this);
        final TextView times=label("",15,Color.WHITE,true),status=label("اسحب المقبضين لتحديد الجزء",12,Color.rgb(151,170,205),false);
        final Button play; final String playText;
        final long duration=Math.max(1,info.durationMs);
        Runnable changed=()->{};

        TrimPanel(LinearLayout page,String playText){
            this.playText=playText;play=action(playText,BLUE);
            LinearLayout box=card();times.setGravity(Gravity.CENTER);box.addView(times);status.setGravity(Gravity.CENTER);box.addView(status,matchTop(5));
            bar.setDuration(duration);box.addView(bar,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(104)));
            LinearLayout controls=row();controls.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);Button back=secondary("−10 ث"),forward=secondary("+10 ث");
            controls.addView(back,weight());controls.addView(play,weightMargin());controls.addView(forward,weightMargin());box.addView(controls,matchTop(8));
            LinearLayout marks=row();marks.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);Button markStart=secondary("تعيين الحالية كبداية"),markEnd=secondary("تعيين الحالية كنهاية");
            marks.addView(markStart,weight());marks.addView(markEnd,weightMargin());box.addView(marks,matchTop(8));page.addView(box);
            bar.setListener((from,to,fromUser)->{show();if(fromUser){long at=editorPosition();seekEditor(Math.abs(at-startMs())<=Math.abs(at-endMs())?startMs():endMs());}});
            play.setEnabled(false);play.setAlpha(.55f);play.setOnClickListener(v->toggle());
            back.setOnClickListener(v->seekEditor(Math.max(0,editorPosition()-10000L)));forward.setOnClickListener(v->seekEditor(Math.min(duration,editorPosition()+10000L)));
            markStart.setOnClickListener(v->{if(editorPlayerReady)bar.setStart(editorPosition()/(float)duration);});markEnd.setOnClickListener(v->{if(editorPlayerReady)bar.setEnd(editorPosition()/(float)duration);});
            show();
        }
        long startMs(){return (long)(duration*(double)bar.getStart());}
        long endMs(){return bar.getEnd()>=1f?duration:(long)(duration*(double)bar.getEnd());}
        long length(){return Math.max(1,endMs()-startMs());}
        private void show(){times.setText(rangeText(startMs(),endMs()));changed.run();}
        private void toggle(){
            if(!editorPlayerReady||editorPlayer==null)return;
            if(isEditorPlaying()){editorPlayer.pause();return;}
            int at=editorPosition();if(at<startMs()||at>=endMs()-200)seekEditor(startMs());editorPlayer.start();
        }
        /** يُستدعى بعد setPage لأن تبديل الصفحة يغلق المشغل السابق. */
        void open(){
            loadTrimThumbnails(bar,selectedUri,duration,editorGeneration);
            try{
                MediaPlayer player=new MediaPlayer();editorPlayer=player;player.setDataSource(MainActivity.this,selectedUri);
                player.setOnPreparedListener(ready->{if(editorPlayer!=ready)return;editorPlayerReady=true;play.setEnabled(true);play.setAlpha(1f);
                    playerTicker=new Runnable(){@Override public void run(){if(editorPlayer!=ready)return;int at=editorPosition();boolean on=isEditorPlaying();if(on&&at>=endMs()){ready.pause();on=false;}bar.setPlayhead(at/(float)duration);play.setText(on?"❚❚ إيقاف":playText);ui.postDelayed(this,100);}};ui.post(playerTicker);});
                player.setOnErrorListener((failed,what,extra)->{editorPlayerReady=false;play.setEnabled(false);play.setAlpha(.55f);status.setText("تعذر التشغيل في هذا الجهاز، لكن القص والتحويل يعملان");return true;});
                player.prepareAsync();
            }catch(Exception e){status.setText("تعذر التشغيل: "+clean(e));}
        }
    }

    private Double parseTargetMb(EditText field){try{String value=field.getText().toString().trim();return value.isEmpty()?null:Double.parseDouble(FrameMath.latinDigits(value));}catch(Exception ignored){return Double.NaN;}}

    private void loadTrimThumbnails(VideoTrimBar bar,Uri uri,long durationMs,int generation){
        previewWorker.execute(()->{ArrayList<Bitmap> frames=new ArrayList<>();MediaMetadataRetriever retriever=new MediaMetadataRetriever();try{retriever.setDataSource(this,uri);int count=8;for(int i=0;i<count;i++){if(generation!=editorGeneration)break;long timeUs=Math.max(0,durationMs)*1000L*i/Math.max(1,count-1);Bitmap frame=retriever.getFrameAtTime(timeUs,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);if(frame!=null){Bitmap scaled=Bitmap.createScaledBitmap(frame,Math.max(1,160*frame.getWidth()/Math.max(frame.getWidth(),frame.getHeight())),Math.max(1,160*frame.getHeight()/Math.max(frame.getWidth(),frame.getHeight())),true);if(scaled!=frame)frame.recycle();frames.add(scaled);}}ui.post(()->{if(generation==editorGeneration&&bar.isAttachedToWindow())bar.setThumbnails(frames);else for(Bitmap frame:frames)if(!frame.isRecycled())frame.recycle();});}catch(Throwable ignored){for(Bitmap frame:frames)if(!frame.isRecycled())frame.recycle();}finally{try{retriever.release();}catch(Exception ignored){}}});
    }

    private void startTranscode(VideoJob plan,long start,long end,boolean audio,String aspect,String outputFormat,int audioBitrate,int audioSampleRate,boolean keepHdr) {
        String codecMime=outputFormat.endsWith("HEVC")?MediaFormat.MIMETYPE_VIDEO_HEVC:outputFormat.endsWith("VP9")?MediaFormat.MIMETYPE_VIDEO_VP9:outputFormat.endsWith("VP8")?MediaFormat.MIMETYPE_VIDEO_VP8:MediaFormat.MIMETYPE_VIDEO_AVC;
        if(!outputFormat.startsWith("FFMPEG")&&!supportsEncoder(codecMime)){toast("ترميز الصيغة المختارة غير مدعوم في هذا الجهاز");return;}
        String extension=outputFormat.startsWith("3GP")?".3gp":outputFormat.startsWith("WEBM")?".webm":outputFormat.endsWith("MKV")?".mkv":outputFormat.endsWith("MOV")?".mov":outputFormat.endsWith("AVI")?".avi":".mp4";
        startJob(new Intent().putExtra("jobKind","video").putExtra("input",selectedUri.toString()).putExtra("output",new File(Storage.outputDir(this),baseName()+"_VideoX_"+System.currentTimeMillis()+extension).getAbsolutePath()).putExtra("original",info.size).putExtra("ratio",plan.ratio).putExtra("keepHdr",keepHdr).putExtra("start",start).putExtra("end",end).putExtra("audio",audio).putExtra("aspect",aspect).putExtra("target",plan.targetBytes).putExtra("outputFormat",outputFormat).putExtra("shortEdge",plan.shortEdge).putExtra("videoBitrate",plan.videoBitrate).putExtra("frameRate",plan.frameRate).putExtra("audioBitrate",audioBitrate).putExtra("audioSampleRate",audioSampleRate),"جاري "+pendingMode+" الفيديو…");
    }

    private void showAudioPage(){homeScreen=false;processing=false;LinearLayout p=page();p.addView(titleBar("استخراج الصوت",this::showHome));LinearLayout c=card();c.addView(label(info.name,17,Color.WHITE,true));c.addView(label(info.details(),13,Color.LTGRAY,false),matchTop(5));c.addView(label(info.technicalDetails(),13,Color.rgb(94,205,137),true),matchTop(6));p.addView(c,matchTop(12));p.addView(section("صيغة الإخراج"));String[] audioFormats={"MP3 — مشفّر LAME","WAV — PCM بدون فقدان","AAC — ملف ADTS حقيقي","M4A — AAC داخل MP4","OGG — Vorbis"};Spinner audioFormat=styledSpinner(audioFormats);p.addView(audioFormat);p.addView(section("الجودة ومعدل العينة"));String[] qualityNames={"64 kbps — صوت صغير","96 kbps","128 kbps — موصى به","160 kbps","192 kbps — جودة عالية","256 kbps","320 kbps — أعلى جودة"};int[] qualityValues={64,96,128,160,192,256,320};Spinner quality=styledSpinner(qualityNames);quality.setSelection(2);p.addView(quality);String[] sampleNames={"معدل العينة: الأصلي","32000 Hz","44100 Hz","48000 Hz"};int[] sampleValues={0,32000,44100,48000};Spinner sampleRate=styledSpinner(sampleNames);p.addView(sampleRate,matchTop(9));String[] volumeNames={"الصوت: 50%","الصوت: 100% — الأصلي","الصوت: 150%","الصوت: 200%"};float[] volumeValues={.5f,1f,1.5f,2f};Spinner volume=styledSpinner(volumeNames);volume.setSelection(1);p.addView(volume,matchTop(9));p.addView(section("حدد الجزء الذي تريده"));TrimPanel trim=new TrimPanel(p,"▶ استماع");TextView expected=label("الحجم المتوقع عند 128 kbps: "+VideoInfo.bytes(info.durationMs*128/8),14,Color.rgb(94,205,137),true);expected.setGravity(Gravity.CENTER);p.addView(expected,matchTop(12));Runnable size=()->{int kb=qualityValues[quality.getSelectedItemPosition()];boolean wav=audioFormat.getSelectedItemPosition()==1;int hz=sampleValues[sampleRate.getSelectedItemPosition()];expected.setText("الحجم المتوقع: "+VideoInfo.ltr("≈ "+VideoInfo.bytes(trim.length()*(wav?(hz>0?hz:44100)*4L:kb*125L)/1000)));};trim.changed=size;audioFormat.setOnItemSelectedListener(selected(position->size.run()));sampleRate.setOnItemSelectedListener(selected(position->size.run()));quality.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?>a,View v,int position,long id){int kb=qualityValues[position];size.run();}public void onNothingSelected(android.widget.AdapterView<?>a){}});p.addView(label("الجودة ومعدل العينة ومستوى الصوت والقص تُطبّق فعلياً على الملف الناتج.",12,Color.rgb(151,170,205),false),matchTop(12));Button go=action("♫ استخرج الصوت",VIOLET);go.setOnClickListener(v->startAudioConvert(audioFormat.getSelectedItemPosition(),qualityValues[quality.getSelectedItemPosition()],sampleValues[sampleRate.getSelectedItemPosition()],volumeValues[volume.getSelectedItemPosition()],trim.startMs(),trim.endMs()));p.addView(go,matchTop(20));setPage(p);trim.open();}
    private void startAudioConvert(int format,int bitrate,int sampleRate,float gain,long startMs,long endMs){
        String[] formats={"MP3","WAV","AAC","M4A","OGG"},extensions={".mp3",".wav",".aac",".m4a",".ogg"};
        startJob(new Intent().putExtra("jobKind","audio").putExtra("input",selectedUri.toString()).putExtra("output",new File(Storage.outputDir(this),baseName()+"_VideoX_Audio_"+System.currentTimeMillis()+extensions[format]).getAbsolutePath()).putExtra("audioFormat",formats[format]).putExtra("audioBitrate",bitrate).putExtra("audioSampleRate",sampleRate).putExtra("gain",gain).putExtra("start",startMs).putExtra("end",endMs),"جاري استخراج الصوت "+formats[format]);
    }
    private String baseName(){return info.name.replaceAll("(?i)\\.[a-z0-9]{2,5}$","").replaceAll("[^a-zA-Z0-9._\u0600-\u06ff-]+","_");}
    private void showAudioResult(File output){homeScreen=false;processing=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);lastOutput=output;saveHistory(output);String mime=videoMime(output);LinearLayout p=page();p.addView(titleBar("تم استخراج الصوت",this::showHome));TextView ok=label("♫",80,Color.rgb(62,212,134),true);ok.setGravity(Gravity.CENTER);p.addView(ok,matchTop(25));p.addView(label(output.getName()+"\n"+VideoInfo.bytes(output.length()),16,Color.WHITE,true),matchTop(18));Button play=action("▶  تشغيل الصوت",BLUE);play.setOnClickListener(v->open(output));p.addView(play,matchTop(22));Button save=action("حفظ في مجلد الموسيقى",VIOLET);save.setOnClickListener(v->export(output));p.addView(save,matchTop(10));Button share=secondary("مشاركة الصوت");share.setOnClickListener(v->{Uri u=fileUri(output);Intent i=new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"مشاركة الصوت"));});p.addView(share,matchTop(10));Button home=secondary("العودة للرئيسية");home.setOnClickListener(v->showHome());p.addView(home,matchTop(10));setPage(p);}

    private boolean supportsEncoder(String mime){try{for(MediaCodecInfo i:new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos()){if(!i.isEncoder())continue;for(String t:i.getSupportedTypes())if(t.equalsIgnoreCase(mime))return true;}}catch(Exception ignored){}return false;}

    private void showBatchPage(ArrayList<Uri> inputs){homeScreen=false;pendingMode="دفعة";LinearLayout p=page();p.addView(titleBar("معالجة دفعة Pro",this::showHome));p.addView(label("سيتم ضغط "+inputs.size()+" فيديو بالتتابع مع استمرار العمل بالخلفية.",15,Color.rgb(151,170,205),false),matchTop(12));LinearLayout list=card();for(int i=0;i<inputs.size();i++)list.addView(label((i+1)+". "+displayName(inputs.get(i)),14,Color.WHITE,false),i==0?match():matchTop(7));p.addView(list,matchTop(14));p.addView(section("قوة الضغط لكل الملفات"));LevelPicker levels=new LevelPicker(this,false);p.addView(levels,match());Button start=action("بدء معالجة الدفعة",VIOLET);start.setOnClickListener(v->startBatch(inputs,levels.level()));p.addView(start,matchTop(20));setPage(p);}

    private void startBatch(ArrayList<Uri> inputs,FrameMath.Level level){
        String[] values=new String[inputs.size()];for(int i=0;i<values.length;i++)values[i]=inputs.get(i).toString();
        startJob(new Intent().putExtra("jobKind","batch").putExtra("inputs",values).putExtra("outputDir",Storage.outputDir(this).getAbsolutePath()).putExtra("level",level.name()),"معالجة دفعة Pro — "+inputs.size()+" فيديو");
    }

    private void showBatchResult(ArrayList<String> paths){homeScreen=false;processing=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);LinearLayout p=page();p.addView(titleBar("اكتملت الدفعة",this::showHome));TextView ok=label("✓ تم تجهيز "+paths.size()+" فيديو",23,Color.rgb(62,212,134),true);ok.setGravity(Gravity.CENTER);p.addView(ok,matchTop(20));if(ProcessingService.batchFailed>0)p.addView(label("تعذرت معالجة "+ProcessingService.batchFailed+" فيديو، والبقية جاهزة.",14,Color.rgb(255,170,80),true),matchTop(8));for(String path:paths){File file=new File(path);if(!file.isFile())continue;saveHistory(file);LinearLayout card=card();card.addView(label(file.getName(),14,Color.WHITE,true));card.addView(label(VideoInfo.bytes(file.length()),13,Color.rgb(94,205,137),true),matchTop(5));Button play=secondary("تشغيل");play.setOnClickListener(v->open(file));card.addView(play,matchTop(7));p.addView(card,matchTop(9));}Button home=action("العودة للرئيسية",VIOLET);home.setOnClickListener(v->showHome());p.addView(home,matchTop(18));setPage(p);}

    private void showMergeOrder(ArrayList<Uri> inputs){homeScreen=false;pendingMode="دمج";LinearLayout p=page();p.addView(titleBar("ترتيب مقاطع الدمج",this::showHome));p.addView(label("رتّب المقاطع قبل الدمج. سيقوم التطبيق بتوحيد الدقة والترميز عند الحاجة.",14,Color.rgb(151,170,205),false),matchTop(10));for(int i=0;i<inputs.size();i++){int index=i;LinearLayout card=card();card.addView(label((i+1)+". "+displayName(inputs.get(i)),14,Color.WHITE,true));LinearLayout controls=row();Button up=secondary("↑ للأعلى");Button down=secondary("↓ للأسفل");up.setEnabled(i>0);down.setEnabled(i<inputs.size()-1);up.setOnClickListener(v->{Uri item=inputs.remove(index);inputs.add(index-1,item);showMergeOrder(inputs);});down.setOnClickListener(v->{Uri item=inputs.remove(index);inputs.add(index+1,item);showMergeOrder(inputs);});controls.addView(up,weight());controls.addView(down,weightMargin());card.addView(controls,matchTop(7));p.addView(card,matchTop(9));}p.addView(section("الانتقال بين المقاطع"));Spinner transition=styledSpinner(new String[]{"بدون انتقال — دمج سريع","تلاشي بصري وصوتي — ثانية واحدة"});p.addView(transition);Button merge=action("بدء الدمج بالترتيب",VIOLET);merge.setOnClickListener(v->startMerge(inputs,transition.getSelectedItemPosition()==1));p.addView(merge,matchTop(18));setPage(p);}

    private String displayName(Uri uri){try(android.database.Cursor cursor=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst()){int index=cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);if(index>=0)return cursor.getString(index);}}catch(Exception ignored){}String value=uri.getLastPathSegment();return value==null?"فيديو":value;}

    private void startMerge(List<Uri> inputs,boolean transition) {
        String[] values=new String[inputs.size()];for(int i=0;i<values.length;i++)values[i]=inputs.get(i).toString();
        startJob(new Intent().putExtra("jobKind","merge").putExtra("inputs",values).putExtra("fade",transition).putExtra("output",new File(Storage.outputDir(this),"VideoX_Merged_"+System.currentTimeMillis()+".mp4").getAbsolutePath()),transition?"جاري الدمج مع الانتقالات…":"جاري دمج المقاطع…");
    }

    /** كل العمليات تمر من هنا إلى الخدمة، فتستمر بالخلفية ولا تبدأ عمليتان معاً. */
    private void startJob(Intent job,String message){
        if(ProcessingService.running){toast("توجد عملية شغالة، انتظرها أو ألغِها أولاً");showRunningJob();return;}
        showProgress(message);
        job.setClass(this,ProcessingService.class).setAction(ProcessingService.ACTION_START).putExtra("label",message);
        try{if(Build.VERSION.SDK_INT>=26)startForegroundService(job);else startService(job);}catch(Exception e){toast(clean(e));showHome();}
    }
    private void showRunningJob(){showProgress(ProcessingService.currentLabel);updateProgress(ProcessingService.currentProgress);}
    private void showFinished(String path,long original){File file=new File(path);if(Storage.mime(path).startsWith("audio/"))showAudioResult(file);else showResult(file,original);}
    private void showFailure(String message){
        processing=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);toast(message==null?"فشلت المعالجة":message);
        if(info==null||selectedUri==null||"دفعة".equals(pendingMode)||"دمج".equals(pendingMode))showHome();
        else if("صوت".equals(pendingMode))showAudioPageSafely();else if("تحرير".equals(pendingMode))showStudioEditPageSafely();else showEditorSafely();
    }
    /** نتيجة وصلت والواجهة مغلقة. */
    private boolean consumeFinishedJob(){
        if(ProcessingService.running)return false;
        ArrayList<String> paths=ProcessingService.completedPaths;String path=ProcessingService.completedPath,error=ProcessingService.lastError;long original=ProcessingService.completedOriginalSize;
        ProcessingService.completedPaths=null;ProcessingService.completedPath=null;ProcessingService.lastError=null;
        if(paths!=null)showBatchResult(paths);else if(path!=null)showFinished(path,original);else if(error!=null)showFailure(error);else return false;
        return true;
    }

    private ProgressBar progress; private TextView progressText,etaText; private long localProgressStarted;
    private void showProgress(String message){homeScreen=false;processing=true;localProgressStarted=System.currentTimeMillis();getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);LinearLayout p=column();p.setPadding(dp(28),dp(70),dp(28),dp(28));p.setGravity(Gravity.CENTER_HORIZONTAL);ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.app_icon);p.addView(icon,size(110,110));p.addView(label(message,23,Color.WHITE,true),matchTop(25));p.addView(label("يمكنك الخروج وسيستمر العمل في الخلفية",14,Color.rgb(155,174,205),false),matchTop(8));progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(VIOLET));p.addView(progress,matchTop(35));progressText=label("0%",34,Color.WHITE,true);progressText.setGravity(Gravity.CENTER);p.addView(progressText,matchTop(12));etaText=label("جاري حساب الوقت المتبقي…",14,Color.rgb(151,170,205),false);etaText.setGravity(Gravity.CENTER);p.addView(etaText,matchTop(6));Button cancel=secondary("إلغاء العملية");cancel.setOnClickListener(v->{startService(new Intent(this,ProcessingService.class).setAction(ProcessingService.ACTION_CANCEL));cancel.setEnabled(false);cancel.setText("جاري الإلغاء…");});p.addView(cancel,matchTop(30));setPage(p);}
    private void updateProgress(int value){if(progress!=null){progress.setProgress(value);progressText.setText(value+"%");long started=ProcessingService.running&&ProcessingService.startedAt>0?ProcessingService.startedAt:localProgressStarted;if(etaText!=null&&value>=2&&value<100){long elapsed=Math.max(1,System.currentTimeMillis()-started);long remaining=elapsed*(100-value)/value;etaText.setText("الوقت المتبقي تقريباً: "+VideoInfo.time(remaining));}else if(etaText!=null&&value>=100)etaText.setText("اكتملت العملية");}}

    private void showResult(File output,long original){homeScreen=false;processing=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);lastOutput=output;saveHistory(output);LinearLayout p=page();p.setGravity(Gravity.CENTER_HORIZONTAL);p.addView(titleBar("اكتملت العملية",this::showHome));TextView check=label("✓",74,Color.rgb(52,218,116),true);check.setGravity(Gravity.CENTER);p.addView(check,matchTop(30));TextView done=label("تم تجهيز الفيديو بنجاح",24,Color.WHITE,true);done.setGravity(Gravity.CENTER);p.addView(done);LinearLayout card=card();card.addView(label(output.getName(),16,Color.WHITE,true));card.addView(label("الحجم النهائي: "+VideoInfo.bytes(output.length()),15,Color.rgb(64,221,126),true),matchTop(8));if(original>0)card.addView(label("الحجم الأصلي: "+VideoInfo.bytes(original)+"  •  التوفير: "+saving(original,output.length()),13,Color.LTGRAY,false),matchTop(5));p.addView(card,matchTop(24));Button play=action("▶  تشغيل الفيديو",BLUE);play.setOnClickListener(v->open(output));p.addView(play,matchTop(18));Button compare=secondary("مقارنة الأصل والنتيجة قبل الحفظ");compare.setOnClickListener(v->showCompare(output,original));p.addView(compare,matchTop(10));Button gallery=action("حفظ في معرض الجهاز",VIOLET);gallery.setOnClickListener(v->export(output));p.addView(gallery,matchTop(10));Button share=secondary("مشاركة الفيديو");share.setOnClickListener(v->share(output));p.addView(share,matchTop(10));Button another=secondary("معالجة فيديو آخر");another.setOnClickListener(v->showHome());p.addView(another,matchTop(10));setPage(p);}
    private void showCompare(File output,long original){LinearLayout p=page();p.addView(titleBar("مقارنة Pro",()->showResult(output,original)));LinearLayout before=card();before.addView(label("الأصل",19,Color.WHITE,true));if(info!=null){before.addView(label(info.name,14,Color.LTGRAY,false),matchTop(6));before.addView(label(info.details(),13,Color.rgb(151,170,205),false),matchTop(5));before.addView(label(info.technicalDetails(),13,Color.rgb(94,205,137),true),matchTop(5));}Button playBefore=secondary("▶ تشغيل الأصل");playBefore.setOnClickListener(v->openUri(selectedUri,"video/*"));before.addView(playBefore,matchTop(8));p.addView(before,matchTop(12));LinearLayout after=card();after.addView(label("النتيجة",19,Color.WHITE,true));after.addView(label(output.getName(),14,Color.LTGRAY,false),matchTop(6));try{VideoInfo resultInfo=new VideoInfo(this,Uri.fromFile(output));after.addView(label(resultInfo.details(),13,Color.rgb(151,170,205),false),matchTop(5));after.addView(label(resultInfo.technicalDetails(),13,Color.rgb(94,205,137),true),matchTop(5));}catch(Exception ignored){after.addView(label("الحجم: "+VideoInfo.bytes(output.length()),13,Color.rgb(94,205,137),true),matchTop(5));}after.addView(label(original>0?"التوفير الحقيقي: "+saving(original,output.length()):"تم تحليل الملف الناتج",14,Color.rgb(94,205,137),true),matchTop(6));Button playAfter=secondary("▶ تشغيل النتيجة");playAfter.setOnClickListener(v->open(output));after.addView(playAfter,matchTop(8));p.addView(after,matchTop(12));Button save=action("اعتماد النتيجة وحفظها",VIOLET);save.setOnClickListener(v->export(output));p.addView(save,matchTop(18));setPage(p);}
    private String saving(long a,long b){if(a<=0)return "—";return b>a?"لا يوجد — الناتج أكبر من الأصل":(100-b*100/a)+"%";}

    private Uri fileUri(File f){return new Uri.Builder().scheme("content").authority(getPackageName()+".files").appendPath("files").appendPath(f.getName()).build();}
    private String videoMime(File f){return Storage.mime(f.getName());}
    private void open(File f){try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(fileUri(f),videoMime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(Exception e){toast("لا يوجد مشغل مناسب");}}
    private void openUri(Uri uri,String mime){if(uri==null)return;try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(Exception e){toast("لا يوجد مشغل مناسب");}}
    private void share(File f){Intent i=new Intent(Intent.ACTION_SEND).setType(videoMime(f)).putExtra(Intent.EXTRA_STREAM,fileUri(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"مشاركة الفيديو"));}
    private void export(File f){if(Build.VERSION.SDK_INT<29){pendingExport=f;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(videoMime(f)).putExtra(Intent.EXTRA_TITLE,f.getName()).addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,SAVE_OLD);return;}worker.execute(()->{try{ContentValues v=new ContentValues();v.put(MediaStore.Video.Media.DISPLAY_NAME,f.getName());v.put(MediaStore.Video.Media.MIME_TYPE,videoMime(f));boolean sound=videoMime(f).startsWith("audio/");String folder=(sound?"Music":"Movies")+"/VideoX Compressor";v.put(MediaStore.Video.Media.RELATIVE_PATH,folder);v.put(MediaStore.Video.Media.IS_PENDING,1);Uri u=getContentResolver().insert(sound?MediaStore.Audio.Media.EXTERNAL_CONTENT_URI:MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);if(u==null)throw new Exception("تعذر إنشاء الملف");try{copyBytes(f,u);}catch(Exception failed){getContentResolver().delete(u,null,null);throw failed;}v.clear();v.put(MediaStore.Video.Media.IS_PENDING,0);getContentResolver().update(u,v,null,null);ui.post(()->toast("تم الحفظ في مجلد "+folder));}catch(Exception e){ui.post(()->toast("تعذر الحفظ: "+clean(e)));}});}
    private void copyToUri(File f,Uri u){worker.execute(()->{try{copyBytes(f,u);ui.post(()->toast("تم حفظ الملف"));}catch(Exception e){ui.post(()->toast("تعذر الحفظ: "+clean(e)));}});}
    private void copyBytes(File f,Uri u)throws Exception{try(OutputStream o=getContentResolver().openOutputStream(u);FileInputStream in=new FileInputStream(f)){if(o==null)throw new Exception("تعذر فتح مكان الحفظ");byte[]b=new byte[1024*1024];int n;while((n=in.read(b))>0)o.write(b,0,n);}}

    private void showHistory(){LinearLayout p=page();p.addView(titleBar("سجل الملفات",this::showHome));String raw=getPreferences(MODE_PRIVATE).getString("history","");if(raw.isEmpty())p.addView(label("لا توجد عمليات محفوظة بعد.",16,Color.GRAY,false),matchTop(30));else for(String path:raw.split("\\n")){File f=new File(path);if(!f.isFile())continue;LinearLayout c=card();c.addView(label(f.getName(),15,Color.WHITE,true));c.addView(label(VideoInfo.bytes(f.length()),13,Color.rgb(108,188,255),false));c.setOnClickListener(v->open(f));p.addView(c,matchTop(10));}Button clear=secondary("مسح السجل فقط");clear.setOnClickListener(v->{getPreferences(MODE_PRIVATE).edit().remove("history").apply();showHistory();});p.addView(clear,matchTop(20));setPage(p);}
    private void saveHistory(File f){String old=getPreferences(MODE_PRIVATE).getString("history","");StringBuilder b=new StringBuilder(f.getAbsolutePath()).append('\n');int kept=1;for(String line:old.split("\\n"))if(kept<20&&!line.isEmpty()&&!line.equals(f.getAbsolutePath())){b.append(line).append('\n');kept++;}getPreferences(MODE_PRIVATE).edit().putString("history",b.toString().trim()).apply();}

    private String appVersion(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "";}}

    private void showSettings(){LinearLayout p=page();p.addView(titleBar("الإعدادات",this::showHome));p.addView(section("معلومات التطبيق"));LinearLayout c=card();LinearLayout brand=row();brand.setGravity(Gravity.CENTER_VERTICAL);brand.addView(new NeonText(this,"VideoX Compressor",21,false));LinearLayout.LayoutParams badge=new LinearLayout.LayoutParams(-2,-2);badge.setMarginStart(dp(7));brand.addView(new NeonText(this,"PRO",12,true),badge);c.addView(brand);c.addView(label("الإصدار "+appVersion(),14,Color.LTGRAY,false),matchTop(5));c.addView(label("المطور: مهند سات لنك",16,Color.rgb(98,180,255),true),matchTop(12));c.addView(label("ضاغط ومحوّل Pro لمعالجة الفيديو محليًا مع الحفاظ على خصوصية ملفاتك.",14,Color.LTGRAY,false),matchTop(12));p.addView(c);p.addView(section("ميزات Pro"));LinearLayout pro=card();pro.addView(label("✓ ضغط عالي ومتوسط وخفيف مع ضبط الحجم تلقائياً",15,Color.rgb(67,218,128),true));pro.addView(label("✓ شريط قص بلقطات حقيقية من الفيديو",15,Color.rgb(67,218,128),true),matchTop(8));pro.addView(label("✓ معالجة فيديو بالخلفية مع إشعار التقدم",15,Color.rgb(67,218,128),true),matchTop(8));pro.addView(label("✓ دعم فيديوهات HDR بألوان صحيحة",15,Color.rgb(67,218,128),true),matchTop(8));p.addView(pro);ImageView picture=new ImageView(this);picture.setImageResource(R.drawable.about_image);picture.setAdjustViewBounds(true);picture.setBackground(round(CARD,18,Color.TRANSPARENT));picture.setClipToOutline(true);picture.setContentDescription("صورة تطبيق VideoX Compressor Pro");p.addView(picture,matchTop(18));Button github=action("المشروع على GitHub",VIOLET);github.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(PROJECT_URL)));}catch(Exception e){toast("لا يوجد متصفح لفتح الرابط");}});p.addView(github,matchTop(14));setPage(p);}

    @Override public void onBackPressed(){if(processing){moveTaskToBack(true);return;}if(homeScreen)super.onBackPressed();else showHome();}
    @Override protected void onDestroy(){stopPlayerTicker();worker.shutdownNow();previewWorker.shutdownNow();super.onDestroy();}

    private LinearLayout page(){LinearLayout p=column();p.setPadding(dp(18),dp(18),dp(18),dp(28));return p;}
    private void setPage(LinearLayout p){stopPlayerTicker();root.removeAllViews();ScrollView s=new ScrollView(this);s.setFillViewport(true);s.addView(p,new ScrollView.LayoutParams(-1,-2));root.addView(s,new FrameLayout.LayoutParams(-1,-1));}
    private int editorPosition(){try{return editorPlayerReady&&editorPlayer!=null?editorPlayer.getCurrentPosition():0;}catch(Exception ignored){return 0;}}
    private boolean isEditorPlaying(){try{return editorPlayerReady&&editorPlayer!=null&&editorPlayer.isPlaying();}catch(Exception ignored){return false;}}
    private void seekEditor(long ms){try{if(editorPlayerReady&&editorPlayer!=null)editorPlayer.seekTo((int)Math.max(0,Math.min(Integer.MAX_VALUE,ms)),MediaPlayer.SEEK_CLOSEST);}catch(Exception ignored){}}
    private void fitPreview(TextureView view,int videoWidth,int videoHeight){if(videoWidth<=0||videoHeight<=0||view.getWidth()<=0||view.getHeight()<=0)return;float scale=Math.min((float)view.getWidth()/videoWidth,(float)view.getHeight()/videoHeight);android.graphics.Matrix matrix=new android.graphics.Matrix();matrix.setScale(videoWidth*scale/view.getWidth(),videoHeight*scale/view.getHeight(),view.getWidth()/2f,view.getHeight()/2f);view.setTransform(matrix);}
    private void stopPlayerTicker(){editorGeneration++;if(playerTicker!=null){ui.removeCallbacks(playerTicker);playerTicker=null;}editorPlayerReady=false;if(editorPlayer!=null){try{editorPlayer.reset();editorPlayer.release();}catch(Exception ignored){}editorPlayer=null;}if(editorSurface!=null){editorSurface.release();editorSurface=null;}editorPreview=null;}
    private LinearLayout titleBar(String title,Runnable back){LinearLayout r=row();r.setGravity(Gravity.CENTER_VERTICAL);Button b=secondary("‹");b.setTextSize(28);b.setOnClickListener(v->back.run());r.addView(b,size(52,52));TextView t=label(title,23,Color.WHITE,true);t.setGravity(Gravity.CENTER);r.addView(t,new LinearLayout.LayoutParams(0,52==0?-2:dp(52),1));Space x=new Space(this);r.addView(x,size(52,52));return r;}
    private TextView section(String t){TextView v=label(t,16,Color.WHITE,true);v.setPadding(0,dp(22),0,dp(9));return v;}
    private Button chip(String text,boolean active){Button b=new Button(this);b.setText(text);b.setTextSize(14);b.setAllCaps(false);b.setPadding(dp(5),dp(5),dp(5),dp(5));styleChip(b,active);return b;}
    private void styleChip(Button b,boolean active){b.setTextColor(Color.WHITE);b.setTypeface(null,active?Typeface.BOLD:Typeface.NORMAL);b.setBackground(round(active?Color.rgb(44,91,175):CARD,14,active?BLUE:Color.rgb(42,58,84)));}
    private Button action(String text,int color){Button b=new Button(this);b.setText(text);b.setTextColor(Color.WHITE);b.setTextSize(17);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setAllCaps(false);b.setMinHeight(dp(58));b.setBackground(round(color,18,Color.TRANSPARENT));return b;}
    private Button secondary(String text){Button b=action(text,CARD);b.setBackground(round(CARD,16,Color.rgb(48,72,110)));return b;}
    private Spinner styledSpinner(String[] values){Spinner s=new Spinner(this);ArrayAdapter<String>a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,values);s.setAdapter(a);s.setBackground(round(CARD,14,Color.rgb(48,72,110)));s.setPadding(dp(8),dp(5),dp(8),dp(5));return s;}
    private LinearLayout card(){LinearLayout l=column();l.setPadding(dp(16),dp(16),dp(16),dp(16));l.setBackground(round(CARD,18,Color.rgb(28,48,80)));return l;}
    private TextView label(String text,int sp,int color,boolean bold){TextView v=new TextView(this);v.setText(text);v.setTextSize(sp);v.setTextColor(color);v.setGravity(Gravity.START);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private View space(int h){Space s=new Space(this);s.setLayoutParams(new LinearLayout.LayoutParams(1,dp(h)));return s;}
    private GradientDrawable round(int fill,int radius,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(fill);g.setCornerRadius(dp(radius));if(stroke!=Color.TRANSPARENT)g.setStroke(dp(1),stroke);return g;}
    private LinearLayout.LayoutParams match(){return new LinearLayout.LayoutParams(-1,-2);}
    private LinearLayout.LayoutParams matchTop(int top){LinearLayout.LayoutParams p=match();p.topMargin=dp(top);return p;}
    private LinearLayout.LayoutParams weight(){return new LinearLayout.LayoutParams(0,-2,1);}
    private LinearLayout.LayoutParams weightMargin(){LinearLayout.LayoutParams p=weight();p.setMarginStart(dp(10));return p;}
    private LinearLayout.LayoutParams size(int w,int h){return new LinearLayout.LayoutParams(dp(w),dp(h));}
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private void toast(String t){Toast.makeText(this,t,Toast.LENGTH_LONG).show();}
    private String clean(Throwable e){String m=e.getMessage();return m==null?"حدث خطأ أثناء المعالجة":m.replace("java.lang.","");}
}
