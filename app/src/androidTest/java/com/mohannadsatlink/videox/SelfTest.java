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
import android.opengl.EGL14;
import android.opengl.GLES20;
import android.os.Bundle;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;

/** يشغّل كل أدوات التطبيق على مقاطع حقيقية عبر خدمة الخلفية نفسها، ثم يفحص الملفات الناتجة. بدون مكتبات خارجية. */
public final class SelfTest extends Instrumentation {
    private interface Check { void run(File output) throws Exception; }
    private final StringBuilder report = new StringBuilder();
    private int passed, failed;
    private MainActivity screen;
    private Context app;

    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    @Override public void onStart() {
        super.onStart();
        app = getTargetContext();
        Bundle result = new Bundle();
        try {
            for (String name : new String[]{"land.mp4", "port.mp4", "silent.mp4", "hdr.mp4", "long.mp4", "song.mp3", "gop.mp4"}) copy(name);
            screen = (MainActivity) startActivitySync(new Intent().setClassName(app.getPackageName(), MainActivity.class.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            shots();
            trimBarOnAudioPage();
            userFlows();
            cutterPage();
            trimPage();
            trimLastSecond();
            trimCompressConvert();
            photoFolder();
            layoutAndAbout();
            all();
            homePage();
        } catch (Throwable e) { failed++; line("CRASH " + Log.getStackTraceString(e)); }
        result.putString("stream", "\n" + report + "\nSELFTEST passed=" + passed + " failed=" + failed + "\n");
        finish(failed == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    /** صور للشاشات حتى تُراجع الواجهة بالعين. */
    private void shots() throws Exception {
        Thread.sleep(2500);
        for (String name : new String[]{"land.mp4", "hdr.mp4"}) {
            app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(uri(name))).setClassName(app.getPackageName(), MainActivity.class.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Thread.sleep(4000); getUiAutomation().executeShellCommand("input swipe 500 1700 500 500 300").close(); Thread.sleep(1500); shot(name.replace(".mp4", ""));
        }
    }
    private void shot(String name) throws Exception {
        Bitmap b = getUiAutomation().takeScreenshot(); if (b == null) return;
        try (FileOutputStream out = new FileOutputStream(new File(app.getExternalFilesDir(null), "shot_" + name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }

    /** مثل المستخدم: يفتح صفحة الصوت، يحرك المقبضين، ويضغط الاستخراج. */
    private void trimBarOnAudioPage() {
        try {
            runOnMainSync(() -> screen.loadVideo(Uri.parse(uri("land.mp4")), "صوت")); Thread.sleep(3500);
            android.view.View root = screen.getWindow().getDecorView(); VideoTrimBar[] bar = new VideoTrimBar[1]; android.widget.Button[] go = new android.widget.Button[2];
            runOnMainSync(() -> { find(root, bar, go); if (bar[0] != null) { bar[0].setStart(1f / 6); bar[0].setEnd(4f / 6); } });
            is(bar[0] != null, "no trim bar"); is(go[0] != null && go[1] != null, "missing buttons"); is(go[1].isEnabled(), "player not ready");
            runOnMainSync(() -> go[1].performClick()); Thread.sleep(700); shot("audio");
            long before = ProcessingService.startedAt; runOnMainSync(() -> go[0].performClick());
            long limit = System.currentTimeMillis() + 60_000; while (ProcessingService.startedAt == before || ProcessingService.running) { is(System.currentTimeMillis() < limit, "timeout"); Thread.sleep(50); }
            Thread.sleep(400); File[] files = Storage.outputDir(app).listFiles((dir, name) -> name.contains("_VideoX_Audio_")); is(files != null && files.length == 1, "no audio file");
            media(files[0], 3000, false, true); files[0].delete(); passed++; line("PASS audio page trim bar");
        } catch (Throwable e) { failed++; line("FAIL audio page trim bar: " + e); }
    }
    private android.widget.Button button(String text) {
        android.widget.Button[] found = new android.widget.Button[1]; runOnMainSync(() -> search(screen.getWindow().getDecorView(), text, found)); return found[0];
    }
    private static void search(android.view.View view, String text, android.widget.Button[] found) {
        if (view instanceof android.widget.Button && ((android.widget.Button) view).getText().toString().contains(text)) { found[0] = (android.widget.Button) view; return; }
        if (view instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) view).getChildCount(); i++) search(((android.view.ViewGroup) view).getChildAt(i), text, found);
    }
    private void tap(String text) throws Exception { android.widget.Button b = button(text); is(b != null, "no button: " + text); runOnMainSync(() -> b.performClick()); }
    private void tapAndWait(String text) throws Exception {
        long before = ProcessingService.startedAt; tap(text); long limit = System.currentTimeMillis() + 120_000;
        while (ProcessingService.startedAt == before || ProcessingService.running) { is(System.currentTimeMillis() < limit, "timeout after " + text); Thread.sleep(50); }
        Thread.sleep(600);
    }

    /** معاينة 5 ثوانٍ، ثم المقارنة، ثم الضغط الكامل بنفس الإعدادات. وبعدها فتح كل شاشة جديدة. */
    private void userFlows() {
        try {
            runOnMainSync(() -> screen.loadVideo(Uri.parse(uri("long.mp4")), "ضغط")); Thread.sleep(3000);
            tapAndWait("جرّب 5"); is(button("النتيجة ممتازة") != null, "preview page missing"); Thread.sleep(2500); shot("preview");
            File[] previews = Storage.outputDir(app).listFiles((dir, name) -> name.startsWith(".videox_preview_")); is(previews != null && previews.length == 1, "preview file"); media(previews[0], 5000, true, true); previews[0].delete();
            tapAndWait("النتيجة ممتازة"); File[] full = Storage.outputDir(app).listFiles((dir, name) -> name.startsWith("long_VideoX_")); is(full != null && full.length == 1, "full file missing"); media(full[0], 15000, true, true);
            Thread.sleep(2500); shot("result"); passed++; line("PASS preview then full compression");
            runOnMainSync(() -> screen.screens.files()); Thread.sleep(700); is(button("حذف") != null && button("حفظ") != null, "files page"); shot("files"); full[0].delete();
            passed++; line("PASS files screen");
            for (String mode : new String[]{"تحرير", "GIF", "تقسيم", "قص"}) { runOnMainSync(() -> screen.loadVideo(Uri.parse(uri("land.mp4")), mode)); Thread.sleep(2600); is(button(mode.equals("تحرير") ? "بدء التعديل" : mode.equals("GIF") ? "أنشئ GIF" : mode.equals("قص") ? "بدء القص" : "ابدأ التقسيم") != null, "page " + mode); shot(mode.equals("تحرير") ? "pro" : mode.equals("GIF") ? "gif" : mode.equals("قص") ? "trim" : "split"); }
            ArrayList<Uri> photos = new ArrayList<>(); photos.add(Uri.parse(uri(photo().getName()))); runOnMainSync(() -> screen.screens.images(photos)); Thread.sleep(500); is(button("ابدأ ضغط الصور") != null, "images page"); shot("images"); passed++; line("PASS new pages open");
            runOnMainSync(() -> screen.showHome()); Thread.sleep(700); shot("home");
        } catch (Throwable e) { failed++; line("FAIL user flows: " + e); }
    }

    /** صورة ملفوفة 90 درجة ببيانات EXIF: أعلاها أحمر عند عرضها صحيحة. */
    private File photo() throws Exception {
        File file = input("photo.jpg"); int w = 2400, h = 1600; Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); java.util.Random random = new java.util.Random(1); int[] pixels = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int noise = random.nextInt(50); pixels[y * w + x] = x < w / 2 ? Color.rgb(200 + noise, noise, noise) : Color.rgb(noise, noise, 200 + noise); }
        b.setPixels(pixels, 0, w, 0, 0, w, h); try (FileOutputStream out = new FileOutputStream(file)) { b.compress(Bitmap.CompressFormat.JPEG, 97, out); }
        android.media.ExifInterface exif = new android.media.ExifInterface(file.getPath()); exif.setAttribute(android.media.ExifInterface.TAG_ORIENTATION, "6"); exif.setAttribute(android.media.ExifInterface.TAG_MODEL, "SecretCamera"); exif.saveAttributes(); return file;
    }

    /** مثل المستخدم: يفتح القاطع، ينتظر الموجة، يضغط زر الزائد، يستمع، ثم يقص. */
    private void cutterPage() {
        try {
            runOnMainSync(() -> screen.loadVideo(Uri.parse(uri("song.mp3")), "قص صوت")); Thread.sleep(6000);
            WaveformView[] wave = new WaveformView[1]; runOnMainSync(() -> findWave(screen.getWindow().getDecorView(), wave)); is(wave[0] != null, "no waveform"); is(Math.abs(wave[0].filled() - 1500) < 15, "waveform buckets " + wave[0].filled());
            runOnMainSync(() -> wave[0].setRange(5000, 9000)); tapDescribed("البداية زائد"); tapDescribed("النهاية ناقص"); is(wave[0].start() == 6000 && wave[0].end() == 8000, "stepper gave " + wave[0].start() + "-" + wave[0].end());
            runOnMainSync(() -> wave[0].setRange(5000, 9000)); tap("استماع"); Thread.sleep(1200); is(button("إيقاف") != null, "not playing"); shot("cutter"); Thread.sleep(3800); is(button("إيقاف") == null, "did not stop at the end handle");
            long before = wave[0].start(); float density = screen.getResources().getDisplayMetrics().density, side = 26 * density, x = side + 5000f / 30000 * (wave[0].getWidth() - 2 * side) - 11 * density;
            runOnMainSync(() -> { touch(wave[0], android.view.MotionEvent.ACTION_DOWN, x); touch(wave[0], android.view.MotionEvent.ACTION_MOVE, x + 30 * density); touch(wave[0], android.view.MotionEvent.ACTION_UP, x + 30 * density); }); is(wave[0].start() > before + 1000 && wave[0].end() == 9000, "drag gave " + wave[0].start());
            runOnMainSync(() -> { wave[0].setRange(5000, 9000); wave[0].zoom(4); }); Thread.sleep(700); is(Math.abs(wave[0].visibleMs() - 7500) < 50, "zoom shows " + wave[0].visibleMs() + " ms"); shot("cutter_zoom"); tapAndWait("قص وحفظ");
            File[] files = Storage.outputDir(app).listFiles((dir, name) -> name.contains("_VideoX_Cut_")); is(files != null && files.length == 1, "no cut file"); media(files[0], 4000, null, true); is(button("نغمة رنين") != null, "no ringtone button");
            MediaMetadataRetriever m = new MediaMetadataRetriever(); try { m.setDataSource(files[0].getPath()); is("Test Song".equals(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)) && "Test Artist".equals(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)) && m.getEmbeddedPicture() != null, "tags or cover lost"); } finally { m.release(); }
            tap("نغمة رنين"); Thread.sleep(2500); try (android.database.Cursor c = app.getContentResolver().query(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[]{"_id", "is_ringtone"}, "_display_name=?", new String[]{files[0].getName()}, null)) { is(c != null && c.moveToFirst() && c.getInt(1) == 1, "ringtone not registered"); app.getContentResolver().delete(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, c.getLong(0)), null, null); }
            files[0].delete(); getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(500); passed++; line("PASS MP3 cutter page");
        } catch (Throwable e) { failed++; line("FAIL MP3 cutter page: " + e); shotQuietly("cutter_fail"); }
    }
    private void tapDescribed(String description) throws Exception {
        ArrayList<android.view.View> found = new ArrayList<>(); runOnMainSync(() -> { screen.getWindow().getDecorView().findViewsWithText(found, description, android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION); if (!found.isEmpty()) found.get(0).performClick(); }); is(!found.isEmpty(), "no button described " + description);
    }
    /** المعاينة كبيرة والأزرار صغيرة لكن قابلة للضغط، وفيديو المطور يتكرر بلا صوت ويتحرر بعد الخروج. */
    private void layoutAndAbout() {
        try {
            runOnMainSync(() -> screen.loadVideo(Uri.parse(uri("port.mp4")), "قص")); Thread.sleep(3000); shot("portrait"); int tall = screen.getResources().getDisplayMetrics().heightPixels; float density = screen.getResources().getDisplayMetrics().density;
            is(screen.previewHeight() > tall * .45, "portrait preview " + screen.previewHeight() + " of " + tall); android.widget.Button play = button("تشغيل"); is(play != null && play.getHeight() >= 40 * density && play.getHeight() <= 52 * density, "button height " + (play == null ? 0 : play.getHeight() / density));
            runOnMainSync(() -> screen.showSettings()); Thread.sleep(2500); android.media.MediaPlayer[] p = {screen.aboutPlayer}; is(p[0] != null && p[0].isPlaying() && p[0].isLooping(), "about video not playing"); shot("settings");
            int first = p[0].getCurrentPosition(); Thread.sleep(9000); is(p[0].isPlaying(), "about video stopped"); line("   about video at " + first + " ms, then " + p[0].getCurrentPosition() + " ms after 9s");
            is(p[0].getCurrentPosition() < first + 8000, "did not loop"); for (android.media.MediaPlayer.TrackInfo t : p[0].getTrackInfo()) is(t.getTrackType() != android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO, "has sound");
            runOnMainSync(() -> screen.showHome()); Thread.sleep(600); shot("home"); is(screen.aboutPlayer == null, "about player leaked"); passed++; line("PASS layout and about video");
        } catch (Throwable e) { failed++; line("FAIL layout and about video: " + e); }
    }
    /** المدة، وأول لقطة وآخر لقطة، وبداية الصوت: كلها من المكان المطلوب. */
    private void exact(File f, long from, long to) throws Exception {
        VideoInfo i = info(f); line("   asked " + (to - from) + " ms, got " + i.durationMs); near("duration", i.durationMs, to - from, 120);
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try { r.setDataSource(f.getPath()); for (long at : new long[]{100, to - from - 300}) { Bitmap b = r.getFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST); double expected = ((from + at) / 1000) * 10 * 255 / 219d; near("brightness at " + at, Color.green(b.getPixel(b.getWidth() / 2, b.getHeight() / 2)), expected, 9); } } finally { r.release(); }
        if (from < 12000 && to > 12500) near("sound start", soundStart(f), 12000 - from, 150);
    }
    private double soundStart(File f) throws Exception {
        File wav = new File(app.getCacheDir(), "sound.wav"); new FfmpegTranscoder(app, new java.util.concurrent.atomic.AtomicBoolean()).convertAudio(Uri.fromFile(f), wav, "WAV", 0, 44100, 0, 0, 1f, null, null, null, p -> {});
        double[] l = loudness(wav); wav.delete(); for (int i = 0; i < l.length; i++) if (l[i] > .1) return i * 100; return -1;
    }

    /** نفس حالة المستخدم: 5 ثوانٍ من وسط فيديو مدته 20، بالعدّادات والأزرار. */
    private void trimPage() {
        try {
            runOnMainSync(() -> screen.loadVideo(Uri.parse(uri("gop.mp4")), "قص")); Thread.sleep(3000); VideoTrimBar[] bar = new VideoTrimBar[1]; runOnMainSync(() -> find(screen.getWindow().getDecorView(), bar, new android.widget.Button[2])); is(bar[0] != null, "no trim bar");
            tap("خطوة 5"); tapDescribed("البداية زائد"); tapDescribed("البداية زائد"); tapDescribed("النهاية ناقص"); near("start", bar[0].getStart() * 20000, 10000, 15); near("end", bar[0].getEnd() * 20000, 15000, 15);
            float density = screen.getResources().getDisplayMetrics().density, side = 24 * density, width = bar[0].getWidth() - 2 * side, x = side + .5f * width - 10 * density;
            runOnMainSync(() -> { touch(bar[0], android.view.MotionEvent.ACTION_DOWN, side + .2f * width); touch(bar[0], android.view.MotionEvent.ACTION_UP, side + .2f * width); }); near("start after a tap elsewhere", bar[0].getStart() * 20000, 10000, 15);
            runOnMainSync(() -> { touch(bar[0], android.view.MotionEvent.ACTION_DOWN, x); touch(bar[0], android.view.MotionEvent.ACTION_MOVE, x - .1f * width); touch(bar[0], android.view.MotionEvent.ACTION_UP, x - .1f * width); }); near("start after drag", bar[0].getStart() * 20000, 8000, 60);
            runOnMainSync(() -> bar[0].setRange(.5f, .75f)); Thread.sleep(1500); shot("trim_new"); tap("تشغيل"); Thread.sleep(1500); is(screen.editorPosition() > 10200 && screen.editorPosition() < 14000, "preview plays at " + screen.editorPosition()); tap("إيقاف");
            tapAndWait("بدء القص"); File[] files = Storage.outputDir(app).listFiles((dir, name) -> name.startsWith("gop_VideoX_")); is(files != null && files.length == 1, "no output"); exact(files[0], 10000, 15000); Thread.sleep(500); shot("trim_result"); files[0].delete(); passed++; line("PASS trim page cuts exactly 5 seconds");
        } catch (Throwable e) { failed++; line("FAIL trim page: " + e); shotQuietly("trim_fail"); }
    }
    /** ثانية واحدة من آخر الفيديو: البداية تُعيَّن بعد نهاية التحديد الحالي، وبلا سؤال عن طريقة القص. */
    private void trimLastSecond() {
        try {
            runOnMainSync(() -> screen.loadVideo(Uri.parse(uri("gop.mp4")), "قص")); Thread.sleep(3000); VideoTrimBar[] bar = new VideoTrimBar[1]; runOnMainSync(() -> find(screen.getWindow().getDecorView(), bar, new android.widget.Button[2])); is(bar[0] != null, "no trim bar");
            ArrayList<android.view.View> old = new ArrayList<>(); runOnMainSync(() -> screen.getWindow().getDecorView().findViewsWithText(old, "طريقة القص", android.view.View.FIND_VIEWS_WITH_TEXT)); is(old.isEmpty(), "trim method is still asked");
            runOnMainSync(() -> { bar[0].setRange(0f, .25f); screen.seekEditor(19000); }); Thread.sleep(1500); tap("تعيين الحالية كبداية"); Thread.sleep(400); near("start", bar[0].getStart() * 20000, 19000, 60); near("end", bar[0].getEnd() * 20000, 20000, 1);
            runOnMainSync(() -> bar[0].setRange(.95f, 1f)); tapAndWait("بدء القص"); File[] files = Storage.outputDir(app).listFiles((dir, name) -> name.startsWith("gop_VideoX_")); is(files != null && files.length == 1, "no output"); exact(files[0], 19000, 20000); files[0].delete(); passed++; line("PASS last second of the video from the trim page");
        } catch (Throwable e) { failed++; line("FAIL last second: " + e); }
    }
    /** قص وضغط وتحويل بضغطة واحدة: ثانيتان من فيديو 6 ثوانٍ، ضغط عالٍ، بصيغة MKV ثم WebM. */
    private void trimCompressConvert() {
        int[] formats = {2, 5}; String[] ends = {".mkv", ".webm"};
        for (int k = 0; k < 2; k++) try {
            int pick = formats[k]; String end = ends[k]; runOnMainSync(() -> screen.loadVideo(Uri.parse(uri("land.mp4")), "قص")); Thread.sleep(3000); VideoTrimBar[] bar = new VideoTrimBar[1]; runOnMainSync(() -> find(screen.getWindow().getDecorView(), bar, new android.widget.Button[2])); is(bar[0] != null, "no trim bar");
            android.widget.Spinner level = spinner("الضغط مع القص"), format = spinner("الصيغة مع القص"); is(level != null && format != null, "no options"); is(level.getSelectedItemPosition() == 0 && format.getSelectedItemPosition() == 0, "plain cut is not the default");
            runOnMainSync(() -> { bar[0].setRange(1 / 3f, 2 / 3f); level.setSelection(1); format.setSelection(pick); }); Thread.sleep(900);
            if (k == 0) { runOnMainSync(() -> format.requestRectangleOnScreen(new android.graphics.Rect(0, 0, format.getWidth(), format.getHeight() * 5), true)); Thread.sleep(600); shot("trim_options"); }
            tapAndWait("بدء القص"); File[] files = Storage.outputDir(app).listFiles((dir, name) -> name.startsWith("land_VideoX_") && name.endsWith(end)); is(files != null && files.length == 1, "no " + end + " output: " + ProcessingService.lastError);
            media(files[0], 2000, true, true); long part = input("land.mp4").length() / 3; line("   part " + part + " became " + files[0].length()); is(files[0].length() < part * .45, "not compressed"); files[0].delete(); passed++; line("PASS trim, compress and convert to " + end);
        } catch (Throwable e) { failed++; line("FAIL trim, compress and convert: " + e); }
    }
    /** فولدر بداخله فولدرات من منتقي أندرويد الحقيقي: تسمية، وكل صورة بمكانها، وحفظ بفولدر يختاره المستخدم. */
    private void photoFolder() {
        try {
            File photo = photo(); String from = photo.getPath(), dir = "/sdcard/Pictures/VideoxTest"; shell("rm -rf " + dir); shell("mkdir -p " + dir + "/inner/deep");
            for (String name : new String[]{"p10.jpg", "p2.jpg", "p1.jpg", "inner/d.jpg", "inner/deep/e.jpg"}) shell("cp " + from + " " + dir + "/" + name);
            shell("cp " + input("silent.mp4").getPath() + " " + dir + "/clip.mp4"); Thread.sleep(1000);
            openFolder(); shot("folder_page"); is(button("ابدأ ضغط الصور") != null, "folder page did not open"); is(seen("الفولدر: VideoxTest"), "folder name"); is(seen("عدد الصور: 5"), "five photos with inner folders");
            android.widget.Button inner = button("مع الفولدرات"); runOnMainSync(() -> ((android.widget.CheckBox) inner).setChecked(false)); is(seen("عدد الصور: 3"), "three without them"); runOnMainSync(() -> ((android.widget.CheckBox) inner).setChecked(true));
            ArrayList<android.view.View> field = new ArrayList<>(); runOnMainSync(() -> { screen.getWindow().getDecorView().findViewsWithText(field, "اسم الصور", android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION); ((android.widget.EditText) field.get(0)).setText("رحلة: البصرة/"); });
            tapAndWait("ابدأ ضغط الصور"); is(ProcessingService.lastError == null, "error " + ProcessingService.lastError); Thread.sleep(600); shot("folder_result"); is(seen("جاهز: 5"), "five results"); is(seen("inner/deep/رحلة البصرة_005.jpg"), "name and place on the card");
            File[] files = Storage.outputDir(app).listFiles((d, name) -> name.contains("_VideoX_") && name.endsWith(".jpg")); is(files != null && files.length == 5, "files " + (files == null ? 0 : files.length)); for (File f : files) is(f.length() > 1000 && f.length() < photo.length(), "photo not smaller");
            tap("حفظ الكل"); Thread.sleep(800); shot("folder_save"); press("أختار الفولدر بنفسي"); Thread.sleep(3500); press("Use this folder"); Thread.sleep(1200); press("Allow");
            long limit = System.currentTimeMillis() + 30_000; while (button("حُفظت كلها") == null) { is(System.currentTimeMillis() < limit, "save all did not finish"); Thread.sleep(300); }
            java.util.TreeSet<String> saved = new java.util.TreeSet<>(Arrays.asList(read("find /sdcard/Pictures -name *_00*.jpg").trim().split("\n"))), want = new java.util.TreeSet<>(); String top = "/sdcard/Pictures/VideoxTest - مضغوط/";
            for (String name : new String[]{"رحلة البصرة_001", "رحلة البصرة_002", "رحلة البصرة_003", "inner/رحلة البصرة_004", "inner/deep/رحلة البصرة_005"}) want.add(top + name + ".jpg"); is(saved.equals(want), "saved as " + saved);
            is(read("find " + dir + " -type f").trim().split("\n").length == 6, "originals changed"); passed++; line("PASS photo folder keeps its folders, names, and chosen place");

            runOnMainSync(() -> screen.saveAll(Arrays.asList(files), "VideoxTest", null, null)); Thread.sleep(3000); int found = 0;
            try (android.database.Cursor c = app.getContentResolver().query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{"relative_path", "_display_name"}, null, null, null)) { while (c.moveToNext()) { String at = c.getString(0) + c.getString(1); for (String name : want) if (at.equals("Pictures/VideoX Compressor/VideoxTest/" + name.substring(top.length()))) found++; } } is(found == 5, "gallery has " + found);
            for (File f : files) f.delete(); passed++; line("PASS photo folder saved to the gallery with its folders");

            openFolder(); tapAndWait("ابدأ ضغط الصور"); Thread.sleep(600); is(seen("inner/deep/e.jpg") && seen("p10.jpg"), "original names kept");
            for (File f : Storage.outputDir(app).listFiles((d, name) -> name.contains("_VideoX_") && name.endsWith(".jpg"))) f.delete(); shell("rm -rf " + dir); passed++; line("PASS photo folder keeps original names");
        } catch (Throwable e) { failed++; line("FAIL photo folder: " + e); shotQuietly("folder_fail"); }
    }
    private void openFolder() throws Exception {
        runOnMainSync(() -> screen.pickFolder(android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Pictures/VideoxTest"))); Thread.sleep(4000);
        press("Use this folder"); Thread.sleep(1500); press("Allow"); Thread.sleep(3500);
    }
    private String read(String command) throws Exception {
        try (android.os.ParcelFileDescriptor p = getUiAutomation().executeShellCommand(command); InputStream in = new java.io.FileInputStream(p.getFileDescriptor())) { java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(); byte[] b = new byte[4096]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); return out.toString("UTF-8"); }
    }
    private boolean seen(String text) { ArrayList<android.view.View> found = new ArrayList<>(); runOnMainSync(() -> screen.getWindow().getDecorView().findViewsWithText(found, text, android.view.View.FIND_VIEWS_WITH_TEXT)); return !found.isEmpty(); }
    /** يضغط زراً في نافذة تطبيق آخر، مثل منتقي الملفات. */
    private void press(String text) throws Exception {
        long limit = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < limit) {
            android.view.accessibility.AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
            if (root != null) for (android.view.accessibility.AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(text)) if (text.equalsIgnoreCase(String.valueOf(node.getText())) && node.isEnabled()) { android.view.accessibility.AccessibilityNodeInfo at = node; while (at != null && !at.isClickable()) at = at.getParent(); if (at == null) continue; at.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK); return; }
            Thread.sleep(400);
        }
        throw new AssertionError("no button on screen: " + text);
    }
    private android.widget.Spinner spinner(String description) {
        android.widget.Spinner[] found = new android.widget.Spinner[1]; runOnMainSync(() -> spinners(screen.getWindow().getDecorView(), description, found)); return found[0];
    }
    private static void spinners(android.view.View view, String description, android.widget.Spinner[] found) {
        if (view instanceof android.widget.Spinner && description.equals(String.valueOf(view.getContentDescription()))) { found[0] = (android.widget.Spinner) view; return; }
        if (view instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) view).getChildCount(); i++) spinners(((android.view.ViewGroup) view).getChildAt(i), description, found);
    }
    /** كل بطاقات الرئيسية ظاهرة ونصوصها غير مقطوعة، على هاتف عادي وعلى شاشة عريضة. */
    private void homePage() {
        String[] names = {"ضغط الفيديو", "ضغط الصور", "استخراج MP3", "MP3 Cutter", "قص الفيديو", "دمج الفيديوهات", "تقسيم الفيديو", "تحويل إلى GIF", "تحويل الصيغة", "ضغط دفعة", "أدوات تعديل Pro", "الإعدادات"};
        try {
            for (String size : new String[]{"1080x2400 420", "1504x2400 360", "720x1280 320"}) {
                shell("wm size " + size.split(" ")[0]); shell("wm density " + size.split(" ")[1]); Thread.sleep(3500); runOnMainSync(() -> screen.showHome()); Thread.sleep(1200);
                for (String gone : new String[]{"ملفاتي", "فيديوهاتي حسب الحجم"}) { ArrayList<android.view.View> left = new ArrayList<>(); runOnMainSync(() -> screen.getWindow().getDecorView().findViewsWithText(left, gone, android.view.View.FIND_VIEWS_WITH_TEXT)); is(left.isEmpty(), gone + " is still on the home screen"); }
                for (String name : names) {
                    ArrayList<android.view.View> found = new ArrayList<>(); runOnMainSync(() -> screen.getWindow().getDecorView().findViewsWithText(found, name, android.view.View.FIND_VIEWS_WITH_TEXT)); is(!found.isEmpty(), size + ": missing " + name);
                    android.widget.TextView text = (android.widget.TextView) found.get(0); is(text.getLineCount() <= 2 && text.getLayout().getHeight() <= text.getHeight() && text.getWidth() > 0, size + ": clipped " + name);
                }
                shot("home_" + size.split("x")[0]);
            }
            runOnMainSync(() -> screen.showSettings()); Thread.sleep(800); android.widget.Button entry = button("ملفاتي"); is(entry != null, "no files button in settings"); runOnMainSync(() -> entry.requestRectangleOnScreen(new android.graphics.Rect(0, 0, entry.getWidth(), entry.getHeight() * 3), true)); Thread.sleep(500); shot("settings"); tap("ملفاتي"); Thread.sleep(600); ArrayList<android.view.View> page = new ArrayList<>(); runOnMainSync(() -> screen.getWindow().getDecorView().findViewsWithText(page, "ملفات", android.view.View.FIND_VIEWS_WITH_TEXT)); is(!page.isEmpty() && button("تحقق من وجود تحديث") == null, "files do not open from settings");
            passed++; line("PASS home screen on three screen sizes");
        } catch (Throwable e) { failed++; line("FAIL home screen: " + e); }
        try { shell("wm size reset"); shell("wm density reset"); Thread.sleep(2500); } catch (Exception ignored) {}
    }
    private void shell(String command) throws Exception { try (android.os.ParcelFileDescriptor p = getUiAutomation().executeShellCommand(command); InputStream in = new java.io.FileInputStream(p.getFileDescriptor())) { while (in.read() >= 0) { /* حتى ينتهي الأمر */ } } }
    private void shotQuietly(String name) { try { shot(name); } catch (Exception ignored) {} }
    private static void touch(android.view.View v, int action, float x) { long now = android.os.SystemClock.uptimeMillis(); android.view.MotionEvent e = android.view.MotionEvent.obtain(now, now, action, x, 60, 0); v.dispatchTouchEvent(e); e.recycle(); }
    private static void findWave(android.view.View view, WaveformView[] out) { if (view instanceof WaveformView) out[0] = (WaveformView) view; if (view instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) view).getChildCount(); i++) findWave(((android.view.ViewGroup) view).getChildAt(i), out); }

    /** song.mp3 صامتة بين 10 و20 ثانية، فيُعرف من الناتج هل القص وقع في مكانه. */
    private void cutter() throws Exception {
        job("cutter keeps selection exactly", cut("WAV", 8000, 12000, false, 0, 0), ".wav", f -> { double[] l = loudness(f); near("seconds", l.length / 10d, 4, .1); is(l[17] > .05 && l[23] < .005 && l[38] < .005, "silence starts at the wrong place"); });
        job("cutter removes the middle", cut("WAV", 10000, 20000, true, 0, 0), ".wav", f -> { double[] l = loudness(f); near("seconds", l.length / 10d, 20, .1); int quiet = 0; for (double v : l) if (v < .005) quiet++; is(quiet <= 1, quiet + " silent parts left"); });
        job("cutter remove at the start", cut("MP3", 0, 20000, true, 0, 0), ".mp3", f -> media(f, 10000, null, true));
        job("cutter fades", cut("WAV", 0, 8000, false, 2000, 2000), ".wav", f -> { double[] l = loudness(f); is(l[0] < l[25] * .25 && l[l.length - 1] < l[25] * .25, "fade " + l[0] + " " + l[25] + " " + l[l.length - 1]); });
        job("cutter removes middle with fades, M4A", cut("M4A", 10000, 20000, true, 1000, 1000).putExtra("cover", "embedded").putExtra("gain", 1.5f), ".m4a", f -> { media(f, 20000, null, true); MediaMetadataRetriever r = new MediaMetadataRetriever(); try { r.setDataSource(f.getPath()); is(r.getEmbeddedPicture() != null, "cover lost"); } finally { r.release(); } });
        job("cutter from video", new Intent().putExtra("jobKind", "audio").putExtra("input", uri("land.mp4")).putExtra("audioFormats", new String[]{"MP3"}).putExtra("total", 6000L).putExtra("start", 1000L).putExtra("end", 4000L).putExtra("cover", "embedded"), ".mp3", f -> media(f, 3000, null, true));
        try {
            is(FrameMath.parseClock("1:23.5") == 83500 && FrameMath.parseClock("٨٣٫٥") == 83500 && FrameMath.parseClock("1:02:03") == 3723000 && FrameMath.parseClock("1:75") == -1 && FrameMath.parseClock("abc") == -1 && FrameMath.parseClock("") == -1, "parseClock");
            is(FrameMath.clock(83500).equals("01:23.5") && FrameMath.clock(3723000).equals("1:02:03.0"), "clock " + FrameMath.clock(83500)); is(FrameMath.fade(500, 10000, 1000, 1000) == .5f && FrameMath.fade(5000, 10000, 1000, 1000) == 1f, "fade"); passed++; line("PASS cutter time math");
        } catch (Throwable e) { failed++; line("FAIL cutter time math: " + e.getMessage()); }
    }
    private Intent cut(String format, long start, long end, boolean remove, long in, long out) { return new Intent().putExtra("jobKind", "audio").putExtra("input", uri("song.mp3")).putExtra("audioFormats", new String[]{format}).putExtra("total", 30000L).putExtra("start", start).putExtra("end", end).putExtra("remove", remove).putExtra("fadeIn", in).putExtra("fadeOut", out); }
    /** أعلى مستوى لكل عُشر ثانية من ملف WAV ستيريو. */
    private static double[] loudness(File f) throws Exception {
        byte[] b = java.nio.file.Files.readAllBytes(f.toPath()); int data = 12; while (!new String(b, data, 4, "US-ASCII").equals("data")) data += 8 + java.nio.ByteBuffer.wrap(b, data + 4, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt();
        int rate = java.nio.ByteBuffer.wrap(b, 24, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(), step = rate / 10 * 4, from = data + 8; double[] result = new double[Math.max(1, Math.round((b.length - from) / (float) step))];
        for (int i = from; i + 1 < b.length; i += 4) { int k = Math.min(result.length - 1, (i - from) / step); result[k] = Math.max(result[k], Math.abs((short) (b[i] & 255 | b[i + 1] << 8)) / 32768d); } return result;
    }

    private void newTools() throws Exception {
        job("instant trim", new Intent().putExtra("jobKind", "trim").putExtra("input", uri("land.mp4")).putExtra("start", 0L).putExtra("end", 3000L), ".mp4", f -> { VideoInfo i = info(f); line("   instant trim gave " + i.durationMs + " ms for 3000"); near("duration", i.durationMs, 3000, 120); java.util.List<Integer> copied = sampleSizes(f); is(copied.size() > 80 && sampleSizes(input("land.mp4")).containsAll(copied), "video was re-encoded"); });
        long[][] ranges = {{10000, 15000}, {3000, 8000}, {15000, 20000}, {7300, 8800}, {0, 1000}, {9500, 10500}, {19000, 20000}, {19500, 20000}};
        for (long[] range : ranges) job("exact trim " + range[0] + "-" + range[1], new Intent().putExtra("jobKind", "trim").putExtra("input", uri("gop.mp4")).putExtra("start", range[0]).putExtra("end", range[1]), ".mp4", f -> exact(f, range[0], range[1]));
        for (String format : new String[]{"MP3", "M4A"}) job("cut " + format + " from the same video", new Intent().putExtra("jobKind", "audio").putExtra("input", uri("gop.mp4")).putExtra("audioFormats", new String[]{format}).putExtra("total", 20000L).putExtra("start", 10000L).putExtra("end", 15000L), "." + format.toLowerCase(), f -> { near("duration", info(f).durationMs, 5000, 80); near("sound start", soundStart(f), 2000, 120); });
        for (String format : new String[]{"FFMPEG_MKV", "FFMPEG_MOV", "FFMPEG_AVI", "WEBM_VP8", "3GP_AVC"}) job("one second in the middle as " + format, video("gop.mp4", format).putExtra("start", 14000L).putExtra("end", 15000L), format.startsWith("FFMPEG") ? "." + format.substring(7).toLowerCase() : format.startsWith("3GP") ? ".3gp" : ".webm", f -> {
            if (!f.getName().endsWith(".avi")) { exact(f, 14000, 15000); return; }
            // قارئ أندرويد لا يفتح AVI، فننقل محتواه كما هو إلى MP4 ونفحصه.
            File readable = new File(app.getCacheDir(), "avi_check.mp4"); com.arthenica.ffmpegkit.FFmpegSession s = com.arthenica.ffmpegkit.FFmpegKit.executeWithArguments(new String[]{"-y", "-i", f.getPath(), "-c", "copy", readable.getPath()});
            is(com.arthenica.ffmpegkit.ReturnCode.isSuccess(s.getReturnCode()), "AVI cannot be read"); try { media(readable, 1000, true, true); exact(readable, 14000, 15000); } finally { readable.delete(); }
        });
        job("GIF", new Intent().putExtra("jobKind", "gif").putExtra("input", uri("port.mp4")).putExtra("end", 2000L).putExtra("width", 320).putExtra("fps", 10), ".gif", f -> { android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options(); Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getPath(), o); is("image/gif".equals(o.outMimeType) && b.getWidth() == 320 && b.getHeight() > 500, "gif " + o.outMimeType + " " + b.getWidth() + "x" + b.getHeight()); });
        for (String format : new String[]{"MP3", "M4A"}) job("tags and cover " + format, audio("land.mp4", format).putExtra("title", "أغنية تجربة").putExtra("artist", "Artist One").putExtra("cover", "frame"), "." + format.toLowerCase(), f -> {
            media(f, 6000, null, true); MediaMetadataRetriever r = new MediaMetadataRetriever(); try { r.setDataSource(f.getPath()); is("أغنية تجربة".equals(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)), "title " + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)); is("Artist One".equals(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)), "artist"); is(r.getEmbeddedPicture() != null, "no cover"); } finally { r.release(); } });
        many("five formats at once", new Intent().putExtra("jobKind", "audio").putExtra("input", uri("land.mp4")).putExtra("end", 6000L).putExtra("audioFormats", new String[]{"MP3", "M4A", "WAV", "AAC", "OGG"}), new String[]{".mp3", ".m4a", ".wav", ".aac", ".ogg"}, 5);
        many("split into 2s parts", new Intent().putExtra("jobKind", "split").putExtra("input", uri("land.mp4")).putExtra("partMs", 2000L).putExtra("base", "selftest_multi"), null, 3);
        try {
            File source = photo(); long original = source.length();
            for (FrameMath.Level level : FrameMath.Level.values()) for (boolean webp : new boolean[]{false, true}) {
                File f = ImageCompressor.compress(app, Uri.parse(uri("photo.jpg")), Storage.outputDir(app), level, webp); Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getPath()); int top = b.getPixel(b.getWidth() / 2, b.getHeight() / 5);
                is(b.getHeight() > b.getWidth() && Color.red(top) > 150 && Color.blue(top) < 110, "photo orientation"); is(f.length() < original, "photo grew"); is(new android.media.ExifInterface(f.getPath()).getAttribute(android.media.ExifInterface.TAG_MODEL) == null, "camera data kept");
                line("   photo " + level + (webp ? " WebP " : " JPG ") + original / 1024 + " KB -> " + f.length() / 1024 + " KB, " + b.getWidth() + "x" + b.getHeight()); f.delete();
            }
            passed++; line("PASS photo compression");
        } catch (Throwable e) { failed++; line("FAIL photo compression: " + e); }
        many("photo job", new Intent().putExtra("jobKind", "images").putExtra("inputs", new String[]{uri("photo.jpg")}).putExtra("level", "MEDIUM"), null, 1);
        try {
            is(FrameMath.newer("v5.10", "5.9.1") && FrameMath.newer("v6", "5.4-debug") && !FrameMath.newer("v5.4", "5.4-debug") && !FrameMath.newer("v5.3.1", "5.4"), "version compare");
            is(FrameMath.parts(60_000, 30_000) == 2 && FrameMath.parts(60_300, 30_000) == 2 && FrameMath.parts(61_000, 30_000) == 3 && FrameMath.parts(9_000, 30_000) == 1, "parts"); passed++; line("PASS version and split math");
        } catch (Throwable e) { failed++; line("FAIL " + e.getMessage()); }
    }
    /** مهام تنتج عدة ملفات. */
    private void many(String name, Intent intent, String[] extensions, int expected) {
        java.util.Set<String> before = new java.util.HashSet<>(java.util.Arrays.asList(Storage.outputDir(app).list()));
        if (extensions != null) { String[] outputs = new String[extensions.length]; for (int i = 0; i < outputs.length; i++) outputs[i] = new File(Storage.outputDir(app), "selftest_multi" + extensions[i]).getPath(); intent.putExtra("outputs", outputs); }
        try { run(intent); } catch (Throwable e) { line("   " + e); }
        int count = 0; boolean ok = true; for (File f : Storage.outputDir(app).listFiles()) if (!before.contains(f.getName()) && !f.getName().startsWith(".")) { count++; ok &= f.length() > 1000; try { if (name.startsWith("split")) media(f, 2000, true, true); } catch (Exception e) { ok = false; line("   " + e.getMessage()); } f.delete(); }
        ok &= count == expected; if (ok) passed++; else failed++; line((ok ? "PASS " : "FAIL ") + name + ": " + count + " files");
    }
    private static void find(android.view.View view, VideoTrimBar[] bar, android.widget.Button[] go) {
        if (view instanceof VideoTrimBar) bar[0] = (VideoTrimBar) view;
        if (view instanceof android.widget.Button) { String text = ((android.widget.Button) view).getText().toString(); if (text.contains("استخرج الصوت")) go[0] = (android.widget.Button) view; if (text.contains("استماع")) go[1] = (android.widget.Button) view; }
        if (view instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) view).getChildCount(); i++) find(((android.view.ViewGroup) view).getChildAt(i), bar, go);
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
        shaders();
        legacy();
        newTools();
        cutter();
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

    /** المحاكي لا يفك 10-bit، لذلك تُفحص معادلات كرت الشاشة وحدها: أبيض HDR المرجعي يجب أن يطلع أبيض فاتحاً محايداً. */
    private void shaders() {
        int[][] cases = {{CodecSurface.HLG_TO_SDR, 750}, {CodecSurface.PQ_TO_SDR, 581}};
        android.opengl.EGLDisplay d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); int[] v = new int[2]; EGL14.eglInitialize(d, v, 0, v, 1);
        android.opengl.EGLConfig[] c = new android.opengl.EGLConfig[1];
        EGL14.eglChooseConfig(d, new int[]{EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE}, 0, c, 0, 1, v, 0);
        android.opengl.EGLContext x = EGL14.eglCreateContext(d, c[0], EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
        android.opengl.EGLSurface s = EGL14.eglCreatePbufferSurface(d, c[0], new int[]{EGL14.EGL_WIDTH, 4, EGL14.EGL_HEIGHT, 4, EGL14.EGL_NONE}, 0); EGL14.eglMakeCurrent(d, s, s, x);
        String extensions = GLES20.glGetString(GLES20.GL_EXTENSIONS); boolean yuv = extensions.contains("GL_EXT_YUV_target"); line("GL_EXT_YUV_target: " + yuv);
        try {
            for (int mode : new int[]{CodecSurface.HLG_TO_SDR, CodecSurface.PQ_TO_SDR, CodecSurface.KEEP_HDR}) { program(HdrShaders.fragment(mode, false)); if (yuv) program(HdrShaders.fragment(mode, true)); }
            for (int[] test : cases) {
                String source = HdrShaders.fragment(test[0], false).replace("return clamp(texture(sTexture,vTex).rgb,0.0,1.0);", "return vec3(" + test[1] / 1000f + ");");
                int p = program(source); GLES20.glUseProgram(p); GLES20.glViewport(0, 0, 4, 4);
                java.nio.FloatBuffer quad = java.nio.ByteBuffer.allocateDirect(32).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer(); quad.put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}).position(0);
                int position = GLES20.glGetAttribLocation(p, "aPosition"); GLES20.glEnableVertexAttribArray(position); GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, quad); GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
                java.nio.ByteBuffer pixel = java.nio.ByteBuffer.allocateDirect(64); GLES20.glReadPixels(0, 0, 4, 4, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixel);
                int r = pixel.get(0) & 255, g = pixel.get(1) & 255, b = pixel.get(2) & 255; line("   shader mode " + test[0] + " white=" + r + "," + g + "," + b);
                is(r > 205 && r < 250 && Math.abs(r - g) < 6 && Math.abs(r - b) < 6, "HDR white is " + r + "," + g + "," + b);
            }
            passed++; line("PASS HDR shaders");
        } catch (Throwable e) { failed++; line("FAIL HDR shaders: " + e.getMessage()); }
        EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); EGL14.eglDestroySurface(d, s); EGL14.eglDestroyContext(d, x);
    }
    private int program(String fragment) throws Exception {
        int p = GLES20.glCreateProgram(); int[] ok = new int[1];
        for (int type : new int[]{GLES20.GL_VERTEX_SHADER, GLES20.GL_FRAGMENT_SHADER}) {
            int shader = GLES20.glCreateShader(type); GLES20.glShaderSource(shader, type == GLES20.GL_VERTEX_SHADER ? HdrShaders.VERTEX : fragment); GLES20.glCompileShader(shader);
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0); is(ok[0] != 0, "compile: " + GLES20.glGetShaderInfoLog(shader)); GLES20.glAttachShader(p, shader);
        }
        GLES20.glLinkProgram(p); GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0); is(ok[0] != 0, "link: " + GLES20.glGetProgramInfoLog(p)); return p;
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
    private Intent audio(String input, String format) throws Exception { return new Intent().putExtra("jobKind", "audio").putExtra("input", uri(input)).putExtra("audioFormats", new String[]{format}).putExtra("end", info(input(input)).durationMs); }
    private Intent studio() { return new Intent().putExtra("jobKind", "studio").putExtra("input", uri("port.mp4")).putExtra("end", 3000L); }

    private void job(String name, Intent intent, String extension, Check check) {
        File output = new File(Storage.outputDir(app), "selftest_out" + extension); output.delete(); long began = System.currentTimeMillis();
        try { run(intent.putExtra("output", output.getPath()).putExtra("outputs", new String[]{output.getPath()})); is(output.isFile() && output.length() > 0, "no output, see logcat"); check.run(output); passed++; line("PASS " + name + " (" + (System.currentTimeMillis() - began) / 1000 + "s)"); }
        catch (Throwable e) { failed++; line("FAIL " + name + ": " + e.getMessage()); }
        output.delete();
    }
    private void fails(String name, Intent intent, String extension) {
        File output = new File(Storage.outputDir(app), "selftest_out" + extension); output.delete();
        try { run(intent.putExtra("output", output.getPath()).putExtra("outputs", new String[]{output.getPath()})); is(!output.exists(), "file should not exist"); passed++; line("PASS " + name + " reports an error"); }
        catch (Throwable e) { failed++; line("FAIL " + name + ": " + e.getMessage()); }
    }
    private void run(Intent intent) throws Exception {
        ProcessingService.running = false; long before = ProcessingService.startedAt;
        app.startForegroundService(intent.setClass(app, ProcessingService.class).setAction(ProcessingService.ACTION_START));
        long limit = System.currentTimeMillis() + 240_000;
        while (ProcessingService.startedAt == before || ProcessingService.running) { if (System.currentTimeMillis() > limit) throw new Exception("timeout at " + ProcessingService.currentProgress + "%"); Thread.sleep(50); }
        Thread.sleep(400);
    }

    private void media(File f, long durationMs, Boolean video, Boolean audio) throws Exception {
        MediaExtractor e = new MediaExtractor(); boolean hasVideo = false, hasAudio = false; long longest = 0;
        try { e.setDataSource(f.getPath()); for (int i = 0; i < e.getTrackCount(); i++) { MediaFormat m = e.getTrackFormat(i); String mime = m.getString(MediaFormat.KEY_MIME); hasVideo |= mime.startsWith("video/"); hasAudio |= mime.startsWith("audio/"); if (m.containsKey(MediaFormat.KEY_DURATION)) longest = Math.max(longest, m.getLong(MediaFormat.KEY_DURATION) / 1000); } }
        finally { e.release(); }
        if (video != null) is(hasVideo == video, "video track=" + hasVideo); if (audio != null) is(hasAudio == audio, "audio track=" + hasAudio);
        if (durationMs > 0) near("duration", longest, durationMs, 250);
    }
    /** أحجام الفريمات بصمة كافية: إعادة الضغط تغيّرها كلها. */
    private java.util.List<Integer> sampleSizes(File f) throws Exception {
        MediaExtractor e = new MediaExtractor(); java.util.List<Integer> sizes = new ArrayList<>(); java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(4 << 20);
        try { e.setDataSource(f.getPath()); for (int i = 0; i < e.getTrackCount(); i++) if (e.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("video/")) e.selectTrack(i); while (e.getSampleTrackIndex() >= 0) { sizes.add(e.readSampleData(buffer, 0)); if (!e.advance()) break; } }
        finally { e.release(); }
        return sizes;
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
