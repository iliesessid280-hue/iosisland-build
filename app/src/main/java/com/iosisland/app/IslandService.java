package com.iosisland.app;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.app.Notification;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.graphics.Typeface;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;

public class IslandService extends AccessibilityService {

    public static IslandService instance;

    private static final int FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;

    private WindowManager wm;
    private final Handler h = new Handler(Looper.getMainLooper());

    private FrameLayout island;
    private FrameLayout homeBar;
    private LinearLayout peek;
    private ImageView peekIcon;
    private TextView peekTitle;
    private TextView peekText;
    private GradientDrawable islandBg;
    private WindowManager.LayoutParams islandLp;
    private boolean expanded;

    private View edge;
    private ControlCenter cc;
    private LockScreen lock;
    private NoticeCenter notices;
    private String lastNotice = "";
    private long lastNoticeTime;

    private final NoteCallbacks noteListener = new NoteCallbacks() {
        public void onPosted(final Note n, final boolean silent) {
            h.post(new Runnable() {
                public void run() {
                    LockScreen.diag("noteListener.onPosted run silent=" + silent + " notifOpen=" + (notices != null && notices.isOpen()));
                    if (lock != null) lock.addNotice(n.title + (n.text.length() > 0 ? ": " + n.text : ""));
                    if (notices != null) notices.refresh();
                    if (!silent && !(notices != null && notices.isOpen())) showPeek(n);
                }
            });
        }
        public void onRemoved(Note n) {
            h.post(new Runnable() {
                public void run() { if (notices != null) notices.refresh(); }
            });
        }
    };

    private final Runnable autoCollapse = new Runnable() {
        public void run() { collapse(); }
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                if (cc != null) cc.close();
                if (notices != null) notices.close();
                try { ShizukuBridge.apply(IslandService.this); } catch (Throwable t) { }
                if (Util.prefs(IslandService.this).getBoolean("lock", false)) lock.show();
            } else if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) {
                // قياس فقط: توقيت USER_PRESENT وحالة قفل النظام
                LockScreen.diag("USER_PRESENT " + LockScreen.kg(IslandService.this)
                        + " lockShowing=" + (lock != null && lock.isShowing())
                        + " fp=" + Util.prefs(IslandService.this).getBoolean("fp", false));
                LockScreen.kgWatch(IslandService.this, "userPresent");
                // المستخدم فتح قفل النظام الأصلي (بصمة مثلاً): نفتح شاشتنا معه تلقائياً
                if (lock != null && lock.isShowing() && Util.prefs(IslandService.this).getBoolean("fp", false)) {
                    android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
                    if (km != null && km.isDeviceSecure()) lock.unlockFromSystem();
                }
            }
        }
    };

    private int dp(float v) { return Util.dp(this, v); }

    private WindowManager.LayoutParams lp(int w, int hgt) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, hgt,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, FLAGS, PixelFormat.TRANSLUCENT);
        Util.cutout(p);
        return p;
    }

    // ---------------------------------------------------------- lifecycle

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        try {
            cc = new ControlCenter(this, wm);
            lock = new LockScreen(this, wm);
            notices = new NoticeCenter(this, wm);
            buildEdge();
            buildIsland();
            buildHomeBar();
            Notes.setListener(noteListener);
            IntentFilter sf = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            sf.addAction(Intent.ACTION_USER_PRESENT);
            registerReceiver(screenReceiver, sf);
            ShizukuBridge.init(this);
            if (ShizukuBridge.granted()) {
                ShizukuBridge.apply(this);
            }
            // بعد إعادة تشغيل الهاتف
            if (Util.prefs(this).getBoolean("lock", false)
                    && SystemClock.elapsedRealtime() < 3 * 60 * 1000) {
                lock.show();
            }
        } catch (Throwable e) {
            Util.saveError(this, "Service", e);
        }
    }

    @Override
    public void onInterrupt() { }

    @Override
    public void onDestroy() {
        super.onDestroy();
        instance = null;
        Notes.setListener(null);
        try { unregisterReceiver(screenReceiver); } catch (Exception e) { }
        try { if (ShizukuBridge.granted()) ShizukuBridge.enableShade(); } catch (Throwable e) { }
        try { if (lock != null) lock.hideNow(); } catch (Exception e) { }
        try { if (cc != null) cc.close(); } catch (Exception e) { }
        if (islandAnim != null) islandAnim.cancel();
        try { if (island != null) wm.removeView(island); } catch (Exception e) { }
        try { if (edge != null) wm.removeView(edge); } catch (Exception e) { }
        removeHomeBar();
    }


    // ------------------------------------------------------------ مؤشر الصفحة الرئيسية

    public void rebuildHomeBar() {
        h.post(new Runnable() {
            public void run() { buildHomeBar(); }
        });
    }

    private void removeHomeBar() {
        try { if (homeBar != null) wm.removeView(homeBar); } catch (Exception e) { }
        homeBar = null;
    }

    /** اسحب للأعلى = الرئيسية، اسحب وانتظر قليلاً = التطبيقات الأخيرة */
    private void buildHomeBar() {
        removeHomeBar();
        if (!Util.prefs(this).getBoolean("indicator", true)) return;

        homeBar = new FrameLayout(this);
        final View pill = new View(this);
        pill.setBackground(Util.round(0xB3FFFFFF, dp(3)));
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(dp(124), dp(5),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        pp.bottomMargin = dp(7);
        homeBar.addView(pill, pp);

        homeBar.setOnTouchListener(new View.OnTouchListener() {
            float sy;
            long st;
            public boolean onTouch(View v, MotionEvent m) {
                switch (m.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sy = m.getRawY();
                        st = m.getEventTime();
                        pill.animate().scaleX(1.12f).scaleY(1.4f).setDuration(120).start();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float up = Math.max(0f, sy - m.getRawY());
                        pill.setTranslationY(-Math.min(up, dp(26)) * 0.6f);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float dy = sy - m.getRawY();
                        long held = m.getEventTime() - st;
                        pill.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(260)
                                .setInterpolator(Spring.smooth()).start();
                        if (m.getActionMasked() == MotionEvent.ACTION_UP && dy > dp(44)) {
                            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                            performGlobalAction(held > 450 ? GLOBAL_ACTION_RECENTS : GLOBAL_ACTION_HOME);
                        }
                        return true;
                }
                return true;
            }
        });

        WindowManager.LayoutParams l = lp(dp(230), dp(26));
        l.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        try {
            wm.addView(homeBar, l);
        } catch (Throwable t) {
            Util.saveError(this, "homeBar", t);
            homeBar = null;
        }
    }

    public void openControlCenter() {
        h.post(new Runnable() {
            public void run() { if (cc != null) cc.show(); }
        });
    }

    public void openNoticeCenter() {
        h.post(new Runnable() {
            public void run() { if (notices != null) { collapse(); notices.show(); } }
        });
    }

    public void rebuildEdge() {
        h.post(new Runnable() {
            public void run() {
                try { if (edge != null) wm.removeView(edge); } catch (Exception e) { }
                buildEdge();
            }
        });
    }

    // ---------------------------------------------------------- إعدادات الجزيرة (إظهار/حجم)

    private boolean restShown() { return Util.prefs(this).getBoolean("islandShow", true); }

    private int restW() { return dp(Util.prefs(this).getInt("islandW", 96)); }

    private int restH() { return Math.round(restW() * 0.30f); }

    private void setIslandVisible(boolean v) {
        if (island == null) return;
        island.setAlpha(v ? 1f : 0f);
        islandLp.flags = v ? FLAGS : (FLAGS | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        try { wm.updateViewLayout(island, islandLp); } catch (Exception e) { }
    }

    /** يُستدعى من شاشة الإعدادات بعد تغيير خيارات الجزيرة */
    public void applyIslandPrefs() {
        h.post(new Runnable() {
            public void run() {
                if (island == null) return;
                if (!expanded) {
                    islandLp.width = restW();
                    islandLp.height = restH();
                    islandBg.setCornerRadius(restH() / 2f);
                    try { wm.updateViewLayout(island, islandLp); } catch (Exception e) { }
                    setIslandVisible(restShown());
                }
            }
        });
    }

    public void previewLock() {
        h.post(new Runnable() {
            public void run() { if (lock != null) lock.show(); }
        });
    }

    // ---------------------------------------------------------- الإشعارات

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null) return;
        if (e.getEventType() != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) return;
        // إن كانت صلاحية قراءة الإشعارات مفعّلة فهي المصدر الأدق
        if (NoteListener.connected) return;

        if (SystemClock.elapsedRealtime() < Util.ignoreUntil) return;
        CharSequence pkg = e.getPackageName();
        if (pkg != null && pkg.toString().equals(getPackageName())) return;

        String title = "";
        String text = "";
        Parcelable p = e.getParcelableData();
        if (p instanceof Notification) {
            Bundle ex = ((Notification) p).extras;
            if (ex != null) {
                CharSequence t = ex.getCharSequence(Notification.EXTRA_TITLE);
                CharSequence b = ex.getCharSequence(Notification.EXTRA_TEXT);
                if (t != null) title = t.toString();
                if (b != null) text = b.toString();
            }
        }
        if (title.length() == 0 && text.length() == 0) {
            StringBuilder sb = new StringBuilder();
            for (CharSequence c : e.getText()) sb.append(c).append(' ');
            text = sb.toString().trim();
        }
        String app = pkg != null ? appName(pkg.toString()) : "";
        if (title.length() == 0) title = app;
        if (title.length() == 0 && text.length() == 0) return;

        String line = title + ":" + text;
        long now = SystemClock.elapsedRealtime();
        if (line.equals(lastNotice) && now - lastNoticeTime < 4000) return;
        lastNotice = line;
        lastNoticeTime = now;

        Note n = new Note();
        n.key = "acc:" + System.currentTimeMillis();
        n.pkg = pkg != null ? pkg.toString() : "";
        n.app = app;
        n.title = title;
        n.text = text;
        n.when = System.currentTimeMillis();
        try { n.icon = getPackageManager().getApplicationIcon(n.pkg); } catch (Exception ex2) { }
        Notes.post(n, false);
    }

    private String appName(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    // ---------------------------------------------------------- الجزيرة

    private void buildIsland() {
        islandBg = new GradientDrawable();
        islandBg.setColor(Color.BLACK);
        islandBg.setCornerRadius(restH() / 2f);

        island = new FrameLayout(this);
        island.setBackground(islandBg);

        peek = new LinearLayout(this);
        peek.setOrientation(LinearLayout.HORIZONTAL);
        peek.setGravity(Gravity.CENTER_VERTICAL);
        peek.setPadding(dp(14), dp(10), dp(18), dp(10));
        peek.setAlpha(0f);

        peekIcon = new ImageView(this);
        peekIcon.setBackground(Util.round(0xFF2C2C2E, dp(10)));
        peekIcon.setClipToOutline(true);
        peekIcon.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        peek.addView(peekIcon, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(12), 0, 0, 0);
        peekTitle = new TextView(this);
        peekTitle.setTextColor(Color.WHITE);
        peekTitle.setTextSize(14);
        peekTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        peekTitle.setSingleLine(true);
        peekTitle.setEllipsize(TextUtils.TruncateAt.END);
        peekText = new TextView(this);
        peekText.setTextColor(0xFFD1D1D6);
        peekText.setTextSize(13);
        peekText.setMaxLines(2);
        peekText.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(peekTitle);
        texts.addView(peekText);
        peek.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        island.addView(peek, new FrameLayout.LayoutParams(-1, -1));

        // نقرة = فتح مركز الإشعارات، سحب للأعلى = طيّ الجزيرة
        final int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        island.setOnTouchListener(new View.OnTouchListener() {
            float sy;
            float sx;
            public boolean onTouch(View v, MotionEvent m) {
                switch (m.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = m.getRawX();
                        sy = m.getRawY();
                        return true;
                    case MotionEvent.ACTION_UP:
                        float dy = m.getRawY() - sy;
                        float dx = m.getRawX() - sx;
                        if (dy < -dp(18) && expanded) {
                            collapse();
                        } else if (Math.abs(dx) < slop * 2 && Math.abs(dy) < slop * 2) {
                            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                            openNoticeCenter();
                        }
                        return true;
                }
                return true;
            }
        });

        islandLp = lp(restW(), restH());
        islandLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        islandLp.y = dp(10);
        wm.addView(island, islandLp);
        if (!restShown()) setIslandVisible(false);
    }

    /** للتجربة من شاشة الإعداد */
    public void showNotice(final String title, final String text) {
        Note n = new Note();
        n.key = "test:" + System.currentTimeMillis();
        n.pkg = getPackageName();
        n.app = getString(R.string.app_name);
        n.title = title;
        n.text = text == null ? "" : text;
        n.when = System.currentTimeMillis();
        try { n.icon = getPackageManager().getApplicationIcon(getPackageName()); } catch (Exception e) { }
        Notes.post(n, false);
    }

    private void showPeek(final Note n) {
        LockScreen.diag("showPeek");   // قياس فقط
        if (island == null) return;
        if (!restShown()) setIslandVisible(true);
        if (n.icon != null) peekIcon.setImageDrawable(n.icon);
        else peekIcon.setImageDrawable(null);
        peekTitle.setText(n.title);
        peekText.setText(n.text);
        peekText.setVisibility(n.text.length() > 0 ? View.VISIBLE : View.GONE);
        expand(n.text.length() > 0 ? dp(88) : dp(66));
        h.removeCallbacks(autoCollapse);
        h.postDelayed(autoCollapse, 5000);
    }

    private void expand(int height) {
        expanded = true;
        animateIsland(dp(350), height, dp(30), 1f, true);
    }

    private void collapse() {
        if (!expanded) return;
        expanded = false;
        h.removeCallbacks(autoCollapse);
        animateIsland(restW(), restH(), restH() / 2f, 0f, false);
    }

    private ValueAnimator islandAnim;

    private void animateIsland(final int toW, final int toH, final float toR,
                               final float toAlpha, boolean smoothSpring) {
        // لا نسمح بحركتين متعارضتين: نلغي القديمة ونكمل من الحجم الحالي
        LockScreen.diag("animateIsland toW=" + toW + " toH=" + toH + " expanded=" + expanded);   // قياس فقط
        if (islandAnim != null) islandAnim.cancel();
        final int fw = islandLp.width;
        final int fh = islandLp.height;
        final float fr = islandBg.getCornerRadius();
        final float fa = peek.getAlpha();
        if (fw == toW && fh == toH) {
            peek.setAlpha(toAlpha);
            if (!expanded && !restShown()) setIslandVisible(false);
            return;
        }

        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(smoothSpring ? 420 : 300);
        a.setInterpolator(smoothSpring ? new Spring(0.9f, 12f) : new AccelerateDecelerateInterpolator());
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator va) {
                float t = (Float) va.getAnimatedValue();
                islandLp.width = Math.round(fw + (toW - fw) * t);
                islandLp.height = Math.round(fh + (toH - fh) * t);
                islandBg.setCornerRadius(fr + (toR - fr) * Math.max(0f, Math.min(1f, t)));
                float ta = Math.max(0f, Math.min(1f, t));
                peek.setAlpha(fa + (toAlpha - fa) * ta);
                try { wm.updateViewLayout(island, islandLp); } catch (Exception e) { }
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            public void onAnimationEnd(android.animation.Animator an) {
                LockScreen.diag("animateIsland END");   // قياس فقط
                if (!expanded && !restShown()) setIslandVisible(false);
            }
        });
        islandAnim = a;
        a.start();
    }

    // ---------------------------------------------------------- الزاوية العلوية اليمنى

    private void buildEdge() {
        final boolean block = Util.prefs(this).getBoolean("block", true);
        final int screenW = getResources().getDisplayMetrics().widthPixels;
        edge = new View(this);
        edge.setOnTouchListener(new View.OnTouchListener() {
            float startX;
            float startY;
            boolean fired;
            public boolean onTouch(View v, MotionEvent m) {
                switch (m.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = m.getRawX();
                        startY = m.getRawY();
                        fired = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (!fired && m.getRawY() - startY > dp(24)) {
                            fired = true;
                            if (!block || startX > screenW * 0.5f) openControlCenter();
                            else openNoticeCenter();
                        }
                        break;
                }
                return true;
            }
        });
        // عند الحجب: شريط بعرض الشاشة كاملة فوق شريط الحالة فلا تصل اللمسة للنظام
        int w = block ? -1 : dp(150);
        int hgt = block ? Math.max(Util.statusBarHeight(this), dp(24)) : dp(26);
        WindowManager.LayoutParams l = lp(w, hgt);
        l.gravity = Gravity.TOP | Gravity.RIGHT;
        wm.addView(edge, l);
    }
}
