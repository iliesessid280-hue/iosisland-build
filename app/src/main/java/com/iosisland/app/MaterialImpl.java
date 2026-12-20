package com.iosisland.app;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.view.View;
import android.view.ViewParent;

/**
 * شادر مادة الزجاج (AGSL، أندرويد 13+). لا يقرأ أي صورة: كل شيء يُحسب من شكل الزر (SDF) ولون الخلفية
 * عند موضعه وموضعه بالنسبة لمصدر الضوء. محاكاة بصرية، وليست انكساراً حقيقياً.
 *  - الجسم: لون الخلفية المحلي مرفوعاً نحو فاتح هادئ مع مسحة خفيفة من مائليته (ليس أبيض ولا رمادياً)
 *  - الضوء: اتجاه من مركز كل زر إلى مصدر ضوء فوق يسار الشاشة، فتختلف الحواف بين الأزرار
 *  - الحافة (Fresnel): تشرق أسّياً نحو الطرف، أقوى على الجهة المواجهة للضوء
 *  - السماكة: ظل داخلي ناعم على الجهة البعيدة + هلال ضوء رفيع قرب حافتها الداخلية (محاكاة كاوستيك)
 * الإخراج مخلوط ألفا مع ما تحته، فتبقى الشفافية والتراكب بين الزجاج المتداخل.
 */
final class MaterialImpl {

    private static final String SRC =
            "uniform float2 size;\n"
            + "uniform float2 origin;\n"
            + "uniform float2 lightPos;\n"
            + "uniform float winH;\n"
            + "uniform float radius;\n"
            + "uniform float k;\n"
            + "uniform float3 bgTop;\n"
            + "uniform float3 bgBot;\n"
            + "float sdr(float2 p, float2 hs, float r) {\n"
            + "  float2 q = abs(p) - hs + float2(r);\n"
            + "  return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;\n"
            + "}\n"
            + "float4 ov(float4 b, float3 lc, float la) {\n"
            + "  float a2 = la + b.a * (1.0 - la);\n"
            + "  float3 c = a2 > 0.0001 ? (lc * la + b.rgb * b.a * (1.0 - la)) / a2 : float3(0.0);\n"
            + "  return float4(c, a2);\n"
            + "}\n"
            + "half4 main(float2 frag) {\n"
            + "  float2 hs = size * 0.5;\n"
            + "  float2 p = frag - hs;\n"
            + "  float d = -sdr(p, hs, radius);\n"
            + "  float cov = clamp(d + 0.5, 0.0, 1.0);\n"
            + "  if (cov <= 0.0) return half4(0.0);\n"
            + "  float2 g = float2(\n"
            + "    sdr(p + float2(1.0, 0.0), hs, radius) - sdr(p - float2(1.0, 0.0), hs, radius),\n"
            + "    sdr(p + float2(0.0, 1.0), hs, radius) - sdr(p - float2(0.0, 1.0), hs, radius));\n"
            + "  float2 n = g / max(length(g), 0.0001);\n"
            + "  float2 L = normalize(lightPos - (origin + hs));\n"
            + "  float facing = dot(n, L);\n"
            + "  float lf = clamp(facing, 0.0, 1.0);\n"
            + "  float af = clamp(-facing, 0.0, 1.0);\n"
            + "  float t = clamp((origin.y + frag.y) / winH, 0.0, 1.0);\n"
            + "  float3 bg = mix(bgTop, bgBot, t);\n"
            + "  float3 lift = mix(bg / max(max(bg.r, bg.g), max(bg.b, 0.001)), float3(1.0), 0.55) * 0.96;\n"
            + "  float band = min(26.0, 0.2 * min(size.x, size.y));\n"
            + "  float v = frag.y / size.y;\n"
            + "  float4 o = float4(lift, (0.15 - 0.05 * v + 0.025 * lf * (1.0 - smoothstep(0.0, band * 2.5, d))) * k);\n"
            + "  float sh = (1.0 - smoothstep(0.0, band * 1.8, d)) * af;\n"
            + "  o = ov(o, bg * 0.25, 0.16 * sh * k);\n"
            + "  float cz = (d - band * 0.5) / (band * 0.2);\n"
            + "  o = ov(o, lift, 0.10 * exp(-cz * cz) * smoothstep(0.1, 0.7, af) * k);\n"
            + "  float f = exp(-d / (band * 0.38));\n"
            + "  o = ov(o, mix(lift, float3(1.0), 0.5), f * (0.06 + 0.16 * pow(lf, 1.5) + 0.04 * af) * k);\n"
            + "  float rl = 1.0 - smoothstep(0.6, 1.8, d);\n"
            + "  float spec = 0.12 + 0.40 * pow(max(0.5 + 0.5 * facing, 0.0), 3.0);\n"
            + "  o = ov(o, mix(lift, float3(1.0), 0.7), rl * spec * k);\n"
            + "  float al = o.a * cov;\n"
            + "  return half4(half3(o.rgb * al), half(al));\n"
            + "}\n";

    private final RuntimeShader rs;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float lx = Float.NaN, ly, lw, lh, lrw, lrh, lrad, lk = -1f;

    private MaterialImpl() {
        rs = new RuntimeShader(SRC);
        rs.setFloatUniform("bgTop", Color.red(GlassMaterial.BG_TOP) / 255f, Color.green(GlassMaterial.BG_TOP) / 255f,
                Color.blue(GlassMaterial.BG_TOP) / 255f);
        rs.setFloatUniform("bgBot", Color.red(GlassMaterial.BG_BOT) / 255f, Color.green(GlassMaterial.BG_BOT) / 255f,
                Color.blue(GlassMaterial.BG_BOT) / 255f);
        paint.setShader(rs);
    }

    static boolean selfTest() {
        try {
            new RuntimeShader(SRC);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static MaterialImpl create() {
        try {
            return new MaterialImpl();
        } catch (Throwable t) {
            return null;
        }
    }

    void draw(Canvas c, RectF r, float rad, View host, float strength) {
        View root = host.getRootView();
        float rw = root.getWidth(), rh = root.getHeight();
        if (rw <= 0 || rh <= 0) return;
        float x = r.left, y = r.top;
        View v = host;
        while (v != null && v != root) {          // موضع الزر من التخطيط فقط (بدون تحويلات الحركة)
            x += v.getLeft();
            y += v.getTop();
            ViewParent p = v.getParent();
            v = (p instanceof View) ? (View) p : null;
        }
        float w = r.width(), h = r.height();
        if (x != lx || y != ly || w != lw || h != lh || rw != lrw || rh != lrh || rad != lrad || strength != lk) {
            lx = x; ly = y; lw = w; lh = h; lrw = rw; lrh = rh; lrad = rad; lk = strength;
            rs.setFloatUniform("size", w, h);
            rs.setFloatUniform("origin", x, y);
            rs.setFloatUniform("lightPos", rw * 0.12f, -rh * 0.08f);   // مصدر ضوء فوق يسار الشاشة
            rs.setFloatUniform("winH", rh);
            rs.setFloatUniform("radius", rad);
            rs.setFloatUniform("k", strength);
        }
        c.drawRoundRect(r, rad, rad, paint);
    }
}
