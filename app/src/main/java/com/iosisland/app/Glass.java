package com.iosisland.app;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.animation.DecelerateInterpolator;

/**
 * مادة «الزجاج» لمركز التحكم: لون أساسي شبه شفاف + لمعة تدرّجية من الأعلى + حافة رفيعة مضيئة (hairline).
 * تتغير الحالة (مطفأ/مفعّل) بانتقال لوني ناعم بدل التبديل الفوري. لا تعتمد على أي مكتبة.
 */
public class Glass extends Drawable {

    private final float radius;            // بالبكسل؛ سالب = كبسولة/دائرة كاملة
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgeP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final RectF er = new RectF();
    private final ArgbEvaluator ev = new ArgbEvaluator();
    private int fillC;
    private float sheenA;
    private int tgtFill;
    private float tgtSheen;
    private ValueAnimator va;
    private float edgeW = 2f;

    public Glass(float radiusPx, int fill, float sheen) {
        radius = radiusPx;
        fillC = tgtFill = fill;
        sheenA = tgtSheen = sheen;
        edgeP.setStyle(Paint.Style.STROKE);
    }

    /** يغيّر اللون واللمعة، مع انتقال ناعم إن طُلب */
    public void set(int fill, float sheen, boolean animate) {
        if (fill == tgtFill && sheen == tgtSheen) return;
        tgtFill = fill;
        tgtSheen = sheen;
        if (va != null) { va.cancel(); va = null; }
        if (!animate || getBounds().isEmpty()) {
            fillC = fill;
            sheenA = sheen;
            invalidateSelf();
            return;
        }
        final int f0 = fillC;
        final float s0 = sheenA;
        final int f1 = fill;
        final float s1 = sheen;
        va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(260);
        va.setInterpolator(new DecelerateInterpolator(1.4f));
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                float t = (Float) a.getAnimatedValue();
                fillC = (Integer) ev.evaluate(t, f0, f1);
                sheenA = s0 + (s1 - s0) * t;
                invalidateSelf();
            }
        });
        va.start();
    }

    @Override
    protected void onBoundsChange(Rect b) {
        float h = b.height();
        edgeW = Math.max(1f, Math.min(b.width(), b.height()) / 120f);
        edgeP.setStrokeWidth(edgeW);
        // لمعة: أبيض أعلى → شبه معدوم أسفل
        sheenP.setShader(new LinearGradient(0, b.top, 0, b.top + h,
                new int[]{0x26FFFFFF, 0x0AFFFFFF, 0x04FFFFFF}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        // حافة: مضيئة في الأعلى، خافتة بالوسط، وانعكاس خفيف بالأسفل
        edgeP.setShader(new LinearGradient(0, b.top, 0, b.top + h,
                new int[]{0x66FFFFFF, 0x12FFFFFF, 0x26FFFFFF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        r.set(b);
        float rad = radius < 0 ? Math.min(r.width(), r.height()) / 2f
                : Math.min(radius, Math.min(r.width(), r.height()) / 2f);
        if ((fillC >>> 24) > 0) {
            fillP.setColor(fillC);
            c.drawRoundRect(r, rad, rad, fillP);
        }
        if (sheenA > 0.01f) {
            sheenP.setAlpha(Math.round(255 * Math.min(1f, sheenA)));
            c.drawRoundRect(r, rad, rad, sheenP);
        }
        er.set(r);
        er.inset(edgeW / 2f, edgeW / 2f);
        edgeP.setAlpha(Math.round(255 * (0.45f + 0.55f * Math.min(1f, sheenA))));
        c.drawRoundRect(er, Math.max(0, rad - edgeW / 2f), Math.max(0, rad - edgeW / 2f), edgeP);
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter cf) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
