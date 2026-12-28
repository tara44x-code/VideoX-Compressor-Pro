package com.mohannadsatlink.videox;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** ضغط الصور بنفس مستويات الفيديو. الناتج بلا بيانات موقع أو كاميرا. */
final class ImageCompressor {
    private ImageCompressor() {}

    static File compress(Context context, Uri uri, File dir, FrameMath.Level level, boolean webp) throws Exception {
        Storage.Meta meta = Storage.meta(context, uri);
        BitmapFactory.Options options = new BitmapFactory.Options(); options.inJustDecodeBounds = true;
        try (InputStream in = open(context, uri)) { BitmapFactory.decodeStream(in, null, options); }
        if (options.outWidth <= 0) throw new IllegalArgumentException("تعذر قراءة الصورة: " + meta.name);
        int maxEdge = level == FrameMath.Level.HIGH ? 1600 : level == FrameMath.Level.MEDIUM ? 2560 : 6000, longest = Math.max(options.outWidth, options.outHeight);
        options.inJustDecodeBounds = false; options.inSampleSize = 1;
        while (longest / (options.inSampleSize * 2) >= maxEdge) options.inSampleSize *= 2;
        Bitmap image;
        try (InputStream in = open(context, uri)) { image = BitmapFactory.decodeStream(in, null, options); }
        if (image == null) throw new IllegalArgumentException("صيغة الصورة غير مدعومة: " + meta.name);
        image = upright(image, orientation(context, uri), maxEdge);
        if (!webp && image.hasAlpha()) { Bitmap flat = Bitmap.createBitmap(image.getWidth(), image.getHeight(), Bitmap.Config.ARGB_8888); Canvas canvas = new Canvas(flat); canvas.drawColor(Color.WHITE); canvas.drawBitmap(image, 0, 0, null); image.recycle(); image = flat; }
        int quality = level == FrameMath.Level.HIGH ? 60 : level == FrameMath.Level.MEDIUM ? 75 : 88;
        byte[] data = encode(image, webp, quality);
        // صورة مضغوطة أصلاً قد تكبر، فننزل بالجودة حتى تصغر.
        while (meta.size > 0 && data.length >= meta.size * 95 / 100 && quality > 45) { quality -= 12; data = encode(image, webp, quality); }
        image.recycle();
        File output = new File(dir, Storage.safeName(meta.name) + "_VideoX_" + System.currentTimeMillis() + (webp ? ".webp" : ".jpg"));
        try (FileOutputStream out = new FileOutputStream(output)) { out.write(data); }
        return output;
    }

    /** غلاف مربع لملفات الصوت من لقطة أو صورة. */
    static void cover(Bitmap source, File output) throws Exception {
        int side = Math.min(source.getWidth(), source.getHeight());
        Bitmap square = Bitmap.createBitmap(source, (source.getWidth() - side) / 2, (source.getHeight() - side) / 2, side, side), scaled = Bitmap.createScaledBitmap(square, Math.min(700, side), Math.min(700, side), true);
        try (FileOutputStream out = new FileOutputStream(output)) { scaled.compress(Bitmap.CompressFormat.JPEG, 88, out); }
    }

    static Bitmap load(Context context, Uri uri, int maxEdge) throws Exception {
        BitmapFactory.Options options = new BitmapFactory.Options(); options.inJustDecodeBounds = true;
        try (InputStream in = open(context, uri)) { BitmapFactory.decodeStream(in, null, options); }
        options.inJustDecodeBounds = false; options.inSampleSize = 1; while (Math.max(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= maxEdge) options.inSampleSize *= 2;
        Bitmap image; try (InputStream in = open(context, uri)) { image = BitmapFactory.decodeStream(in, null, options); }
        if (image == null) throw new IllegalArgumentException("تعذر قراءة الصورة");
        return upright(image, orientation(context, uri), maxEdge);
    }

    private static byte[] encode(Bitmap image, boolean webp, int quality) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); image.compress(webp ? Bitmap.CompressFormat.WEBP : Bitmap.CompressFormat.JPEG, quality, out); return out.toByteArray();
    }

    private static InputStream open(Context context, Uri uri) throws Exception { InputStream in = context.getContentResolver().openInputStream(uri); if (in == null) throw new IllegalArgumentException("تعذر فتح الصورة"); return in; }

    private static int orientation(Context context, Uri uri) {
        try (InputStream in = open(context, uri)) { return new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL); }
        catch (Exception e) { return ExifInterface.ORIENTATION_NORMAL; }
    }

    private static Bitmap upright(Bitmap image, int orientation, int maxEdge) {
        Matrix matrix = new Matrix(); float scale = Math.min(1f, maxEdge / (float) Math.max(image.getWidth(), image.getHeight())); matrix.setScale(scale, scale);
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_180: matrix.postRotate(180); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: matrix.postScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: matrix.postRotate(90); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_90: matrix.postRotate(90); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: matrix.postRotate(270); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_270: matrix.postRotate(270); break;
            default: if (scale == 1f) return image;
        }
        Bitmap result = Bitmap.createBitmap(image, 0, 0, image.getWidth(), image.getHeight(), matrix, true);
        if (result != image) image.recycle();
        return result;
    }
}
