package com.iosisland.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;

/**
 * شاشة تشخيص مستقلة (تعمل في عملية منفصلة ولا تعتمد على Util أو غيره):
 * تعرض سبب الانهيار الأخير، آخر خطوة وصل لها التطبيق، الأصناف الناقصة من الـ APK،
 * ومعلومات الجهاز. تظهر تلقائياً بعد أي انهيار، ولها أيقونة خاصة في قائمة التطبيقات.
 */
public class DiagActivity extends Activity {

    private static final String[] CLASSES = {
            "CrashApp", "Util", "Note", "NoteCallbacks", "Notes", "NoteListener", "Icons", "IosIcon",
            "Spring", "SafeFrame", "VerticalSlider", "NoticeCenter", "ControlCenter", "LockScreen",
            "ShizukuBridge", "IslandService", "HomeActivity", "MainActivity"
    };

    private String report = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            report = buildReport();
        } catch (Throwable t) {
            report = "تعذّر بناء التقرير: " + t;
        }
        final float d = getResources().getDisplayMetrics().density;

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (16 * d);
        col.setPadding(p, (int) (36 * d), p, (int) (32 * d));
        sv.addView(col);

        TextView title = new TextView(this);
        title.setText("تشخيص iOS Island");
        title.setTextSize(22);
        title.setTextColor(Color.BLACK);
        col.addView(title);

        TextView body = new TextView(this);
        body.setText(report);
        body.setTextSize(12);
        body.setTextColor(0xFF222222);
        body.setTextIsSelectable(true);
        body.setPadding(0, (int) (12 * d), 0, (int) (12 * d));
        col.addView(body);

        col.addView(button("إغلاق", new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        }));
        col.addView(button("نسخ التقرير", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("diag", report));
                    Toast.makeText(DiagActivity.this, "تم النسخ", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) { }
            }
        }));
        col.addView(button("مشاركة التقرير", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_TEXT, report);
                    startActivity(Intent.createChooser(i, "مشاركة"));
                } catch (Throwable t) { }
            }
        }));
        col.addView(button("مسح سجل الانهيار", new View.OnClickListener() {
            public void onClick(View v) {
                try { new File(getFilesDir(), "crash.txt").delete(); } catch (Throwable t) { }
                try {
                    SharedPreferences sp = getSharedPreferences("iosisland", MODE_PRIVATE);
                    sp.edit().remove("err").putBoolean("mainRunning", false).putBoolean("homeRunning", false).commit();
                } catch (Throwable t) { }
                Toast.makeText(DiagActivity.this, "تم المسح", Toast.LENGTH_SHORT).show();
            }
        }));
        col.addView(button("مسح سجل القفل", new View.OnClickListener() {
            public void onClick(View v) {
                try { getSharedPreferences("iosisland", MODE_PRIVATE).edit().remove("lockTrace").apply(); } catch (Throwable t) { }
                Toast.makeText(DiagActivity.this, "تم المسح", Toast.LENGTH_SHORT).show();
            }
        }));
        col.addView(button("محاولة فتح الإعدادات", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    Intent i = new Intent(DiagActivity.this, MainActivity.class);
                    i.putExtra("force", true);
                    startActivity(i);
                } catch (Throwable t) {
                    Toast.makeText(DiagActivity.this, "فشل: " + t, Toast.LENGTH_LONG).show();
                }
            }
        }));
        setContentView(sv);
    }

    private Button button(String text, View.OnClickListener l) {
        Button bt = new Button(this);
        bt.setText(text);
        bt.setOnClickListener(l);
        return bt;
    }

    private String buildReport() {
        StringBuilder sb = new StringBuilder();

        sb.append("== الجهاز ==\n");
        sb.append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                .append("  | Android ").append(Build.VERSION.RELEASE)
                .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            sb.append("إصدار التطبيق: ").append(pi.versionName).append(" (").append(pi.versionCode).append(")\n");
        } catch (Throwable t) { sb.append("إصدار التطبيق: غير معروف\n"); }

        sb.append("\n== آخر انهيار ==\n");
        String crash = readFile(new File(getFilesDir(), "crash.txt"));
        sb.append(crash.length() == 0 ? "لا يوجد انهيار مسجّل.\n" : crash + "\n");

        sb.append("\n== آخر خطوة وصل لها التطبيق ==\n");
        try {
            SharedPreferences sp = getSharedPreferences("iosisland", MODE_PRIVATE);
            sb.append("step: ").append(sp.getString("step", "—")).append("\n");
            sb.append("mainRunning=").append(sp.getBoolean("mainRunning", false))
                    .append("  homeRunning=").append(sp.getBoolean("homeRunning", false)).append("\n");
            String err = sp.getString("err", "");
            if (err.length() > 0) sb.append("\nخطأ محفوظ:\n").append(err).append("\n");
        } catch (Throwable t) { sb.append("تعذّرت القراءة: ").append(t).append("\n"); }

        sb.append("\n== سجل شاشة القفل (lockTrace، محلي) ==\n");
        try {
            String lt = getSharedPreferences("iosisland", MODE_PRIVATE).getString("lockTrace", "");
            sb.append(lt.length() == 0 ? "لا يوجد سجل.\n" : lt);
        } catch (Throwable t) { sb.append("تعذّرت القراءة: ").append(t).append("\n"); }

        sb.append("\n== فحص الأصناف داخل الـ APK ==\n");
        int bad = 0;
        for (String n : CLASSES) {
            String full = "com.iosisland.app." + n;
            try {
                Class.forName(full, true, getClassLoader());
                sb.append("✓ ").append(n).append("\n");
            } catch (Throwable t) {
                bad++;
                sb.append("✗ ").append(n).append("  ←  ").append(t.getClass().getSimpleName())
                        .append(": ").append(String.valueOf(t.getMessage())).append("\n");
            }
        }
        sb.append(bad == 0 ? "\nكل الأصناف موجودة وتُحمَّل.\n"
                : "\nالأصناف المعلَّمة بـ ✗ ناقصة أو معطوبة: هذا غالباً سبب الانهيار (البناء لم يشمل الملفات).\n"
                + "الحل: في AIDE نفّذ Clean، وتأكد أن كل ملفات src/com/iosisland/app مضافة، ثم ابنِ من جديد.\n");
        return sb.toString();
    }

    private String readFile(File f) {
        try {
            if (!f.exists()) return "";
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[(int) Math.min(f.length(), 8000)];
            int n = in.read(buf);
            in.close();
            return new String(buf, 0, Math.max(0, n), "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }
}
