package com.mohannadsatlink.videox;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.animation.LinearInterpolator;
import android.widget.TextView;

/** اسم التطبيق بتدرج نيون يتحرك، وشارة PRO ذهبية بلمعة تمر عليها ونبضة خفيفة. */
final class NeonText extends TextView {
    private static final int[] NEON = {Color.WHITE, Color.rgb(70, 225, 255), Color.rgb(70, 130, 255), Color.rgb(175, 85, 255), Color.rgb(255, 95, 205), Color.WHITE};
    private static final int[] GOLD = {Color.rgb(255, 236, 160), Color.rgb(255, 190, 40), Color.rgb(255, 126, 20)};
    private final boolean badge;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final Path clip = new Path();
    private final RectF bounds = new RectF(0, 0, 0, 0);
    private LinearGradient neon, gleam;
    private ValueAnimator animator;
    private float phase;

    NeonText(Context context, String text, int size, boolean badge) {
        super(context);
        this.badge = badge;
        setText(text); setTextSize(size); setMaxLines(1); setGravity(Gravity.CENTER);
        setTypeface(Typeface.create("sans-serif-black", badge ? Typeface.ITALIC : Typeface.NORMAL));
        setTextColor(badge ? Color.rgb(58, 26, 0) : Color.WHITE);
        if (badge) { setPadding(dp(10), dp(3), dp(12), dp(3)); setLetterSpacing(.08f); }
        else setShadowLayer(dp(7), 0, 0, Color.argb(150, 90, 90, 255));
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (w <= 0 || h <= 0) return;
        if (!badge) { neon = new LinearGradient(0, 0, w * 1.5f, 0, NEON, null, Shader.TileMode.REPEAT); return; }
        bounds.set(0, 0, w, h); clip.reset(); clip.addRoundRect(bounds, h / 2.6f, h / 2.6f, Path.Direction.CW);
        paint.setShader(new LinearGradient(0, 0, w, h, GOLD, null, Shader.TileMode.CLAMP));
        gleam = new LinearGradient(0, 0, w * .45f, h * .35f, new int[]{Color.argb(0, 255, 255, 255), Color.argb(215, 255, 255, 255), Color.argb(0, 255, 255, 255)}, null, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (!badge) {
            if (neon != null) { matrix.setTranslate(getWidth() * 1.5f * phase, 0); neon.setLocalMatrix(matrix); getPaint().setShader(neon); }
            super.onDraw(canvas); return;
        }
        // TextView قد يزيح اللوحة أفقياً مع النص العربي، فنرسم الخلفية نسبةً لمكان الظهور.
        canvas.save(); canvas.translate(getScrollX(), getScrollY()); canvas.drawPath(clip, paint); canvas.restore();
        super.onDraw(canvas);
        if (gleam != null && phase < .5f) {
            matrix.setTranslate(getWidth() * (phase * 2 * 1.6f - .5f), 0); gleam.setLocalMatrix(matrix); shine.setShader(gleam);
            canvas.save(); canvas.translate(getScrollX(), getScrollY()); canvas.drawPath(clip, shine); canvas.restore();
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        animator = ValueAnimator.ofFloat(0f, 1f); animator.setDuration(badge ? 2600 : 5200); animator.setRepeatCount(ValueAnimator.INFINITE); animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            phase = (Float) a.getAnimatedValue();
            if (badge) { float pulse = 1f + .035f * (float) Math.sin(phase * 2 * Math.PI); setScaleX(pulse); setScaleY(pulse); }
            invalidate();
        });
        animator.start();
    }

    @Override protected void onDetachedFromWindow() { if (animator != null) animator.cancel(); animator = null; super.onDetachedFromWindow(); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
