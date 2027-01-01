package com.mohannadsatlink.videox;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** رسومات الشاشة الرئيسية: بطاقة نيون بزوايا مشطوفة، وزر مضيء، وخط متوهج، وخلفية بموجات. */
final class NeonFrame extends Drawable {
    static final int CYAN = Color.rgb(40, 200, 255), BLUE = Color.rgb(70, 110, 255), VIOLET = Color.rgb(150, 85, 255), PINK = Color.rgb(235, 90, 245), TEAL = Color.rgb(30, 215, 205);
    private static final int CARD = 0, WIDE = 1, PILL = 2, LINE = 3, PAGE = 4;
    private final int kind, first, second; private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final Path path = new Path();
    private final Paint copy = new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap cache; private int cachedWidth, cachedHeight;

    private NeonFrame(int kind, int first, int second, float density) { this.kind = kind; this.first = first; this.second = second; this.density = density; }
    static NeonFrame card(int first, int second, float density) { return new NeonFrame(CARD, first, second, density); }
    /** بطاقة عريضة بنقشة سداسية عند الطرفين. */
    static NeonFrame wide(int first, int second, float density) { return new NeonFrame(WIDE, first, second, density); }
    static NeonFrame pill(float density) { return new NeonFrame(PILL, CYAN, VIOLET, density); }
    static NeonFrame line(float density) { return new NeonFrame(LINE, CYAN, VIOLET, density); }
    static NeonFrame page(float density) { return new NeonFrame(PAGE, CYAN, VIOLET, density); }

    /** يُرسم التوهج مرة واحدة ويُحفظ صورة. بدونها يعاد رسم كل الطبقات مع كل حركة للاسم المتحرك. */
    @Override public void draw(Canvas canvas) {
        Rect b = getBounds(); int w = b.width(), h = b.height(); if (w <= 0 || h <= 0) return;
        if (cache == null || cachedWidth != w || cachedHeight != h) {
            // خلفية الصفحة ناعمة وطويلة، فيكفيها نصف الدقة وربع الذاكرة.
            float scale = kind == PAGE ? .5f : 1f; cache = Bitmap.createBitmap(Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), Bitmap.Config.ARGB_8888); cachedWidth = w; cachedHeight = h;
            Canvas c = new Canvas(cache); c.scale(cache.getWidth() / (float) w, cache.getHeight() / (float) h);
            if (kind == PAGE) page(c, w, h); else if (kind == LINE) line(c, w, h); else if (kind == PILL) pill(c, w, h); else card(c, w, h);
        }
        canvas.drawBitmap(cache, null, b, copy);
    }

    private void card(Canvas c, float w, float h) {
        float inset = dp(3), cut = Math.min(dp(15), h * .2f); outline(inset, cut, w, h);
        fill(new LinearGradient(0, 0, w, h, new int[]{mix(first, .25f), Color.rgb(8, 11, 34), mix(second, .20f)}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP)); c.drawPath(path, paint);
        c.save(); c.clipPath(path);
        fill(new RadialGradient(w * .5f, h, Math.max(1, w * .45f), new int[]{alpha(second, 80), alpha(second, 0)}, null, Shader.TileMode.CLAMP)); c.drawRect(0, 0, w, h, paint);
        if (kind == WIDE) { honeycomb(c, 0, h * .45f, h, second); honeycomb(c, w, h * .55f, h, first); outline(inset, cut, w, h); /* النقشة تستعمل نفس المسار */ }
        c.restore();
        LinearGradient edge = new LinearGradient(0, 0, w, h, new int[]{first, mix(first, .62f), mix(second, .7f), second}, new float[]{0, .4f, .68f, 1}, Shader.TileMode.CLAMP);
        stroke(edge, dp(6), 38); c.drawPath(path, paint); stroke(edge, dp(3.4f), 72); c.drawPath(path, paint); stroke(edge, dp(1.4f), 255); c.drawPath(path, paint);
        // لمعة على الزاويتين المتقابلتين وعلى منتصف الحافة السفلى
        stroke(null, dp(1.9f), 220); paint.setColor(light(first)); path.reset(); path.moveTo(inset, inset + cut * 1.5f); path.lineTo(inset, inset + cut); path.lineTo(inset + cut, inset); path.lineTo(inset + cut * 2.3f, inset); c.drawPath(path, paint);
        paint.setColor(light(second)); path.reset(); path.moveTo(w - inset, h - inset - cut * 1.5f); path.lineTo(w - inset, h - inset - cut); path.lineTo(w - inset - cut, h - inset); path.lineTo(w - inset - cut * 2.3f, h - inset); c.drawPath(path, paint);
        fill(new LinearGradient(w * .25f, 0, w * .75f, 0, new int[]{alpha(second, 0), light(second), alpha(second, 0)}, null, Shader.TileMode.CLAMP)); c.drawRect(w * .25f, h - inset - dp(1), w * .75f, h - inset + dp(1), paint);
    }

    private void outline(float i, float cut, float w, float h) {
        path.reset(); path.moveTo(i + cut, i); path.lineTo(w - i - cut, i); path.lineTo(w - i, i + cut); path.lineTo(w - i, h - i - cut); path.lineTo(w - i - cut, h - i); path.lineTo(i + cut, h - i); path.lineTo(i, h - i - cut); path.lineTo(i, i + cut); path.close();
    }

    private void honeycomb(Canvas c, float cx, float cy, float h, int color) {
        float r = h * .085f, dx = r * 1.732f, dy = r * 1.5f; stroke(null, dp(.8f), 255);
        for (int row = -4; row <= 4; row++) for (int column = -5; column <= 5; column++) {
            float x = cx + column * dx + (row & 1) * dx / 2, y = cy + row * dy, far = (float) Math.hypot(x - cx, y - cy) / (h * .8f); if (far >= 1) continue;
            paint.setColor(alpha(color, (int) (70 * (1 - far)))); path.reset();
            for (int k = 0; k < 6; k++) { double angle = Math.PI / 3 * k + Math.PI / 6; float px = x + r * .92f * (float) Math.cos(angle), py = y + r * .92f * (float) Math.sin(angle); if (k == 0) path.moveTo(px, py); else path.lineTo(px, py); } path.close(); c.drawPath(path, paint);
        }
    }

    private void pill(Canvas c, float w, float h) {
        float i = dp(3), r = Math.min(dp(22), h / 2 - i); android.graphics.RectF box = new android.graphics.RectF(i, i, w - i, h - i);
        fill(new LinearGradient(0, 0, w, 0, new int[]{Color.rgb(0, 150, 235), Color.rgb(8, 72, 205), Color.rgb(10, 44, 150)}, null, Shader.TileMode.CLAMP)); c.drawRoundRect(box, r, r, paint);
        LinearGradient edge = new LinearGradient(0, 0, w, h, new int[]{Color.rgb(90, 225, 255), BLUE, VIOLET}, null, Shader.TileMode.CLAMP);
        stroke(edge, dp(6), 50); c.drawRoundRect(box, r, r, paint); stroke(edge, dp(1.8f), 255); c.drawRoundRect(box, r, r, paint);
        fill(new LinearGradient(w * .2f, 0, w * .8f, 0, new int[]{alpha(Color.WHITE, 0), alpha(Color.WHITE, 170), alpha(Color.WHITE, 0)}, null, Shader.TileMode.CLAMP)); c.drawRect(w * .2f, i, w * .8f, i + dp(1.2f), paint);
    }

    private void line(Canvas c, float w, float h) {
        float y = h / 2; fill(new LinearGradient(0, 0, w, 0, new int[]{alpha(BLUE, 0), BLUE, Color.rgb(170, 240, 255), VIOLET, alpha(VIOLET, 0)}, null, Shader.TileMode.CLAMP));
        paint.setAlpha(60); c.drawRect(0, y - dp(2), w, y + dp(2), paint); paint.setAlpha(255); c.drawRect(0, y - dp(.7f), w, y + dp(.7f), paint);
    }

    private void page(Canvas c, float w, float h) {
        fill(new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(5, 9, 20), Color.rgb(5, 9, 34), Color.rgb(3, 6, 20)}, null, Shader.TileMode.CLAMP)); c.drawRect(0, 0, w, h, paint);
        for (int k = 0; k < 9; k++) {
            wave(c, -w * .05f, dp(30 + k * 5), w * .34f, -dp(34 + k * 2), k, CYAN, BLUE);
            wave(c, w * 1.05f, dp(18 + k * 6), w * .62f, dp(60 + k * 3), k, VIOLET, CYAN);
            wave(c, -w * .05f, h - dp(44 - k * 4), w * 1.05f, h - dp(26 - k * 3), k, CYAN, VIOLET);
        }
    }
    private void wave(Canvas c, float x1, float y1, float x2, float y2, int k, int from, int to) {
        float mid = (x1 + x2) / 2, bend = dp(26 + k * 2); path.reset(); path.moveTo(x1, y1); path.cubicTo(mid, y1 - bend, mid, y2 + bend, x2, y2);
        stroke(new LinearGradient(x1, 0, x2, 0, new int[]{alpha(from, 150), alpha(to, 90), alpha(to, 0)}, null, Shader.TileMode.CLAMP), dp(k == 0 ? 1.4f : .7f), k == 0 ? 220 : 120 - k * 10); c.drawPath(path, paint);
    }

    private void fill(Shader shader) { paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE); paint.setAlpha(255); paint.setShader(shader); }
    private void stroke(Shader shader, float width, int alpha) { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(width); paint.setColor(Color.WHITE); paint.setAlpha(alpha); paint.setShader(shader); }
    private static int mix(int color, float amount) { float rest = 1 - amount; return Color.rgb((int) (Color.red(color) * amount + 7 * rest), (int) (Color.green(color) * amount + 10 * rest), (int) (Color.blue(color) * amount + 32 * rest)); }
    private static int light(int color) { return Color.rgb((Color.red(color) + 255) / 2, (Color.green(color) + 255) / 2, 255); }
    private static int alpha(int color, int value) { return Color.argb(Math.max(0, value), Color.red(color), Color.green(color), Color.blue(color)); }
    private float dp(float value) { return value * density; }
    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
