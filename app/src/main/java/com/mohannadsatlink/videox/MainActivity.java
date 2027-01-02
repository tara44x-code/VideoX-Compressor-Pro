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
    private static final int PICK_ONE = 201, PICK_MANY = 202, SAVE_FOLDER = 203, PICK_COVER = 204, PICK_FOLDER = 205;
    static final String PROJECT_URL = "https://github.com/tara44x-code/VideoX-Compressor-Pro";
    private static final int BG = Color.rgb(7, 11, 22), CARD = Color.rgb(16, 25, 44);
    static final int BLUE = Color.rgb(35, 142, 255), VIOLET = Color.rgb(140, 65, 255);
    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final ExecutorService previewWorker = Executors.newSingleThreadExecutor();
    final Screens screens = new Screens(this);
    /** عملية الضغط الكاملة التي تنتظر موافقة المستخدم على المعاينة. */
    Intent pendingFull;
    long previewStart;
    private long resultOffset;
    private boolean previewNext;
    private Runnable coverPicked;
    private Uri coverUri;
    private FrameLayout root;
    Uri selectedUri;
    VideoInfo info;
    String pendingMode = "ضغط";
    boolean homeScreen;
    private boolean processing;
    private boolean receiverRegistered;
    private TextureView editorPreview;
    MediaPlayer editorPlayer;
    private Surface editorSurface;
    boolean editorPlayerReady;
    Runnable playerTicker;
    volatile int editorGeneration;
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
        else if (incoming != null) loadVideo(incoming, incomingMode(incoming)); else { showHome(); Updater.checkDaily(this); }
    }

    @Override protected void onStart(){super.onStart();IntentFilter f=new IntentFilter(ProcessingService.ACTION_STATUS);if(Build.VERSION.SDK_INT>=33)registerReceiver(statusReceiver,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(statusReceiver,f);receiverRegistered=true;consumeFinishedJob();}
    @Override protected void onStop(){if(isEditorPlaying())editorPlayer.pause();if(receiverRegistered){unregisterReceiver(statusReceiver);receiverRegistered=false;}super.onStop();}

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent); Uri incoming = incomingUri(intent); if(incoming!=null&&ProcessingService.running){toast("توجد عملية شغالة، انتظرها أو ألغِها أولاً");return;} if (incoming != null) loadVideo(incoming, incomingMode(incoming));
    }

    /** ملف صوت مُشارك مع التطبيق يفتح في القاطع مباشرة. */
    private String incomingMode(Uri uri) { String type = null; try { type = getContentResolver().getType(uri); } catch (Exception ignored) {} if (type == null) type = Storage.mime(uri.getLastPathSegment()); return type.startsWith("audio/") || type.equals("application/ogg") ? "قص صوت" : "ضغط"; }

    private Uri incomingUri(Intent i) {
        if (Intent.ACTION_SEND.equals(i.getAction())) return i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (Intent.ACTION_VIEW.equals(i.getAction())) return i.getData();
        return null;
    }

    void showHome() {
        homeScreen = true; processing = false; pendingMode = "ضغط"; float density = getResources().getDisplayMetrics().density;
        LinearLayout page = page(); page.setBackground(NeonFrame.page(density));
        LinearLayout brand = row(); brand.setGravity(Gravity.CENTER); ImageView icon = new ImageView(this); icon.setImageResource(R.drawable.app_icon); brand.addView(icon, size(50, 50));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2); gap.setMarginStart(dp(10)); brand.addView(new NeonText(this, "VideoX Compressor", 21, false), gap);
        LinearLayout.LayoutParams badge = new LinearLayout.LayoutParams(-2, -2); badge.setMarginStart(dp(9)); brand.addView(new NeonText(this, "PRO", 13, true), badge); page.addView(brand, match());
        LinearLayout maker = row(); maker.setGravity(Gravity.CENTER); maker.addView(glow(), new LinearLayout.LayoutParams(dp(54), dp(6))); TextView developer = label("المطور: مهند سات لنك", 13, Color.rgb(176, 190, 235), false); developer.setPadding(dp(10), 0, dp(10), 0); maker.addView(developer); maker.addView(glow(), new LinearLayout.LayoutParams(dp(54), dp(6))); page.addView(maker, matchTop(2));
        TextView hero = scaled("ضغط قوي مع الحفاظ على نقاوة الفيديو", .074f, 17, 22, Color.WHITE, true); page.addView(hero, matchTop(12));
        TextView sub = scaled("كل المعالجة تتم داخل جهازك بدون رفع الفيديو", .052f, 13, 16, Color.rgb(165, 178, 228), false); page.addView(sub, matchTop(3));
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(dp(190), dp(8)); under.gravity = Gravity.CENTER_HORIZONTAL; under.topMargin = dp(7); under.bottomMargin = dp(9); page.addView(glow(), under);

        int c = NeonFrame.CYAN, b = NeonFrame.BLUE, v = NeonFrame.VIOLET, k = NeonFrame.PINK, t = NeonFrame.TEAL;
        toolRow(page, tool(R.drawable.home_video, "ضغط الفيديو", "عالي • متوسط • خفيف", v, c, x -> pick(false, "ضغط")), tool(R.drawable.home_photos, "ضغط الصور", "صور أو فولدر كامل", c, t, x -> photos()));
        toolRow(page, tool(R.drawable.home_mp3, "استخراج MP3", "صوت الفيديو بعدة صيغ", v, b, x -> pick(false, "صوت")), tool(R.drawable.home_cutter, "MP3 Cutter", "قص الأغاني ونغمات الرنين", k, v, x -> pick(false, "قص صوت")));
        toolRow(page, tool(R.drawable.home_trim, "قص الفيديو", "دقيق بالثانية", c, b, x -> pick(false, "قص")), tool(R.drawable.home_merge, "دمج الفيديوهات", "ترتيب وتوحيد المقاطع", v, t, x -> pick(true, "دمج")));
        toolRow(page, tool(R.drawable.home_split, "تقسيم الفيديو", "مقاطع للواتساب والستوري", b, c, x -> pick(false, "تقسيم")), tool(R.drawable.home_gif, "تحويل إلى GIF", "صورة متحركة", k, c, x -> pick(false, "GIF")));
        toolRow(page, tool(R.drawable.home_convert, "تحويل الصيغة", VideoInfo.ltr("MP4 • MKV • WebM"), c, k, x -> pick(false, "تحويل")), tool(R.drawable.home_batch, "ضغط دفعة", "عدة فيديوهات بالتتابع", v, b, x -> pick(true, "دفعة")));

        int tall = homeCardHeight(); LinearLayout pro = banner(R.drawable.home_pro, "أدوات تعديل Pro", "تدوير • سرعة • تحسين • خصوصية", Math.round(tall * .84f), NeonFrame.wide(c, k, density), x -> pick(false, "تحرير")); page.addView(pro, new LinearLayout.LayoutParams(-1, Math.round(tall * 1.12f)));
        page.addView(small("الإعدادات", c, v, x -> { homeScreen = false; showSettings(); }), matchTop(9));
        setPage(page);
    }

    /** فتح الهاتف القابل للطي أو تغيير حجم النافذة: تُعاد الشاشة الرئيسية بالمقاس الجديد. */
    @Override public void onConfigurationChanged(android.content.res.Configuration now) { super.onConfigurationChanged(now); if (homeScreen && root != null) showHome(); }

    private View glow() { View line = new View(this); line.setBackground(NeonFrame.line(getResources().getDisplayMetrics().density)); return line; }
    private android.graphics.drawable.Drawable touch(NeonFrame frame) { return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.argb(70, 150, 200, 255)), frame, null); }
    private int homeCardWidth() { return (getResources().getDisplayMetrics().widthPixels - dp(28) - dp(9)) / 2; }
    private int homeCardHeight() { return Math.max(dp(76), Math.min(dp(98), Math.round(homeCardWidth() * .385f))); }
    /** حجم خط يتبع عرض البطاقة، بين حد أدنى مقروء وحد أعلى معقول. */
    private TextView scaled(String text, float part, int least, int most, int color, boolean bold) { TextView t = label(text, 12, color, bold); t.setGravity(Gravity.CENTER); t.setTextSize(Math.max(least, Math.min(most, homeCardWidth() / getResources().getDisplayMetrics().density * part))); return t; }

    private void toolRow(LinearLayout page, View first, View second) {
        LinearLayout r = row(); LinearLayout.LayoutParams other = new LinearLayout.LayoutParams(0, -1, 1); other.setMarginStart(dp(9)); r.addView(first, new LinearLayout.LayoutParams(0, -1, 1)); r.addView(second, other); page.addView(r, match()); page.addView(space(8));
    }

    private View tool(int image, String title, String subtitle, int first, int second, View.OnClickListener click) {
        LinearLayout box = row(); box.setGravity(Gravity.CENTER_VERTICAL); box.setMinimumHeight(homeCardHeight()); box.setPadding(dp(9), dp(7), dp(9), dp(7)); box.setBackground(touch(NeonFrame.card(first, second, getResources().getDisplayMetrics().density))); box.setOnClickListener(click); box.setContentDescription(title + ". " + subtitle);
        ImageView icon = new ImageView(this); icon.setImageResource(image); icon.setScaleType(ImageView.ScaleType.FIT_CENTER); int side = Math.min(Math.round(homeCardWidth() * .33f), Math.round(homeCardHeight() * .82f)); box.addView(icon, new LinearLayout.LayoutParams(side, side));
        LinearLayout text = column(); text.setGravity(Gravity.CENTER); text.addView(scaled(title, .074f, 14, 21, Color.WHITE, true), match()); text.addView(scaled(subtitle, .052f, 12, 15, Color.rgb(176, 190, 240), false), matchTop(3)); box.addView(text, weight());
        return box;
    }

    private LinearLayout banner(int image, String title, String subtitle, int side, NeonFrame frame, View.OnClickListener click) {
        LinearLayout box = row(); box.setGravity(Gravity.CENTER); box.setPadding(dp(14), 0, dp(14), 0); box.setBackground(touch(frame)); box.setOnClickListener(click); box.setContentDescription(title + (subtitle.isEmpty() ? "" : ". " + subtitle));
        LinearLayout text = column(); text.setGravity(Gravity.CENTER); text.addView(scaled(title, .088f, 17, 25, Color.WHITE, true), match()); if (!subtitle.isEmpty()) text.addView(scaled(subtitle, .058f, 12, 17, Color.rgb(190, 196, 245), false), matchTop(4)); box.addView(text, new LinearLayout.LayoutParams(-2, -2));
        ImageView icon = new ImageView(this); icon.setImageResource(image); icon.setScaleType(ImageView.ScaleType.FIT_CENTER); LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(side, side); place.setMarginStart(dp(20)); box.addView(icon, place); return box;
    }

    private View small(String title, int first, int second, View.OnClickListener click) { TextView t = scaled(title, .07f, 14, 18, Color.WHITE, true); t.setMinHeight(dp(48)); t.setBackground(touch(NeonFrame.card(first, second, getResources().getDisplayMetrics().density))); t.setOnClickListener(click); return t; }

    private void photos() {
        new android.app.AlertDialog.Builder(this).setTitle("ضغط الصور").setItems(new String[]{"فولدر كامل — كل الصور التي بداخله", "اختيار صور محددة"}, (d, which) -> { if (which == 0) pickFolder(null); else pick(true, "صور"); }).show();
    }
    /** يفتح على آخر فولدر استعمله المستخدم، وأول مرة على صور الكاميرا. */
    void pickFolder(Uri first) {
        pendingMode = "صور"; String last = getPreferences(MODE_PRIVATE).getString("photo_folder", null);
        Uri start = first != null ? first : last != null ? Uri.parse(last) : android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:DCIM");
        try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION).putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, start), PICK_FOLDER); }
        catch (Exception e) { toast("هاتفك لا يدعم اختيار فولدر، اختر الصور مباشرة"); pick(true, "صور"); }
    }
    private void readFolder(Uri tree) {
        toast("جاري قراءة الفولدر…");
        worker.execute(() -> {
            try {
                PhotoFolder folder = PhotoFolder.scan(this, tree);
                ui.post(() -> { if (isFinishing() || processing) return; if (folder.direct.isEmpty() && folder.nested.isEmpty()) new android.app.AlertDialog.Builder(this).setTitle("لا توجد صور").setMessage("فولدر «" + folder.name + "» ما بيه صور يمكن ضغطها.").setPositiveButton("فولدر آخر", (d, w) -> pickFolder(null)).setNegativeButton("رجوع", null).show(); else screens.images(folder); });
            } catch (Exception e) { ui.post(() -> toast("تعذرت قراءة الفولدر: " + clean(e))); }
        });
    }

    private void pick(boolean many, String mode) {
        pendingMode = mode;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("صور".equals(mode) ? "image/*" : "video/*").addCategory(Intent.CATEGORY_OPENABLE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if ("قص صوت".equals(mode)) i.setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "application/ogg", "video/*"});
        if (many) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, many ? PICK_MANY : PICK_ONE);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data); if (result != RESULT_OK || data == null) return;
        if (request == SAVE_FOLDER) {
            Uri tree = data.getData(); if (tree == null || savingFiles == null) { toast("لم يكتمل الاختيار، اضغط حفظ مرة ثانية"); return; }
            try { getPreferences(MODE_PRIVATE).edit().putString("save_folder", android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree)).toString()).apply(); } catch (Exception ignored) {}
            saveAll(savingFiles, savingRoot, savingButton, tree); savingFiles = null; savingButton = null; return;
        }
        if (request == PICK_COVER) { coverUri = data.getData(); if (coverUri != null) persist(coverUri, data); if (coverPicked != null) coverPicked.run(); return; }
        if (request == PICK_FOLDER) {
            Uri tree = data.getData(); if (tree == null) { toast("لم يتم اختيار فولدر"); return; } persist(tree, data);
            try { getPreferences(MODE_PRIVATE).edit().putString("photo_folder", android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree)).toString()).apply(); } catch (Exception ignored) {}
            readFolder(tree); return;
        }
        if (request == PICK_ONE) {
            Uri uri = data.getData(); if (uri != null) { persist(uri,data); loadVideo(uri,pendingMode); }
        } else if (request == PICK_MANY) {
            ArrayList<Uri> list = new ArrayList<>(); ClipData clip = data.getClipData();
            if (clip != null) for (int n=0;n<clip.getItemCount();n++) { Uri u=clip.getItemAt(n).getUri(); persist(u,data); list.add(u); }
            else if (data.getData()!=null) list.add(data.getData());
            if (list.isEmpty()) toast("لم يتم اختيار ملف");
            else if("صور".equals(pendingMode))screens.images(list);
            else if(list.size()<2&&"دمج".equals(pendingMode))toast("اختر مقطعين على الأقل للدمج");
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
                    else if ("قص صوت".equals(requestedMode)) new AudioCutter(MainActivity.this).show();
                    else if ("تقسيم".equals(requestedMode)) { homeScreen=false; screens.split(); }
                    else if ("GIF".equals(requestedMode)) { homeScreen=false; screens.gif(); }
                    else showEditorSafely();
                });
            } catch (Throwable e) {
                ui.post(() -> {
                    if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                    toast("تعذر قراءة الملف: " + clean(e));
                    showHome();
                });
            }
        });
    }

    void showEditorSafely() {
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
        TrimPanel trim=new TrimPanel(p,"▶ تشغيل"); fileInfo(p);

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

        Runnable look=()->trim.look(rotationValues[rotation.getSelectedItemPosition()],mirror.isChecked(),speedValues[speed.getSelectedItemPosition()],audio.getSelectedItemPosition()==3);
        rotation.setOnItemSelectedListener(selected(i->look.run()));speed.setOnItemSelectedListener(selected(i->look.run()));audio.setOnItemSelectedListener(selected(i->look.run()));mirror.setOnCheckedChangeListener((v,on)->look.run());
        p.addView(label("المعاينة تعرض التدوير والعكس والسرعة والكتم مباشرة. تحسين الصورة وتنظيف الصوت يظهران في الناتج.",12,Color.rgb(151,170,205),false),matchTop(12));
        Button go=action("✦ بدء التعديل Pro",VIOLET); go.setOnClickListener(v->{
            startStudioEdit(rotationValues[rotation.getSelectedItemPosition()],mirror.isChecked(),speedValues[speed.getSelectedItemPosition()],visual.getSelectedItemPosition(),audio.getSelectedItemPosition(),privacy.isChecked(),trim.startMs(),trim.endMs());
        }); p.addView(go,matchTop(20)); setPage(p); trim.open();
    }

    void fileInfo(LinearLayout page){LinearLayout file=card();TextView name=label(info.name,15,Color.WHITE,true);name.setMaxLines(1);name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);file.addView(name);file.addView(label(info.details(),13,Color.rgb(151,170,205),false),matchTop(5));file.addView(label(info.technicalDetails(),13,Color.rgb(94,205,137),true),matchTop(6));page.addView(file,matchTop(12));}
    String newOutput(String tag,String extension){return new File(Storage.outputDir(this),baseName()+tag+System.currentTimeMillis()+extension).getAbsolutePath();}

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
        page.addView(previewFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, previewHeight()));
        TextView previewStatus=label("جاري تجهيز معاينة الفيديو…",13,Color.rgb(151,170,205),false);previewStatus.setGravity(Gravity.CENTER);page.addView(previewStatus,matchTop(5));

        LinearLayout playerCard=card(); TextView playTime=label("00:00 / "+VideoInfo.time(info.durationMs),14,Color.WHITE,true);playTime.setGravity(Gravity.CENTER);
        SeekBar playback=new SeekBar(this);playback.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);playback.setMax((int)Math.max(1,Math.min(Integer.MAX_VALUE,info.durationMs)));LinearLayout timeline=row();timeline.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);timeline.setGravity(Gravity.CENTER_VERTICAL);timeline.addView(playback,weight());timeline.addView(playTime,new LinearLayout.LayoutParams(-2,-2));playerCard.addView(timeline);
        LinearLayout transport=row();transport.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);Button rewind=secondary("−10 ث");Button playPause=action("▶ تشغيل",BLUE);Button forward=secondary("+10 ث");transport.addView(rewind,weight());transport.addView(playPause,weightMargin());transport.addView(forward,weightMargin());playerCard.addView(transport,matchTop(6));
        page.addView(playerCard,matchTop(8));
        LinearLayout file = card(); TextView n = label(info.name,17,Color.WHITE,true); n.setMaxLines(1);n.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); file.addView(n); file.addView(label(info.details(),13,Color.rgb(150,171,205),false));file.addView(label(info.technicalDetails(),13,Color.rgb(94,205,137),true),matchTop(6));
        if(!trimMode)page.addView(file, matchTop(8));

        LevelPicker levels=new LevelPicker(this,convertMode); if(convertMode)levels.select(FrameMath.Level.LOW);
        if (!trimMode) { page.addView(section(convertMode ? "جودة التحويل" : "اختر قوة الضغط")); page.addView(levels, match()); }

        TextView trimSection=section("نطاق القص");page.addView(trimSection);
        LinearLayout trim=card();VideoTrimBar trimBar=new VideoTrimBar(this);RangeControls range=trimControls(trimBar,info.durationMs);
        trim.addView(range.length());trim.addView(range.steppers(),matchTop(6));trim.addView(trimBar,new LinearLayout.LayoutParams(-1,dp(76)));trim.addView(range.steps(),matchTop(2));page.addView(trim);if(trimMode)page.addView(file,matchTop(8));
        LinearLayout markButtons=row();markButtons.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);Button markStart=secondary("تعيين الحالية كبداية");Button markEnd=secondary("تعيين الحالية كنهاية");markButtons.addView(markStart,weight());markButtons.addView(markEnd,weightMargin());trim.addView(markButtons,matchTop(8));
        final Runnable[] refresh={()->{}};
        final long[] mediaDuration={Math.max(1,info.durationMs)};trimBar.setDuration(info.durationMs);
        trimBar.setListener((rangeStart,rangeEnd,fromUser)->{range.refresh();refresh[0].run();if(fromUser){long at=editorPosition(),a=rangeMs(rangeStart,info.durationMs),b=rangeMs(rangeEnd,info.durationMs);seekEditor(Math.abs(at-a)<=Math.abs(at-b)?a:b);}});trimBar.setSeekListener(at->seekEditor(rangeMs(at,info.durationMs)));range.refresh();
        if(!trimMode){trimSection.setVisibility(View.GONE);trim.setVisibility(View.GONE);}

        final boolean[] playbackDragging={false};
        playback.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean fromUser){if(fromUser){seekEditor(p);playTime.setText(VideoInfo.time(p)+" من "+VideoInfo.time(mediaDuration[0]));}}public void onStartTrackingTouch(SeekBar s){playbackDragging[0]=true;}public void onStopTrackingTouch(SeekBar s){playbackDragging[0]=false;seekEditor(s.getProgress());}});
        playPause.setEnabled(false);playPause.setAlpha(.55f);playPause.setOnClickListener(v->{if(!editorPlayerReady||editorPlayer==null)return;if(trimMode&&!isEditorPlaying()){long at=editorPosition(),from=rangeMs(trimBar.getStart(),info.durationMs);if(at<from-50||at>=rangeMs(trimBar.getEnd(),info.durationMs)-150)seekEditor(from);}if(isEditorPlaying()){editorPlayer.pause();playPause.setText("▶ تشغيل");}else{long endMs=(long)(mediaDuration[0]*trimBar.getEnd());if(editorPosition()>=endMs-200)seekEditor((long)(mediaDuration[0]*trimBar.getStart()));editorPlayer.start();playPause.setText("❚❚ إيقاف");}});
        preview.setOnClickListener(v->playPause.performClick());
        rewind.setOnClickListener(v->seekEditor(Math.max(0,editorPosition()-10000L)));
        forward.setOnClickListener(v->seekEditor(Math.min(mediaDuration[0],editorPosition()+10000L)));
        markStart.setOnClickListener(v->trimBar.setStart(editorPosition()/(float)Math.max(1,mediaDuration[0])));
        markEnd.setOnClickListener(v->trimBar.setEnd(editorPosition()/(float)Math.max(1,mediaDuration[0])));

        CheckBox audio=new CheckBox(this); audio.setText("الاحتفاظ بالصوت الأصلي"); audio.setTextColor(Color.WHITE); audio.setChecked(true); audio.setButtonTintList(android.content.res.ColorStateList.valueOf(BLUE)); page.addView(audio,matchTop(12));
        Spinner hdrMode=styledSpinner(VideoTranscoder.canKeepHdr()?new String[]{"تحويل إلى SDR بألوان صحيحة","الحفاظ على HDR بترميز H.265 10-bit"}:new String[]{"تحويل إلى SDR بألوان صحيحة"});
        if(info.hdr){page.addView(section("هذا الفيديو HDR"));page.addView(hdrMode);if(!VideoTranscoder.canKeepHdr())page.addView(label("هاتفك لا يعلن دعم ترميز HDR، لذلك يتوفر التحويل إلى SDR فقط.",12,Color.rgb(151,170,205),false),matchTop(6));}
        // مع القص: ضغط وصيغة اختياريان. بدونهما يبقى القص مباشراً مثل قبل.
        FrameMath.Level[] trimLevels={null,FrameMath.Level.HIGH,FrameMath.Level.MEDIUM,FrameMath.Level.LOW};
        String[] trimFormats={"MP4_AVC","MP4_HEVC","FFMPEG_MKV","FFMPEG_MOV","FFMPEG_AVI","WEBM_VP8","3GP_AVC"};
        Spinner trimLevel=styledSpinner(new String[]{"الضغط: بدون — نفس الجودة","الضغط: عالي — أصغر حجم","الضغط: متوسط — متوازن","الضغط: خفيف — أعلى نقاوة"}),trimFormat=styledSpinner(new String[]{"الصيغة: MP4 — تشتغل بكل مكان","الصيغة: MP4 H.265 — حجم أقل","الصيغة: MKV","الصيغة: MOV","الصيغة: AVI — للكمبيوتر","الصيغة: WebM","الصيغة: 3GP"});
        trimLevel.setContentDescription("الضغط مع القص");trimFormat.setContentDescription("الصيغة مع القص");
        if(trimMode){page.addView(section("مع القص — اختياري"));page.addView(trimLevel);page.addView(trimFormat,matchTop(8));}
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
        TextView estimate=label("",16,Color.rgb(94,205,137),true);estimate.setGravity(Gravity.CENTER);page.addView(estimate,matchTop(14));
        refresh[0]=()->{
            if(trimMode){
                long part=Math.max(1,rangeMs(trimBar.getEnd(),info.durationMs)-rangeMs(trimBar.getStart(),info.durationMs));
                VideoJob job=trimJob(trimLevels[trimLevel.getSelectedItemPosition()],part,audio.isChecked()&&info.hasAudio);
                estimate.setText("الناتج  "+VideoInfo.ltr("≈ "+VideoInfo.bytes(job.expectedBytes))+"  •  "+VideoInfo.ltr(job.size));return;
            }
            int kbps=audio.isChecked()&&info.hasAudio?videoAudioBitrateValues[videoAudioBitrate.getSelectedItemPosition()]:0;
            for(FrameMath.Level level:FrameMath.Level.values()){VideoJob job=videoJob(level,null,-1,0,-1,kbps,convertMode);levels.setResult(level,info.size>0?VideoInfo.ltr("≈ "+VideoInfo.bytes(job.expectedBytes)):"",VideoInfo.ltr(job.size)+(info.size>0?"  •  توفير "+VideoInfo.ltr(Math.max(0,Math.round(100-job.expectedBytes*100d/info.size))+"%"):""));}
            Double typed=parseTargetMb(targetMb);if(typed!=null&&(typed.isNaN()||typed<=0)){estimate.setText("اكتب حجماً صحيحاً");return;}
            int manual=bitrateValues[videoBitrate.getSelectedItemPosition()]*1000;levels.setActive(typed==null&&manual==0);
            VideoJob job=videoJob(levels.level(),typed,resolutionValues[resolution.getSelectedItemPosition()],manual,fpsValues[fps.getSelectedItemPosition()],kbps,convertMode);
            estimate.setText("الناتج  "+VideoInfo.ltr("≈ "+VideoInfo.bytes(job.expectedBytes))+"  •  "+VideoInfo.ltr(job.size));
        };
        levels.setListener(level->{targetMb.setText("");videoBitrate.setSelection(0);refresh[0].run();});
        android.widget.AdapterView.OnItemSelectedListener onChange=selected(position->refresh[0].run());resolution.setOnItemSelectedListener(onChange);videoBitrate.setOnItemSelectedListener(onChange);fps.setOnItemSelectedListener(onChange);videoAudioBitrate.setOnItemSelectedListener(onChange);audio.setOnCheckedChangeListener((v,on)->refresh[0].run());
        trimLevel.setOnItemSelectedListener(onChange);
        targetMb.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(android.text.Editable e){refresh[0].run();}});
        refresh[0].run();
        boolean[] previewOnly={false};
        Button go=action(trimMode?"✂ بدء القص":convertMode?"↻ بدء التحويل":"◫ ابدأ الضغط",VIOLET);go.setOnClickListener(v->{
            long a=rangeMs(trimBar.getStart(),info.durationMs),b=rangeMs(trimBar.getEnd(),info.durationMs);boolean keepHdr=info.hdr&&hdrMode.getSelectedItemPosition()==1;
            FrameMath.Level picked=trimLevels[trimLevel.getSelectedItemPosition()];String wanted=trimFormats[trimFormat.getSelectedItemPosition()];
            if(trimMode&&!info.hdr&&picked==null&&"MP4_AVC".equals(wanted)){resultOffset=a;startJob(new Intent().putExtra("jobKind","trim").putExtra("input",selectedUri.toString()).putExtra("output",newOutput("_VideoX_",".mp4")).putExtra("start",a).putExtra("end",b).putExtra("audio",audio.isChecked()).putExtra("expected",info.size),"جاري قص الفيديو…");return;}
            if(trimMode){
                if(keepHdr&&!wanted.endsWith("HEVC")){if(!"MP4_AVC".equals(wanted))toast("الحفاظ على HDR يحتاج MP4 بترميز H.265، وتم اختياره تلقائياً");wanted="MP4_HEVC";}
                previewNext=false;startTranscode(trimJob(picked,Math.max(1,b-a),audio.isChecked()&&info.hasAudio),a,b,audio.isChecked(),aspects[0],wanted,picked==null?192:128,0,keepHdr);return;
            }
            Double typed=parseTargetMb(targetMb);if(typed!=null&&(typed.isNaN()||typed<=0)){toast("اكتب حجماً صحيحاً أكبر من صفر");return;}
            int kbps=videoAudioBitrateValues[videoAudioBitrate.getSelectedItemPosition()];
            if(typed!=null){long target=(long)(typed*1024*1024);if(!convertMode&&info.size>0&&target>=info.size){toast("الحجم المطلوب يجب أن يكون أصغر من حجم الفيديو الأصلي");return;}if(target*8_000/Math.max(1,info.durationMs)-(audio.isChecked()?kbps*1000L:0)<150_000){toast("الحجم المطلوب صغير جداً لهذه المدة؛ اختر حجماً أكبر");return;}}
            VideoJob job=videoJob(levels.level(),typed,resolutionValues[resolution.getSelectedItemPosition()],bitrateValues[videoBitrate.getSelectedItemPosition()]*1000,fpsValues[fps.getSelectedItemPosition()],audio.isChecked()&&info.hasAudio?kbps:0,convertMode);
            String format=formatValues[outputFormat.getSelectedItemPosition()];if(keepHdr&&!format.endsWith("HEVC")){format="MP4_HEVC";toast("الحفاظ على HDR يحتاج MP4 بترميز H.265، وتم اختياره تلقائياً");}
            previewNext=previewOnly[0];previewOnly[0]=false;
            startTranscode(job,a,b,audio.isChecked(),aspects[aspect.getSelectedItemPosition()],format,kbps,videoSampleValues[videoSampleRate.getSelectedItemPosition()],keepHdr);
        });page.addView(go,matchTop(16));
        if(!trimMode&&info.durationMs>12_000){Button sample=secondary("جرّب 5 ثوانٍ وقارن أولاً");sample.setOnClickListener(v->{previewOnly[0]=true;go.performClick();previewOnly[0]=false;});page.addView(sample,matchTop(10));}
        page.addView(label("قد يختلف الحجم النهائي حسب محتوى الفيديو وقدرات جهازك.",12,Color.GRAY,false),matchTop(10));
        setPage(page);
        int thumbnailGeneration=editorGeneration;
        if(trimMode)loadTrimThumbnails(trimBar,selectedUri,info.durationMs,thumbnailGeneration);
        editorPreview=preview;
        Runnable openPlayer=()->{if(editorPreview!=preview||!preview.isAvailable()||editorPlayer!=null)return;try{editorSurface=new Surface(preview.getSurfaceTexture());MediaPlayer mp=new MediaPlayer();editorPlayer=mp;mp.setDataSource(this,selectedUri);mp.setSurface(editorSurface);mp.setScreenOnWhilePlaying(true);mp.setOnVideoSizeChangedListener((player,w,h)->fitPreview(preview,w,h));mp.setOnPreparedListener(player->{if(editorPlayer!=player||editorPreview!=preview)return;editorPlayerReady=true;int duration=player.getDuration()>0?player.getDuration():(int)Math.min(Integer.MAX_VALUE,info.durationMs);mediaDuration[0]=Math.max(1,duration);playback.setMax((int)mediaDuration[0]);playTime.setText("00:00 من "+VideoInfo.time(mediaDuration[0]));range.refresh();previewStatus.setVisibility(View.GONE);playPause.setEnabled(true);playPause.setAlpha(1f);player.seekTo(1,MediaPlayer.SEEK_CLOSEST);playerTicker=new Runnable(){@Override public void run(){if(editorPreview!=preview||editorPlayer!=player)return;int current=editorPosition();long rangeEnd=(long)(mediaDuration[0]*trimBar.getEnd());if(isEditorPlaying()&&current>=rangeEnd){player.pause();seekEditor(rangeEnd);playPause.setText("▶ تشغيل");current=(int)rangeEnd;}if(!playbackDragging[0])playback.setProgress(Math.min(playback.getMax(),current));trimBar.setPlayhead(current/(float)Math.max(1,mediaDuration[0]));playTime.setText(VideoInfo.time(current)+" من "+VideoInfo.time(mediaDuration[0]));ui.postDelayed(this,250);}};ui.post(playerTicker);});mp.setOnCompletionListener(player->playPause.setText("▶ تشغيل"));mp.setOnErrorListener((player,what,extra)->{editorPlayerReady=false;playPause.setEnabled(false);playPause.setAlpha(.55f);previewStatus.setText("تعذر عرض المعاينة بسبب ترميز الفيديو في هذا الجهاز. يمكنك متابعة الضغط أو التحويل.");previewStatus.setTextColor(Color.rgb(255,170,80));return true;});mp.prepareAsync();}catch(Exception e){previewStatus.setText("تعذر فتح معاينة الفيديو: "+clean(e));previewStatus.setTextColor(Color.rgb(255,170,80));}};
        preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){public void onSurfaceTextureAvailable(SurfaceTexture surface,int width,int height){openPlayer.run();}public void onSurfaceTextureSizeChanged(SurfaceTexture surface,int width,int height){}public boolean onSurfaceTextureDestroyed(SurfaceTexture surface){stopPlayerTicker();return true;}public void onSurfaceTextureUpdated(SurfaceTexture surface){}});
        if(preview.isAvailable())openPlayer.run();
    }

    private static final class VideoJob { long targetBytes,expectedBytes; int shortEdge,frameRate,videoBitrate; float ratio=1f; String size=""; }
    /** مكان واحد يقرر الإعدادات: الشاشة تعرض منه الحجم المتوقع، وزر البدء ينفذ نفس القرار. ‎-1 يعني تلقائي. */
    private VideoJob videoJob(FrameMath.Level level,Double targetMb,int edge,int bitrate,int fps,int audioKbps,boolean convert){return videoJob(level,targetMb,edge,bitrate,fps,audioKbps,convert,info.size,info.durationMs);}
    /** القص مع الضغط: الحجم يُحسب من حصة الجزء المقصوص، لا من الفيديو كله. */
    private VideoJob trimJob(FrameMath.Level level,long partMs,boolean sound){return videoJob(level==null?FrameMath.Level.LOW:level,null,-1,0,-1,sound?level==null?192:128:0,level==null,share(partMs),partMs);}
    private long share(long partMs){return info.durationMs<=0?info.size:Math.round(info.size*Math.min(1d,partMs/(double)info.durationMs));}
    private VideoJob videoJob(FrameMath.Level level,Double targetMb,int edge,int bitrate,int fps,int audioKbps,boolean convert,long size0,long durationMs){
        VideoJob job=new VideoJob();FrameMath.Plan plan=null;int w=Math.max(2,info.width),h=Math.max(2,info.height);
        if(targetMb!=null)plan=FrameMath.plan((long)(targetMb*1024*1024),1080,durationMs,w,h,info.frameRate,audioKbps);
        else if(bitrate>0)job.videoBitrate=bitrate;
        else if(!convert)plan=FrameMath.plan(level,size0,durationMs,w,h,info.frameRate,audioKbps);
        job.ratio=convert&&level==FrameMath.Level.LOW?1f:level.ratio;
        if(plan!=null){job.targetBytes=plan.targetBytes;job.shortEdge=plan.shortEdge;job.frameRate=plan.frameRate;}
        if(edge>=0)job.shortEdge=edge;if(fps>=0)job.frameRate=fps;
        int[] size=FrameMath.displaySize(w,h,0,null,job.shortEdge);job.size=size[0]+"×"+size[1];
        long rate=bitrate>0&&targetMb==null?bitrate:FrameMath.autoBitrate(job.ratio,info.bitrateKbps*1000L,(long)w*h,(long)size[0]*size[1]);
        job.expectedBytes=job.targetBytes>0?job.targetBytes:(rate+audioKbps*1000L)*Math.max(1,durationMs)/8000;
        return job;
    }
    interface Position { void changed(int position); }
    android.widget.AdapterView.OnItemSelectedListener selected(Position action){return new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> a,View v,int position,long id){action.changed(position);}public void onNothingSelected(android.widget.AdapterView<?> a){}};}
    static long rangeMs(float part,long duration){return part>=1f?duration:Math.round(part*(double)duration);}
    /** يربط العدّادات بشريط اللقطات، وينقل المعاينة إلى الطرف الذي تغيّر. */
    RangeControls trimControls(VideoTrimBar bar,long duration){
        long total=Math.max(1,duration);
        return new RangeControls(this,500,new RangeControls.Target(){
            public long start(){return rangeMs(bar.getStart(),total);}public long end(){return rangeMs(bar.getEnd(),total);}public long total(){return total;}public long length(){return end()-start();}
            public void set(long from,long to){boolean first=from!=start();bar.setRange(from/(float)total,to>=total?1f:to/(float)total);seekEditor(first?from:to);}
        });
    }

    /** شريط القص نفسه الموجود في شاشة القص، مع مشغل يُسمعك الجزء المحدد فقط. */
    final class TrimPanel {
        final VideoTrimBar bar=new VideoTrimBar(MainActivity.this);
        final TextView status=label("",12,Color.rgb(255,170,80),false); final RangeControls range=trimControls(bar,info.durationMs);
        final Button play; final String playText;
        final long duration=Math.max(1,info.durationMs);
        Runnable changed=()->{};
        final TextureView screen=new TextureView(MainActivity.this);
        private int videoWidth,videoHeight,rotation; private boolean mirror,muted; private float speed=1f;

        /** يعرض التعديلات مباشرة على المعاينة قبل تنفيذها. */
        void look(int rotation,boolean mirror,float speed,boolean muted){this.rotation=rotation;this.mirror=mirror;this.speed=speed;this.muted=muted;fit();if(editorPlayerReady){applySound();if(isEditorPlaying())applySpeed();}}
        private void applySound(){try{editorPlayer.setVolume(muted?0f:1f,muted?0f:1f);}catch(Exception ignored){}}
        private void applySpeed(){try{editorPlayer.setPlaybackParams(new android.media.PlaybackParams().setSpeed(speed));}catch(Exception ignored){}}
        private void fit(){
            float w=screen.getWidth(),h=screen.getHeight();if(w<=0||h<=0||videoWidth<=0||videoHeight<=0)return;
            boolean side=Math.abs(rotation)==90;float scale=Math.min(w/(side?videoHeight:videoWidth),h/(side?videoWidth:videoHeight));
            android.graphics.Matrix m=new android.graphics.Matrix();m.setScale(videoWidth*scale/w,videoHeight*scale/h,w/2,h/2);m.postRotate(rotation,w/2,h/2);if(mirror)m.postScale(-1f,1f,w/2,h/2);screen.setTransform(m);screen.invalidate();
        }
        private void attach(MediaPlayer player){if(editorPlayer!=player||!screen.isAvailable())return;if(editorSurface!=null)editorSurface.release();editorSurface=new Surface(screen.getSurfaceTexture());player.setSurface(editorSurface);fit();}

        TrimPanel(LinearLayout page,String playText){
            this.playText=playText;play=action(playText,BLUE);
            FrameLayout frame=new FrameLayout(MainActivity.this);frame.setBackgroundColor(Color.BLACK);frame.addView(screen,new FrameLayout.LayoutParams(-1,-1));page.addView(frame,new LinearLayout.LayoutParams(-1,previewHeight()));page.addView(space(10));
            screen.setOnClickListener(v->toggle());
            LinearLayout box=card();box.addView(range.length());box.addView(range.steppers(),matchTop(6));status.setGravity(Gravity.CENTER);status.setVisibility(View.GONE);
            bar.setDuration(duration);box.addView(bar,new LinearLayout.LayoutParams(-1,dp(76)));box.addView(range.steps(),matchTop(2));box.addView(status,matchTop(5));bar.setSeekListener(at->seekEditor(rangeMs(at,duration)));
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
        long startMs(){return rangeMs(bar.getStart(),duration);}
        long endMs(){return rangeMs(bar.getEnd(),duration);}
        long length(){return Math.max(1,endMs()-startMs());}
        private void show(){range.refresh();changed.run();}
        private void toggle(){
            if(!editorPlayerReady||editorPlayer==null)return;
            if(isEditorPlaying()){editorPlayer.pause();return;}
            int at=editorPosition();if(at<startMs()||at>=endMs()-200)seekEditor(startMs());editorPlayer.start();if(speed!=1f)applySpeed();
        }
        /** يُستدعى بعد setPage لأن تبديل الصفحة يغلق المشغل السابق. */
        void open(){
            loadTrimThumbnails(bar,selectedUri,duration,editorGeneration);
            try{
                MediaPlayer player=new MediaPlayer();editorPlayer=player;player.setDataSource(MainActivity.this,selectedUri);
                screen.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){public void onSurfaceTextureAvailable(SurfaceTexture t,int w,int h){attach(player);}public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){fit();}public boolean onSurfaceTextureDestroyed(SurfaceTexture t){if(editorPlayer==player)try{player.setSurface(null);}catch(Exception ignored){}return true;}public void onSurfaceTextureUpdated(SurfaceTexture t){}});
                attach(player);player.setOnVideoSizeChangedListener((sized,w,h)->{videoWidth=w;videoHeight=h;fit();});
                player.setOnPreparedListener(ready->{if(editorPlayer!=ready)return;editorPlayerReady=true;applySound();seekEditor(Math.max(1,startMs()));play.setEnabled(true);play.setAlpha(1f);
                    playerTicker=new Runnable(){@Override public void run(){if(editorPlayer!=ready)return;int at=editorPosition();boolean on=isEditorPlaying();if(on&&at>=endMs()){ready.pause();on=false;}bar.setPlayhead(at/(float)duration);play.setText(on?"❚❚ إيقاف":playText);ui.postDelayed(this,100);}};ui.post(playerTicker);});
                player.setOnErrorListener((failed,what,extra)->{editorPlayerReady=false;play.setEnabled(false);play.setAlpha(.55f);status.setVisibility(View.VISIBLE);status.setText("تعذر التشغيل في هذا الجهاز، لكن القص والتحويل يعملان");return true;});
                player.prepareAsync();
            }catch(Exception e){status.setVisibility(View.VISIBLE);status.setText("تعذر التشغيل: "+clean(e));}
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
        Intent job=new Intent().putExtra("jobKind","video").putExtra("input",selectedUri.toString()).putExtra("output",new File(Storage.outputDir(this),baseName()+"_VideoX_"+System.currentTimeMillis()+extension).getAbsolutePath()).putExtra("original",share(end-start)).putExtra("ratio",plan.ratio).putExtra("keepHdr",keepHdr).putExtra("start",start).putExtra("end",end).putExtra("audio",audio).putExtra("aspect",aspect).putExtra("target",plan.targetBytes).putExtra("outputFormat",outputFormat).putExtra("shortEdge",plan.shortEdge).putExtra("videoBitrate",plan.videoBitrate).putExtra("frameRate",plan.frameRate).putExtra("audioBitrate",audioBitrate).putExtra("audioSampleRate",audioSampleRate).putExtra("expected",plan.expectedBytes);
        resultOffset=start;boolean preview=previewNext;previewNext=false;
        if(!preview){startJob(job,"جاري "+pendingMode+" الفيديو…");return;}
        previewStart=Math.max(0,start+(end-start)/2-2500);long length=5000;pendingFull=job;
        startJob(new Intent(job).putExtra("preview",true).putExtra("output",new File(Storage.outputDir(this),".videox_preview_"+System.currentTimeMillis()+extension).getAbsolutePath()).putExtra("start",previewStart).putExtra("end",previewStart+length).putExtra("target",plan.targetBytes*length/Math.max(1,end-start)),"جاري تجهيز المعاينة…");
    }

    private void showAudioPage(){
        homeScreen=false;processing=false;coverUri=null;LinearLayout p=page();p.addView(titleBar("استخراج الصوت",this::showHome));TrimPanel trim=new TrimPanel(p,"▶ استماع");fileInfo(p);
        p.addView(section("الصيغ — اختر واحدة أو أكثر"));
        String[] formats={"MP3","M4A","WAV","AAC","OGG"};boolean[] on={true,false,false,false,false};Button[] chips=new Button[formats.length];LinearLayout formatRow=row();Runnable[] refresh={()->{}};
        for(int i=0;i<formats.length;i++){int x=i;chips[i]=chip(formats[i],on[i]);chips[i].setOnClickListener(v->{on[x]=!on[x];styleChip(chips[x],on[x]);refresh[0].run();});formatRow.addView(chips[i],i==0?weight():weightMargin());}p.addView(formatRow);
        p.addView(section("الجودة"));int[] qualityValues={64,96,128,160,192,256,320};Spinner quality=styledSpinner(new String[]{"64 kbps — حجم صغير","96 kbps","128 kbps — مناسب للكلام","160 kbps","192 kbps — مناسب للأغاني","256 kbps","320 kbps — أعلى جودة"});quality.setSelection(4);p.addView(quality);
        int[] sampleValues={0,32000,44100,48000};Spinner sampleRate=styledSpinner(new String[]{"معدل العينة: الأصلي","32000 Hz","44100 Hz","48000 Hz"});p.addView(sampleRate,matchTop(9));
        float[] volumeValues={.5f,1f,1.5f,2f};Spinner volume=styledSpinner(new String[]{"مستوى الصوت: 50%","مستوى الصوت: 100% — الأصلي","مستوى الصوت: 150%","مستوى الصوت: 200%"});volume.setSelection(1);p.addView(volume,matchTop(9));
        p.addView(section("معلومات الأغنية"));EditText title=textField("اسم الأغنية"),artist=textField("اسم الفنان");title.setText(info.name.replaceAll("(?i)\\.[a-z0-9]{2,5}$",""));p.addView(title);p.addView(artist,matchTop(9));
        Spinner cover=styledSpinner(new String[]{"الغلاف: لقطة من بداية الجزء المحدد","الغلاف: صورة من الهاتف","بدون غلاف"});p.addView(cover,matchTop(9));p.addView(label("الاسم والفنان يُحفظان في كل الصيغ عدا AAC، والغلاف في MP3 وM4A.",12,Color.rgb(151,170,205),false),matchTop(6));
        coverPicked=()->toast(coverUri==null?"لم يتم اختيار صورة":"تم اختيار الغلاف");
        cover.setOnItemSelectedListener(selected(position->{if(position==1&&coverUri==null)startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),PICK_COVER);else if(position!=1)coverUri=null;}));
        TextView expected=label("",14,Color.rgb(94,205,137),true);expected.setGravity(Gravity.CENTER);p.addView(expected,matchTop(14));long[] bytes={0};
        refresh[0]=()->{int hz=sampleValues[sampleRate.getSelectedItemPosition()];bytes[0]=0;for(int i=0;i<formats.length;i++)if(on[i])bytes[0]+=trim.length()*("WAV".equals(formats[i])?(hz>0?hz:44100)*4L:qualityValues[quality.getSelectedItemPosition()]*125L)/1000;expected.setText(bytes[0]==0?"اختر صيغة واحدة على الأقل":"الحجم المتوقع: "+VideoInfo.ltr("≈ "+VideoInfo.bytes(bytes[0])));};
        trim.changed=refresh[0];quality.setOnItemSelectedListener(selected(i->refresh[0].run()));sampleRate.setOnItemSelectedListener(selected(i->refresh[0].run()));refresh[0].run();
        Button go=action("♫ استخرج الصوت",VIOLET);go.setOnClickListener(v->{
            ArrayList<String> picked=new ArrayList<>(),outputs=new ArrayList<>();for(int i=0;i<formats.length;i++)if(on[i]){picked.add(formats[i]);outputs.add(newOutput("_VideoX_Audio_","."+formats[i].toLowerCase(Locale.US)));}
            if(picked.isEmpty()){toast("اختر صيغة واحدة على الأقل");return;}
            startJob(new Intent().putExtra("jobKind","audio").putExtra("input",selectedUri.toString()).putExtra("audioFormats",picked.toArray(new String[0])).putExtra("outputs",outputs.toArray(new String[0])).putExtra("audioBitrate",qualityValues[quality.getSelectedItemPosition()]).putExtra("audioSampleRate",sampleValues[sampleRate.getSelectedItemPosition()]).putExtra("gain",volumeValues[volume.getSelectedItemPosition()]).putExtra("start",trim.startMs()).putExtra("end",trim.endMs())
                    .putExtra("title",title.getText().toString().trim()).putExtra("artist",artist.getText().toString().trim()).putExtra("cover",cover.getSelectedItemPosition()==0?"frame":cover.getSelectedItemPosition()==1&&coverUri!=null?coverUri.toString():"").putExtra("expected",bytes[0]),"جاري استخراج الصوت…");
        });p.addView(go,matchTop(16));setPage(p);trim.open();
    }
    EditText textField(String hint){EditText f=new EditText(this);f.setHint(hint);f.setHintTextColor(Color.GRAY);f.setTextColor(Color.WHITE);f.setTextSize(14);f.setMaxLines(1);f.setInputType(android.text.InputType.TYPE_CLASS_TEXT);f.setBackground(round(CARD,14,Color.rgb(48,72,110)));f.setPadding(dp(12),dp(9),dp(12),dp(9));return f;}

    String baseName(){return info.name.replaceAll("(?i)\\.[a-z0-9]{2,5}$","").replaceAll("[^a-zA-Z0-9._\u0600-\u06ff-]+","_");}


    private boolean supportsEncoder(String mime){try{for(MediaCodecInfo i:new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos()){if(!i.isEncoder())continue;for(String t:i.getSupportedTypes())if(t.equalsIgnoreCase(mime))return true;}}catch(Exception ignored){}return false;}

    private void showBatchPage(ArrayList<Uri> inputs){homeScreen=false;pendingMode="دفعة";LinearLayout p=page();p.addView(titleBar("معالجة دفعة Pro",this::showHome));p.addView(label("سيتم ضغط "+inputs.size()+" فيديو بالتتابع مع استمرار العمل بالخلفية.",15,Color.rgb(151,170,205),false),matchTop(12));LinearLayout list=card();for(int i=0;i<inputs.size();i++)list.addView(label((i+1)+". "+displayName(inputs.get(i)),14,Color.WHITE,false),i==0?match():matchTop(7));p.addView(list,matchTop(14));p.addView(section("قوة الضغط لكل الملفات"));LevelPicker levels=new LevelPicker(this,false);p.addView(levels,match());Button start=action("بدء معالجة الدفعة",VIOLET);start.setOnClickListener(v->startBatch(inputs,levels.level()));p.addView(start,matchTop(20));setPage(p);}

    private void startBatch(ArrayList<Uri> inputs,FrameMath.Level level){
        String[] values=new String[inputs.size()];for(int i=0;i<values.length;i++)values[i]=inputs.get(i).toString();
        startJob(new Intent().putExtra("jobKind","batch").putExtra("inputs",values).putExtra("outputDir",Storage.outputDir(this).getAbsolutePath()).putExtra("level",level.name()),"معالجة دفعة Pro — "+inputs.size()+" فيديو");
    }



    private void showMergeOrder(ArrayList<Uri> inputs){homeScreen=false;pendingMode="دمج";LinearLayout p=page();p.addView(titleBar("ترتيب مقاطع الدمج",this::showHome));p.addView(label("رتّب المقاطع قبل الدمج. سيقوم التطبيق بتوحيد الدقة والترميز عند الحاجة.",14,Color.rgb(151,170,205),false),matchTop(10));for(int i=0;i<inputs.size();i++){int index=i;LinearLayout card=card();card.addView(label((i+1)+". "+displayName(inputs.get(i)),14,Color.WHITE,true));LinearLayout controls=row();Button up=secondary("↑ للأعلى");Button down=secondary("↓ للأسفل");up.setEnabled(i>0);down.setEnabled(i<inputs.size()-1);up.setOnClickListener(v->{Uri item=inputs.remove(index);inputs.add(index-1,item);showMergeOrder(inputs);});down.setOnClickListener(v->{Uri item=inputs.remove(index);inputs.add(index+1,item);showMergeOrder(inputs);});controls.addView(up,weight());controls.addView(down,weightMargin());card.addView(controls,matchTop(7));p.addView(card,matchTop(9));}p.addView(section("الانتقال بين المقاطع"));Spinner transition=styledSpinner(new String[]{"بدون انتقال — دمج سريع","تلاشي بصري وصوتي — ثانية واحدة"});p.addView(transition);Button merge=action("بدء الدمج بالترتيب",VIOLET);merge.setOnClickListener(v->startMerge(inputs,transition.getSelectedItemPosition()==1));p.addView(merge,matchTop(18));setPage(p);}

    private String displayName(Uri uri){try(android.database.Cursor cursor=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst()){int index=cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);if(index>=0)return cursor.getString(index);}}catch(Exception ignored){}String value=uri.getLastPathSegment();return value==null?"فيديو":value;}

    private void startMerge(List<Uri> inputs,boolean transition) {
        String[] values=new String[inputs.size()];for(int i=0;i<values.length;i++)values[i]=inputs.get(i).toString();
        startJob(new Intent().putExtra("jobKind","merge").putExtra("inputs",values).putExtra("fade",transition).putExtra("output",new File(Storage.outputDir(this),"VideoX_Merged_"+System.currentTimeMillis()+".mp4").getAbsolutePath()),transition?"جاري الدمج مع الانتقالات…":"جاري دمج المقاطع…");
    }

    /** كل العمليات تمر من هنا إلى الخدمة، فتستمر بالخلفية ولا تبدأ عمليتان معاً. */
    void startJob(Intent job,String message){
        if(ProcessingService.running){toast("توجد عملية شغالة، انتظرها أو ألغِها أولاً");showRunningJob();return;}
        long needed=job.getLongExtra("expected",0)*2+40L*1024*1024,free=Storage.outputDir(this).getUsableSpace();
        if(free>0&&free<needed){new android.app.AlertDialog.Builder(this).setTitle("المساحة غير كافية").setMessage("المتوفر "+VideoInfo.ltr(VideoInfo.bytes(free))+" والعملية تحتاج نحو "+VideoInfo.ltr(VideoInfo.bytes(needed))+". احذف من «ملفاتي» في الإعدادات أو من هاتفك وحاول مرة ثانية.").setPositiveButton("ملفاتي",(d,w)->screens.files()).setNegativeButton("رجوع",null).show();return;}
        showProgress(message);
        job.setClass(this,ProcessingService.class).setAction(ProcessingService.ACTION_START).putExtra("label",message);
        try{if(Build.VERSION.SDK_INT>=26)startForegroundService(job);else startService(job);}catch(Exception e){toast(clean(e));showHome();}
    }
    private void showRunningJob(){showProgress(ProcessingService.currentLabel);updateProgress(ProcessingService.currentProgress);}
    private void showFinished(String path,long original){File file=new File(path);if(Storage.mime(path).startsWith("video/")){showResult(file,original);return;}ArrayList<String> one=new ArrayList<>();one.add(path);screens.results(one,original);}
    void finished(){homeScreen=false;processing=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}
    private void showFailure(String message){
        processing=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);toast(message==null?"فشلت المعالجة":message);
        if(info==null||selectedUri==null||"دفعة".equals(pendingMode)||"دمج".equals(pendingMode)||"صور".equals(pendingMode))showHome();
        else if("تقسيم".equals(pendingMode))screens.split();else if("GIF".equals(pendingMode))screens.gif();else if("قص صوت".equals(pendingMode))new AudioCutter(this).show();
        else if("صوت".equals(pendingMode))showAudioPageSafely();else if("تحرير".equals(pendingMode))showStudioEditPageSafely();else showEditorSafely();
    }
    /** نتيجة وصلت والواجهة مغلقة. */
    private boolean consumeFinishedJob(){
        if(ProcessingService.running)return false;
        ArrayList<String> paths=ProcessingService.completedPaths;String path=ProcessingService.completedPath,error=ProcessingService.lastError;long original=ProcessingService.completedOriginalSize;
        ProcessingService.completedPaths=null;ProcessingService.completedPath=null;ProcessingService.lastError=null;
        if(path!=null&&ProcessingService.previewJob){screens.preview(new File(path));return true;}
        if(paths!=null)screens.results(paths,original);else if(path!=null)showFinished(path,original);else if(error!=null)showFailure(error);else return false;
        return true;
    }

    private ProgressBar progress; private TextView progressText,etaText; private long localProgressStarted;
    private void showProgress(String message){homeScreen=false;processing=true;localProgressStarted=System.currentTimeMillis();getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);LinearLayout p=column();p.setPadding(dp(28),dp(70),dp(28),dp(28));p.setGravity(Gravity.CENTER_HORIZONTAL);ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.app_icon);p.addView(icon,size(110,110));p.addView(label(message,23,Color.WHITE,true),matchTop(25));p.addView(label("يمكنك الخروج وسيستمر العمل في الخلفية",14,Color.rgb(155,174,205),false),matchTop(8));progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(VIOLET));p.addView(progress,matchTop(35));progressText=label("0%",34,Color.WHITE,true);progressText.setGravity(Gravity.CENTER);p.addView(progressText,matchTop(12));etaText=label("جاري حساب الوقت المتبقي…",14,Color.rgb(151,170,205),false);etaText.setGravity(Gravity.CENTER);p.addView(etaText,matchTop(6));Button cancel=secondary("إلغاء العملية");cancel.setOnClickListener(v->{startService(new Intent(this,ProcessingService.class).setAction(ProcessingService.ACTION_CANCEL));cancel.setEnabled(false);cancel.setText("جاري الإلغاء…");});p.addView(cancel,matchTop(30));setPage(p);}
    private void updateProgress(int value){if(progress!=null){progress.setProgress(value);progressText.setText(value+"%");long started=ProcessingService.running&&ProcessingService.startedAt>0?ProcessingService.startedAt:localProgressStarted;if(etaText!=null&&value>=2&&value<100){long elapsed=Math.max(1,System.currentTimeMillis()-started);long remaining=elapsed*(100-value)/value;etaText.setText("الوقت المتبقي تقريباً: "+VideoInfo.time(remaining));}else if(etaText!=null&&value>=100)etaText.setText("اكتملت العملية");}}

    private String durationOf(File file){android.media.MediaMetadataRetriever r=new android.media.MediaMetadataRetriever();try{r.setDataSource(this,Uri.fromFile(file));String ms=r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);return ms==null?"":VideoInfo.ltr(FrameMath.clock(Long.parseLong(ms)));}catch(Exception e){return "";}finally{try{r.release();}catch(Exception ignored){}}}
    private void showResult(File output,long original){homeScreen=false;processing=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);LinearLayout p=page();p.setGravity(Gravity.CENTER_HORIZONTAL);p.addView(titleBar("اكتملت العملية",this::showHome));boolean comparable=info!=null&&selectedUri!=null&&("ضغط".equals(pendingMode)||"تحويل".equals(pendingMode));if(comparable){p.addView(space(12));screens.compare(p,selectedUri,output,resultOffset);}TextView done=label("✓ تم تجهيز الفيديو",24,Color.WHITE,true);done.setGravity(Gravity.CENTER);p.addView(done,matchTop(14));LinearLayout card=card();card.addView(label(output.getName(),16,Color.WHITE,true));card.addView(label("الحجم النهائي: "+VideoInfo.ltr(VideoInfo.bytes(output.length())),15,Color.rgb(64,221,126),true),matchTop(8));String made=durationOf(output);if(!made.isEmpty())card.addView(label("المدة: "+made,15,Color.WHITE,true),matchTop(5));if(original>0)card.addView(label(("قص".equals(pendingMode)?"حجم هذا الجزء بالأصل: ":"الحجم الأصلي: ")+VideoInfo.ltr(VideoInfo.bytes(original))+"  •  التوفير: "+VideoInfo.ltr(saving(original,output.length())),13,Color.LTGRAY,false),matchTop(5));p.addView(card,matchTop(24));Button play=action("▶  تشغيل الفيديو",BLUE);play.setOnClickListener(v->open(output));p.addView(play,matchTop(18));Button gallery=action("حفظ الفيديو",VIOLET);gallery.setOnClickListener(v->save(java.util.Collections.singletonList(output),"",null));p.addView(gallery,matchTop(10));Button share=secondary("مشاركة الفيديو");share.setOnClickListener(v->share(output));p.addView(share,matchTop(10));Button another=secondary("معالجة فيديو آخر");another.setOnClickListener(v->showHome());p.addView(another,matchTop(10));setPage(p);}

    String saving(long a,long b){if(a<=0)return "—";return b>a?"لا يوجد — الناتج أكبر من الأصل":Math.round(100-b*100d/a)+"%";}

    private Uri fileUri(File f){return new Uri.Builder().scheme("content").authority(getPackageName()+".files").appendPath("files").appendPath(f.getName()).build();}
    private String videoMime(File f){return Storage.mime(f.getName());}
    void open(File f){try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(fileUri(f),videoMime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(Exception e){toast("لا يوجد مشغل مناسب");}}

    void share(File f){Intent i=new Intent(Intent.ACTION_SEND).setType(videoMime(f)).putExtra(Intent.EXTRA_STREAM,fileUri(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"مشاركة"));}
    void ringtone(File f){
        if(Build.VERSION.SDK_INT<29){toast("احفظ الملف، ثم اختره من إعدادات النغمات في هاتفك");return;}
        worker.execute(()->{try{store(f,"Ringtones","",f.getName());ui.post(()->{if(!isFinishing())new android.app.AlertDialog.Builder(this).setTitle("النغمة جاهزة").setMessage("أضيفت إلى نغمات هاتفك. اخترها من إعدادات الصوت.").setPositiveButton("إعدادات الصوت",(d,w)->{try{startActivity(new Intent(android.provider.Settings.ACTION_SOUND_SETTINGS));}catch(Exception e){toast("افتح إعدادات الصوت في هاتفك");}}).setNegativeButton("إغلاق",null).show();});}catch(Exception e){ui.post(()->toast("تعذر الحفظ: "+clean(e)));}});
    }
    /** اسم الملف ومكانه عند الحفظ، مثل «سفر/رحلة_001.jpg». */
    static String placeOf(File f){String place=ProcessingService.PLACES.get(f.getAbsolutePath());return place==null?f.getName():place;}

    private java.util.List<File> savingFiles;private String savingRoot="";private Button savingButton;
    /** الحفظ في فولدر يختاره المستخدم، أو في معرض الهاتف مباشرة. */
    void save(java.util.List<File> files,String root,Button button){
        if(Build.VERSION.SDK_INT<29){pickSaveFolder(files,root,button);return;}
        new android.app.AlertDialog.Builder(this).setTitle("أين تريد الحفظ؟").setItems(new String[]{"أختار الفولدر بنفسي","معرض الهاتف مباشرة"},(d,which)->{if(which==0)pickSaveFolder(files,root,button);else saveAll(files,root,button,null);}).show();
    }
    private void pickSaveFolder(java.util.List<File> files,String root,Button button){
        savingFiles=new ArrayList<>(files);savingRoot=root;savingButton=button;String last=getPreferences(MODE_PRIVATE).getString("save_folder",null);
        Uri start=last!=null?Uri.parse(last):android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Pictures");
        try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION).putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,start),SAVE_FOLDER);}catch(Exception e){toast("هاتفك لا يدعم اختيار فولدر");}
    }
    /** حفظ مجموعة برسالة واحدة. كل ملف يرجع لمكانه داخل الفولدرات، وtree فارغ يعني معرض الهاتف. */
    void saveAll(java.util.List<File> files,String root,Button button,Uri tree){
        if(button!=null){button.setEnabled(false);button.setAlpha(.7f);}
        worker.execute(()->{
            int done=0;String where="";Exception failure=null;java.util.Map<String,Uri> folders=new java.util.HashMap<>();
            for(File f:files){
                try{
                    String place=placeOf(f);int cut=place.lastIndexOf('/');String inside=files.size()==1||cut<0?"":place.substring(0,cut),name=place.substring(cut+1);
                    // بالفولدر المختار نضع النتائج بفولدر جديد دائماً، حتى لا تختلط مع الصور الأصلية.
                    if(tree!=null){String top=root.isEmpty()?"":root+" - مضغوط";storeInside(f,tree,folders,top+(top.isEmpty()||inside.isEmpty()?"":"/")+inside,name);where=top;}
                    else{String mime=videoMime(f);where=store(f,mime.startsWith("audio/")?"Music":mime.startsWith("image/")?"Pictures":"Movies","/VideoX Compressor"+(root.isEmpty()?"":"/"+root)+(inside.isEmpty()?"":"/"+inside),name);if(!inside.isEmpty())where=where.substring(0,where.length()-inside.length()-1);}
                    done++;
                }catch(Exception e){failure=e;}
                int n=done;if(button!=null)ui.post(()->button.setText("جاري الحفظ… "+VideoInfo.ltr(n+" / "+files.size())));
            }
            String folder=tree==null?where:PhotoFolder.nameOf(this,android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,android.provider.DocumentsContract.getTreeDocumentId(tree)))+(where.isEmpty()?"":"/"+where);int saved=done;Exception error=failure;
            ui.post(()->{if(button!=null){button.setText(saved==files.size()?"✓ حُفظت كلها ("+saved+")":"حُفظ "+saved+" من "+files.size()+" — أعد الحفظ");if(saved<files.size()){button.setEnabled(true);button.setAlpha(1f);}}toast(saved==0?"تعذر الحفظ: "+clean(error):"تم الحفظ في «"+folder+"»");});
        });
    }
    private void storeInside(File f,Uri tree,java.util.Map<String,Uri> folders,String path,String name)throws Exception{
        Uri folder=android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,android.provider.DocumentsContract.getTreeDocumentId(tree));String walked="";
        if(!path.isEmpty())for(String part:path.split("/")){walked+="/"+part;Uri known=folders.get(walked);if(known==null){known=android.provider.DocumentsContract.createDocument(getContentResolver(),folder,android.provider.DocumentsContract.Document.MIME_TYPE_DIR,part);if(known==null)throw new Exception("تعذر إنشاء الفولدر "+part);folders.put(walked,known);}folder=known;}
        Uri made=android.provider.DocumentsContract.createDocument(getContentResolver(),folder,videoMime(f),name);if(made==null)throw new Exception("تعذر إنشاء الملف");
        try{copyBytes(f,made);}catch(Exception failed){try{android.provider.DocumentsContract.deleteDocument(getContentResolver(),made);}catch(Exception ignored){}throw failed;}
    }
    /** حفظ ملف واحد في معرض الهاتف، ويرجع اسم المجلد. */
    private String store(File f,String area,String inside,String name)throws Exception{
        String mime=videoMime(f),folder=area+(inside.isEmpty()?"/VideoX Compressor":inside);boolean sound=mime.startsWith("audio/"),picture=mime.startsWith("image/");
        ContentValues v=new ContentValues();v.put(MediaStore.Video.Media.DISPLAY_NAME,name);v.put(MediaStore.Video.Media.MIME_TYPE,mime);v.put(MediaStore.Video.Media.RELATIVE_PATH,folder);v.put(MediaStore.Video.Media.IS_PENDING,1);if("Ringtones".equals(area))v.put(MediaStore.Audio.Media.IS_RINGTONE,1);
        Uri u=getContentResolver().insert(sound?MediaStore.Audio.Media.EXTERNAL_CONTENT_URI:picture?MediaStore.Images.Media.EXTERNAL_CONTENT_URI:MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);if(u==null)throw new Exception("تعذر إنشاء الملف");
        try{copyBytes(f,u);}catch(Exception failed){getContentResolver().delete(u,null,null);throw failed;}
        v.clear();v.put(MediaStore.Video.Media.IS_PENDING,0);getContentResolver().update(u,v,null,null);return folder;
    }
    private void copyBytes(File f,Uri u)throws Exception{try(OutputStream o=getContentResolver().openOutputStream(u);FileInputStream in=new FileInputStream(f)){if(o==null)throw new Exception("تعذر فتح مكان الحفظ");byte[]b=new byte[1024*1024];int n;while((n=in.read(b))>0)o.write(b,0,n);}}




    String appVersion(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "";}}

    MediaPlayer aboutPlayer;
    /** فيديو المطور: بلا صوت ويتكرر، ويتوقف ويتحرر وحده عند مغادرة الصفحة. */
    private View aboutVideo(){
        FrameLayout box=new FrameLayout(this);box.setBackground(round(Color.BLACK,16,Color.TRANSPARENT));box.setClipToOutline(true);box.setContentDescription("فيديو المطور مهند سات لنك");TextureView screen=new TextureView(this);box.addView(screen,new FrameLayout.LayoutParams(-1,-1));
        screen.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            private MediaPlayer player;private Surface surface;
            public void onSurfaceTextureAvailable(SurfaceTexture t,int w,int h){
                try(android.content.res.AssetFileDescriptor f=getResources().openRawResourceFd(R.raw.about_loop)){player=new MediaPlayer();aboutPlayer=player;surface=new Surface(t);player.setDataSource(f.getFileDescriptor(),f.getStartOffset(),f.getLength());player.setSurface(surface);player.setLooping(true);player.setVolume(0f,0f);player.setOnPreparedListener(MediaPlayer::start);player.setOnErrorListener((p,a,b)->{box.setVisibility(View.GONE);return true;});player.prepareAsync();}
                catch(Exception e){release();box.setVisibility(View.GONE);}
            }
            public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture t){release();return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture t){}
            private void release(){if(player!=null)player.release();if(aboutPlayer==player)aboutPlayer=null;player=null;if(surface!=null)surface.release();surface=null;}
        });
        return box;
    }

    void showSettings(){LinearLayout p=page();p.addView(titleBar("الإعدادات",this::showHome));p.addView(section("معلومات التطبيق"));LinearLayout c=card();LinearLayout brand=row();brand.setGravity(Gravity.CENTER_VERTICAL);brand.addView(new NeonText(this,"VideoX Compressor",21,false));LinearLayout.LayoutParams badge=new LinearLayout.LayoutParams(-2,-2);badge.setMarginStart(dp(7));brand.addView(new NeonText(this,"PRO",12,true),badge);c.addView(brand);c.addView(label("الإصدار "+appVersion(),14,Color.LTGRAY,false),matchTop(5));c.addView(label("المطور: مهند سات لنك",16,Color.rgb(98,180,255),true),matchTop(8));int tall=Math.min(Math.round(getResources().getDisplayMetrics().heightPixels*.48f),dp(440));LinearLayout.LayoutParams about=new LinearLayout.LayoutParams(tall*9/16,tall);about.gravity=Gravity.CENTER_HORIZONTAL;about.topMargin=dp(10);c.addView(aboutVideo(),about);c.addView(label("ضاغط ومحوّل Pro لمعالجة الفيديو محليًا مع الحفاظ على خصوصية ملفاتك.",14,Color.LTGRAY,false),matchTop(12));p.addView(c);p.addView(section("ميزات Pro"));LinearLayout pro=card();pro.addView(label("✓ ضغط عالي ومتوسط وخفيف مع ضبط الحجم تلقائياً",15,Color.rgb(67,218,128),true));pro.addView(label("✓ شريط قص بلقطات حقيقية من الفيديو",15,Color.rgb(67,218,128),true),matchTop(8));pro.addView(label("✓ معالجة فيديو بالخلفية مع إشعار التقدم",15,Color.rgb(67,218,128),true),matchTop(8));pro.addView(label("✓ دعم فيديوهات HDR بألوان صحيحة",15,Color.rgb(67,218,128),true),matchTop(8));p.addView(pro);p.addView(section("الملفات المحفوظة داخل التطبيق"));Button files=secondary("ملفاتي — فتح وحفظ وحذف");files.setOnClickListener(v->screens.files());p.addView(files);p.addView(section("التحديثات"));CheckBox auto=new CheckBox(this);auto.setText("التحقق من التحديثات تلقائياً مرة كل يوم");auto.setTextColor(Color.WHITE);auto.setChecked(Updater.automatic(this));auto.setButtonTintList(android.content.res.ColorStateList.valueOf(BLUE));auto.setOnCheckedChangeListener((v,on)->Updater.setAutomatic(this,on));p.addView(auto);Button update=action("تحقق من وجود تحديث",BLUE);update.setOnClickListener(v->Updater.check(this,true));p.addView(update,matchTop(8));p.addView(label("الإنترنت يُستخدم للتحديث فقط. ملفاتك لا تخرج من هاتفك.",12,Color.rgb(151,170,205),false),matchTop(6));Button github=action("المشروع على GitHub",VIOLET);github.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(PROJECT_URL)));}catch(Exception e){toast("لا يوجد متصفح لفتح الرابط");}});p.addView(github,matchTop(14));setPage(p);}

    @Override public void onBackPressed(){if(processing){moveTaskToBack(true);return;}if(homeScreen)super.onBackPressed();else showHome();}
    @Override protected void onDestroy(){stopPlayerTicker();worker.shutdownNow();previewWorker.shutdownNow();super.onDestroy();}

    LinearLayout page(){LinearLayout p=column();p.setPadding(dp(14),dp(10),dp(14),dp(24));return p;}
    void setPage(LinearLayout p){stopPlayerTicker();root.removeAllViews();ScrollView s=new ScrollView(this);s.setFillViewport(true);s.addView(p,new ScrollView.LayoutParams(-1,-2));root.addView(s,new FrameLayout.LayoutParams(-1,-1));}
    int editorPosition(){try{return editorPlayerReady&&editorPlayer!=null?editorPlayer.getCurrentPosition():0;}catch(Exception ignored){return 0;}}
    boolean isEditorPlaying(){try{return editorPlayerReady&&editorPlayer!=null&&editorPlayer.isPlaying();}catch(Exception ignored){return false;}}
    void seekEditor(long ms){try{if(editorPlayerReady&&editorPlayer!=null)editorPlayer.seekTo((int)Math.max(0,Math.min(Integer.MAX_VALUE,ms)),MediaPlayer.SEEK_CLOSEST);}catch(Exception ignored){}}
    /** ارتفاع شاشة العرض من شكل الفيديو نفسه، وبحد أقصى نصف الشاشة تقريباً حتى تبقى الأزرار تحته ظاهرة. */
    int previewHeight(){
        android.util.DisplayMetrics m=getResources().getDisplayMetrics();int most=Math.round(m.heightPixels*.5f),least=Math.min(most,dp(200));
        if(info==null||info.width<=0||info.height<=0)return least;
        return Math.max(least,Math.min(most,Math.round((m.widthPixels-dp(28))*(info.height/(float)info.width))));
    }
    private void fitPreview(TextureView view,int videoWidth,int videoHeight){if(videoWidth<=0||videoHeight<=0||view.getWidth()<=0||view.getHeight()<=0)return;float scale=Math.min((float)view.getWidth()/videoWidth,(float)view.getHeight()/videoHeight);android.graphics.Matrix matrix=new android.graphics.Matrix();matrix.setScale(videoWidth*scale/view.getWidth(),videoHeight*scale/view.getHeight(),view.getWidth()/2f,view.getHeight()/2f);view.setTransform(matrix);}
    private void stopPlayerTicker(){editorGeneration++;if(playerTicker!=null){ui.removeCallbacks(playerTicker);playerTicker=null;}editorPlayerReady=false;if(editorPlayer!=null){try{editorPlayer.reset();editorPlayer.release();}catch(Exception ignored){}editorPlayer=null;}if(editorSurface!=null){editorSurface.release();editorSurface=null;}editorPreview=null;}
    LinearLayout titleBar(String title,Runnable back){LinearLayout r=row();r.setGravity(Gravity.CENTER_VERTICAL);Button b=secondary("‹");b.setTextSize(23);b.setPadding(0,0,0,0);b.setContentDescription("رجوع");b.setOnClickListener(v->back.run());r.addView(b,size(44,44));TextView t=label(title,23,Color.WHITE,true);t.setGravity(Gravity.CENTER);r.addView(t,new LinearLayout.LayoutParams(0,dp(44),1));Space x=new Space(this);r.addView(x,size(44,44));return r;}
    TextView section(String t){TextView v=label(t,16,Color.WHITE,true);v.setPadding(0,dp(14),0,dp(6));return v;}
    Button chip(String text,boolean active){Button b=new Button(this);b.setText(text);b.setTextSize(13);b.setAllCaps(false);compact(b,40);b.setPadding(dp(4),dp(4),dp(4),dp(4));styleChip(b,active);return b;}
    void styleChip(Button b,boolean active){b.setTextColor(Color.WHITE);b.setTypeface(null,active?Typeface.BOLD:Typeface.NORMAL);b.setBackground(round(active?Color.rgb(44,91,175):CARD,14,active?BLUE:Color.rgb(42,58,84)));}
    Button action(String text,int color){Button b=new Button(this);b.setText(text);b.setTextColor(Color.WHITE);b.setTextSize(15);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setAllCaps(false);compact(b,46);b.setPadding(dp(8),dp(6),dp(8),dp(6));b.setBackground(round(color,14,Color.TRANSPARENT));return b;}
    private void compact(Button b,int height){b.setMinHeight(dp(height));b.setMinimumHeight(dp(height));b.setMinWidth(0);b.setMinimumWidth(0);}
    Button secondary(String text){Button b=action(text,CARD);b.setTextSize(14);compact(b,42);b.setBackground(round(CARD,13,Color.rgb(48,72,110)));return b;}
    Spinner styledSpinner(String[] values){Spinner s=new Spinner(this);ArrayAdapter<String>a=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,values){@Override public View getView(int position,View old,ViewGroup parent){View v=super.getView(position,old,parent);if(v instanceof TextView){TextView t=(TextView)v;t.setTextSize(14);t.setMinHeight(dp(36));t.setMinimumHeight(dp(36));t.setLayoutParams(new ViewGroup.LayoutParams(-1,dp(36)));t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);}return v;}};s.setAdapter(a);s.setBackground(round(CARD,14,Color.rgb(48,72,110)));s.setPadding(dp(4),dp(3),dp(4),dp(3));return s;}
    LinearLayout card(){LinearLayout l=column();l.setPadding(dp(12),dp(10),dp(12),dp(10));l.setBackground(round(CARD,18,Color.rgb(28,48,80)));return l;}
    /** تصغير موحد: العناوين الكبيرة تصغر أكثر، والنصوص الصغيرة تبقى كما هي حتى تُقرأ بوضوح. */
    static int textSize(int sp){return sp>=30?sp-6:sp>=20?sp-3:sp>=16?sp-2:sp>=14?sp-1:sp;}
    TextView label(String text,int sp,int color,boolean bold){TextView v=new TextView(this);v.setText(text);v.setTextSize(textSize(sp));v.setTextColor(color);v.setGravity(Gravity.START);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    View space(int h){Space s=new Space(this);s.setLayoutParams(new LinearLayout.LayoutParams(1,dp(h)));return s;}
    GradientDrawable round(int fill,int radius,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(fill);g.setCornerRadius(dp(radius));if(stroke!=Color.TRANSPARENT)g.setStroke(dp(1),stroke);return g;}
    LinearLayout.LayoutParams match(){return new LinearLayout.LayoutParams(-1,-2);}
    LinearLayout.LayoutParams matchTop(int top){LinearLayout.LayoutParams p=match();p.topMargin=dp(top);return p;}
    LinearLayout.LayoutParams weight(){return new LinearLayout.LayoutParams(0,-2,1);}
    LinearLayout.LayoutParams weightMargin(){LinearLayout.LayoutParams p=weight();p.setMarginStart(dp(10));return p;}
    LinearLayout.LayoutParams size(int w,int h){return new LinearLayout.LayoutParams(dp(w),dp(h));}
    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    void toast(String t){Toast.makeText(this,t,Toast.LENGTH_LONG).show();}
    String clean(Throwable e){String m=e.getMessage();return m==null?"حدث خطأ أثناء المعالجة":m.replace("java.lang.","");}
}
