package com.iosisland.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;

/**
 * «مادة زجاج متقدمة» (تجريبية، تُفعَّل بمفتاح ccGlassPro). المرحلة الأولى: نمط «بدون خلفية» فقط.
 * هذا الصنف خالٍ من أي نوع يتطلب أندرويد 13؛ كل ما يحتاجه في MaterialImpl ولا يُلمس إلا بعد التحقق من الإصدار.
 * أي فشل (تجميع الشادر أو الرسم) يعطّل المادة ويعيد الرسم القديم دون أن يتأثر التطبيق.
 */
final class GlassMaterial {
    // ألوان خلفية «بدون خلفية»: متوسطها #1C1C24 تقريباً (يستعملها ControlCenter والشادر معاً)
    static final int BG_TOP = 0xFF21212A, BG_BOT = 0xFF17171E;

    static volatile boolean active;
    static volatile boolean ready;
    static volatile boolean broken;
    private static Context app;

    private GlassMaterial() { }

    static boolean supported() { return Build.VERSION.SDK_INT >= 33 && !broken; }

    static void init(Context c) { app = c.getApplicationContext(); }

    /** خيط خلفي: يتحقق من تجميع الشادر مرة واحدة */
    static synchronized void prepare() {
        if (!supported() || ready) return;
        try {
            ready = MaterialImpl.selfTest();
            if (!ready) fail();
        } catch (Throwable t) {
            fail();
        }
    }

    static void fail() {
        broken = true;
        active = false;
        ready = false;
        try {
            if (app != null) Util.prefs(app).edit().putBoolean("ccGlassPro", false)
                    .putBoolean("ccGlassProCrash", true).apply();
        } catch (Throwable e) { }
    }

    static final class Holder {
        private Object impl;

        Holder() {
            if (Build.VERSION.SDK_INT >= 33) impl = MaterialImpl.create();
        }

        /** true إن رُسمت المادة؛ false يعني أن على Glass رسم المظهر القديم */
        boolean draw(Canvas c, RectF r, float rad, View host, float strength) {
            if (impl == null) return false;
            try {
                ((MaterialImpl) impl).draw(c, r, rad, host, strength);
                return true;
            } catch (Throwable t) {
                fail();
                return false;
            }
        }
    }

    static Holder holder() {
        if (!ready || broken) return null;
        try {
            Holder h = new Holder();
            return h.impl != null ? h : null;
        } catch (Throwable t) {
            fail();
            return null;
        }
    }
}
