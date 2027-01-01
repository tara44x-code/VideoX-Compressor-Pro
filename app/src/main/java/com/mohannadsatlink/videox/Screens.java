package com.mohannadsatlink.videox;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** الشاشات المضافة في 5.4: الفيديوهات حسب الحجم، ملفاتي، الصور، التقسيم، GIF، والمقارنة. */
final class Screens {
    static final int PERMISSION = 502;
    private static final int SOFT = Color.rgb(151, 170, 205), GREEN = Color.rgb(94, 205, 137);
    private final MainActivity a;
    Screens(MainActivity activity) { a = activity; }

    // ---------- فيديوهات الهاتف

    private static final class Item { Uri uri; long id, size, duration; String name; }
    private static final class Holder { ImageView image; TextView name, details; }

    private boolean allowed() {
        if (Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)) return true;
        return granted(Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_EXTERNAL_STORAGE);
    }
    private boolean granted(String permission) { return a.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED; }

    void library() {
        if (!allowed()) {
            a.requestPermissions(Build.VERSION.SDK_INT >= 34 ? new String[]{Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}
                    : new String[]{Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_EXTERNAL_STORAGE}, PERMISSION);
            return;
        }
        a.worker.execute(() -> { List<Item> items = query(); a.ui.post(() -> { if (!a.isFinishing()) showLibrary(items); }); });
    }
    void permissionResult() { if (allowed()) library(); else a.toast("بدون السماح يمكنك اختيار الفيديو من زر كل أداة مباشرة"); }

    private List<Item> query() {
        List<Item> items = new ArrayList<>(); Uri table = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        try (Cursor c = a.getContentResolver().query(table, new String[]{MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DURATION}, null, null, MediaStore.Video.Media.SIZE + " DESC")) {
            while (c != null && c.moveToNext()) { Item i = new Item(); i.id = c.getLong(0); i.name = c.getString(1); i.size = c.getLong(2); i.duration = c.getLong(3); i.uri = ContentUris.withAppendedId(table, i.id); if (i.size > 0) items.add(i); }
        } catch (Exception e) { a.ui.post(() -> a.toast("تعذر قراءة الفيديوهات: " + a.clean(e))); }
        return items;
    }

    private void showLibrary(List<Item> items) {
        a.homeScreen = false; long total = 0; for (Item i : items) total += i.size;
        LinearLayout page = a.column(); page.setPadding(a.dp(18), a.dp(18), a.dp(18), 0); page.addView(a.titleBar("فيديوهاتي حسب الحجم", a::showHome));
        TextView summary = a.label(items.isEmpty() ? "لا توجد فيديوهات في الهاتف" : items.size() + " فيديو، ومجموعها " + VideoInfo.ltr(VideoInfo.bytes(total)) + ". الأكبر أولاً.", 14, SOFT, false); summary.setGravity(Gravity.CENTER); page.addView(summary, a.matchTop(8));
        ListView list = new ListView(a); list.setDivider(null); list.setDividerHeight(a.dp(9)); list.setClipToPadding(false); list.setPadding(0, a.dp(12), 0, a.dp(20));
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return items.size(); }
            public Object getItem(int position) { return items.get(position); }
            public long getItemId(int position) { return items.get(position).id; }
            public View getView(int position, View old, ViewGroup parent) {
                LinearLayout row = (LinearLayout) old; Holder h;
                if (row == null) {
                    row = a.card(); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(a.dp(10), a.dp(10), a.dp(12), a.dp(10)); h = new Holder(); row.setTag(h);
                    h.image = new ImageView(a); h.image.setScaleType(ImageView.ScaleType.CENTER_CROP); h.image.setBackground(a.round(Color.BLACK, 10, Color.TRANSPARENT)); h.image.setClipToOutline(true); row.addView(h.image, a.size(84, 62));
                    LinearLayout text = a.column(); text.setPaddingRelative(a.dp(12), 0, 0, 0); h.name = a.label("", 14, Color.WHITE, true); h.name.setMaxLines(1); h.name.setEllipsize(TextUtils.TruncateAt.MIDDLE); h.details = a.label("", 14, GREEN, true); text.addView(h.name); text.addView(h.details, a.matchTop(4)); row.addView(text, a.weight());
                } else h = (Holder) row.getTag();
                Item item = items.get(position); h.name.setText(item.name); h.details.setText(VideoInfo.ltr(VideoInfo.bytes(item.size) + "  •  " + VideoInfo.time(item.duration)));
                h.image.setImageDrawable(null); h.image.setTag(item.id); thumbnail(item, h.image); return row;
            }
        });
        list.setOnItemClickListener((parent, view, position, id) -> chooseTool(items.get(position)));
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1)); a.setRawPage(page);
    }

    @SuppressWarnings("deprecation")
    private void thumbnail(Item item, ImageView view) {
        a.thumbnailWorker.execute(() -> {
            if (!Long.valueOf(item.id).equals(view.getTag())) return;
            try {
                Bitmap image = Build.VERSION.SDK_INT >= 29 ? a.getContentResolver().loadThumbnail(item.uri, new Size(240, 180), null) : MediaStore.Video.Thumbnails.getThumbnail(a.getContentResolver(), item.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
                a.ui.post(() -> { if (Long.valueOf(item.id).equals(view.getTag())) view.setImageBitmap(image); });
            } catch (Exception ignored) { /* تبقى الخلفية السوداء */ }
        });
    }

    private void chooseTool(Item item) {
        String[] names = {"ضغط", "قص", "استخراج الصوت", "تحويل الصيغة", "تقسيم إلى مقاطع", "تحويل إلى GIF", "أدوات تعديل Pro"}, modes = {"ضغط", "قص", "صوت", "تحويل", "تقسيم", "GIF", "تحرير"};
        new AlertDialog.Builder(a).setTitle(item.name).setItems(names, (d, which) -> a.loadVideo(item.uri, modes[which])).show();
    }

    // ---------- ملفاتي

    void files() {
        a.homeScreen = false; File[] found = Storage.outputDir(a).listFiles((dir, name) -> !name.startsWith(".") && new File(dir, name).isFile()); File[] files = found == null ? new File[0] : found;
        Arrays.sort(files, (x, y) -> Long.compare(y.lastModified(), x.lastModified())); long total = 0; for (File f : files) total += f.length();
        LinearLayout p = a.page(); p.addView(a.titleBar("ملفاتي", a::showHome));
        TextView summary = a.label(files.length == 0 ? "لا توجد ملفات بعد" : files.length + " ملف داخل التطبيق، بحجم " + VideoInfo.ltr(VideoInfo.bytes(total)) + ". احفظ المهم في هاتفك، لأن حذف التطبيق يحذفها.", 14, SOFT, false); p.addView(summary, a.matchTop(10));
        for (int i = 0; i < Math.min(150, files.length); i++) p.addView(fileCard(files[i], this::files), a.matchTop(10));
        if (files.length > 0) {
            Button clear = a.secondary("حذف كل الملفات"); clear.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("حذف " + files.length + " ملف؟").setMessage("تُحذف من داخل التطبيق نهائياً. النسخ التي حفظتها في هاتفك تبقى.").setPositiveButton("حذف الكل", (d, w) -> { for (File f : files) f.delete(); files(); }).setNegativeButton("رجوع", null).show()); p.addView(clear, a.matchTop(20));
        }
        a.setPage(p);
    }

    View fileCard(File file, Runnable deleted) {
        LinearLayout card = a.card(); String mime = Storage.mime(file.getName()); TextView name = a.label((mime.startsWith("audio/") ? "♫  " : mime.startsWith("image/") ? "▧  " : "▶  ") + file.getName(), 14, Color.WHITE, true); card.addView(name);
        card.addView(a.label(VideoInfo.ltr(VideoInfo.bytes(file.length())), 13, GREEN, true), a.matchTop(4)); LinearLayout row = a.row();
        Button open = a.chip("فتح", false), save = a.chip("حفظ", true), share = a.chip("مشاركة", false), delete = a.chip("حذف", false);
        open.setOnClickListener(v -> a.open(file)); save.setOnClickListener(v -> a.export(file)); share.setOnClickListener(v -> a.share(file));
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
        if (files.size() > 1) { Button all = a.action("حفظ الكل في الهاتف", MainActivity.VIOLET); all.setOnClickListener(v -> { if (Build.VERSION.SDK_INT < 29) a.toast("على هذا الإصدار من أندرويد احفظ كل ملف من زره"); else for (File f : files) a.export(f); }); p.addView(all, a.matchTop(14)); }
        for (File f : files) p.addView(fileCard(f, () -> { paths.remove(f.getAbsolutePath()); if (paths.isEmpty()) a.showHome(); else results(paths, 0); }), a.matchTop(10));
        Button home = a.secondary("العودة للرئيسية"); home.setOnClickListener(v -> a.showHome()); p.addView(home, a.matchTop(18)); a.setPage(p);
    }

    // ---------- الصور

    void images(ArrayList<Uri> inputs) {
        a.homeScreen = false; long size = 0; for (Uri u : inputs) size += Storage.meta(a, u).size; long total = size;
        LinearLayout p = a.page(); p.addView(a.titleBar("ضغط الصور", a::showHome)); p.addView(a.label(inputs.size() + " صورة، بحجم " + VideoInfo.ltr(VideoInfo.bytes(total)), 16, Color.WHITE, true), a.matchTop(14)); p.addView(a.section("اختر قوة الضغط"));
        LevelPicker levels = new LevelPicker(a, false); String[] edges = {"حتى 1600 بكسل", "حتى 2560 بكسل", "الأبعاد الأصلية"}; for (FrameMath.Level l : FrameMath.Level.values()) levels.setResult(l, "", edges[l.ordinal()]); p.addView(levels, a.match());
        p.addView(a.section("الصيغة")); Spinner format = a.styledSpinner(new String[]{"JPG — يفتح على كل جهاز", "WebP — أصغر غالباً ويحفظ الشفافية"}); p.addView(format);
        p.addView(a.label("يُحذف موقع التصوير وبيانات الكاميرا من الصور الناتجة. الصور الأصلية لا تتغير.", 12, SOFT, false), a.matchTop(10));
        Button go = a.action("ابدأ ضغط الصور", MainActivity.VIOLET); go.setOnClickListener(v -> { String[] values = new String[inputs.size()]; for (int i = 0; i < values.length; i++) values[i] = inputs.get(i).toString();
            a.startJob(new Intent().putExtra("jobKind", "images").putExtra("inputs", values).putExtra("level", levels.level().name()).putExtra("webp", format.getSelectedItemPosition() == 1).putExtra("original", total).putExtra("expected", total / 2), "جاري ضغط الصور…"); });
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
