package com.mohannadsatlink.videox;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** قاطع MP3: موجة الصوت، ومقبضان، وعدّادا البداية والنهاية، مع تلاشٍ وحذف جزء من الوسط. */
final class AudioCutter {
    private static final int SOFT = Color.rgb(151, 170, 205), GREEN = Color.rgb(94, 205, 137);
    private static final int RATE = 8000;
    private final MainActivity a;
    private final Uri uri;
    private long total;
    private WaveformView wave;
    private TextView startTime, endTime, length, expected;
    private Button play;
    private boolean remove, playing;
    private long fadeIn, fadeOut;
    private Runnable refresh = () -> {};

    AudioCutter(MainActivity activity) { a = activity; uri = activity.selectedUri; total = Math.max(WaveformView.MIN_GAP, activity.info.durationMs); }

    void show() {
        if (!a.info.hasAudio) { a.toast("هذا الملف لا يحتوي على صوت"); a.showHome(); return; }
        a.homeScreen = false; LinearLayout p = a.page(); p.addView(a.titleBar("MP3 Cutter", a::showHome));
        TextView name = a.label("♫  " + a.info.name, 15, Color.WHITE, true); name.setMaxLines(1); name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); name.setGravity(Gravity.CENTER); p.addView(name, a.matchTop(10));

        LinearLayout card = a.card(); card.setPadding(a.dp(8), a.dp(14), a.dp(8), a.dp(14)); p.addView(card, a.matchTop(12));
        length = a.label("", 21, GREEN, true); length.setGravity(Gravity.CENTER); card.addView(length);
        LinearLayout times = a.row(); times.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); startTime = time(); endTime = time();
        times.addView(stepper("البداية", startTime, true), a.weight()); times.addView(stepper("النهاية", endTime, false), a.weightMargin()); card.addView(times, a.matchTop(10));
        wave = new WaveformView(a, total); card.addView(wave, new LinearLayout.LayoutParams(-1, a.dp(130)));

        LinearLayout controls = a.row(); controls.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); Button back = a.secondary("−5 ث"), forward = a.secondary("+5 ث"); play = a.action("▶ استماع", MainActivity.BLUE); play.setEnabled(false); play.setAlpha(.55f);
        controls.addView(back, a.weight()); controls.addView(play, a.weightMargin()); controls.addView(forward, a.weightMargin()); card.addView(controls, a.matchTop(8));
        LinearLayout tools = a.row(); tools.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); Button out = a.chip("تصغير −", false), in = a.chip("تكبير +", false), markStart = a.chip("بداية هنا", false), markEnd = a.chip("نهاية هنا", false);
        tools.addView(markStart, a.weight()); tools.addView(out, a.weightMargin()); tools.addView(in, a.weightMargin()); tools.addView(markEnd, a.weightMargin()); card.addView(tools, a.matchTop(8));
        out.setOnClickListener(v -> wave.zoom(.5)); in.setOnClickListener(v -> wave.zoom(2)); play.setOnClickListener(v -> toggle());
        back.setOnClickListener(v -> a.seekEditor(Math.max(0, a.editorPosition() - 5000L))); forward.setOnClickListener(v -> a.seekEditor(Math.min(total, a.editorPosition() + 5000L)));
        markStart.setOnClickListener(v -> { long at = a.editorPosition(); if (at < wave.end() - WaveformView.MIN_GAP) wave.setRange(at, wave.end()); else a.toast("البداية يجب أن تكون قبل النهاية"); });
        markEnd.setOnClickListener(v -> { long at = a.editorPosition(); if (at > wave.start() + WaveformView.MIN_GAP) wave.setRange(wave.start(), at); else a.toast("النهاية يجب أن تكون بعد البداية"); });
        wave.setListener(new WaveformView.Listener() { public void onRange(long s, long e) { refresh.run(); } public void onSeek(long ms) { a.seekEditor(ms); wave.setPlayhead(ms); } });

        p.addView(a.section("نوع القص")); LinearLayout modes = a.row(); Button keep = a.chip("احتفظ بالمحدد", true), cut = a.chip("احذف المحدد", false); modes.addView(keep, a.weight()); modes.addView(cut, a.weightMargin()); p.addView(modes);
        keep.setOnClickListener(v -> { remove = false; a.styleChip(keep, true); a.styleChip(cut, false); wave.setRemove(false); refresh.run(); }); cut.setOnClickListener(v -> { remove = true; a.styleChip(keep, false); a.styleChip(cut, true); wave.setRemove(true); refresh.run(); });
        long[] fades = {0, 1000, 2000, 3000, 5000}; Spinner fadeInBox = a.styledSpinner(new String[]{"دخول تدريجي: بدون", "دخول تدريجي: ثانية", "دخول تدريجي: ثانيتان", "دخول تدريجي: 3 ثوانٍ", "دخول تدريجي: 5 ثوانٍ"}), fadeOutBox = a.styledSpinner(new String[]{"خروج تدريجي: بدون", "خروج تدريجي: ثانية", "خروج تدريجي: ثانيتان", "خروج تدريجي: 3 ثوانٍ", "خروج تدريجي: 5 ثوانٍ"});
        p.addView(fadeInBox, a.matchTop(10)); p.addView(fadeOutBox, a.matchTop(9));
        float[] gains = {.5f, 1f, 1.5f, 2f}; Spinner gain = a.styledSpinner(new String[]{"مستوى الصوت: 50%", "مستوى الصوت: 100% — الأصلي", "مستوى الصوت: 150%", "مستوى الصوت: 200%"}); gain.setSelection(1); p.addView(gain, a.matchTop(9));

        p.addView(a.section("الصيغة والجودة")); String[] formats = {"MP3", "M4A", "WAV", "AAC", "OGG"}; boolean[] on = {true, false, false, false, false}; LinearLayout formatRow = a.row();
        for (int i = 0; i < formats.length; i++) { int x = i; Button chip = a.chip(formats[i], on[i]); chip.setOnClickListener(v -> { on[x] = !on[x]; a.styleChip(chip, on[x]); refresh.run(); }); formatRow.addView(chip, i == 0 ? a.weight() : a.weightMargin()); } p.addView(formatRow);
        int[] rates = {96, 128, 192, 256, 320}; Spinner quality = a.styledSpinner(new String[]{"96 kbps", "128 kbps", "192 kbps", "256 kbps", "320 kbps — أعلى جودة"}); quality.setSelection(quality(rates)); p.addView(quality, a.matchTop(10));
        p.addView(a.section("معلومات الأغنية")); EditText title = a.textField("اسم الأغنية"), artist = a.textField("اسم الفنان"); title.setText(a.info.name.replaceAll("(?i)\\.[a-z0-9]{2,5}$", "")); p.addView(title); p.addView(artist, a.matchTop(9)); readTags(title, artist);
        expected = a.label("", 14, GREEN, true); expected.setGravity(Gravity.CENTER); p.addView(expected, a.matchTop(14)); long[] bytes = {0};

        refresh = () -> {
            startTime.setText(clock(wave.start())); endTime.setText(clock(wave.end())); length.setText(clock(resultLength())); bytes[0] = 0;
            for (int i = 0; i < formats.length; i++) if (on[i]) bytes[0] += resultLength() * ("WAV".equals(formats[i]) ? 44100 * 4L : rates[quality.getSelectedItemPosition()] * 125L) / 1000;
            fadeIn = fades[fadeInBox.getSelectedItemPosition()]; fadeOut = fades[fadeOutBox.getSelectedItemPosition()];
            expected.setText(bytes[0] == 0 ? "اختر صيغة واحدة على الأقل" : "الحجم المتوقع: " + VideoInfo.ltr("≈ " + VideoInfo.bytes(bytes[0])));
        };
        for (Spinner s : new Spinner[]{quality, fadeInBox, fadeOutBox}) s.setOnItemSelectedListener(a.selected(i -> refresh.run()));
        Button go = a.action("✂ قص وحفظ", MainActivity.VIOLET); go.setOnClickListener(v -> {
            if (resultLength() < WaveformView.MIN_GAP) { a.toast("لا يبقى شيء بعد الحذف، غيّر التحديد"); return; }
            ArrayList<String> picked = new ArrayList<>(), outputs = new ArrayList<>(); for (int i = 0; i < formats.length; i++) if (on[i]) { picked.add(formats[i]); outputs.add(a.newOutput("_VideoX_Cut_", "." + formats[i].toLowerCase(Locale.US))); }
            if (picked.isEmpty()) { a.toast("اختر صيغة واحدة على الأقل"); return; }
            a.startJob(new Intent().putExtra("jobKind", "audio").putExtra("input", uri.toString()).putExtra("audioFormats", picked.toArray(new String[0])).putExtra("outputs", outputs.toArray(new String[0])).putExtra("audioBitrate", rates[quality.getSelectedItemPosition()])
                    .putExtra("gain", gains[gain.getSelectedItemPosition()]).putExtra("start", wave.start()).putExtra("end", wave.end()).putExtra("total", total).putExtra("remove", remove).putExtra("fadeIn", fadeIn).putExtra("fadeOut", fadeOut)
                    .putExtra("title", title.getText().toString().trim()).putExtra("artist", artist.getText().toString().trim()).putExtra("cover", "embedded").putExtra("expected", bytes[0]), "جاري قص الصوت…");
        });
        p.addView(go, a.matchTop(16)); a.setPage(p); refresh.run(); openPlayer(); loadWave();
    }

    private long resultLength() { return remove ? total - (wave.end() - wave.start()) : wave.end() - wave.start(); }
    private static String clock(long ms) { return VideoInfo.ltr(FrameMath.clock(ms)); }

    // ---------- العدّادات

    private TextView time() { TextView t = a.label("", 16, Color.WHITE, true); t.setGravity(Gravity.CENTER); return t; }

    private View stepper(String name, TextView value, boolean isStart) {
        LinearLayout box = a.row(); box.setGravity(Gravity.CENTER_VERTICAL); box.setBackground(a.round(Color.rgb(44, 40, 110), 12, Color.rgb(140, 65, 255)));
        Button minus = sign("−", name + " ناقص", isStart, -1), plus = sign("+", name + " زائد", isStart, 1);
        box.addView(minus, a.size(42, 42)); box.addView(value, new LinearLayout.LayoutParams(0, a.dp(42), 1)); box.addView(plus, a.size(42, 42));
        value.setContentDescription(name + ". اضغط لكتابة الوقت"); value.setOnClickListener(v -> typeTime(name, isStart)); return box;
    }

    /** ضغطة = عُشر ثانية. الضغط المطوّل يكرر ثم يتسارع إلى ثانية كاملة. */
    private Button sign(String text, String description, boolean isStart, int direction) {
        Button b = a.chip(text, false); b.setTextSize(22); b.setBackgroundColor(Color.TRANSPARENT); b.setPadding(0, 0, 0, 0); b.setContentDescription(description); int[] count = {0};
        Runnable[] repeat = new Runnable[1]; repeat[0] = () -> { if (!b.isAttachedToWindow()) return; count[0]++; nudge(isStart, direction * (count[0] > 12 ? 1000 : 100)); a.ui.postDelayed(repeat[0], 90); };
        b.setOnClickListener(v -> { if (count[0] == 0) nudge(isStart, direction * 100); count[0] = 0; });
        b.setOnTouchListener((v, e) -> { if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { count[0] = 0; a.ui.postDelayed(repeat[0], 420); } else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) a.ui.removeCallbacks(repeat[0]); return false; });
        return b;
    }
    private void nudge(boolean isStart, long by) { if (isStart) wave.setRange(Math.min(wave.start() + by, wave.end() - WaveformView.MIN_GAP), wave.end()); else wave.setRange(wave.start(), Math.max(wave.end() + by, wave.start() + WaveformView.MIN_GAP)); }

    private void typeTime(String name, boolean isStart) {
        EditText field = a.textField("مثال: 1:23.5"); field.setText(FrameMath.clock(isStart ? wave.start() : wave.end())); field.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        new AlertDialog.Builder(a).setTitle(name + " (دقيقة:ثانية)").setView(field).setPositiveButton("تم", (d, w) -> {
            long ms = FrameMath.parseClock(field.getText().toString());
            if (ms < 0 || ms > total || (isStart ? ms > wave.end() - WaveformView.MIN_GAP : ms < wave.start() + WaveformView.MIN_GAP)) { a.toast("الوقت غير صحيح. اكتبه مثل 1:23.5"); return; }
            if (isStart) wave.setRange(ms, wave.end()); else wave.setRange(wave.start(), ms);
        }).setNegativeButton("رجوع", null).show();
    }

    // ---------- التشغيل

    private void openPlayer() {
        try {
            MediaPlayer player = new MediaPlayer(); a.editorPlayer = player; player.setDataSource(a, uri);
            player.setOnPreparedListener(ready -> { if (a.editorPlayer != ready) return; a.editorPlayerReady = true; play.setEnabled(true); play.setAlpha(1f);
                a.playerTicker = new Runnable() { @Override public void run() { if (a.editorPlayer != ready) return; tick(ready); a.ui.postDelayed(this, 50); } }; a.ui.post(a.playerTicker); });
            player.setOnErrorListener((failed, what, extra) -> { a.editorPlayerReady = false; play.setEnabled(false); play.setAlpha(.55f); a.toast("تعذر تشغيل هذا الملف، لكن القص يعمل"); return true; });
            player.prepareAsync();
        } catch (Exception e) { a.toast("تعذر التشغيل: " + a.clean(e)); }
    }

    /** المعاينة تُسمعك النتيجة: تقف عند النهاية أو تقفز فوق الجزء المحذوف، وتطبق التلاشي. */
    private void tick(MediaPlayer player) {
        long at = a.editorPosition(); boolean on = a.isEditorPlaying();
        if (on && remove && at >= wave.start() && at < wave.end()) { if (wave.end() >= total - 50) { player.pause(); on = false; } else { a.seekEditor(wave.end()); at = wave.end(); } }
        else if (on && !remove && at >= wave.end()) { player.pause(); on = false; }
        if (on) { long done = remove ? (at < wave.start() ? at : at - (wave.end() - wave.start())) : at - wave.start(); float volume = FrameMath.fade(done, resultLength(), fadeIn, fadeOut); try { player.setVolume(volume, volume); } catch (Exception ignored) {} }
        wave.setPlayhead(at); if (on != playing) { playing = on; play.setText(on ? "❚❚ إيقاف" : "▶ استماع"); }
    }

    private void toggle() {
        if (!a.editorPlayerReady || a.editorPlayer == null) return;
        if (a.isEditorPlaying()) { a.editorPlayer.pause(); return; }
        long at = a.editorPosition();
        if (!remove && (at < wave.start() || at >= wave.end() - 100)) a.seekEditor(wave.start()); else if (remove && at >= total - 200) a.seekEditor(0);
        a.editorPlayer.start();
    }

    // ---------- الموجة والبيانات

    private void loadWave() {
        int generation = a.editorGeneration; AtomicBoolean stop = new AtomicBoolean();
        new Thread(() -> {
            File pcm = new File(a.getCacheDir(), "wave_" + System.currentTimeMillis() + ".pcm");
            try {
                if (!FfmpegTranscoder.available()) { wav(pcm, stop, generation); return; }
                Exception[] error = {null}; Thread decoder = new Thread(() -> { try { new FfmpegTranscoder(a, stop).decodePcm(uri, pcm, RATE, total); } catch (Exception e) { error[0] = e; } }); decoder.start();
                read(pcm, 0, 1, RATE, decoder, stop, generation); decoder.join();
                if (error[0] != null && !stop.get()) throw error[0];
            } catch (Throwable e) { Log.w("VideoX", "waveform failed", e); if (!stop.get()) a.ui.post(() -> { if (a.editorGeneration == generation) { wave.setPeaks(new byte[0], 0, true); a.toast("تعذر رسم الموجة، لكن القص يعمل"); } }); }
            finally { pcm.delete(); }
        }).start();
    }
    /** هواتف 32-bit: يُفك الصوت كاملاً أولاً ثم تُقرأ الموجة من WAV. */
    private void wav(File file, AtomicBoolean stop, int generation) throws Exception {
        new WavTranscoder(a, stop).convert(uri, file, RATE, 0, total, 1f, p -> { if (a.editorGeneration != generation) stop.set(true); });
        int channels; try (FileInputStream in = new FileInputStream(file)) { byte[] head = new byte[44]; if (in.read(head) < 44) throw new Exception("short wav"); channels = Math.max(1, head[22]); }
        read(file, 44, channels, RATE, null, stop, generation);
    }

    private void read(File file, long skip, int channels, int rate, Thread writer, AtomicBoolean stop, int generation) throws Exception {
        byte[] peaks = new byte[(int) (total / WaveformView.BUCKET_MS) + 500]; int perBucket = rate * WaveformView.BUCKET_MS / 1000 * channels, inBucket = 0, count = 0, peak = 0; long samples = 0, shown = 0; byte[] buffer = new byte[1 << 16]; int carry = 0;
        while (!file.exists() && writer != null && writer.isAlive()) Thread.sleep(30);
        try (FileInputStream in = new FileInputStream(file)) {
            while (skip > 0) skip -= in.skip(skip);
            while (true) {
                if (a.editorGeneration != generation) { stop.set(true); return; }
                boolean finished = writer == null || !writer.isAlive(); int n = in.read(buffer, carry, buffer.length - carry);
                if (n <= 0) { if (finished) break; Thread.sleep(40); continue; }
                int size = carry + n, even = size & ~1;
                for (int i = 0; i < even; i += 2) {
                    int v = Math.abs((short) (buffer[i] & 255 | buffer[i + 1] << 8)); if (v > peak) peak = v; samples++;
                    if (++inBucket == perBucket) { if (count == peaks.length) peaks = java.util.Arrays.copyOf(peaks, count * 2); peaks[count++] = (byte) Math.min(127, peak >> 8); inBucket = 0; peak = 0; }
                }
                carry = size - even; if (carry == 1) buffer[0] = buffer[even];
                long now = System.currentTimeMillis(); if (now - shown > 150) { shown = now; publish(peaks.clone(), count, false, generation); }
            }
        }
        publish(peaks, count, true, generation);
        // مدة بعض ملفات MP3 تُكتب خطأ في بياناتها، والمدة بعد فك الصوت هي الصحيحة.
        long real = samples / channels * 1000 / rate; if (real > 200 && Math.abs(real - total) > 300) a.ui.post(() -> { if (a.editorGeneration == generation) { total = real; wave.setTotal(real); refresh.run(); } });
    }
    private void publish(byte[] peaks, int count, boolean done, int generation) { a.ui.post(() -> { if (a.editorGeneration == generation) wave.setPeaks(peaks, count, done); }); }

    /** أقرب جودة لا تقل عن الأصل، لأن الأعلى منها يكبّر الملف بلا فائدة. */
    private int quality(int[] rates) { if (a.info.width > 0 || a.info.bitrateKbps <= 0) return 2; for (int i = 0; i < rates.length; i++) if (rates[i] >= a.info.bitrateKbps - 8) return i; return rates.length - 1; }

    private void readTags(EditText title, EditText artist) {
        a.previewWorker.execute(() -> {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try { r.setDataSource(a, uri); String t = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE), who = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST); a.ui.post(() -> { if (t != null && !t.trim().isEmpty()) title.setText(t); if (who != null) artist.setText(who); }); }
            catch (Exception ignored) { /* الاسم يبقى من الملف */ } finally { try { r.release(); } catch (Exception ignored) {} }
        });
    }
}
