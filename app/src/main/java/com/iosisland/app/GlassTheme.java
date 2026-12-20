package com.iosisland.app;

import android.graphics.Bitmap;
import android.graphics.Color;

/**
 * تكيّف مادة الزجاج مع خلفية الهاتف. يُحسب مرة واحدة من صورة الخلفية المموّهة (24×24 بكسل فقط)
 * في الخيط الخلفي، ولا يُحسب شيء أثناء الحركة.
 *
 *  dim       : تعتيم الخلفية خلف اللوحة (0x58 للخلفيات الداكنة … 0x90 للفاتحة، 0x70 للمتوسطة)
 *  fillScale : معامل شفافية تعبئة الزجاج الأبيض (يقلّ فقط حين لا يكفي التعتيم لتحقيق التباين)
 *  accent/tint: لون مستمد من الخلفية يُمزج بنسبة قليلة في الزجاج ليتفاعل مع ما خلفه
 *
 * التباين لا يُقرَّر من السطوع وحده: نحاكي التركيب الفعلي (خلفية مُعتَّمة + أكثر طبقات الزجاج بياضاً + لمعة)
 * ونقيس نسبة تباين الأيقونة البيضاء عليه (WCAG) في الأجزاء الأفتح من الخلفية (المئين 80)،
 * ثم نرفع التعتيم، وإن بلغ حدّه الأقصى نخفّض بياض الزجاج، حتى تبلغ النسبة ≥ 3.0.
 */
final class GlassTheme {
    static volatile int dim = 0x70;
    static volatile float fillScale = 1f;
    static volatile int accent = 0xFFFFFFFF;
    static volatile float tint = 0f;
    static volatile float depth = 1f;        // معامل عمق الزجاج: 0.8 داكن، 1.0 متوسط، 0.5 فاتح (متصل)
    static volatile boolean ready = false;
    /** ملف مادة الزجاج لنمط خلفية مركز التحكم: 0 مشوشة (المرجع، الكود القديم كما هو) 1 واضحة 2 بدون خلفية 3 شفافة */
    static volatile int profile = 0;
    static volatile String info = "";

    private static final float TARGET = 3.0f;           // حد WCAG لعناصر الواجهة الرسومية
    private static final float OFF_ALPHA = 0x4D / 255f;   // أبيض أشدّ طبقات الزجاج غير المفعّلة
    private static final float SHEEN_ALPHA = 0.08f;       // أسوأ حالة للمعة العلوية

    private GlassTheme() { }

    static void compute(Bitmap src) {
        if (src == null || src.isRecycled()) return;
        final int n = 24;
        Bitmap s = Bitmap.createScaledBitmap(src, n, n, true);
        int[] px = new int[n * n];
        s.getPixels(px, 0, n, 0, 0, n, n);
        if (s != src) s.recycle();

        float[][] ch = new float[3][n * n];
        float sr = 0, sg = 0, sb = 0;
        for (int i = 0; i < px.length; i++) {
            float r = Color.red(px[i]) / 255f, g = Color.green(px[i]) / 255f, b = Color.blue(px[i]) / 255f;
            ch[0][i] = r; ch[1][i] = g; ch[2][i] = b;
            sr += r; sg += g; sb += b;
        }
        float ar = sr / px.length, ag = sg / px.length, ab = sb / px.length;
        float lAvg = 0.2126f * ar + 0.7152f * ag + 0.0722f * ab;   // سطوع إدراكي (فضاء sRGB) لتحديد التعتيم الأساسي
        float[] p80 = new float[3];
        for (int c = 0; c < 3; c++) {
            float[] a = ch[c].clone();
            java.util.Arrays.sort(a);
            p80[c] = a[(int) (a.length * 0.8f)];
        }

        // تعتيم أساسي مستمر مع السطوع (لا عتبات): 0x58 داكن … 0x70 متوسط … 0x90 فاتح
        float t = Math.max(0f, Math.min(1f, (lAvg - 0.2f) / 0.6f));
        float d = 0x58 + (0x90 - 0x58) * t;
        float fs = 1f;
        while (d < 0x90 && contrast(p80, d, fs) < TARGET) d += 1f;
        while (fs > 0.5f && contrast(p80, d, fs) < TARGET) fs -= 0.02f;

        // لون الزجاج المتأثر بالخلفية: تشبّع مرفوع قليلاً ونسبة مزج صغيرة
        float[] hsv = new float[3];
        Color.RGBToHSV(Math.round(ar * 255), Math.round(ag * 255), Math.round(ab * 255), hsv);
        float sat = Math.min(0.85f, hsv[1] * 1.5f);
        hsv[1] = sat;
        hsv[2] = Math.max(0.78f, Math.min(1f, hsv[2] * 1.15f));
        accent = Color.HSVToColor(hsv);
        tint = 0.36f * Math.min(1f, hsv[1] / 0.35f);     // لا يتجاوز 36٪: يبقى الأبيض هو الغالب

        fillScale = fs;
        dim = Math.round(d);
        // العمق يتبع التعتيم الفعلي بلا قفزات: 0x58 → 0.8، 0x70 → 1.0، 0x90 → 0.5
        depth = dim <= 0x70 ? 0.8f + 0.2f * (dim - 0x58) / (float) (0x70 - 0x58)
                : 1f - 0.5f * Math.min(1f, (dim - 0x70) / (float) (0x90 - 0x70));
        info = "L=" + Math.round(lAvg * 100) / 100f + " dim=0x" + Integer.toHexString(dim)
                + " fill=" + Math.round(fs * 100) / 100f + " tint=" + Math.round(tint * 100) / 100f + " depth=" + Math.round(depth * 100) / 100f;
        ready = true;
    }

    private static float contrast(float[] bg, float dimA, float fillScale) {
        float k = 1f - dimA / 255f;
        float lift = GlassLens.supported() ? 0.04f : 0f;      // العدسة ترفع سطوع داخل الزجاج قليلاً
        float a = OFF_ALPHA * fillScale;
        a = a + (1f - a) * SHEEN_ALPHA;
        float r = (bg[0] * k + lift) * (1f - a) + a;
        float g = (bg[1] * k + lift) * (1f - a) + a;
        float b = (bg[2] * k + lift) * (1f - a) + a;
        return 1.05f / (lum(r, g, b) + 0.05f);
    }

    private static float lin(float c) {
        return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4f);
    }

    private static float lum(float r, float g, float b) {
        return 0.2126f * lin(r) + 0.7152f * lin(g) + 0.0722f * lin(b);
    }
}
