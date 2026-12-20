package com.iosisland.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.animation.ValueAnimator;
import android.os.Bundle;
import android.view.ViewGroup;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

/** شاشة الإعدادات: مجموعات مرتبة على طريقة إعدادات iOS، مع حالة واضحة لكل خطوة إعداد. */
public class MainActivity extends Activity {

    private static final int BLUE = 0xFF0A84FF, GREEN = 0xFF34C759, ORANGE = 0xFFFF9500,
            RED = 0xFFFF3B30, PURPLE = 0xFFAF52DE, GRAY = 0xFF8E8E93, TEAL = 0xFF30B0C7,
            INDIGO = 0xFF5856D6, PINK = 0xFFFF2D55;

    private TextView status;
    private final ArrayList<Runnable> updaters = new ArrayList<Runnable>();
    private boolean built;

    private int dp(float v) { return Util.dp(this, v); }

    // ------------------------------------------------------------ دورة الحياة

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Util.goFullscreen(this, true);
        // حماية من حلقة الانهيار: إن مات التشغيل السابق قبل onPause نعرض التشخيص أولاً
        boolean prev = Util.prefs(this).getBoolean("mainRunning", false);
        boolean force = getIntent() != null && getIntent().getBooleanExtra("force", false);
        Util.prefs(this).edit().putBoolean("mainRunning", true).commit();
        Util.mark(this, "Main.onCreate");
        if (prev && !force) {
            showCrashScreen();
            return;
        }
        try {
            buildUi();
            built = true;
            Util.mark(this, "Main.ready");
        } catch (Throwable t) {
            Util.saveError(this, "Main", t);
            showFatal(t);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        Util.prefs(this).edit().putBoolean("mainRunning", false).commit();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!built) return;
        try { refresh(); } catch (Throwable t) { Util.saveError(this, "MainResume", t); }
    }

    private void refresh() {
        boolean on = IslandService.instance != null;
        status.setText(on ? "الخدمة تعمل" : "الخدمة متوقفة — فعّلها من الخطوة الأولى");
        status.setTextColor(on ? 0xFF1E8E3E : 0xFFD93025);
        status.setBackground(Util.round(on ? 0xFFE6F4EA : 0xFFFCE8E6, dp(20)));
        for (Runnable r : updaters) {
            try { r.run(); } catch (Throwable t) { }
        }
    }

    // ------------------------------------------------------------ شاشات الأخطاء

    private void showCrashScreen() {
        final String diag = Util.diagnostics(this);
        ScrollView sv = new ScrollView(this);
        LinearLayout colm = new LinearLayout(this);
        colm.setOrientation(LinearLayout.VERTICAL);
        colm.setPadding(dp(16), Util.statusBarHeight(this) + dp(16), dp(16), dp(32));
        sv.addView(colm);
        colm.addView(text("آخر تشغيل انتهى بانهيار", 20, Color.BLACK, true));
        TextView d = text(diag.length() > 2500 ? diag.substring(0, 2500) : diag, 11, 0xFFB00020, false);
        d.setTextIsSelectable(true);
        d.setPadding(0, dp(12), 0, dp(12));
        colm.addView(d);
        btn(colm, "نسخ الخطأ", false, new View.OnClickListener() {
            public void onClick(View v) { copy(diag); }
        });
        btn(colm, "متابعة إلى الإعدادات", true, new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, MainActivity.class);
                i.putExtra("force", true);
                startActivity(i);
                finish();
            }
        });
        setContentView(sv);
    }

    private void showFatal(Throwable t) {
        ScrollView sv = new ScrollView(this);
        TextView tv = new TextView(this);
        tv.setTextIsSelectable(true);
        tv.setPadding(dp(16), Util.statusBarHeight(this) + dp(16), dp(16), dp(16));
        tv.setText("حدث خطأ أثناء بناء الشاشة:\n\n" + android.util.Log.getStackTraceString(t));
        sv.addView(tv);
        setContentView(sv);
    }

    private void copy(String s) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("err", s));
        Toast.makeText(this, "تم النسخ", Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------ الواجهة

    private void buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFFF2F2F7);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(16), Util.statusBarHeight(this) + dp(14), dp(16), Util.statusBarHeight(this) + dp(24));
        sv.addView(root);
        SafeFrame sf = new SafeFrame(this);
        sf.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        setContentView(sf);

        String ver = "";
        try { ver = "  v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Throwable t) { }
        TextView title = text("iOS Island" + ver, 34, Color.BLACK, true);
        root.addView(title);

        status = new TextView(this);
        status.setTextSize(14);
        status.setPadding(dp(14), dp(6), dp(14), dp(6));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.setMargins(0, dp(8), 0, dp(4));
        root.addView(status, sp);

        // تحذير البناء الناقص + آخر خطأ (يظهران فقط عند الحاجة)
        String miss = Util.missingClasses(this);
        if (miss.length() > 0) {
            LinearLayout g = group(root, "تحذير");
            TextView mt = text("أصناف ناقصة من التطبيق المثبّت: " + miss
                    + "\nأعد بناء المشروع بالكامل (Clean/Rebuild) ثم احذف القديم وثبّت الجديد.", 13, 0xFFB00020, false);
            mt.setPadding(dp(16), dp(12), dp(16), dp(12));
            mt.setTextIsSelectable(true);
            g.addView(mt);
        }
        final String err = Util.prefs(this).getString("err", "");
        if (err.length() > 0) {
            LinearLayout g = group(root, "آخر خطأ مسجّل");
            TextView et = text(err.length() > 1200 ? err.substring(0, 1200) : err, 11, 0xFFB00020, false);
            et.setPadding(dp(16), dp(12), dp(16), dp(8));
            et.setTextIsSelectable(true);
            g.addView(et);
            line(g);
            row(g, GRAY, Icons.OPEN, "نسخ الخطأ", null, new View.OnClickListener() {
                public void onClick(View v) { copy(err); }
            });
            line(g);
            row(g, RED, Icons.CLOSE, "مسح", null, new View.OnClickListener() {
                public void onClick(View v) {
                    Util.prefs(MainActivity.this).edit().remove("err").commit();
                    recreate();
                }
            });
        }

        // ---------- 1) الإعداد
        LinearLayout g1 = group(root, "الإعداد — اتبع الخطوات بالترتيب");
        stepRow(g1, BLUE, Icons.BOLT, "١. تفعيل الخدمة", new Check() {
            public boolean ok() { return IslandService.instance != null; }
        }, "مفعّلة", "اضغط ثم فعّل «iOS Island» في إمكانية الوصول", new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
        });
        line(g1);
        stepRow(g1, RED, Icons.BELL, "٢. صلاحية قراءة الإشعارات", new Check() {
            public boolean ok() { return NoteListener.connected; }
        }, "مفعّلة", "غير مفعّلة — اضغط للمنح", new View.OnClickListener() {
            public void onClick(View v) {
                try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
                catch (Exception e) { Toast.makeText(MainActivity.this, "الإعدادات ← الإشعارات ← الوصول إلى الإشعارات", Toast.LENGTH_LONG).show(); }
            }
        });
        line(g1);
        stepRow(g1, ORANGE, Icons.SUN, "٣. تعديل إعدادات النظام (السطوع والتدوير)", new Check() {
            public boolean ok() { return Settings.System.canWrite(MainActivity.this); }
        }, "مسموح", "غير مسموح — اضغط للسماح", new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        });
        line(g1);
        stepRow(g1, GREEN, Icons.BATTERY, "٤. استثناء من توفير البطارية", new Check() {
            public boolean ok() {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
            }
        }, "مستثنى", "غير مستثنى — اضغط للاستثناء", new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
        });
        line(g1);
        stepRow(g1, INDIGO, Icons.GRID, "٥. تعيين كواجهة رئيسية", new Check() {
            public boolean ok() {
                Intent i = new Intent(Intent.ACTION_MAIN);
                i.addCategory(Intent.CATEGORY_HOME);
                ResolveInfo ri = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
                return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
            }
        }, "مفعّلة", "غير مفعّلة — اضغط للاختيار", new View.OnClickListener() {
            public void onClick(View v) {
                try { startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)); }
                catch (Exception e) { Toast.makeText(MainActivity.this, "الإعدادات ← التطبيقات ← التطبيقات الافتراضية", Toast.LENGTH_LONG).show(); }
            }
        });

        // ---------- أقسام قابلة للطي (الإعدادات الأصلية كلها داخلها، بنفس المفاتيح)
        LinearLayout secLook = section(root, "المظهر والخلفية", "look", true);
        LinearLayout secGlass = section(root, "تأثيرات الزجاج (Liquid Glass)", "glass", false);
        LinearLayout secCc = section(root, "مركز التحكم", "cc", false);
        LinearLayout secPerf = section(root, "الأداء والحركة", "perf", false);
        LinearLayout secOther = section(root, "إعدادات أخرى", "other", false);

        // ---------- نمط خلفية مركز التحكم (أربعة أوضاع متنافية، تُقرأ عند كل فتح)
        LinearLayout gbg = group(secLook, "نمط خلفية مركز التحكم");
        final String[] bgKeys = {"blur", "clear", "solid", "transparent"};
        String[] bgNames = {"مشوشة", "واضحة", "بدون خلفية", "شفافة"};
        String[] bgSubs = {"خلفية الشاشة مع تمويه", "خلفية الشاشة بدقتها الكاملة دون تمويه",
                "لون موحد بدل الصورة", "بلا خلفية؛ يظهر ما خلف مركز التحكم مباشرة"};
        final TextView[] bgMarks = new TextView[4];
        String curBg = Util.prefs(this).getString("ccBg", "blur");
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView[] so = new TextView[1];
            LinearLayout r = rowBase(BLUE, Icons.GRID, bgNames[i], bgSubs[i], so);
            bgMarks[i] = text("✓", 20, 0xFF007AFF, true);
            bgMarks[i].setVisibility(bgKeys[i].equals(curBg) ? View.VISIBLE : View.INVISIBLE);
            r.addView(bgMarks[i]);
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Util.prefs(MainActivity.this).edit().putString("ccBg", bgKeys[idx]).commit();
                    for (int k = 0; k < 4; k++) bgMarks[k].setVisibility(k == idx ? View.VISIBLE : View.INVISIBLE);
                }
            });
            gbg.addView(r, new LinearLayout.LayoutParams(-1, -2));
            if (i < 3) line(gbg);
        }

        // ---------- 2) المظهر
        LinearLayout g2 = group(secLook, "المظهر");
        final TextView[] wpSub = new TextView[1];
        wpSub[0] = row(g2, PINK, Icons.SUN, "خلفية القفل ومركز التحكم والإشعارات", "", new View.OnClickListener() {
            public void onClick(View v) { pickWallpaper(); }
        });
        updaters.add(new Runnable() {
            public void run() {
                wpSub[0].setText(Util.wpFile(MainActivity.this).exists()
                        ? "✓ تم اختيار صورة — اضغط للتغيير" : "اختر صورة (أندرويد يمنع قراءة خلفية النظام)");
            }
        });
        line(g2);
        switchRow(g2, PURPLE, Icons.DEVICE, "إظهار الجزيرة السوداء دائماً",
                "عند الإيقاف تظهر فقط عند وصول إشعار", "islandShow", true, new Runnable() {
            public void run() { if (IslandService.instance != null) IslandService.instance.applyIslandPrefs(); }
        });
        line(g2);
        LinearLayout sz = new LinearLayout(this);
        sz.setOrientation(LinearLayout.VERTICAL);
        sz.setPadding(dp(16), dp(10), dp(16), dp(10));
        sz.addView(text("حجم الجزيرة", 15, Color.BLACK, false));
        SeekBar sk = new SeekBar(this);
        sk.setMax(70);
        sk.setProgress(Util.prefs(this).getInt("islandW", 96) - 60);
        sk.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (!user) return;
                Util.prefs(MainActivity.this).edit().putInt("islandW", 60 + p).commit();
                if (IslandService.instance != null) IslandService.instance.applyIslandPrefs();
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        sz.addView(sk);
        g2.addView(sz);
        line(g2);
        switchRow(g2, BLUE, Icons.GRID, "نقاط الصفحات في الشاشة الرئيسية",
                "تدل على رقم الصفحة الحالية (مثل iOS)", "dots", true, null);
        line(g2);
        switchRow(g2, GRAY, Icons.CHEVRON_UP, "مؤشر الصفحة الرئيسية",
                "اسحب للأعلى للرجوع، وانتظر للتطبيقات الأخيرة", "indicator", true, new Runnable() {
            public void run() { if (IslandService.instance != null) IslandService.instance.rebuildHomeBar(); }
        });

        // ---------- 3) شاشة القفل
        LinearLayout g3 = group(secOther, "شاشة القفل");
        switchRow(g3, INDIGO, Icons.DEVICE, "تفعيل شاشة القفل عند إطفاء الشاشة", null, "lock", false, null);
        line(g3);
        final TextView[] pinSub = new TextView[1];
        pinSub[0] = row(g3, ORANGE, Icons.GRID, "رمز القفل", "", new View.OnClickListener() {
            public void onClick(View v) { pinDialog(); }
        });
        updaters.add(new Runnable() {
            public void run() {
                int len = Util.prefs(MainActivity.this).getInt("pinLen", 0);
                pinSub[0].setText(len > 0 ? "مفعّل (" + len + " أرقام) — اضغط للتغيير" : "بدون رمز: يكفي السحب للأعلى");
            }
        });
        line(g3);
        TextView fpSub = switchRowCustom(g3, GREEN, Icons.DEVICE, "فتح تلقائي مع قفل النظام (بصمة)",
                "عندما يُفتح قفل النظام بالبصمة تُفتح شاشتنا فوراً بدون سحب", "fp", false, new Check() {
            public boolean ok() { return Util.secureLock(MainActivity.this); }
        }, "يلزم قفل أمان في الهاتف (بصمة/رمز/نمط)");
        TextView fn = text("ملاحظة: القفل الأصلي يبقى هو الحامي، وشاشتنا تظهر فوقه وتختفي بعد فتحه.", 12, GRAY, false);
        fn.setPadding(dp(16), dp(4), dp(16), dp(10));
        g3.addView(fn);

        // ---------- مركز التحكم: تمويه الحركة
        LinearLayout gperf = group(secPerf, null);
        String blurSub;
        if (!GlassFx.supported()) blurSub = "غير مدعوم على هذا الإصدار من أندرويد (يلزم 12 أو أحدث)";
        else if (Util.prefs(this).getBoolean("ccBlurAuto", false) && !Util.prefs(this).getBoolean("ccBlur", true))
            blurSub = "عُطّل تلقائياً بسبب بطء الأداء. فعّله لإعادة المحاولة";
        else blurSub = "تمويه ينجلي أثناء الفتح والإغلاق. أوقفه إن شعرت ببطء";
        switchRow(gperf, PURPLE, Icons.GRID, "تمويه حركي لمركز التحكم", blurSub, "ccBlur", true, new Runnable() {
            public void run() { Util.prefs(MainActivity.this).edit().putBoolean("ccBlurAuto", false).apply(); }
        });
        LinearLayout ggl = group(secGlass, null);
        String lensSub;
        if (!GlassLens.supported()) lensSub = android.os.Build.VERSION.SDK_INT < 33
                ? "غير مدعومة على هذا الإصدار (يلزم أندرويد 13 أو أحدث)" : "تعذّر تشغيلها على هذا الجهاز";
        else if (Util.prefs(this).getBoolean("ccLensCrash", false) && !Util.prefs(this).getBoolean("ccLens", true))
            lensSub = "عُطّلت تلقائياً بعد توقف غير متوقع. فعّلها لإعادة المحاولة";
        else if (Util.prefs(this).getBoolean("ccLensAuto", false) && !Util.prefs(this).getBoolean("ccLens", true))
            lensSub = "عُطّلت تلقائياً بسبب بطء الأداء. فعّلها لإعادة المحاولة";
        else lensSub = "محاكاة بصرية لانحناء الضوء قرب حواف الزجاج (تعمل مع الخلفية «مشوشة»). أوقفها إن شعرت ببطء";
        switchRow(ggl, PURPLE, Icons.GRID, "عدسة الزجاج", lensSub, "ccLens", true, new Runnable() {
            public void run() {
                Util.prefs(MainActivity.this).edit().putBoolean("ccLensAuto", false).putBoolean("ccLensCrash", false).apply();
            }
        });
        line(ggl);
        String proSub;
        if (!GlassMaterial.supported()) proSub = android.os.Build.VERSION.SDK_INT < 33
                ? "غير مدعومة على هذا الإصدار (يلزم أندرويد 13 أو أحدث)" : "تعذّر تشغيلها على هذا الجهاز";
        else if (Util.prefs(this).getBoolean("ccGlassProCrash", false) && !Util.prefs(this).getBoolean("ccGlassPro", false))
            proSub = "عُطّلت تلقائياً بعد توقف غير متوقع. فعّلها لإعادة المحاولة";
        else if (Util.prefs(this).getBoolean("ccGlassProAuto", false) && !Util.prefs(this).getBoolean("ccGlassPro", false))
            proSub = "عُطّلت تلقائياً بسبب بطء الأداء. فعّلها لإعادة المحاولة";
        else {
            proSub = "تجريبية: تعمل حالياً مع الخلفية «بدون خلفية» فقط. أوقفها للعودة للمادة السابقة";
            int slowN = Util.prefs(this).getInt("ccGlassProSlow", -1);
            if (slowN >= 0) proSub += "\nآخر قياس: " + slowN + " إطار بطيء أثناء الفتح";
        }
        switchRow(ggl, PURPLE, Icons.GRID, "مادة زجاج متقدمة", proSub, "ccGlassPro", false, new Runnable() {
            public void run() {
                Util.prefs(MainActivity.this).edit().putBoolean("ccGlassProAuto", false).putBoolean("ccGlassProCrash", false).apply();
            }
        });

        // ---------- 4) الإشعارات
        LinearLayout g4 = group(secOther, "الإشعارات");
        switchRow(g4, RED, Icons.BELL, "إخفاء إشعارات النظام الأصلية",
                "تظهر في الجزيرة فقط؛ عند الإيقاف يعود النظام لعرضها", "hideorig", true, null);

        // ---------- 5) حجب لوحة النظام
        LinearLayout g5 = group(secCc, "حجب لوحة النظام الأصلية");
        switchRow(g5, TEAL, Icons.CHEVRON_UP, "منع السحب من أعلى الشاشة",
                "اليمين: مركز التحكم — الباقي: الإشعارات", "block", true, new Runnable() {
            public void run() { if (IslandService.instance != null) IslandService.instance.rebuildEdge(); }
        });
        line(g5);
        final Runnable shApply = new Runnable() {
            public void run() {
                if (!ShizukuBridge.libraryPresent() || !ShizukuBridge.granted()) {
                    ShizukuBridge.request();
                    Toast.makeText(MainActivity.this, "Shizuku غير جاهز. شغّله وامنح الصلاحية ثم أعد المحاولة.", Toast.LENGTH_LONG).show();
                    return;
                }
                ShizukuBridge.apply(MainActivity.this);
            }
        };
        switchRow(g5, INDIGO, Icons.BELL, "حجب لوحة إشعارات النظام (Shizuku)",
                "يمنع سحب لوحة الإشعارات الأصلية من الأعلى", "shNotif", false, shApply);
        line(g5);
        switchRow(g5, BLUE, Icons.TORCH, "حجب الإعدادات السريعة للنظام (Shizuku)",
                "يمنع لوحة الإعدادات السريعة الأصلية", "shQs", false, shApply);
        line(g5);
        row(g5, RED, Icons.CLOSE, "استعادة لوحة النظام الأصلية", "تُلغي الحجب حتى لو كان الخياران مفعّلين", new View.OnClickListener() {
            public void onClick(View v) {
                ShizukuBridge.restoreAll(MainActivity.this);
                Toast.makeText(MainActivity.this, "تمت استعادة لوحة النظام", Toast.LENGTH_SHORT).show();
                recreate();
            }
        });
        line(g5);
        final TextView[] shSub = new TextView[1];
        shSub[0] = row(g5, PINK, Icons.BOLT, "حالة Shizuku (متقدم)", "", new View.OnClickListener() {
            public void onClick(View v) { shizukuDialog(); }
        });
        updaters.add(new Runnable() {
            public void run() {
                String s = ShizukuBridge.status();
                shSub[0].setText(s.length() > 70 ? s.substring(0, 70) + "…" : s);
            }
        });

        // ---------- 6) تجربة
        LinearLayout g6 = group(secOther, "تجربة");
        row(g6, PURPLE, Icons.DEVICE, "الجزيرة", "إشعار تجريبي", new View.OnClickListener() {
            public void onClick(View v) {
                if (IslandService.instance != null) IslandService.instance.showNotice("iOS Island", "الجزيرة تعمل. اضغطني لفتح مركز الإشعارات");
                else needService();
            }
        });
        line(g6);
        row(g6, BLUE, Icons.TORCH, "مركز التحكم", null, new View.OnClickListener() {
            public void onClick(View v) {
                if (IslandService.instance != null) IslandService.instance.openControlCenter();
                else needService();
            }
        });
        line(g6);
        row(g6, INDIGO, Icons.DEVICE, "شاشة القفل", null, new View.OnClickListener() {
            public void onClick(View v) {
                if (IslandService.instance != null) IslandService.instance.previewLock();
                else needService();
            }
        });
        line(g6);
        row(g6, ORANGE, Icons.BELL, "مركز الإشعارات", null, new View.OnClickListener() {
            public void onClick(View v) {
                if (IslandService.instance != null) IslandService.instance.openNoticeCenter();
                else needService();
            }
        });

        TextView note = text("إن نسيت الرمز: أعد تشغيل الهاتف في الوضع الآمن ثم احذف التطبيق. "
                + "يفضَّل إبقاء قفل النظام مفعّلاً لحماية بياناتك.", 12, GRAY, false);
        note.setPadding(dp(8), dp(14), dp(8), 0);
        root.addView(note);

        refresh();
    }

    private static final int REQ_WP = 41;

    private void pickWallpaper() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            startActivityForResult(Intent.createChooser(i, "اختر خلفية"), REQ_WP);
        } catch (Throwable t) {
            Toast.makeText(this, "لا يوجد تطبيق لاختيار الصور", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, final Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_WP || res != RESULT_OK || data == null || data.getData() == null) return;
        Toast.makeText(this, "جارٍ حفظ الخلفية…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                final boolean ok = Util.saveWallpaper(MainActivity.this, data.getData());
                runOnUiThread(new Runnable() {
                    public void run() {
                        Toast.makeText(MainActivity.this, ok ? "تم تعيين الخلفية" : "تعذّر قراءة الصورة", Toast.LENGTH_SHORT).show();
                        if (built) refresh();
                    }
                });
            }
        }).start();
    }

    private void needService() {
        Toast.makeText(this, "فعّل الخدمة أولاً", Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------ الحوارات

    private void shizukuDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Shizuku")
                .setMessage(ShizukuBridge.status()
                        + "\n\nالحجب بالطبقة العلوية يعمل بدون Shizuku. Shizuku يضيف حجباً على مستوى النظام فقط.")
                .setPositiveButton("ربط", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        ShizukuBridge.request();
                        refresh();
                    }
                })
                .setNeutralButton("تطبيق الحجب", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { ShizukuBridge.disableShade(); }
                })
                .setNegativeButton("استعادة لوحة النظام", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { ShizukuBridge.enableShade(); }
                })
                .show();
    }

    private void pinDialog() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        et.setHint("من 4 إلى 8 أرقام");
        new AlertDialog.Builder(this)
                .setTitle("رمز القفل")
                .setView(et)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String s = et.getText().toString();
                        if (s.length() < 4 || s.length() > 8) {
                            Toast.makeText(MainActivity.this, "الرمز من 4 إلى 8 أرقام", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Util.prefs(MainActivity.this).edit()
                                .putString("pinHash", Util.hash(s))
                                .putInt("pinLen", s.length()).commit();
                        refresh();
                    }
                })
                .setNeutralButton("حذف الرمز", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Util.prefs(MainActivity.this).edit().remove("pinHash").remove("pinLen").commit();
                        refresh();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    // ------------------------------------------------------------ مكوّنات الواجهة

    private interface Check { boolean ok(); }

    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    /** قسم قابل للفتح والإغلاق بحركة ارتفاع؛ حالته محفوظة، ويعيد الحاوية التي تُضاف إليها المجموعات */
    private LinearLayout section(LinearLayout parent, String title, final String key, boolean defOpen) {
        final boolean open0 = Util.prefs(this).getBoolean("sec_" + key, defOpen);
        final LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(12), dp(18), dp(12), dp(8));
        TextView t = text(title, 18, Color.BLACK, true);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView chev = text("‹", 26, 0xFF8E8E93, false);
        chev.setRotation(open0 ? -90f : 0f);
        head.addView(chev);
        parent.addView(head, new LinearLayout.LayoutParams(-1, -2));
        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(open0 ? View.VISIBLE : View.GONE);
        parent.addView(body, new LinearLayout.LayoutParams(-1, open0 ? -2 : 0));
        final boolean[] isOpen = {open0};
        head.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final boolean to = !isOpen[0];
                isOpen[0] = to;
                Util.prefs(MainActivity.this).edit().putBoolean("sec_" + key, to).apply();
                final ViewGroup.LayoutParams lp = body.getLayoutParams();
                int w = head.getWidth() > 0 ? head.getWidth() : getResources().getDisplayMetrics().widthPixels;
                body.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                final int full = Math.max(1, body.getMeasuredHeight());
                if (to) { lp.height = 0; body.setLayoutParams(lp); body.setVisibility(View.VISIBLE); }
                chev.animate().rotation(to ? -90f : 0f).setDuration(220).start();
                ValueAnimator va = to ? ValueAnimator.ofInt(0, full) : ValueAnimator.ofInt(body.getHeight() > 0 ? body.getHeight() : full, 0);
                va.setDuration(260);
                va.setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f));
                va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    public void onAnimationUpdate(ValueAnimator a) {
                        lp.height = (Integer) a.getAnimatedValue();
                        body.setLayoutParams(lp);
                    }
                });
                va.addListener(new android.animation.AnimatorListenerAdapter() {
                    public void onAnimationEnd(android.animation.Animator a) {
                        if (isOpen[0]) { lp.height = -2; body.setLayoutParams(lp); }
                        else { lp.height = 0; body.setLayoutParams(lp); body.setVisibility(View.GONE); }
                    }
                });
                va.start();
            }
        });
        return body;
    }

    /** مجموعة بيضاء مستديرة مع عنوان صغير فوقها (مثل iOS) */
    private LinearLayout group(LinearLayout parent, String title) {
        if (title != null) {
            TextView h = text(title, 13, GRAY, false);
            h.setPadding(dp(12), dp(20), dp(12), dp(6));
            parent.addView(h);
        } else {
            parent.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(8)));
        }
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Util.round(Color.WHITE, dp(14)));
        parent.addView(c, new LinearLayout.LayoutParams(-1, -2));
        return c;
    }

    private void line(LinearLayout g) {
        View v = new View(this);
        v.setBackgroundColor(0xFFE5E5EA);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 1);
        p.setMargins(dp(58), 0, 0, 0);
        p.setMarginStart(dp(58));
        g.addView(v, p);
    }

    /** مربع أيقونة ملوّن مستدير */
    private View badge(int color, int icon) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Util.round(color, dp(8)));
        f.addView(new Icons(this, icon, Color.WHITE), new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        return f;
    }

    private LinearLayout rowBase(int color, int icon, String title, String sub, TextView[] subOut) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(11), dp(14), dp(11));
        r.addView(badge(color, icon), new LinearLayout.LayoutParams(dp(30), dp(30)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(title, 15, Color.BLACK, false));
        TextView s = text(sub == null ? "" : sub, 12, GRAY, false);
        s.setVisibility(sub == null ? View.GONE : View.VISIBLE);
        tx.addView(s);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1f);
        tp.setMarginStart(dp(12));
        r.addView(tx, tp);
        subOut[0] = s;
        return r;
    }

    /** صف قابل للنقر مع سهم؛ يعيد نص العنوان الفرعي لتحديثه */
    private TextView row(LinearLayout g, int color, int icon, String title, String sub, View.OnClickListener l) {
        TextView[] so = new TextView[1];
        LinearLayout r = rowBase(color, icon, title, sub, so);
        TextView chev = text("‹", 22, 0xFFC7C7CC, false);
        r.addView(chev);
        r.setOnClickListener(l);
        g.addView(r, new LinearLayout.LayoutParams(-1, -2));
        if (sub != null && sub.length() == 0) so[0].setVisibility(View.VISIBLE);
        return so[0];
    }

    /** خطوة إعداد: العنوان + حالتها (✓ أخضر أو تنبيه برتقالي) */
    private void stepRow(LinearLayout g, int color, int icon, String title, final Check chk,
                         final String okText, final String badText, View.OnClickListener l) {
        final TextView sub = row(g, color, icon, title, "", l);
        sub.setVisibility(View.VISIBLE);
        updaters.add(new Runnable() {
            public void run() {
                boolean ok = chk.ok();
                sub.setText(ok ? "✓ " + okText : badText);
                sub.setTextColor(ok ? 0xFF1E8E3E : 0xFFE07B00);
            }
        });
    }

    private void switchRow(LinearLayout g, int color, int icon, String title, String sub,
                           final String key, boolean def, final Runnable after) {
        TextView[] so = new TextView[1];
        LinearLayout r = rowBase(color, icon, title, sub, so);
        Switch sw = new Switch(this);
        sw.setChecked(Util.prefs(this).getBoolean(key, def));
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton v, boolean on) {
                Util.prefs(MainActivity.this).edit().putBoolean(key, on).commit();
                if (after != null) after.run();
            }
        });
        r.addView(sw);
        g.addView(r, new LinearLayout.LayoutParams(-1, -2));
    }

    /** مفتاح يتطلب شرطاً (مثل وجود قفل أمان) وإلا يُرفض التفعيل برسالة */
    private TextView switchRowCustom(LinearLayout g, int color, int icon, String title, String sub,
                                     final String key, boolean def, final Check need, final String needMsg) {
        TextView[] so = new TextView[1];
        LinearLayout r = rowBase(color, icon, title, sub, so);
        Switch sw = new Switch(this);
        sw.setChecked(Util.prefs(this).getBoolean(key, def));
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton v, boolean on) {
                if (on && !need.ok()) {
                    v.setChecked(false);
                    Toast.makeText(MainActivity.this, needMsg, Toast.LENGTH_LONG).show();
                    return;
                }
                Util.prefs(MainActivity.this).edit().putBoolean(key, on).commit();
            }
        });
        r.addView(sw);
        g.addView(r, new LinearLayout.LayoutParams(-1, -2));
        return so[0];
    }

    private void btn(LinearLayout parent, String label, boolean primary, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(primary ? Color.WHITE : 0xFF007AFF);
        b.setBackground(Util.round(primary ? 0xFF007AFF : 0xFFEEF3FB, dp(12)));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(48));
        p.setMargins(0, dp(8), 0, 0);
        parent.addView(b, p);
    }
}
