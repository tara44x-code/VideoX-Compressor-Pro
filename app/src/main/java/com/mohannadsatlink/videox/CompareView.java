package com.mohannadsatlink.videox;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** الأصل على اليسار والناتج على اليمين لنفس اللحظة، مع خط يُسحب بينهما. */
final class CompareView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap before, after;
    private float split = .5f;

    CompareView(Context context) { super(context); text.setTextSize(dp(13)); text.setFakeBoldText(true); setContentDescription("مقارنة بين الفيديو الأصلي والناتج"); }

    void setFrames(Bitmap original, Bitmap result) { before = original; after = result; invalidate(); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(Color.BLACK);
        if (before == null || after == null) { text.setColor(Color.LTGRAY); text.setTextAlign(Paint.Align.CENTER); canvas.drawText("جاري تجهيز المقارنة…", getWidth() / 2f, getHeight() / 2f, text); return; }
        float scale = Math.min(getWidth() / (float) after.getWidth(), getHeight() / (float) after.getHeight()), w = after.getWidth() * scale, h = after.getHeight() * scale;
        RectF area = new RectF((getWidth() - w) / 2, (getHeight() - h) / 2, (getWidth() + w) / 2, (getHeight() + h) / 2); float x = area.left + w * split;
        canvas.save(); canvas.clipRect(0, 0, x, getHeight()); canvas.drawBitmap(before, null, area, paint); canvas.restore();
        canvas.save(); canvas.clipRect(x, 0, getWidth(), getHeight()); canvas.drawBitmap(after, null, area, paint); canvas.restore();
        paint.setColor(Color.WHITE); canvas.drawRect(x - dp(1), area.top, x + dp(1), area.bottom, paint); canvas.drawCircle(x, area.centerY(), dp(13), paint);
        paint.setColor(Color.rgb(140, 65, 255)); canvas.drawCircle(x, area.centerY(), dp(9), paint);
        tag(canvas, "الأصل", dp(10), Paint.Align.LEFT); tag(canvas, "الناتج", getWidth() - dp(10), Paint.Align.RIGHT);
    }

    private void tag(Canvas canvas, String value, float x, Paint.Align align) {
        float width = text.measureText(value), left = align == Paint.Align.LEFT ? x : x - width;
        paint.setColor(Color.argb(170, 4, 8, 18)); canvas.drawRoundRect(new RectF(left - dp(6), dp(8), left + width + dp(6), dp(30)), dp(8), dp(8), paint);
        text.setColor(Color.WHITE); text.setTextAlign(align); canvas.drawText(value, x, dp(24), text);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (after == null) return false;
        getParent().requestDisallowInterceptTouchEvent(event.getActionMasked() != MotionEvent.ACTION_UP && event.getActionMasked() != MotionEvent.ACTION_CANCEL);
        float w = after.getWidth() * Math.min(getWidth() / (float) after.getWidth(), getHeight() / (float) after.getHeight());
        split = Math.max(0f, Math.min(1f, (event.getX() - (getWidth() - w) / 2) / w)); invalidate();
        if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
        return true;
    }
    @Override public boolean performClick() { super.performClick(); return true; }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
