package com.mohannadsatlink.videox;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/** موجة الصوت مع مقبضي البداية والنهاية وخط التشغيل. الوقت دائماً من اليسار إلى اليمين. */
final class WaveformView extends View {
    interface Listener { void onRange(long startMs, long endMs); void onSeek(long ms); }
    static final int BUCKET_MS = 20, MIN_GAP = 100;
    private static final int NONE = 0, START = 1, END = 2, SEEK = 3, PAN = 4;
    private static final int VIOLET = Color.rgb(140, 65, 255), CYAN = Color.rgb(70, 205, 255), RED = Color.rgb(255, 88, 88), DIM = Color.rgb(62, 78, 108);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final ScaleGestureDetector pinch;
    private Listener listener;
    private byte[] peaks = new byte[0];
    private int filled, loudest = 1, action;
    private long total = 1, start, end = 1, playhead;
    private double from, span = 1;
    private float downX, lastX;
    private boolean remove, loading = true;

    WaveformView(Context context, long durationMs) {
        super(context);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setContentDescription("موجة الصوت. اسحب المقبضين لتحديد البداية والنهاية، أو استخدم أزرار الزائد والناقص");
        setTotal(durationMs); end = total; span = total;
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) { zoom(d.getScaleFactor(), time(d.getFocusX())); return true; }
        });
    }

    void setListener(Listener value) { listener = value; }
    void setTotal(long ms) { boolean whole = end >= total, full = span >= total; total = Math.max(MIN_GAP, ms); if (whole || end > total) end = total; start = Math.min(start, end - MIN_GAP); if (full) span = total; clampWindow(); invalidate(); }
    void setPeaks(byte[] values, int count, boolean done) { peaks = values; filled = count; loading = !done; for (int i = 0; i < count; i++) if (values[i] > loudest) loudest = values[i]; invalidate(); }
    void setRemove(boolean value) { remove = value; invalidate(); }
    void setPlayhead(long ms) { if (playhead != ms) { playhead = ms; if (span < total && action == NONE && (ms > from + span || ms < from)) { from = ms - span * .1; clampWindow(); } invalidate(); } }
    void setRange(long a, long b) { start = Math.max(0, Math.min(a, total - MIN_GAP)); end = Math.min(total, Math.max(b, start + MIN_GAP)); invalidate(); if (listener != null) listener.onRange(start, end); }
    long start() { return start; }
    long end() { return end; }
    int filled() { return filled; }
    long visibleMs() { return Math.round(span); }

    void zoom(double factor) { zoom(factor, playhead >= from && playhead <= from + span ? playhead : from + span / 2); }
    private void zoom(double factor, double around) { double next = Math.max(Math.min(1000, total), Math.min(total, span / factor)); from = around - (around - from) * next / span; span = next; clampWindow(); invalidate(); }
    private void clampWindow() { span = Math.min(span, total); from = Math.max(0, Math.min(total - span, from)); }

    private float side() { return dp(26); }
    private float x(double ms) { return (float) (side() + (ms - from) / span * (getWidth() - 2 * side())); }
    private double time(float x) { return from + (x - side()) / Math.max(1, getWidth() - 2 * side()) * span; }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = side(), right = getWidth() - side(), top = dp(4), bottom = getHeight() - dp(20), middle = (top + bottom) / 2, half = (bottom - top) / 2 - dp(6);
        paint.setColor(Color.rgb(4, 7, 14)); canvas.drawRoundRect(new RectF(left, top, right, bottom), dp(6), dp(6), paint);
        float a = Math.max(left, x(start)), b = Math.min(right, x(end));
        if (b > a) { paint.setColor(remove ? Color.argb(46, 255, 70, 70) : Color.argb(52, 140, 65, 255)); canvas.drawRect(a, top, b, bottom, paint); }
        float step = dp(3), bar = dp(2);
        for (float px = left + dp(2); px < right - bar; px += step) {
            int i = (int) (time(px) / BUCKET_MS), j = Math.max(i + 1, (int) (time(px + step) / BUCKET_MS)), peak = 0;
            if (i >= filled) break;
            for (int k = Math.max(0, i); k < j && k < filled; k++) if (peaks[k] > peak) peak = peaks[k];
            boolean inside = px >= a && px <= b; float h = Math.max(dp(1), half * peak / loudest);
            paint.setColor(inside ? (remove ? RED : CYAN) : remove ? CYAN : DIM); canvas.drawRoundRect(new RectF(px, middle - h, px + bar, middle + h), bar / 2, bar / 2, paint);
        }
        if (loading) { paint.setColor(Color.rgb(151, 170, 205)); paint.setTextSize(dp(12)); paint.setTextAlign(Paint.Align.CENTER); int percent = (int) Math.min(99, filled * (long) BUCKET_MS * 100 / total); canvas.drawText("جاري رسم الموجة " + VideoInfo.ltr(percent + "%"), getWidth() / 2f, top + dp(16), paint); }
        if (playhead >= from && playhead <= from + span) { float p = x(playhead); paint.setColor(Color.WHITE); canvas.drawRect(p - dp(1), top, p + dp(1), bottom, paint); canvas.drawCircle(p, bottom + dp(9), dp(8), paint); paint.setColor(VIOLET); canvas.drawCircle(p, bottom + dp(9), dp(4), paint); }
        handle(canvas, x(start), true, top, bottom); handle(canvas, x(end), false, top, bottom);
    }

    private void handle(Canvas canvas, float x, boolean isStart, float top, float bottom) {
        if (x < side() - 1 || x > getWidth() - side() + 1) return;
        float w = dp(22), l = isStart ? x - w : x, middle = (top + bottom) / 2, c = l + w / 2, d = isStart ? -dp(4) : dp(4);
        paint.setColor(remove ? RED : VIOLET); canvas.drawRoundRect(new RectF(l, top, l + w, bottom), dp(6), dp(6), paint);
        arrow.reset(); arrow.moveTo(c + d, middle); arrow.lineTo(c - d, middle - dp(8)); arrow.lineTo(c - d, middle + dp(8)); arrow.close(); paint.setColor(Color.WHITE); canvas.drawPath(arrow, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int masked = event.getActionMasked(); float at = event.getX();
        getParent().requestDisallowInterceptTouchEvent(masked != MotionEvent.ACTION_UP && masked != MotionEvent.ACTION_CANCEL);
        pinch.onTouchEvent(event);
        if (event.getPointerCount() > 1) { action = PAN; lastX = at; return true; }
        if (masked == MotionEvent.ACTION_DOWN) {
            downX = lastX = at; float toStart = Math.abs(at - (x(start) - dp(11))), toEnd = Math.abs(at - (x(end) + dp(11))), reach = dp(26);
            action = toStart <= reach && toStart <= toEnd ? START : toEnd <= reach ? END : SEEK;
        } else if (masked == MotionEvent.ACTION_MOVE) {
            if (action == START) setRange(Math.min((long) (start + (at - lastX) * perPixel()), end - MIN_GAP), end);
            else if (action == END) setRange(start, Math.max((long) (end + (at - lastX) * perPixel()), start + MIN_GAP));
            else { if (action == SEEK && span < total && Math.abs(at - downX) > dp(8)) action = PAN; if (action == PAN) { from -= (at - lastX) * perPixel(); clampWindow(); invalidate(); } else if (Math.abs(at - downX) > dp(8)) seek(at); }
            lastX = at;
        } else if (masked == MotionEvent.ACTION_UP) {
            if (action == SEEK) seek(at); else if (action == START && listener != null) listener.onSeek(start); else if (action == END && listener != null) listener.onSeek(Math.max(start, end - 2000));
            action = NONE; performClick();
        } else if (masked == MotionEvent.ACTION_CANCEL) action = NONE;
        return true;
    }
    private double perPixel() { return span / Math.max(1, getWidth() - 2 * side()); }
    private void seek(float at) { if (listener != null) listener.onSeek((long) Math.max(0, Math.min(total, time(at)))); }
    @Override public boolean performClick() { super.performClick(); return true; }
    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }
}
