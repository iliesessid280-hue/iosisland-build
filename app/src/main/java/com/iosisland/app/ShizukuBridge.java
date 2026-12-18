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

/**
 * جسر Shizuku بالانعكاس (Reflection): يُترجم دائماً بدون المكتبة،
 * ويعمل فعلياً عند إضافة مكتبة rikka.shizuku (api + provider) إلى المشروع. انظر shizuku-extra/README.txt
 */
public class ShizukuBridge {

    private static final int REQ = 7001;
    private static String last = "";
    private static Class<?> sz;
    private static boolean tried;

    private static Class<?> cls() {
        if (!tried) {
            tried = true;
            try { sz = Class.forName("rikka.shizuku.Shizuku"); } catch (Throwable t) { sz = null; }
        }
        return sz;
    }

    public static boolean libraryPresent() { return cls() != null; }

    private static boolean ping() {
        try { return (Boolean) cls().getMethod("pingBinder").invoke(null); } catch (Throwable t) { return false; }
    }

    public static boolean granted() {
        try {
            if (!libraryPresent() || !ping()) return false;
            return ((Integer) cls().getMethod("checkSelfPermission").invoke(null)) == 0;
        } catch (Throwable t) { return false; }
    }

    public static void request() {
        try {
            if (libraryPresent() && ping()) cls().getMethod("requestPermission", int.class).invoke(null, REQ);
        } catch (Throwable t) { last = t.toString(); }
    }

    private static Process newProcess(String[] cmd) throws Exception {
        java.lang.reflect.Method m = cls().getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        return (Process) m.invoke(null, cmd, null, null);
    }

    public static void run(final String cmd) {
        if (!libraryPresent()) return;
        new Thread(new Runnable() {
            public void run() {
                try {
                    Process p = newProcess(new String[]{"sh", "-c", cmd});
                    java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line).append('\n');
                    p.waitFor();
                    last = sb.toString();
                } catch (Throwable t) {
                    last = t.toString();
                }
            }
        }).start();
    }

    /** ينفّذ أمراً ويعيد ناتجه (يُستدعى من خيط خلفي فقط) */
    private static String exec(String cmd) {
        try {
            Process p = newProcess(new String[]{"sh", "-c", cmd + " 2>&1"});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            p.waitFor();
            return sb.toString();
        } catch (Throwable t) {
            return "ERR " + t;
        }
    }

    private static boolean bad(String out) {
        String o = out.toLowerCase();
        return o.contains("unknown") || o.contains("invalid") || o.contains("exception") || o.startsWith("err")
                || o.contains("usage") || o.contains("error");
    }

    /** يطبّق الحجب حسب الإعدادات: لوحة الإشعارات و/أو الإعدادات السريعة. كلاهما مغلق = استعادة كل شيء. */
    private static boolean inited;

    /** يربط مستمعين: عند وصول Shizuku أو منح الصلاحية يُعاد تطبيق الحجب تلقائياً */
    public static void init(final Context ctx) {
        if (inited) return;
        try {
            final Context c = ctx.getApplicationContext();
            rikka.shizuku.Shizuku.addBinderReceivedListenerSticky(new rikka.shizuku.Shizuku.OnBinderReceivedListener() {
                public void onBinderReceived() { apply(c); }
            });
            rikka.shizuku.Shizuku.addRequestPermissionResultListener(new rikka.shizuku.Shizuku.OnRequestPermissionResultListener() {
                public void onRequestPermissionResult(int requestCode, int grantResult) {
                    if (grantResult == 0) apply(c);
                }
            });
            inited = true;
        } catch (Throwable t) { last = "init: " + t; }
    }

    public static void apply(Context c) {
        final boolean n = Util.prefs(c).getBoolean("shNotif", false);
        final boolean q = Util.prefs(c).getBoolean("shQs", false);
        if (!libraryPresent() || !granted()) return;
        new Thread(new Runnable() {
            public void run() {
                String out;
                for (int attempt = 0; attempt < 3; attempt++) {
                    out = doApply(n, q);
                    last = out;
                    if (!out.startsWith("ERR")) break;
                    try { Thread.sleep(1500); } catch (Throwable t) { }
                }
            }

            private String doApply(boolean n, boolean q) {
                String out;
                if (!n && !q) {
                    out = exec("cmd statusbar send-disable-flag none");
                } else {
                    StringBuilder f = new StringBuilder();
                    if (n) f.append(" notification-shade");
                    if (q) f.append(" quick-settings");
                    out = exec("cmd statusbar send-disable-flag" + f);
                    if (bad(out)) {
                        // أنظمة أقدم/مختلفة: الاسم العام يحجب الاثنين معاً
                        String out2 = exec("cmd statusbar send-disable-flag statusbar-expansion");
                        out = "(الاسم العام) " + out2;
                    }
                }
                return out;
            }
        }).start();
    }

    /** يعيد كل شيء كما كان حتى لو كانت إحدى الخدمتين أو كلتاهما مفعّلتين */
    public static void restoreAll(Context c) {
        Util.prefs(c).edit().putBoolean("shNotif", false).putBoolean("shQs", false).commit();
        apply(c);
    }

    public static void disableShade() { run("cmd statusbar send-disable-flag statusbar-expansion"); }

    public static void enableShade() { run("cmd statusbar send-disable-flag none"); }

    public static String status() {
        if (!libraryPresent()) {
            return "Shizuku: مكتبة Shizuku غير مضافة للمشروع بعد، لذلك لا يمكن الربط (الحجب بالطبقة العلوية يعمل بدونها). انظر shizuku-extra/README.txt";
        }
        if (!ping()) return "Shizuku: غير شغّال. افتح تطبيق Shizuku وابدأ تشغيله (تصحيح لاسلكي أو root).";
        if (!granted()) return "Shizuku: شغّال لكن لم تُمنح الصلاحية. اضغط زر الربط أو فعّل التطبيق من قائمة Shizuku.";
        return "Shizuku: متصل ✓" + (last.length() > 0 ? "\nآخر نتيجة: " + last.trim() : "");
    }
}
