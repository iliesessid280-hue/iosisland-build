package com.iosisland.app;

import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

/**
 * تمويه حركي لمركز التحكم (من ضبابي إلى حاد عند الفتح، والعكس عند الإغلاق).
 * - يعمل على أندرويد 12+ (API 31) فقط عبر RenderEffect؛ ما دونه لا يفعل شيئاً (الحركة الأساسية تعمل بدونه).
 * - المستويات مقسّمة إلى خطوات قليلة وتُخزَّن مسبقاً: لا تُنشأ كائنات جديدة أثناء الإطارات.
 * - المستوى 0 يزيل التأثير تماماً فلا تبقى أي كلفة رسم بعد الاستقرار.
 */
final class GlassFx {
    static final int LEVELS = 5;

    private final Object[] cache = new Object[LEVELS + 1];
    private final float step;
    private int cur;

    GlassFx(float stepPx) { step = stepPx; }

    static boolean supported() { return Build.VERSION.SDK_INT >= 31; }

    /** يُستدعى عند بناء لوحة جديدة (التأثير السابق كان على لوحة قديمة) */
    void forget() { cur = 0; }

    void set(View v, int level) {
        if (level == cur || !supported()) return;
        cur = level;
        try {
            if (level <= 0) {
                v.setRenderEffect(null);
            } else {
                if (cache[level] == null) {
                    float r = level * step;
                    cache[level] = RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL);
                }
                v.setRenderEffect((RenderEffect) cache[level]);
            }
        } catch (Throwable t) { }
    }
}
