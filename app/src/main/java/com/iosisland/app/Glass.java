package com.iosisland.app;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.view.View;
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
    private final Paint bevelP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bulgeP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float glowDepth = 4f;
    private GlassLens.Holder lens;
    private GlassMaterial.Holder mat;
    // ملفات المادة للأنماط غير المشوشة (تُبنى كسولاً؛ وضع المشوشة لا يلمسها إطلاقاً)
    private final Paint darkP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lightP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hairP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int altKey;
    private static final float[] ALT_VEIL = {1f, 0.80f, 0.90f, 0.60f};
    private static final float[] ALT_SHEEN = {1f, 1.25f, 1.15f, 1.10f};
    private static final float[] ALT_RIM = {1f, 1.12f, 1.00f, 1.10f};
    private static final float[] ALT_SHADE = {1f, 1.00f, 1.00f, 1.40f};
    private static final int RINGS = 6;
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
        bevelP.setStyle(Paint.Style.STROKE);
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
        bevelP.setStrokeWidth(edgeW * 2.2f);
        glowDepth = Math.max(3f, Math.min(9f, m * 0.05f));     // عمق انتشار ضوء الحافة نحو الداخل (≈ 5٪ من أصغر بُعد)

        // لمعة سطحية خفيفة (جزء من الإحساس بالانحناء صار في bulge)
        sheenP.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                new int[]{0x1CFFFFFF, 0x06FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        // انتفاخ: ضوء واسع جداً وناعم قرب الزاوية العلوية اليسرى يوحي بانحناء السطح (حد أقصى 10٪)
        bulgeP.setShader(new RadialGradient(b.left + w * 0.30f, b.top + h * 0.22f, Math.max(w, h) * 0.95f,
                new int[]{0x1AFFFFFF, 0x0CFFFFFF, 0x03FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.35f, 0.7f, 1f},
                Shader.TileMode.CLAMP));
        // تظليل داخلي بمنحنى متدرّج (يبدأ عند 50٪ ويصل ≈7٪ كحد أقصى في الأسفل)
        shadeP.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                new int[]{0x00000000, 0x00000000, 0x07000000, 0x12000000}, new float[]{0f, 0.5f, 0.78f, 1f},
                Shader.TileMode.CLAMP));
        // حافة اتجاهية رفيعة: 0 = يمين، والزيادة مع عقارب الساعة (225° = أعلى اليسار، 45° = أسفل اليمين)
        float cx = b.exactCenterX(), cy = b.exactCenterY();
        rimP.setShader(new SweepGradient(cx, cy,
                new int[]{0x30FFFFFF, 0x58FFFFFF, 0x28FFFFFF, 0x38FFFFFF, 0xB0FFFFFF, 0x6AFFFFFF, 0x38FFFFFF, 0x30FFFFFF},
                new float[]{0f, 0.125f, 0.25f, 0.5f, 0.625f, 0.75f, 0.875f, 1f}));
        // ضوء الحافة نحو الداخل: نفس الاتجاه لكن بذروة أخفض كي لا يتضاعف الإبراز عند الزاوية
        glowP.setShader(new SweepGradient(cx, cy,
                new int[]{0x30FFFFFF, 0x50FFFFFF, 0x28FFFFFF, 0x38FFFFFF, 0x70FFFFFF, 0x50FFFFFF, 0x38FFFFFF, 0x30FFFFFF},
                new float[]{0f, 0.125f, 0.25f, 0.5f, 0.625f, 0.75f, 0.875f, 1f}));
        // حافة داكنة مقابلة (أسفل/يمين) بحد أقصى 8٪: تكمل إحساس سماكة الحافة المضاءة
        bevelP.setShader(new SweepGradient(cx, cy,
                new int[]{0x06000000, 0x14000000, 0x10000000, 0x04000000, 0x00000000, 0x00000000, 0x06000000},
                new float[]{0f, 0.125f, 0.25f, 0.375f, 0.5f, 0.9f, 1f}));
    }

    /** التعبئة المعروضة: الشفافة البيضاء تتأثر بلون الخلفية وبمعامل التباين؛ الألوان المصمتة (نشطة) كما هي */
    private int display(int c) {
        int a = c >>> 24;
        if (a >= 0xF0 || (c & 0xFFFFFF) != 0xFFFFFF) return c;
        int pf = GlassTheme.profile;
        if (pf != 0) {
            // ملف مستقل: حجاب أخف؛ التلوين من الخلفية فقط في «واضحة» (لأن الصورة هي نفسها)، وبلا تلوين في الباقي
            int ab = Math.round(a * ALT_VEIL[pf]);
            float tt = GlassTheme.tint;
            if (pf != 1 || tt <= 0.001f) return (ab << 24) | 0xFFFFFF;
            int ac2 = GlassTheme.accent;
            return Color.argb(ab, Math.round(255 + (Color.red(ac2) - 255) * tt),
                    Math.round(255 + (Color.green(ac2) - 255) * tt), Math.round(255 + (Color.blue(ac2) - 255) * tt));
        }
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
        // المادة المتقدمة (تجريبية، «بدون خلفية» فقط): تحلّ محل الرسم القديم للزجاج الشفاف الأبيض
        if (GlassTheme.profile == 2 && GlassMaterial.active && (fillC & 0xFFFFFF) == 0xFFFFFF
                && (fc >>> 24) < 0xF0 && c.isHardwareAccelerated()) {
            if (mat == null) mat = GlassMaterial.holder();
            Callback cbm = getCallback();
            if (mat != null && cbm instanceof View) {
                float kk = Math.max(0.5f, Math.min(1.3f, (fillC >>> 24) / 77f));
                if (mat.draw(c, r, rad, (View) cbm, kk)) return;
            }
        }
        // عدسة الخلفية (إن كانت مفعّلة): تُرسم تحت الحجاب، وتُتخطى تحت الألوان المصمتة
        if (GlassLens.active && (fc >>> 24) < 0xF0 && c.isHardwareAccelerated()) {
            if (lens == null) lens = GlassLens.holder();
            Callback cb = getCallback();
            if (lens != null && cb instanceof View) lens.draw(c, r, rad, (View) cb);
        }
        if ((fc >>> 24) > 0) {
            fillP.setColor(fc);
            c.drawRoundRect(r, rad, rad, fillP);
        }
        float s = Math.min(1f, sheenA);
        int pf = GlassTheme.profile;
        boolean alt = pf != 0 && (fc >>> 24) < 0xF0;
        float dp = alt ? (pf == 2 ? 0.85f : pf == 3 ? 1f : GlassTheme.depth) : GlassTheme.depth;
        float sm = alt ? ALT_SHEEN[pf] : 1f, rm = alt ? ALT_RIM[pf] : 1f, hm = alt ? ALT_SHADE[pf] : 1f;
        if (alt) {
            int key = pf * 31 + b.width() * 7 + b.height() * 13 + Math.round(rad);
            if (key != altKey) { buildAlt(b, pf); altKey = key; }
            // سماكة الجسم: تدرّج داكن ثم لمعة بيضاء ناعمة (لا يعتمد على لون ما خلف الزجاج)
            c.drawRoundRect(r, rad, rad, darkP);
            c.drawRoundRect(r, rad, rad, lightP);
        }
        if (s > 0.01f) {
            int a = Math.min(255, Math.round(255 * s * sm));
            sheenP.setAlpha(a);
            c.drawRoundRect(r, rad, rad, sheenP);
            bulgeP.setAlpha(Math.min(255, Math.round(255 * s * dp * sm)));
            c.drawRoundRect(r, rad, rad, bulgeP);
            shadeP.setAlpha(Math.min(255, Math.round(255 * s * Math.min(1f, dp) * hm)));
            c.drawRoundRect(r, rad, rad, shadeP);
        }
        float k = 0.45f + 0.55f * s;
        // انتشار ضوء الحافة نحو الداخل: حلقات متراكبة تشترك في الحدّ الخارجي وتتناقص شفافيتها نحو الداخل،
        // فيتكوّن تدرّج ناعم (فرق كل درجة ≈ 1–2٪) لا إطارات متمايزة
        float per = 255f * 0.40f * dp * k * rm / RINGS;
        glowP.setAlpha(Math.round(per));
        for (int i = 1; i <= RINGS; i++) {
            float wi = glowDepth * i / RINGS;
            float inset = edgeW + wi / 2f;
            glowP.setStrokeWidth(wi);
            er.set(r);
            er.inset(inset, inset);
            float ri = Math.max(0f, rad - inset);
            c.drawRoundRect(er, ri, ri, glowP);
        }
        // الحافة الداكنة المقابلة (ناعمة، ≤ 8٪)
        if (s > 0.01f) {
            float bi = edgeW * 0.6f + edgeW * 1.1f;
            er.set(r);
            er.inset(bi, bi);
            bevelP.setAlpha(Math.round(255 * Math.min(1f, dp) * s));
            float rb = Math.max(0f, rad - bi);
            c.drawRoundRect(er, rb, rb, bevelP);
        }
        // الحافة الاتجاهية الرفيعة (الأساس أعلى قليلاً؛ يخفّ على الخلفيات الفاتحة عبر معامل العمق)
        float ri = edgeW / 2f;
        if (alt && pf == 3) {
            // شفافة: خط داكن رفيع جداً تحت الحافة المضاءة ليبقى حدّ الزجاج مقروءاً فوق أي محتوى
            er.set(r);
            er.inset(ri, ri);
            float rh = Math.max(0f, rad - ri);
            c.drawRoundRect(er, rh, rh, hairP);
            ri = edgeW * 1.5f;
        }
        er.set(r);
        er.inset(ri, ri);
        rimP.setAlpha(Math.min(255, Math.round(255 * k * (0.7f + 0.3f * dp) * rm)));
        float r1 = Math.max(0f, rad - ri);
        c.drawRoundRect(er, r1, r1, rimP);
    }

    /** يبني تدرّجات الجسم للملف المختار (عند تغيّر الحجم أو الملف فقط) */
    private void buildAlt(Rect b, int pf) {
        int[] dk, lt;
        float[] pos;
        if (pf == 1) {            // واضحة: تخفيف تفاصيل الصورة الحادة داخل الزجاج دون حجاب أبيض ثقيل
            dk = new int[]{0x10000000, 0x14000000, 0x26000000};
            lt = new int[]{0x16FFFFFF, 0x06FFFFFF, 0x00FFFFFF};
            pos = new float[]{0f, 0.5f, 1f};
        } else if (pf == 2) {     // لون موحد: عمق من الداخل (أفتح قليلاً أعلى، أغمق أسفل)
            dk = new int[]{0x00000000, 0x00000000, 0x1A000000};
            lt = new int[]{0x16FFFFFF, 0x04FFFFFF, 0x00FFFFFF};
            pos = new float[]{0f, 0.55f, 1f};
        } else {                  // شفافة: تعتيم خفيف داخل الزر فقط لضمان قراءة الأيقونات فوق أي محتوى
            dk = new int[]{0x22000000, 0x26000000, 0x3A000000};
            lt = new int[]{0x1CFFFFFF, 0x08FFFFFF, 0x00FFFFFF};
            pos = new float[]{0f, 0.5f, 1f};
        }
        darkP.setShader(new LinearGradient(0, b.top, 0, b.bottom, dk, pos, Shader.TileMode.CLAMP));
        lightP.setShader(new LinearGradient(0, b.top, 0, b.bottom, lt, pos, Shader.TileMode.CLAMP));
        hairP.setStyle(Paint.Style.STROKE);
        hairP.setStrokeWidth(edgeW);
        hairP.setColor(0x26000000);
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter cf) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
