package com.iosisland.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.View;

/**
 * عدسة الزجاج (محاكاة بصرية، ليست انكساراً ضوئياً حقيقياً): داخل أسطح الزجاج تُرسم لقطة الخلفية بتمويه أخف
 * مع إزاحة خفيفة عند الحواف فقط. هذا الصنف خالٍ من أي نوع يتطلب أندرويد 13، وكل ما يحتاجه موجود في LensImpl
 * الذي لا يُلمس إلا بعد التحقق من الإصدار؛ فلا يتأثر التشغيل على الأجهزة الأقدم.
 */
final class GlassLens {
    static volatile boolean active;      // تُضبط من مركز التحكم عند كل فتح
    static volatile boolean ready;       // الصور والشادر جاهزان
    static volatile boolean broken;      // فشل الشادر/الرسم في هذه الجلسة
    private static Context app;
    private static volatile Object key;  // الصورة المموّهة التي بُنيت منها صورة العدسة

    private GlassLens() { }

    static boolean supported() { return Build.VERSION.SDK_INT >= 33 && !broken; }

    static void init(Context c) { app = c.getApplicationContext(); }

    /** يُنفَّذ في خيط خلفي: يبني صورة التمويه الخفيف ويختبر ترجمة الشادر */
    static synchronized void prepare(Context c) {
        if (!supported()) return;
        try {
            Drawable softD = Util.blurredWallpaper(c);
            if (!(softD instanceof BitmapDrawable)) { ready = false; return; }
            Bitmap soft = ((BitmapDrawable) softD).getBitmap();
            if (ready && key == soft) return;
            if (!LensImpl.selfTest()) { fail("shader", null); return; }
            Drawable wp = Util.wallpaper(c);
            if (wp == null) { ready = false; return; }
            DisplayMetrics dm = c.getResources().getDisplayMetrics();
            int lw = Math.max(24, dm.widthPixels / 6), lh = Math.max(24, dm.heightPixels / 6);
            Bitmap sharp = Bitmap.createBitmap(lw, lh, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(sharp);
            int iw = Math.max(1, wp.getIntrinsicWidth()), ih = Math.max(1, wp.getIntrinsicHeight());
            float sc = Math.max(lw / (float) iw, lh / (float) ih);
            int w2 = Math.round(iw * sc), h2 = Math.round(ih * sc);
            wp.setBounds((lw - w2) / 2, (lh - h2) / 2, (lw - w2) / 2 + w2, (lh - h2) / 2 + h2);
            wp.draw(cv);
            Util.boxBlur(sharp, 2, 2);          // ≈ 12 بكسل على الشاشة (الخلفية الخارجية ≈ 45)
            LensImpl.setBitmaps(sharp, soft);
            key = soft;
            ready = true;
        } catch (Throwable t) {
            ready = false;
        }
    }

    /** تعطيل تلقائي عند أي فشل: يعود المظهر إلى ما قبل العدسة */
    static void fail(String why, Throwable t) {
        broken = true;
        active = false;
        ready = false;
        try {
            if (app != null) Util.prefs(app).edit().putBoolean("ccLens", false)
                    .putBoolean("ccLensCrash", true).apply();
        } catch (Throwable e) { }
    }

    /** غلاف لا يلمس LensImpl إلا على أندرويد 13+ */
    static final class Holder {
        private Object impl;

        Holder() {
            if (Build.VERSION.SDK_INT >= 33) impl = LensImpl.create();
        }

        void draw(Canvas c, RectF r, float rad, View host) {
            if (impl == null || host == null) return;
            try {
                ((LensImpl) impl).draw(c, r, rad, host);
            } catch (Throwable t) {
                fail("draw", t);
            }
        }
    }

    static Holder holder() {
        if (!ready || broken) return null;
        try {
            Holder h = new Holder();
            return h.impl != null ? h : null;
        } catch (Throwable t) {
            fail("holder", t);
            return null;
        }
    }
}
