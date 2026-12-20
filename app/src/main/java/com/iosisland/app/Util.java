package com.iosisland.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.animation.Interpolator;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.security.MessageDigest;
import java.util.ArrayList;

public class Util {

    /** نتجاهل إشعارات النظام لفترة قصيرة بعد تشغيل الكشاف من تطبيقنا */
    public static long ignoreUntil = 0;

    public static int statusBarHeight(Context c) {
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? c.getResources().getDimensionPixelSize(id) : dp(c, 26);
    }


    /** ملء الشاشة بالكامل: خلف شريط الحالة وفي منطقة النوتش، بدون فراغ علوي */
    public static void goFullscreen(android.app.Activity a) { goFullscreen(a, false); }

    /** لنوافذ الطبقة العلوية: السماح بالامتداد داخل منطقة النوتش/الكاميرا بدل ترك شريط فارغ */
    public static void cutout(android.view.WindowManager.LayoutParams lp) {
        try { lp.getClass().getField("layoutInDisplayCutoutMode").setInt(lp, 1); } catch (Throwable t) { }
    }

    public static void goFullscreen(android.app.Activity a, boolean lightStatusIcons) {
        try {
            android.view.Window w = a.getWindow();
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
            w.setStatusBarColor(0);
            w.setNavigationBarColor(0);
            int ui = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
            // ملاحظة: لا نستعمل LAYOUT_HIDE_NAVIGATION لأنه يجعل بعض الأنظمة تتطلب سحبتين من شريط التنقل
            // أيقونات شريط الحالة داكنة فوق الخلفيات الفاتحة (شاشة الإعدادات)
            if (lightStatusIcons) ui |= 0x2000 | 0x10; // LIGHT_STATUS_BAR | LIGHT_NAVIGATION_BAR
            w.getDecorView().setSystemUiVisibility(ui);
            // 1 = LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES (أندرويد 9+) بالانعكاس لتجنّب مشاكل مكتبة البناء
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.getClass().getField("layoutInDisplayCutoutMode").setInt(lp, 1);
            w.setAttributes(lp);
        } catch (Throwable t) { }
    }

    /** هل على الهاتف قفل أمان (بصمة/رمز/نمط)؟ بدونه لا معنى لربط شاشتنا بفتح النظام */
    public static boolean secureLock(Context c) {
        try {
            android.app.KeyguardManager km = (android.app.KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isDeviceSecure();
        } catch (Throwable t) { return false; }
    }

    // ---------------- خلفية يختارها المستخدم (أندرويد يمنع قراءة خلفية النظام) ----------------
    // نخزّن البت ماب فقط، ونُرجع في كل نداء Drawable جديداً يشاركه: الحدود (setBounds) خاصة بكل Drawable،
    // فلا يغيّرها خيط خلفي (التمويه/العدسة) أثناء رسم ImageView لنفس الصورة (كان سبب وميض الخلفية)
    private static volatile android.graphics.Bitmap wpBmp;
    private static volatile long wpStamp;
    private static volatile android.graphics.Bitmap sysBmp;
    private static volatile long sysTime;

    public static java.io.File wpFile(Context c) { return new java.io.File(c.getFilesDir(), "wallpaper.jpg"); }

    /** الخلفية المختارة من التطبيق، وإلا خلفية النظام إن سُمح بقراءتها، وإلا null. كل نداء يُعيد Drawable مستقلاً. */
    public static android.graphics.drawable.Drawable wallpaper(Context c) {
        try {
            java.io.File f = wpFile(c);
            if (f.exists()) {
                android.graphics.Bitmap b = wpBmp;
                if (b == null || b.isRecycled() || wpStamp != f.lastModified()) {
                    b = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
                    if (b != null) {
                        wpBmp = b;
                        wpStamp = f.lastModified();
                    }
                }
                if (b != null) return new android.graphics.drawable.BitmapDrawable(c.getResources(), b);
            }
        } catch (Throwable t) { }
        try {
            long now = System.currentTimeMillis();
            android.graphics.Bitmap sb = sysBmp;
            if (sb != null && !sb.isRecycled() && now - sysTime < 300000) {
                return new android.graphics.drawable.BitmapDrawable(c.getResources(), sb);
            }
            android.graphics.drawable.Drawable d = android.app.WallpaperManager.getInstance(c).getDrawable();
            if (d instanceof android.graphics.drawable.BitmapDrawable) {
                sysBmp = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
                sysTime = now;
                return new android.graphics.drawable.BitmapDrawable(c.getResources(), sysBmp);
            }
            return d;
        } catch (Throwable t) { return null; }
    }

    /** يحفظ صورة مختارة (مصغّرة لحد 1600 بكسل) كخلفية للتطبيق */
    public static boolean saveWallpaper(Context c, android.net.Uri uri) {
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            java.io.InputStream in = c.getContentResolver().openInputStream(uri);
            android.graphics.BitmapFactory.decodeStream(in, null, o);
            in.close();
            int side = Math.max(o.outWidth, o.outHeight), sample = 1;
            while (side / sample > 1800) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            in = c.getContentResolver().openInputStream(uri);
            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeStream(in, null, o);
            in.close();
            if (b == null) return false;
            java.io.FileOutputStream out = new java.io.FileOutputStream(wpFile(c));
            b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out);
            out.close();
            wpBmp = null;
            sysBmp = null;
            blurBmp = null;
            return true;
        } catch (Throwable t) {
            saveError(c, "Wallpaper", t);
            return false;
        }
    }

    public static void clearWallpaper(Context c) {
        try { wpFile(c).delete(); } catch (Throwable t) { }
        wpBmp = null;
        sysBmp = null;
        blurBmp = null;
    }

    private static volatile android.graphics.Bitmap blurBmp;
    private static long blurTime;

    /** خلفية الهاتف مموّهة بشكل رخيص (تصغير شديد ثم تكبير بفلتر) — تناسب المعالجات الضعيفة. null إن تعذّرت القراءة. */
    public static android.graphics.drawable.Drawable blurredWallpaper(Context c) {
        try {
            long now = System.currentTimeMillis();
            android.graphics.Bitmap cached = blurBmp;
            if (cached != null && !cached.isRecycled() && now - blurTime < 600000) return blurDrawable(c, cached);
            android.graphics.drawable.Drawable wp = wallpaper(c);
            if (wp == null) return null;
            int dw = c.getResources().getDisplayMetrics().widthPixels;
            int dh = c.getResources().getDisplayMetrics().heightPixels;
            int sw = Math.max(16, dw / 10), sh = Math.max(16, dh / 10);
            android.graphics.Bitmap small = android.graphics.Bitmap.createBitmap(sw, sh, android.graphics.Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(small);
            // نقصّ المركز (مثل CENTER_CROP) ثم نرسم مصغّراً
            int iw = Math.max(1, wp.getIntrinsicWidth()), ih = Math.max(1, wp.getIntrinsicHeight());
            float sc = Math.max(sw / (float) iw, sh / (float) ih);
            int w2 = Math.round(iw * sc), h2 = Math.round(ih * sc);
            wp.setBounds((sw - w2) / 2, (sh - h2) / 2, (sw - w2) / 2 + w2, (sh - h2) / 2 + h2);
            wp.draw(cv);
            boxBlur(small, 4, 3);
            blurBmp = small;
            blurTime = now;
            return blurDrawable(c, small);
        } catch (Throwable t) { return null; }
    }

    /** Drawable مستقل لكل مستعمل (حدوده خاصة به) فوق نفس البت ماب المموّه */
    private static android.graphics.drawable.Drawable blurDrawable(Context c, android.graphics.Bitmap b) {
        android.graphics.drawable.BitmapDrawable bd = new android.graphics.drawable.BitmapDrawable(c.getResources(), b);
        bd.setFilterBitmap(true);
        return bd;
    }

    /** يضبط خلفية النظام بنفس الصورة (اختياري، يحتاج SET_WALLPAPER) */
    public static void applySystemWallpaper(Context c) {
        try {
            android.graphics.drawable.Drawable d = wallpaper(c);
            if (d instanceof android.graphics.drawable.BitmapDrawable) {
                android.app.WallpaperManager.getInstance(c).setBitmap(((android.graphics.drawable.BitmapDrawable) d).getBitmap());
            }
        } catch (Throwable t) { }
    }

    /** تمويه صندوقي (أفقي+عمودي) على بكسلات صغيرة — رخيص وناعم */
    static void boxBlur(android.graphics.Bitmap b, int r, int passes) {
        int w = b.getWidth(), h = b.getHeight();
        int[] a = new int[w * h];
        int[] t = new int[w * h];
        b.getPixels(a, 0, w, 0, 0, w, h);
        for (int p = 0; p < passes; p++) {
            blurLine(a, t, w, h, r, true);
            blurLine(t, a, w, h, r, false);
        }
        b.setPixels(a, 0, w, 0, 0, w, h);
    }

    private static void blurLine(int[] src, int[] dst, int w, int h, int r, boolean horiz) {
        int lines = horiz ? h : w;
        int len = horiz ? w : h;
        int div = 2 * r + 1;
        for (int l = 0; l < lines; l++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int px = src[idx(l, Math.max(0, Math.min(len - 1, i)), w, horiz)];
                sa += px >>> 24; sr += (px >> 16) & 255; sg += (px >> 8) & 255; sb += px & 255;
            }
            for (int i = 0; i < len; i++) {
                dst[idx(l, i, w, horiz)] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int add = src[idx(l, Math.min(len - 1, i + r + 1), w, horiz)];
                int rem = src[idx(l, Math.max(0, i - r), w, horiz)];
                sa += (add >>> 24) - (rem >>> 24);
                sr += ((add >> 16) & 255) - ((rem >> 16) & 255);
                sg += ((add >> 8) & 255) - ((rem >> 8) & 255);
                sb += (add & 255) - (rem & 255);
            }
        }
    }

    private static int idx(int line, int i, int w, boolean horiz) {
        return horiz ? line * w + i : i * w + line;
    }

    /** طبقة خلفية مموّهة مع تعتيم، جاهزة لوضعها خلف مركز التحكم والإشعارات */
    /** خلفية مركز التحكم بنمط «واضحة»: الصورة الأصلية بدقتها الكاملة (بدون تصغير ولا تمويه) + نفس التعتيم التكيفي */
    public static View sharpLayer(Context c, int darkAlpha) {
        android.widget.ImageView iv = new android.widget.ImageView(c);
        iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        android.graphics.drawable.Drawable d = wallpaper(c);
        if (d != null) iv.setImageDrawable(d);
        iv.setBackgroundColor(d != null ? 0x00000000 : 0xFF1C1B2E);
        iv.setColorFilter(darkAlpha << 24, android.graphics.PorterDuff.Mode.SRC_OVER);
        return iv;
    }

    public static View blurLayer(Context c, int darkAlpha) {
        android.widget.ImageView iv = new android.widget.ImageView(c);
        iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        android.graphics.drawable.Drawable d = blurredWallpaper(c);
        if (d != null) iv.setImageDrawable(d);
        iv.setBackgroundColor(d != null ? 0x00000000 : 0xFF1C1B2E);
        iv.setColorFilter(darkAlpha << 24, android.graphics.PorterDuff.Mode.SRC_OVER);
        return iv;
    }

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("iosisland", Context.MODE_PRIVATE);
    }

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    public static String hash(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = md.digest(("iosisland:" + s).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public static void saveError(Context c, String where, Throwable t) {
        try {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            String s = where + ": " + sw.toString();
            if (s.length() > 3000) s = s.substring(0, 3000);
            prefs(c).edit().putString("err", s).commit();
        } catch (Throwable x) { }
    }

    /** يسجّل آخر خطوة وصل لها التطبيق، فإن انهار نعرف أين توقف */
    public static void mark(Context c, String step) {
        try {
            prefs(c).edit().putString("step", step + " @" + System.currentTimeMillis()).commit();
        } catch (Throwable x) { }
    }

    private static final String[] REQUIRED = {
            "CrashApp", "DiagActivity", "Util", "Note", "NoteCallbacks", "Notes", "NoteListener", "Icons", "IosIcon",
            "Spring", "SafeFrame", "VerticalSlider", "NoticeCenter", "ControlCenter", "LockScreen",
            "ShizukuBridge", "IslandService", "HomeActivity", "MainActivity"
    };

    /** أصناف ناقصة من الـ APK المثبّت (يعني أن البناء لم يشمل كل الملفات) */
    public static String missingClasses(Context c) {
        StringBuilder sb = new StringBuilder();
        for (String n : REQUIRED) {
            try {
                Class.forName("com.iosisland.app." + n, false, c.getClassLoader());
            } catch (Throwable t) {
                if (sb.length() > 0) sb.append("، ");
                sb.append(n);
            }
        }
        return sb.toString();
    }

    /** نص التشخيص المحفوظ: آخر خطوة + آخر خطأ */
    public static String diagnostics(Context c) {
        SharedPreferences p = prefs(c);
        String miss = missingClasses(c);
        return (miss.length() > 0 ? "أصناف ناقصة من البناء: " + miss + "\n\n" : "")
                + "آخر خطوة: " + p.getString("step", "-") + "\n\n" + p.getString("err", "(لا يوجد خطأ مسجّل)");
    }
}

