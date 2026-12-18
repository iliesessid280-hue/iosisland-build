package com.iosisland.app;

import android.app.Application;
import android.content.Intent;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * يلتقط أي انهيار ويحفظه في ملف ثم يفتح شاشة التشخيص (DiagActivity) في عملية منفصلة.
 * لا يعتمد على أي صنف آخر في المشروع حتى يعمل حتى لو كانت بقية الأصناف ناقصة.
 */
public class CrashApp extends Application {

    private static String currentProcess() {
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/proc/self/cmdline"));
            String l = r.readLine();
            r.close();
            return l == null ? "" : l.trim().replace("\u0000", "");
        } catch (Throwable t) {
            return "";
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                public void uncaughtException(Thread t, Throwable e) {
                    try {
                        StringWriter sw = new StringWriter();
                        e.printStackTrace(new PrintWriter(sw));
                        String s = "الوقت: " + new java.util.Date() + "\nالخيط: " + t.getName()
                                + "\nالعملية: " + Thread.currentThread().getName() + "\n\n" + sw;
                        if (s.length() > 6000) s = s.substring(0, 6000);
                        FileOutputStream o = new FileOutputStream(new File(getFilesDir(), "crash.txt"), false);
                        o.write(s.getBytes("UTF-8"));
                        o.close();
                        // لا تفتح شاشة التشخيص إلا مرة كل 10 دقائق (لتجنّب حلقة الانهيار المتكرر)
                        File stamp = new File(getFilesDir(), "diag.stamp");
                        long now = System.currentTimeMillis();
                        boolean recent = stamp.exists() && now - stamp.lastModified() < 10 * 60 * 1000L;
                        boolean isMain = getPackageName().equals(currentProcess());
                        if (!recent && isMain) {
                            FileOutputStream st = new FileOutputStream(stamp, false);
                            st.write(1);
                            st.close();
                            stamp.setLastModified(now);
                            Intent i = new Intent(CrashApp.this, DiagActivity.class);
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            i.putExtra("fromCrash", true);
                            startActivity(i);
                            try { Thread.sleep(400); } catch (Throwable x) { }
                        }
                    } catch (Throwable x) { }
                    if (prev != null) prev.uncaughtException(t, e);
                }
            });
        } catch (Throwable x) { }
    }
}
