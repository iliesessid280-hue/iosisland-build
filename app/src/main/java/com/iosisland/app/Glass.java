package com.iosisland.app;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.view.animation.DecelerateInterpolator;

/**
 * مادة «الزجاج السائل» (محاكاة بصرية بالتدرجات، وليست انكساراً ضوئياً حقيقياً):
 *  1) تعبئة شبه شفافة تتأثر قليلاً بلون الخلفية (GlassTheme)
 *  2) لمعة سطحية خفيفة من الأعلى
 *  3) تظليل داخلي نظيف في الثلث السفلي (≈7٪ كحد أقصى) يعطي سماكة
 *  4) حلقة إضاءة داخلية ناعمة + حافة رفيعة اتجاهية: لمعة رئيسية عند الزاوية العلوية اليسرى،
 *     وثانوية أضعف عند السفلية اليمنى (مثل انعكاس الضوء على حافة عدسة)
 * كل التدرجات تُنشأ مرة واحدة عند تغيّر الحجم؛ draw() لا ينشئ كائنات. الواجهة العامة بلا تغيير.
 */
public class Glass extends Drawable {

    private final float radius;            // بالبكسل؛ سالب = كبسولة/دائرة كاملة
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadeP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final RectF er = new RectF();
    private final ArgbEvaluator ev = new ArgbEvaluator();
    private int fillC;
    private float sheenA;
    private int tgtFill;
    private float tgtSheen;
    private ValueAnimator va;
    private float edgeW = 1f;

    public Glass(float radiusPx, int fill, float sheen) {
        radius = radiusPx;
        fillC = tgtFill = fill;
        sheenA = tgtSheen = sheen;
        rimP.setStyle(Paint.Style.STROKE);
        glowP.setStyle(Paint.Style.STROKE);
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
        float w = b.width(), h = b.height();
        float m = Math.min(w, h);
        edgeW = Math.max(1f, Math.min(2f, m / 100f));
        rimP.setStrokeWidth(edgeW);
        glowP.setStrokeWidth(edgeW * 1.8f);

        sheenP.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                new int[]{0x22FFFFFF, 0x08FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        // تظليل داخلي: شفاف حتى 62٪ ثم يصل إلى ≈7٪ أسود في الأسفل فقط
        shadeP.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                new int[]{0x00000000, 0x00000000, 0x12000000}, new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        // إضاءة اتجاهية حول الحافة: 0 = يمين، والزيادة مع عقارب الساعة (225° = أعلى اليسار، 45° = أسفل اليمين)
        Shader sweep = new SweepGradient(b.exactCenterX(), b.exactCenterY(),
                new int[]{0x22FFFFFF, 0x4CFFFFFF, 0x18FFFFFF, 0x2CFFFFFF, 0xB0FFFFFF, 0x6AFFFFFF, 0x2AFFFFFF, 0x22FFFFFF},
                new float[]{0f, 0.125f, 0.25f, 0.5f, 0.625f, 0.75f, 0.875f, 1f});
        rimP.setShader(sweep);
        glowP.setShader(sweep);
    }

    /** التعبئة المعروضة: الشفافة البيضاء تتأثر بلون الخلفية وبمعامل التباين؛ الألوان المصمتة (نشطة) كما هي */
    private int display(int c) {
        int a = c >>> 24;
        if (a >= 0xF0 || (c & 0xFFFFFF) != 0xFFFFFF) return c;
        int aa = Math.round(a * GlassTheme.fillScale);
        float t = GlassTheme.tint;
        if (t <= 0.001f) return (aa << 24) | 0xFFFFFF;
        int ac = GlassTheme.accent;
        int rr = Math.round(255 + (Color.red(ac) - 255) * t);
        int gg = Math.round(255 + (Color.green(ac) - 255) * t);
        int bb = Math.round(255 + (Color.blue(ac) - 255) * t);
        return Color.argb(aa, rr, gg, bb);
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        r.set(b);
        float rad = radius < 0 ? Math.min(r.width(), r.height()) / 2f
                : Math.min(radius, Math.min(r.width(), r.height()) / 2f);
        int fc = display(fillC);
        if ((fc >>> 24) > 0) {
            fillP.setColor(fc);
            c.drawRoundRect(r, rad, rad, fillP);
        }
        float s = Math.min(1f, sheenA);
        if (s > 0.01f) {
            int a = Math.round(255 * s);
            sheenP.setAlpha(a);
            c.drawRoundRect(r, rad, rad, sheenP);
            shadeP.setAlpha(a);
            c.drawRoundRect(r, rad, rad, shadeP);
        }
        float k = 0.45f + 0.55f * s;
        // حلقة إضاءة داخلية ناعمة (إحساس سماكة الزجاج)
        float in2 = edgeW + edgeW * 0.9f;
        er.set(r);
        er.inset(in2, in2);
        glowP.setAlpha(Math.round(255 * 0.30f * k));
        float r2 = Math.max(0f, rad - in2);
        c.drawRoundRect(er, r2, r2, glowP);
        // الحافة الاتجاهية الرفيعة
        er.set(r);
        er.inset(edgeW / 2f, edgeW / 2f);
        rimP.setAlpha(Math.round(255 * k));
        float r1 = Math.max(0f, rad - edgeW / 2f);
        c.drawRoundRect(er, r1, r1, rimP);
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter cf) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
