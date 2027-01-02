package com.mohannadsatlink.videox;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class VideoTrimBar extends View {
    interface Listener { void onRangeChanged(float start, float end, boolean fromUser); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float start = 0f;
    private float end = 1f;
    private float playhead = 0f;
    private float minGap = .01f;
    interface SeekListener { void onSeek(float at); }
    private final Path arrow = new Path();
    private SeekListener seekListener;
    private int activeHandle;
    private float downX, lastX;
    private Listener listener;
    private List<Bitmap> thumbnails = Collections.emptyList();

    VideoTrimBar(Context context) { super(context); init(); }
    VideoTrimBar(Context context, AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        setMinimumHeight(dp(64));
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    }

    void setListener(Listener value) { listener = value; }
    void setSeekListener(SeekListener value) { seekListener = value; }
    void setRange(float from, float to) { start = clamp(from, 0f, Math.max(0f, to - minGap)); end = clamp(to, Math.min(1f, start + minGap), 1f); notifyChanged(false); }
    void setThumbnails(List<Bitmap> value) {
        recycleThumbnails();
        thumbnails = value == null ? Collections.emptyList() : new ArrayList<>(value);
        invalidate();
    }
    float getStart() { return start; }
    float getEnd() { return end; }
    void setPlayhead(float value) { playhead = clamp(value, 0f, 1f); invalidate(); }

    /** أقصر جزء مسموح (نصف ثانية) بدل 1% من الفيديو، التي تساوي 36 ثانية في فيديو مدته ساعة. */
    void setDuration(long durationMs) { minGap = clamp(500f / Math.max(1, durationMs), .00001f, 1f); }

    /** بداية بعد النهاية الحالية تعني جزءاً جديداً حتى آخر الفيديو، فلا نرجعها للخلف. */
    void setStart(float value) {
        if (value > end - minGap) end = 1f;
        start = clamp(value, 0f, Math.max(0f, end - minGap));
        notifyChanged(false);
    }

    void setEnd(float value) {
        if (value < start + minGap) start = 0f;
        end = clamp(value, Math.min(1f, start + minGap), 1f);
        notifyChanged(false);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float pad = side(), top = dp(4), bottom = getHeight() - dp(18);
        float left = pad, right = getWidth() - pad, width = Math.max(1, right - left);
        RectF track = new RectF(left, top, right, bottom);
        paint.setColor(Color.rgb(21, 35, 59));
        canvas.drawRoundRect(track, dp(12), dp(12), paint);

        int count = thumbnails.isEmpty() ? 7 : thumbnails.size();
        float segment = width / Math.max(1, count);
        for (int i = 0; i < count; i++) {
            float x = left + i * segment;
            RectF destination = new RectF(x, top, Math.min(right, x + segment + 1), bottom);
            if (!thumbnails.isEmpty() && !thumbnails.get(i).isRecycled()) {
                Bitmap bitmap = thumbnails.get(i);
                float sourceRatio = bitmap.getWidth() / (float)Math.max(1, bitmap.getHeight());
                float targetRatio = destination.width() / Math.max(1f, destination.height());
                Rect source;
                if (sourceRatio > targetRatio) {
                    int cropWidth = Math.max(1, Math.round(bitmap.getHeight() * targetRatio));
                    int offset = Math.max(0, (bitmap.getWidth() - cropWidth) / 2);
                    source = new Rect(offset, 0, Math.min(bitmap.getWidth(), offset + cropWidth), bitmap.getHeight());
                } else {
                    int cropHeight = Math.max(1, Math.round(bitmap.getWidth() / targetRatio));
                    int offset = Math.max(0, (bitmap.getHeight() - cropHeight) / 2);
                    source = new Rect(0, offset, bitmap.getWidth(), Math.min(bitmap.getHeight(), offset + cropHeight));
                }
                canvas.drawBitmap(bitmap, source, destination, paint);
            } else {
                paint.setColor(i % 2 == 0 ? Color.rgb(31, 68, 112) : Color.rgb(24, 53, 91));
                canvas.drawRect(destination, paint);
            }
        }

        float sx = left + start * width, ex = left + end * width;
        paint.setColor(Color.argb(165, 4, 8, 18));
        canvas.drawRect(left, top, sx, bottom, paint);
        canvas.drawRect(ex, top, right, bottom, paint);
        paint.setColor(Color.rgb(140, 65, 255));
        canvas.drawRect(sx, top, ex, top + dp(2), paint); canvas.drawRect(sx, bottom - dp(2), ex, bottom, paint);
        drawHandle(canvas, sx, true, top, bottom); drawHandle(canvas, ex, false, top, bottom);

        float px = left + playhead * width;
        paint.setColor(Color.WHITE); canvas.drawRect(px - dp(1), top, px + dp(1), bottom, paint); canvas.drawCircle(px, bottom + dp(9), dp(7), paint);
        paint.setColor(Color.rgb(140, 65, 255)); canvas.drawCircle(px, bottom + dp(9), dp(3.5f), paint);
    }

    /** المقبض خارج الجزء المحدد، فلا يغطي أول لقطة وآخر لقطة منه. */
    private void drawHandle(Canvas canvas, float x, boolean isStart, float top, float bottom) {
        float w = dp(20), l = isStart ? x - w : x, middle = (top + bottom) / 2, c = l + w / 2, d = isStart ? -dp(4) : dp(4);
        paint.setColor(Color.rgb(140, 65, 255)); canvas.drawRoundRect(new RectF(l, top, l + w, bottom), dp(6), dp(6), paint);
        arrow.reset(); arrow.moveTo(c + d, middle); arrow.lineTo(c - d, middle - dp(7)); arrow.lineTo(c - d, middle + dp(7)); arrow.close(); paint.setColor(Color.WHITE); canvas.drawPath(arrow, paint);
    }

    private float side() { return dp(24); }

    /** سحب المقبض يحركه بمقدار حركة الإصبع، واللمس بعيداً عنه ينقل التشغيل فقط ولا يخرب التحديد. */
    @Override public boolean onTouchEvent(MotionEvent event) {
        float pad = side(), width = Math.max(1, getWidth() - pad * 2), x = event.getX(); int masked = event.getActionMasked();
        if (masked == MotionEvent.ACTION_DOWN) {
            downX = lastX = x; float toStart = Math.abs(x - (pad + start * width - dp(10))), toEnd = Math.abs(x - (pad + end * width + dp(10))), reach = dp(28);
            activeHandle = toStart <= reach && toStart <= toEnd ? 1 : toEnd <= reach ? 2 : 3;
            getParent().requestDisallowInterceptTouchEvent(true);
        } else if (masked == MotionEvent.ACTION_MOVE) {
            float by = (x - lastX) / width;
            if (activeHandle == 1) { start = clamp(start + by, 0f, Math.max(0f, end - minGap)); notifyChanged(true); }
            else if (activeHandle == 2) { end = clamp(end + by, Math.min(1f, start + minGap), 1f); notifyChanged(true); }
            else if (Math.abs(x - downX) > dp(6)) seek((x - pad) / width);
            lastX = x;
        } else if (masked == MotionEvent.ACTION_UP || masked == MotionEvent.ACTION_CANCEL) {
            getParent().requestDisallowInterceptTouchEvent(false);
            if (masked == MotionEvent.ACTION_UP && activeHandle == 3) seek((x - pad) / width);
            activeHandle = 0; if (masked == MotionEvent.ACTION_UP) performClick();
        }
        return true;
    }
    private void seek(float at) { float value = clamp(at, 0f, 1f); playhead = value; invalidate(); if (seekListener != null) seekListener.onSeek(value); }

    @Override public boolean performClick() { super.performClick(); return true; }

    @Override protected void onDetachedFromWindow() {
        recycleThumbnails();
        super.onDetachedFromWindow();
    }

    private void recycleThumbnails() {
        for (Bitmap bitmap : thumbnails) if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        thumbnails = Collections.emptyList();
    }

    private void notifyChanged(boolean fromUser) {
        invalidate();
        if (listener != null) listener.onRangeChanged(start, end, fromUser);
    }

    private float clamp(float value, float min, float max) { return Math.max(min, Math.min(max, value)); }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
