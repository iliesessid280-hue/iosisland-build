package com.iosisland.app;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewParent;

/**
 * تنفيذ العدسة بـ AGSL (أندرويد 13+ فقط). تُرسم داخل شكل الزجاج، تحت طبقة الحجاب الأبيض مباشرة.
 *  - المسافة إلى الحافة من دالة SDF لمستطيل مستدير (نفس نصف قطر الزجاج)
 *  - الإزاحة = اتجاه الحافة × (1 − smoothstep)² × قوة صغيرة: قوية عند الحافة، صفر في الوسط
 *  - على آخر بكسلات الحافة نمزج إلى الخلفية الخارجية نفسها كي لا يظهر خط فاصل
 *  - نفس تعتيم الخلفية الخارجية، مع تشبّع ورفع سطوع طفيفين داخل الزجاج
 * الأيقونات والنصوص Views فوق الخلفية فلا يمسّها الشادر.
 */
final class LensImpl {

    private static final String SRC =
            "uniform shader sharpTex;\n"
            + "uniform shader softTex;\n"
            + "uniform float2 size;\n"
            + "uniform float2 origin;\n"
            + "uniform float radius;\n"
            + "uniform float strength;\n"
            + "uniform float band;\n"
            + "uniform float seam;\n"
            + "uniform float3 sharpMap;\n"
            + "uniform float3 softMap;\n"
            + "uniform float dimA;\n"
            + "float sdr(float2 p, float2 hs, float r) {\n"
            + "  float2 q = abs(p) - hs + float2(r);\n"
            + "  return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;\n"
            + "}\n"
            + "half4 main(float2 frag) {\n"
            + "  float2 hs = size * 0.5;\n"
            + "  float2 p = frag - hs;\n"
            + "  float d = -sdr(p, hs, radius);\n"
            + "  float2 g = float2(\n"
            + "    sdr(p + float2(1.0, 0.0), hs, radius) - sdr(p - float2(1.0, 0.0), hs, radius),\n"
            + "    sdr(p + float2(0.0, 1.0), hs, radius) - sdr(p - float2(0.0, 1.0), hs, radius));\n"
            + "  float2 n = g / max(length(g), 0.0001);\n"
            + "  float f = 1.0 - smoothstep(0.0, band, d);\n"
            + "  f = f * f;\n"
            + "  float2 screen = origin + frag;\n"
            + "  float2 sUv = (screen + n * (f * strength) - sharpMap.yz) * sharpMap.x;\n"
            + "  float2 bUv = (screen - softMap.yz) * softMap.x;\n"
            + "  half4 ca = sharpTex.eval(sUv);\n"
            + "  half4 cb = softTex.eval(bUv);\n"
            + "  float3 outside = float3(cb.rgb) * (1.0 - dimA);\n"
            + "  float3 inside = float3(ca.rgb) * (1.0 - dimA);\n"
            + "  float l = dot(inside, float3(0.299, 0.587, 0.114));\n"
            + "  inside = mix(float3(l), inside, 1.25) + 0.04;\n"
            + "  float k = smoothstep(0.0, seam, d);\n"
            + "  return half4(half3(mix(outside, inside, k)), 1.0);\n"
            + "}\n";

    private static BitmapShader sharpS, softS;
    private static int sharpW, sharpH, softW, softH;

    private final RuntimeShader rs;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float lx = Float.NaN, ly, lw, lh, lrw, lrh, lrad;

    private LensImpl() {
        rs = new RuntimeShader(SRC);
        rs.setInputShader("sharpTex", sharpS);
        rs.setInputShader("softTex", softS);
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

    static synchronized void setBitmaps(Bitmap sharp, Bitmap soft) {
        BitmapShader a = new BitmapShader(sharp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        a.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        BitmapShader b = new BitmapShader(soft, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        b.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        sharpW = sharp.getWidth(); sharpH = sharp.getHeight();
        softW = soft.getWidth(); softH = soft.getHeight();
        sharpS = a;
        softS = b;
    }

    static LensImpl create() {
        try {
            if (sharpS == null || softS == null) return null;
            return new LensImpl();
        } catch (Throwable t) {
            return null;
        }
    }

    void draw(Canvas c, RectF r, float rad, View host) {
        View root = host.getRootView();
        float rw = root.getWidth(), rh = root.getHeight();
        if (rw <= 0 || rh <= 0) return;
        // موضع الزر داخل النافذة من التخطيط فقط (بدون تحويلات الحركة) فيبقى صحيحاً عند الاستقرار
        float x = r.left, y = r.top;
        View v = host;
        while (v != null && v != root) {
            x += v.getLeft();
            y += v.getTop();
            ViewParent p = v.getParent();
            v = (p instanceof View) ? (View) p : null;
        }
        float w = r.width(), h = r.height();
        if (x != lx || y != ly || w != lw || h != lh || rw != lrw || rh != lrh || rad != lrad) {
            lx = x; ly = y; lw = w; lh = h; lrw = rw; lrh = rh; lrad = rad;
            float m = Math.min(w, h);
            float density = host.getResources().getDisplayMetrics().density;
            rs.setFloatUniform("size", w, h);
            rs.setFloatUniform("origin", x, y);
            rs.setFloatUniform("radius", rad);
            rs.setFloatUniform("strength", Math.min(10f, 0.06f * m));     // إزاحة خفيفة (≈ 7px لبلاطة 122px)
            rs.setFloatUniform("band", Math.min(28f, 0.22f * m));
            rs.setFloatUniform("seam", Math.max(2f, 1.5f * density));      // تلاشٍ عند الحافة يطابق الخلفية الخارجية
            // تحويل إحداثيات النافذة إلى إحداثيات الصورة بنفس منطق CENTER_CROP للخلفية الخارجية
            float ss = Math.max(rw / sharpW, rh / sharpH);
            rs.setFloatUniform("sharpMap", 1f / ss, (rw - sharpW * ss) / 2f, (rh - sharpH * ss) / 2f);
            float so = Math.max(rw / softW, rh / softH);
            rs.setFloatUniform("softMap", 1f / so, (rw - softW * so) / 2f, (rh - softH * so) / 2f);
        }
        rs.setFloatUniform("dimA", GlassTheme.dim / 255f);
        c.drawRoundRect(r, rad, rad, paint);
    }
}
