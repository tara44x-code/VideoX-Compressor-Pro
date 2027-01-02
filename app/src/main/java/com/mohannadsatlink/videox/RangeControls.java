package com.mohannadsatlink.videox;

import android.app.AlertDialog;
import android.graphics.Color;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** المدة المحددة، وعدّادا البداية والنهاية، واختيار الخطوة. مشتركة بين قص الفيديو وقاطع MP3. */
final class RangeControls {
    interface Target { long start(); long end(); long total(); long length(); void set(long startMs, long endMs); }
    private static final int[] STEPS = {100, 1000, 5000};
    private final MainActivity a;
    private final Target target;
    private final int gap;
    private final TextView length, startTime, endTime;
    private int step = 1000;

    RangeControls(MainActivity activity, int gapMs, Target target) {
        a = activity; gap = gapMs; this.target = target;
        length = a.label("", 20, Color.rgb(94, 205, 137), true); length.setGravity(Gravity.CENTER); startTime = time(); endTime = time();
    }

    TextView length() { return length; }
    void refresh() { length.setText(clock(target.length())); startTime.setText(clock(target.start())); endTime.setText(clock(target.end())); }
    private static String clock(long ms) { return VideoInfo.ltr(FrameMath.clock(ms)); }

    View steppers() { LinearLayout row = a.row(); row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); row.addView(stepper("البداية", startTime, true), a.weight()); row.addView(stepper("النهاية", endTime, false), a.weightMargin()); return row; }

    View steps() {
        LinearLayout row = a.row(); String[] names = {"خطوة 0.1 ث", "خطوة 1 ث", "خطوة 5 ث"}; Button[] chips = new Button[3];
        for (int i = 0; i < 3; i++) { int x = i; chips[i] = a.chip(names[i], STEPS[i] == step); chips[i].setOnClickListener(v -> { step = STEPS[x]; for (int k = 0; k < 3; k++) a.styleChip(chips[k], k == x); }); row.addView(chips[i], i == 0 ? a.weight() : a.weightMargin()); }
        return row;
    }

    private TextView time() { TextView t = a.label("", 16, Color.WHITE, true); t.setGravity(Gravity.CENTER); return t; }

    private View stepper(String name, TextView value, boolean isStart) {
        LinearLayout box = a.row(); box.setGravity(Gravity.CENTER_VERTICAL); box.setBackground(a.round(Color.rgb(44, 40, 110), 12, Color.rgb(140, 65, 255)));
        box.addView(sign("−", name + " ناقص", isStart, -1), a.size(42, 42)); box.addView(value, new LinearLayout.LayoutParams(0, a.dp(42), 1)); box.addView(sign("+", name + " زائد", isStart, 1), a.size(42, 42));
        value.setContentDescription(name + ". اضغط لكتابة الوقت"); value.setOnClickListener(v -> type(name, isStart)); return box;
    }

    /** ضغطة = الخطوة المختارة، والضغط المطوّل يكررها. */
    private Button sign(String text, String description, boolean isStart, int direction) {
        Button b = a.chip(text, false); b.setTextSize(22); b.setBackgroundColor(Color.TRANSPARENT); b.setPadding(0, 0, 0, 0); b.setContentDescription(description); int[] count = {0};
        Runnable[] repeat = new Runnable[1]; repeat[0] = () -> { if (!b.isAttachedToWindow()) return; count[0]++; nudge(isStart, direction * step); a.ui.postDelayed(repeat[0], 130); };
        b.setOnClickListener(v -> { if (count[0] == 0) nudge(isStart, direction * step); count[0] = 0; });
        b.setOnTouchListener((v, e) -> { if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { count[0] = 0; a.ui.postDelayed(repeat[0], 420); } else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) a.ui.removeCallbacks(repeat[0]); return false; });
        return b;
    }

    private void nudge(boolean isStart, long by) {
        if (isStart) target.set(Math.max(0, Math.min(target.start() + by, target.end() - gap)), target.end());
        else target.set(target.start(), Math.min(target.total(), Math.max(target.end() + by, target.start() + gap)));
    }

    private void type(String name, boolean isStart) {
        EditText field = a.textField("مثال: 1:23.5"); field.setText(FrameMath.clock(isStart ? target.start() : target.end())); field.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        new AlertDialog.Builder(a).setTitle(name + " (دقيقة:ثانية)").setView(field).setPositiveButton("تم", (d, w) -> {
            long ms = FrameMath.parseClock(field.getText().toString());
            if (ms < 0 || ms > target.total() + 100 || (isStart ? ms > target.total() - gap : ms < gap)) { a.toast("الوقت غير صحيح. اكتبه مثل 1:23.5"); return; }
            if (isStart) target.set(ms, ms > target.end() - gap ? target.total() : target.end()); else target.set(ms < target.start() + gap ? 0 : target.start(), Math.min(ms, target.total()));
        }).setNegativeButton("رجوع", null).show();
    }
}
