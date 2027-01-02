package com.mohannadsatlink.videox;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** الشاشات المضافة في 5.4: ملفاتي، الصور، التقسيم، GIF، والمقارنة. */
final class Screens {
    private static final int SOFT = Color.rgb(151, 170, 205), GREEN = Color.rgb(94, 205, 137);
    private static final int SHOWN = 60;
    /** آخر فولدر ضُغطت صوره، حتى تُحفظ النتائج بفولدر بنفس الاسم. */
    private static String folderName = "";
    private final MainActivity a;
    Screens(MainActivity activity) { a = activity; }

    // ---------- ملفاتي

    void files() {
        a.homeScreen = false; File[] found = Storage.outputDir(a).listFiles((dir, name) -> !name.startsWith(".") && new File(dir, name).isFile()); File[] files = found == null ? new File[0] : found;
        Arrays.sort(files, (x, y) -> Long.compare(y.lastModified(), x.lastModified())); long total = 0; for (File f : files) total += f.length();
        LinearLayout p = a.page(); p.addView(a.titleBar("ملفاتي", a::showSettings));
        TextView summary = a.label(files.length == 0 ? "لا توجد ملفات بعد" : files.length + " ملف داخل التطبيق، بحجم " + VideoInfo.ltr(VideoInfo.bytes(total)) + ". احفظ المهم في هاتفك، لأن حذف التطبيق يحذفها.", 14, SOFT, false); p.addView(summary, a.matchTop(10));
        for (int i = 0; i < Math.min(150, files.length); i++) p.addView(fileCard(files[i], this::files), a.matchTop(10));
        if (files.length > 0) {
            Button clear = a.secondary("حذف كل الملفات"); clear.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("حذف " + files.length + " ملف؟").setMessage("تُحذف من داخل التطبيق نهائياً. النسخ التي حفظتها في هاتفك تبقى.").setPositiveButton("حذف الكل", (d, w) -> { for (File f : files) f.delete(); files(); }).setNegativeButton("رجوع", null).show()); p.addView(clear, a.matchTop(20));
        }
        a.setPage(p);
    }

    View fileCard(File file, Runnable deleted) {
        LinearLayout card = a.card(); String mime = Storage.mime(file.getName()), place = MainActivity.placeOf(file); int slash = place.lastIndexOf('/'); boolean titled = ProcessingService.PLACES.containsKey(file.getAbsolutePath());
        // الاسم العربي مع الرقم والامتداد ومسار الفولدر يتلخبط ترتيبه بسطر واحد، فكل جزء بمكانه.
        TextView name = a.label((mime.startsWith("audio/") ? "♫  " : mime.startsWith("image/") ? "▧  " : "▶  ") + (titled ? Storage.withoutExtension(place.substring(slash + 1)) : place), 14, Color.WHITE, true); card.addView(name);
        card.addView(a.label(VideoInfo.ltr(VideoInfo.bytes(file.length())), 13, GREEN, true), a.matchTop(4)); if (slash > 0) card.addView(a.label("الفولدر: " + VideoInfo.ltr(place.substring(0, slash)), 12, SOFT, false), a.matchTop(3)); LinearLayout row = a.row();
        Button open = a.chip("فتح", false), save = a.chip("حفظ", true), share = a.chip("مشاركة", false), delete = a.chip("حذف", false);
        open.setOnClickListener(v -> a.open(file)); save.setOnClickListener(v -> a.save(java.util.Collections.singletonList(file), "", null)); share.setOnClickListener(v -> a.share(file));
        delete.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("حذف الملف؟").setMessage(file.getName()).setPositiveButton("حذف", (d, w) -> { if (file.delete()) { a.toast("تم الحذف"); deleted.run(); } else a.toast("تعذر الحذف"); }).setNegativeButton("رجوع", null).show());
        row.addView(open, a.weight()); row.addView(save, a.weightMargin()); row.addView(share, a.weightMargin()); row.addView(delete, a.weightMargin()); card.addView(row, a.matchTop(8));
        if (mime.startsWith("audio/")) { LinearLayout extra = a.row(); Button cut = a.chip("✂ قص", false), ring = a.chip("نغمة رنين", false); cut.setOnClickListener(v -> a.loadVideo(Uri.fromFile(file), "قص صوت")); ring.setOnClickListener(v -> a.ringtone(file)); extra.addView(cut, a.weight()); extra.addView(ring, a.weightMargin()); card.addView(extra, a.matchTop(8)); }
        return card;
    }

    void results(ArrayList<String> paths, long original) {
        a.finished(); LinearLayout p = a.page(); p.addView(a.titleBar("اكتملت العملية", a::showHome)); List<File> files = new ArrayList<>(); long total = 0;
        for (String path : paths) { File f = new File(path); if (f.isFile()) { files.add(f); total += f.length(); } }
        TextView ok = a.label("✓ جاهز: " + files.size() + (files.size() == 1 ? " ملف" : " ملفات"), 23, Color.rgb(62, 212, 134), true); ok.setGravity(Gravity.CENTER); p.addView(ok, a.matchTop(20));
        if (original > 0) { TextView saved = a.label("قبل " + VideoInfo.ltr(VideoInfo.bytes(original)) + "  •  بعد " + VideoInfo.ltr(VideoInfo.bytes(total)) + "  •  التوفير " + VideoInfo.ltr(a.saving(original, total)), 14, SOFT, false); saved.setGravity(Gravity.CENTER); p.addView(saved, a.matchTop(6)); }
        if (ProcessingService.batchFailed > 0) p.addView(a.label("تعذرت معالجة " + ProcessingService.batchFailed + "، والبقية جاهزة.", 14, Color.rgb(255, 170, 80), true), a.matchTop(8));
        if (files.size() > 1) { Button all = a.action("حفظ الكل في الهاتف", MainActivity.VIOLET); all.setOnClickListener(v -> a.save(files, Storage.mime(files.get(0).getName()).startsWith("image/") && !folderName.isEmpty() ? Storage.cleanName(folderName) : "", all)); p.addView(all, a.matchTop(14)); }
        if (files.size() > SHOWN) p.addView(a.label("نعرض أول " + SHOWN + " ملفاً، وزر الحفظ يحفظها كلها.", 12, SOFT, false), a.matchTop(8));
        for (File f : files.subList(0, Math.min(SHOWN, files.size()))) p.addView(fileCard(f, () -> { paths.remove(f.getAbsolutePath()); if (paths.isEmpty()) a.showHome(); else results(paths, 0); }), a.matchTop(10));
        Button home = a.secondary("العودة للرئيسية"); home.setOnClickListener(v -> a.showHome()); p.addView(home, a.matchTop(18)); a.setPage(p);
    }

    // ---------- الصور

    void images(ArrayList<Uri> inputs) { long size = 0; for (Uri u : inputs) size += Storage.meta(a, u).size; PhotoFolder chosen = new PhotoFolder(); chosen.name = ""; for (Uri u : inputs) chosen.direct.add(new PhotoFolder.Photo(u, "", "")); chosen.directSize = size; images(chosen); }

    void images(PhotoFolder from) {
        a.homeScreen = false; boolean[] inner = {true};
        LinearLayout p = a.page(); p.addView(a.titleBar("ضغط الصور", a::showHome)); if (!from.name.isEmpty()) p.addView(a.label("الفولدر: " + from.name, 16, Color.WHITE, true), a.matchTop(14));
        TextView summary = a.label("", 16, GREEN, true); p.addView(summary, a.matchTop(from.name.isEmpty() ? 14 : 4)); Runnable refresh = () -> summary.setText("عدد الصور: " + (from.direct.size() + (inner[0] ? from.nested.size() : 0)) + "، بحجم " + VideoInfo.ltr(VideoInfo.bytes(from.directSize + (inner[0] ? from.nestedSize : 0)))); refresh.run();
        if (!from.nested.isEmpty() && !from.direct.isEmpty()) { CheckBox box = new CheckBox(a); box.setText("مع الفولدرات التي بداخله (عدد صورها: " + from.nested.size() + ")، وكل صورة تبقى بفولدرها"); box.setChecked(true); box.setTextColor(Color.WHITE); box.setButtonTintList(android.content.res.ColorStateList.valueOf(MainActivity.BLUE)); box.setOnCheckedChangeListener((v, on) -> { inner[0] = on; refresh.run(); }); p.addView(box, a.matchTop(8)); }
        if (from.direct.size() + from.nested.size() >= PhotoFolder.LIMIT) p.addView(a.label("الفولدر كبير جداً، فأخذنا أول " + PhotoFolder.LIMIT + " صورة.", 12, Color.rgb(255, 170, 80), false), a.matchTop(6));
        p.addView(a.section("اختر قوة الضغط"));
        LevelPicker levels = new LevelPicker(a, false); String[] edges = {"حتى 1600 بكسل", "حتى 2560 بكسل", "الأبعاد الأصلية"}; for (FrameMath.Level l : FrameMath.Level.values()) levels.setResult(l, "", edges[l.ordinal()]); p.addView(levels, a.match());
        p.addView(a.section("الصيغة")); Spinner format = a.styledSpinner(new String[]{"JPG — يفتح على كل جهاز", "WebP — أصغر غالباً ويحفظ الشفافية"}); p.addView(format);
        p.addView(a.section("اسم الصور — اختياري")); EditText title = a.textField("مثال: رحلة البصرة"); title.setContentDescription("اسم الصور"); p.addView(title);
        p.addView(a.label("اكتب اسماً فتُسمى كلها به مع رقم: رحلة البصرة_001 ثم 002 وهكذا. إذا تركته فارغاً تبقى أسماؤها الأصلية.", 12, SOFT, false), a.matchTop(6));
        p.addView(a.label("يُحذف موقع التصوير وبيانات الكاميرا من الصور الناتجة. الصور الأصلية لا تتغير.", 12, SOFT, false), a.matchTop(10));
        Button go = a.action("ابدأ ضغط الصور", MainActivity.VIOLET); go.setOnClickListener(v -> {
            ArrayList<PhotoFolder.Photo> inputs = new ArrayList<>(from.direct); if (inner[0]) inputs.addAll(from.nested); long total = from.directSize + (inner[0] ? from.nestedSize : 0); String[] values = new String[inputs.size()], places = new String[inputs.size()]; for (int i = 0; i < values.length; i++) { values[i] = inputs.get(i).uri.toString(); places[i] = inputs.get(i).place; }
            folderName = from.name; if (!ProcessingService.running) { ProcessingService.pendingPlaces = places; ProcessingService.pendingInputs = values; }
            a.startJob(new Intent().putExtra("jobKind", "images").putExtra("name", title.getText().toString()).putExtra("level", levels.level().name()).putExtra("webp", format.getSelectedItemPosition() == 1).putExtra("original", total).putExtra("expected", total / 2), "جاري ضغط الصور…"); });
        p.addView(go, a.matchTop(18)); a.setPage(p);
    }

    // ---------- التقسيم وGIF

    void split() {
        LinearLayout p = a.page(); p.addView(a.titleBar("تقسيم الفيديو", a::showHome)); a.fileInfo(p); p.addView(a.section("طول كل مقطع"));
        int[] seconds = {15, 30, 60, 90, 180, 300}; Spinner length = a.styledSpinner(new String[]{"15 ثانية", "30 ثانية", "60 ثانية", "90 ثانية", "3 دقائق", "5 دقائق"}); length.setSelection(1); p.addView(length);
        TextView count = a.label("", 16, GREEN, true); count.setGravity(Gravity.CENTER); p.addView(count, a.matchTop(14)); length.setOnItemSelectedListener(a.selected(i -> count.setText("عدد المقاطع: " + FrameMath.parts(a.info.durationMs, seconds[i] * 1000L))));
        p.addView(a.label("كل مقطع يبدأ من اللحظة المضبوطة وبدقة الفيديو الأصلية، ومرقّم بالترتيب.", 12, SOFT, false), a.matchTop(8));
        Button go = a.action("ابدأ التقسيم", MainActivity.VIOLET); go.setOnClickListener(v -> { long part = seconds[length.getSelectedItemPosition()] * 1000L; int parts = FrameMath.parts(a.info.durationMs, part);
            if (parts < 2) { a.toast("الفيديو أقصر من طول المقطع"); return; } if (parts > 100) { a.toast("العدد كبير، اختر مقاطع أطول"); return; }
            a.startJob(new Intent().putExtra("jobKind", "split").putExtra("input", a.selectedUri.toString()).putExtra("partMs", part).putExtra("base", a.baseName()).putExtra("expected", a.info.size), "جاري تقسيم الفيديو…"); });
        p.addView(go, a.matchTop(18)); a.setPage(p);
    }

    void gif() {
        LinearLayout p = a.page(); p.addView(a.titleBar("تحويل إلى GIF", a::showHome)); MainActivity.TrimPanel trim = a.new TrimPanel(p, "▶ تشغيل"); if (a.info.durationMs > 5000) trim.bar.setEnd(5000f / a.info.durationMs);
        p.addView(a.section("الحجم والحركة")); int[] widths = {320, 480, 640}, rates = {10, 15, 20}; Spinner width = a.styledSpinner(new String[]{"صغير — 320 بكسل", "متوسط — 480 بكسل", "كبير — 640 بكسل"}), rate = a.styledSpinner(new String[]{"10 فريم — حجم أقل", "15 فريم — متوازن", "20 فريم — حركة أنعم"}); width.setSelection(1); p.addView(width); p.addView(rate, a.matchTop(9));
        p.addView(a.label("GIF بلا صوت، وحجمه يكبر بسرعة. الأفضل مقطع أقل من 10 ثوانٍ، والحد 30 ثانية.", 12, SOFT, false), a.matchTop(10));
        Button go = a.action("أنشئ GIF", MainActivity.VIOLET); go.setOnClickListener(v -> { if (trim.length() > 30_500) { a.toast("اختر جزءاً لا يتجاوز 30 ثانية"); return; }
            a.startJob(new Intent().putExtra("jobKind", "gif").putExtra("input", a.selectedUri.toString()).putExtra("output", a.newOutput("_VideoX_", ".gif")).putExtra("start", trim.startMs()).putExtra("end", trim.endMs()).putExtra("width", widths[width.getSelectedItemPosition()]).putExtra("fps", rates[rate.getSelectedItemPosition()]).putExtra("expected", 40L * 1024 * 1024), "جاري إنشاء GIF…"); });
        p.addView(go, a.matchTop(18)); a.setPage(p); trim.open();
    }

    // ---------- المقارنة

    /** offsetMs: موضع بداية الناتج داخل الفيديو الأصلي. */
    void compare(LinearLayout page, Uri original, File result, long offsetMs) {
        CompareView view = new CompareView(a); view.setBackground(a.round(Color.BLACK, 16, Color.TRANSPARENT)); view.setClipToOutline(true); page.addView(view, new LinearLayout.LayoutParams(-1, Math.max(a.dp(280), a.previewHeight())));
        TextView hint = a.label("اسحب الخط لمقارنة نفس اللقطة، والشريط لتغيير اللحظة", 12, SOFT, false); hint.setGravity(Gravity.CENTER); page.addView(hint, a.matchTop(6));
        SeekBar time = new SeekBar(a); time.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); time.setMax(100); time.setProgress(40); page.addView(time, a.matchTop(4)); int[] latest = {0};
        java.util.function.IntConsumer load = percent -> { int ticket = ++latest[0]; a.previewWorker.execute(() -> {
            if (ticket != latest[0]) return;
            try { long length = new VideoInfo(a, Uri.fromFile(result)).durationMs, at = length * Math.min(97, percent) / 100; Bitmap before = frame(original, offsetMs + at), after = frame(Uri.fromFile(result), at); a.ui.post(() -> { if (ticket == latest[0]) view.setFrames(before, after); }); }
            catch (Throwable e) { a.ui.post(() -> hint.setText("تعذر عرض المقارنة لهذا الفيديو")); }
        }); };
        time.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar s, int p, boolean user) {} public void onStartTrackingTouch(SeekBar s) {} public void onStopTrackingTouch(SeekBar s) { load.accept(s.getProgress()); } });
        load.accept(40);
    }

    private Bitmap frame(Uri uri, long atMs) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try { r.setDataSource(a, uri); Bitmap b = r.getFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST); if (b == null) throw new Exception("no frame"); float scale = Math.min(1f, 1920f / Math.max(b.getWidth(), b.getHeight())); return scale == 1f ? b : Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * scale), Math.round(b.getHeight() * scale), true); }
        finally { r.release(); }
    }

    void preview(File result) {
        a.finished(); Intent full = a.pendingFull; if (full == null || a.selectedUri == null) { a.showHome(); return; }
        LinearLayout p = a.page(); p.addView(a.titleBar("معاينة 5 ثوانٍ", () -> { a.pendingFull = null; a.showEditorSafely(); })); p.addView(a.space(12)); compare(p, a.selectedUri, result, a.previewStart);
        Button play = a.secondary("▶ تشغيل المعاينة"); play.setOnClickListener(v -> a.open(result)); p.addView(play, a.matchTop(14));
        Button go = a.action("النتيجة ممتازة، اضغط الفيديو كاملاً", MainActivity.VIOLET); go.setOnClickListener(v -> { a.pendingFull = null; a.startJob(full, "جاري ضغط الفيديو…"); }); p.addView(go, a.matchTop(10));
        Button change = a.secondary("رجوع وتغيير الإعدادات"); change.setOnClickListener(v -> { a.pendingFull = null; a.showEditorSafely(); }); p.addView(change, a.matchTop(10)); a.setPage(p);
    }
}
