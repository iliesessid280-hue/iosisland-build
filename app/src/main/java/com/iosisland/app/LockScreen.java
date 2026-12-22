package com.iosisland.app;

import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.IntentFilter;
import android.content.BroadcastReceiver;
import android.view.ViewTreeObserver;
import android.os.SystemClock;
import android.os.PowerManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Choreographer;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.ArrayList;

public class LockScreen {

    private final Context ctx;
    private final WindowManager wm;
    private final Handler h = new Handler(Looper.getMainLooper());

    private FrameLayout root, content, pinLayer;
    private GradientDrawable bg;
    private LinearLayout noticeBox, dotsRow;
    private ValueAnimator bgAnim;
    private ObjectAnimator hintAnim;
    private boolean showing;
    private boolean hasWallpaper;
    private boolean torchOn;
    private int pinLen;
    private String pinHash = "";
    private final StringBuilder entered = new StringBuilder();
    private final ArrayList<String> notices = new ArrayList<String>();

    // ---- سجل تشخيص محلي (أسماء أحداث وأزمنة فقط؛ بلا صور ولا بيانات شخصية) ----
    private static final ArrayList<String> TRACE = new ArrayList<String>();
    private long t0;
    private boolean lastCall;
    private boolean callKnown;
    private boolean frameArmed;
    private boolean dismissing, removed;
    private ValueAnimator dismissAnim;
    private long dismissT0;
    private BroadcastReceiver wakeRx;
    private final Runnable flushTrace = new Runnable() {
        public void run() { saveTrace(); }
    };

    private void trace(String ev) {
        try {
            synchronized (TRACE) {
                TRACE.add("+" + (SystemClock.elapsedRealtime() - t0) + "ms " + ev);
                while (TRACE.size() > 220) TRACE.remove(0);
            }
            h.removeCallbacks(flushTrace);
            h.postDelayed(flushTrace, 1500);        // كتابة مجمّعة واحدة (apply غير متزامنة) بدل كتابة لكل حدث
        } catch (Throwable t) { }
    }

    // ---- قياس فقط (0.13.10): لا يغيّر أي سلوك ----
    private static volatile LockScreen cur;
    private static volatile long quietAt;
    private static final Handler KGH = new Handler(Looper.getMainLooper());
    private static int kgToken;
    private static String lastKg = "";

    /** يسجّل حدثاً من خارج الصنف (Notes/IslandService) فقط أثناء ظهور القفل وبعد إزالته بـ3 ثوانٍ */
    public static void diag(String ev) {
        try {
            LockScreen c = cur;
            if (c == null) return;
            if (c.showing || SystemClock.elapsedRealtime() < quietAt) c.trace(ev);
        } catch (Throwable t) { }
    }

    /** حالة قفل النظام كنص (للقياس فقط) */
    public static String kg(Context c) {
        try {
            android.app.KeyguardManager km = (android.app.KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
            return km == null ? "kg=?" : "kg=" + (km.isKeyguardLocked() ? "LOCKED" : "open");
        } catch (Throwable t) { return "kg=?"; }
    }

    /** يراقب isKeyguardLocked كل 40ms لمدة 1.5 ثانية ويسجّل التغيّرات فقط */
    public static void kgWatch(final Context c, final String why) {
        try {
            final int token = ++kgToken;
            final long end = SystemClock.elapsedRealtime() + 1500;
            diag("kgWatch start (" + why + ") " + kg(c));
            lastKg = kg(c);
            KGH.post(new Runnable() {
                public void run() {
                    if (token != kgToken) return;
                    String k = kg(c);
                    if (!k.equals(lastKg)) { lastKg = k; diag("kgChange " + k); }
                    if (SystemClock.elapsedRealtime() < end) KGH.postDelayed(this, 40);
                    else diag("kgWatch end " + k);
                }
            });
        } catch (Throwable t) { }
    }

    private void saveTrace() {
        try {
            StringBuilder sb = new StringBuilder();
            synchronized (TRACE) {
                for (String l : TRACE) sb.append(l).append('\n');
            }
            Util.prefs(ctx).edit().putString("lockTrace", sb.toString()).apply();
        } catch (Throwable t) { }
    }

    /** يسجّل أول أربعة إطارات مرسومة ثم يزيل المستمع فوراً */
    private void armFrameLog(final String tag) {
        if (frameArmed || root == null) return;
        try {
            frameArmed = true;
            final View r = root;
            r.getViewTreeObserver().addOnDrawListener(new ViewTreeObserver.OnDrawListener() {
                int n;
                public void onDraw() {
                    n++;
                    trace(tag + " frame" + n);
                    if (n >= 4) {
                        final ViewTreeObserver.OnDrawListener self = this;
                        r.post(new Runnable() {
                            public void run() {
                                try {
                                    if (r.getViewTreeObserver().isAlive()) r.getViewTreeObserver().removeOnDrawListener(self);
                                } catch (Throwable t) { }
                                frameArmed = false;
                            }
                        });
                    }
                }
            });
        } catch (Throwable t) { frameArmed = false; }
    }

    /** لون متوسط تقريبي للصورة (عيّنات شبكية بلا تخصيص ذاكرة)؛ يُستعمل لونَ تغطية احتياطياً خلف الصورة */
    private static int avgColor(android.graphics.Bitmap b) {
        try {
            int w = b.getWidth(), hh = b.getHeight(), n = 24;
            long r = 0, g = 0, bl = 0;
            int cnt = 0;
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    int px = b.getPixel((int) ((x + 0.5f) * w / n), (int) ((y + 0.5f) * hh / n));
                    r += (px >> 16) & 255; g += (px >> 8) & 255; bl += px & 255;
                    cnt++;
                }
            }
            return 0xFF000000 | ((int) (r / cnt) << 16) | ((int) (g / cnt) << 8) | (int) (bl / cnt);
        } catch (Throwable t) { return 0; }
    }

    public LockScreen(Context c, WindowManager w) {
        ctx = c;
        wm = w;
    }

    public boolean isShowing() { return showing; }

    private int dp(float v) { return Util.dp(ctx, v); }

    // ------------------------------------------------------------ إشعارات

    public void addNotice(String s) {
        if (s == null || s.trim().length() == 0) return;
        notices.remove(s);
        notices.add(0, s);
        while (notices.size() > 3) notices.remove(notices.size() - 1);
        if (showing) rebuildNotices();
    }

    private void rebuildNotices() {
        if (noticeBox == null) return;
        noticeBox.removeAllViews();
        java.util.ArrayList<Note> all = Notes.snapshot();
        if (all.size() == 0) {
            // لا إشعارات حقيقية: أظهر آخر نص تنبيه فقط إن وُجد (مثل التجربة)
            if (notices.size() > 0) {
                Note t = new Note();
                t.app = "iOS Island";
                t.title = notices.get(0);
                t.text = "";
                t.when = System.currentTimeMillis();
                all.add(t);
            }
        }
        if (all.size() == 0) return;
        View top = NoteCard.build(ctx, all.get(0));
        noticeBox.addView(top, new LinearLayout.LayoutParams(-1, -2));
        if (all.size() > 1) {
            // بطاقتان شبحيتان أسفلها: دلالة على تكدّس الإشعارات (مثل مركز الإشعارات)
            View g1 = new View(ctx);
            g1.setBackground(NoteCard.glass(ctx, 12, 0x40303038));
            LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(-1, dp(9));
            p1.setMargins(dp(14), dp(3), dp(14), 0);
            noticeBox.addView(g1, p1);
            if (all.size() > 2) {
                View g2 = new View(ctx);
                g2.setBackground(NoteCard.glass(ctx, 12, 0x2A303038));
                LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(-1, dp(9));
                p2.setMargins(dp(28), dp(3), dp(28), 0);
                noticeBox.addView(g2, p2);
            }
        }
        top.setAlpha(0f);
        top.animate().alpha(1f).setDuration(350).start();
    }
    // ------------------------------------------------------------ عرض / إخفاء

    public void show() {
        if (showing) return;
        showing = true;
        entered.setLength(0);
        pinHash = Util.prefs(ctx).getString("pinHash", "");
        pinLen = Util.prefs(ctx).getInt("pinLen", 0);
        t0 = SystemClock.elapsedRealtime();
        cur = this;
        dismissing = false;
        removed = false;
        dismissAnim = null;
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            synchronized (TRACE) {
                TRACE.add("== show " + new java.text.SimpleDateFormat("HH:mm:ss").format(new java.util.Date())
                        + " interactive=" + (pm != null && pm.isInteractive()));
            }
        } catch (Throwable t) { }
        build();
        trace("built " + kg(ctx));

        WindowManager.LayoutParams l = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        Util.cutout(l);
        wm.addView(root, l);
        trace("added");
        armFrameLog("open");
        try {
            wakeRx = new BroadcastReceiver() {
                public void onReceive(Context c, Intent i) {
                    trace(String.valueOf(i.getAction()).replace("android.intent.action.", "") + " " + kg(ctx));
                    if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) { armFrameLog("wake"); kgWatch(ctx, "screenOn"); }
                }
            };
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            ctx.registerReceiver(wakeRx, f);
        } catch (Throwable t) { wakeRx = null; }

        if (!hasWallpaper) bgAnim.start();
        hintAnim.start();
        h.post(guard);
    }

    // ------------------------------------------------------------ فتح قفل النظام

    /** قُفل النظام الأصلي فُتح (بصمة أو غيرها): نفتح شاشتنا معه بدون سحب أو رمز */
    public void unlockFromSystem() {
        trace("unlockFromSystem showing=" + showing + " dismissing=" + dismissing);
        if (!showing || root == null || dismissing) return;     // لا نكرّر الإغلاق ولا نُخفي طبقة الرمز أثناء تلاشٍ جارٍ
        try { content.animate().translationY(-root.getHeight()).alpha(0f).setDuration(250).start(); } catch (Throwable t) { }
        try { pinLayer.setVisibility(View.GONE); } catch (Throwable t) { }
        dismiss("system");
    }

    public void hideNow() {
        if (!showing) return;
        removeView();
    }

    /**
     * إغلاق القفل: حركة واحدة (شفافية + تكبير 1.08 خلال 260ms، كما كانت) ثم إزالة النافذة عند اكتمالها فقط.
     * أي نداء ثانٍ أثناء الإغلاق يُتجاهل ويُسجَّل مصدره. المصادقة نفسها لم تتغير: هذا يُستدعى بعد نجاحها.
     */
    private void dismiss(final String src) {
        if (!showing || root == null) return;
        if (dismissing) {
            trace("dismiss IGNORED src=" + src + " dt=" + (SystemClock.elapsedRealtime() - dismissT0) + "ms");
            return;
        }
        dismissing = true;
        dismissT0 = SystemClock.elapsedRealtime();
        trace("dismiss START src=" + src + " " + kg(ctx));
        kgWatch(ctx, "dismiss");
        watchFrames("dismiss");
        final View r = root;
        final ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(260);
        va.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        final long[] st = {0, 0, 0};   // عدد التحديثات، آخر وقت، أكبر فجوة (قياس فقط)
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                long nw = SystemClock.elapsedRealtime();
                st[0]++;
                if (st[1] != 0 && nw - st[1] > st[2]) st[2] = nw - st[1];
                st[1] = nw;
                float p = (Float) a.getAnimatedValue();
                r.setAlpha(1f - p);
                r.setScaleX(1f + 0.08f * p);
                r.setScaleY(1f + 0.08f * p);
            }
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean canceled;
            public void onAnimationCancel(android.animation.Animator a) {
                canceled = true;
                trace("dismiss anim CANCELED");
            }
            public void onAnimationEnd(android.animation.Animator a) {
                if (canceled) return;
                trace("dismiss anim END took=" + (SystemClock.elapsedRealtime() - dismissT0) + "ms updates=" + st[0] + " maxGap=" + st[2] + "ms " + kg(ctx));
                removeView();
            }
        });
        dismissAnim = va;
        va.start();
    }

    /** يسجّل أي فجوة أكبر من 50ms بين الإطارات (>30ms) خلال 1500ms من بدء الإغلاق (حجب خيط الواجهة) */
    private void watchFrames(final String tag) {
        try {
            final long end = SystemClock.uptimeMillis() + 1500;
            final long posted = SystemClock.elapsedRealtime();
            Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
                long last;
                public void doFrame(long ns) {
                    long now = ns / 1000000L;
                    if (last == 0) trace(tag + " firstFrame after=" + (SystemClock.elapsedRealtime() - posted) + "ms");
                    else if (now - last > 30) trace(tag + " stall=" + (now - last) + "ms");
                    last = now;
                    if (SystemClock.uptimeMillis() < end) Choreographer.getInstance().postFrameCallback(this);
                }
            });
        } catch (Throwable t) { }
    }

    private void removeView() {
        if (removed) return;
        removed = true;
        showing = false;
        if (dismissAnim != null) { try { dismissAnim.cancel(); } catch (Throwable t) { } dismissAnim = null; }
        try { bgAnim.cancel(); } catch (Exception e) { }
        try { hintAnim.cancel(); } catch (Exception e) { }
        h.removeCallbacksAndMessages(null);
        try { if (wakeRx != null) ctx.unregisterReceiver(wakeRx); } catch (Throwable t) { }
        wakeRx = null;
        try { wm.removeView(root); } catch (Exception e) { }
        quietAt = SystemClock.elapsedRealtime() + 3000;
        synchronized (TRACE) { TRACE.add("+" + (SystemClock.elapsedRealtime() - t0) + "ms removed " + kg(ctx)); }
        saveTrace();
        h.postDelayed(flushTrace, 3200);   // يحفظ أحداث ما بعد الإزالة (قياس فقط)
    }

    // حماية: لا نغطي شاشة المكالمات
    private final Runnable guard = new Runnable() {
        public void run() {
            if (!showing) return;
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            int m = am.getMode();
            boolean call = m == AudioManager.MODE_RINGTONE
                    || m == AudioManager.MODE_IN_CALL
                    || m == AudioManager.MODE_IN_COMMUNICATION;
            if (!callKnown || call != lastCall) {
                callKnown = true;
                lastCall = call;
                trace("guard call=" + call + " mode=" + m);
            }
            root.setVisibility(call ? View.GONE : View.VISIBLE);
            h.postDelayed(this, 800);
        }
    };

    // ------------------------------------------------------------ البناء

    private void build() {
        root = new FrameLayout(ctx) {
            @Override
            protected void onAttachedToWindow() { super.onAttachedToWindow(); trace("attached"); }
            @Override
            protected void onDetachedFromWindow() { super.onDetachedFromWindow(); trace("detached"); }
            @Override
            protected void onWindowVisibilityChanged(int vis) { super.onWindowVisibilityChanged(vis); trace("windowVis=" + vis); }
            @Override
            protected void onVisibilityChanged(View v, int vis) {
                super.onVisibilityChanged(v, vis);
                if (v == this) trace("rootVis=" + vis);
            }
        };
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        final int[] from = {0xFF0F0C29, 0xFF302B63, 0xFF24243E};
        final int[] to = {0xFF2E0249, 0xFF570A57, 0xFFA91079};
        bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, from);
        root.setBackground(bg);
        bgAnim = ValueAnimator.ofFloat(0f, 1f);
        bgAnim.setDuration(7000);
        bgAnim.setRepeatCount(ValueAnimator.INFINITE);
        bgAnim.setRepeatMode(ValueAnimator.REVERSE);
        bgAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator va) {
                float t = (Float) va.getAnimatedValue();
                ArgbEvaluator ev = new ArgbEvaluator();
                bg.setColors(new int[]{
                        (Integer) ev.evaluate(t, from[0], to[0]),
                        (Integer) ev.evaluate(t, from[1], to[1]),
                        (Integer) ev.evaluate(t, from[2], to[2])});
            }
        });

        hasWallpaper = false;
        // خلفية الهاتف الحقيقية إن أمكن قراءتها (وإلا يبقى التدرج المتحرك)
        try {
            android.graphics.drawable.Drawable wp = Util.wallpaper(ctx);
            if (wp != null) {
                android.widget.ImageView wpv = new android.widget.ImageView(ctx);
                wpv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                wpv.setImageDrawable(wp);
                root.addView(wpv, new FrameLayout.LayoutParams(-1, -1));
                hasWallpaper = true;
                // تغطية معتمة بلون متوسط الصورة بدل التدرج الأرجواني: أي إطار تتأخر فيه الصورة لا يُرى فيه غير لون مقارب لها
                if (wp instanceof android.graphics.drawable.BitmapDrawable) {
                    int avg = avgColor(((android.graphics.drawable.BitmapDrawable) wp).getBitmap());
                    if (avg != 0) root.setBackground(new android.graphics.drawable.ColorDrawable(avg));
                }
            }
        } catch (Throwable t) { }

        content = new FrameLayout(ctx);
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        top.setPadding(dp(20), Util.statusBarHeight(ctx) + dp(26), dp(20), 0);
        content.addView(top, new FrameLayout.LayoutParams(-1, -1));


        TextClock date = new TextClock(ctx);
        date.setFormat24Hour("EEEE d MMMM");
        date.setFormat12Hour("EEEE d MMMM");
        date.setTextSize(20);
        date.setTextColor(0x99FFFFFF);
        date.setGravity(Gravity.CENTER);
        date.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams dtp = new LinearLayout.LayoutParams(-1, -2);
        dtp.setMargins(0, 0, 0, 0);
        top.addView(date, dtp);

        final TextClock clock = new TextClock(ctx);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("h:mm");
        clock.setTextSize(112);
        applyClockStyle(clock);
        clock.setLetterSpacing(-0.03f);
        clock.setGravity(Gravity.CENTER);
        clock.setIncludeFontPadding(false);
        clock.setShadowLayer(12, 0, 3, 0x33000000);
        top.addView(clock, new LinearLayout.LayoutParams(-1, -2));
        clock.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                clock.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                showClockEditor(clock);
                return true;
            }
        });

        noticeBox = new LinearLayout(ctx);
        noticeBox.setOrientation(LinearLayout.VERTICAL);
        noticeBox.setGravity(Gravity.BOTTOM);
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        np.setMargins(dp(14), 0, dp(14), dp(150));
        content.addView(noticeBox, np);
        rebuildNotices();

        // التلميح السفلي
        LinearLayout hint = new LinearLayout(ctx);
        hint.setOrientation(LinearLayout.VERTICAL);
        hint.setGravity(Gravity.CENTER_HORIZONTAL);
        Icons chev = new Icons(ctx, Icons.CHEVRON_UP, Color.WHITE);
        TextView ht = new TextView(ctx);
        ht.setText(Util.prefs(ctx).getBoolean("fp", false) ? "البصمة أو اسحب للأعلى" : "اسحب للأعلى للفتح");
        ht.setTextSize(14);
        ht.setTextColor(Color.WHITE);
        hint.addView(chev, new LinearLayout.LayoutParams(dp(30), dp(22)));
        hint.addView(ht);
        hint.setVisibility(View.GONE);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-2, -2,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hp.setMargins(0, 0, 0, dp(70));
        content.addView(hint, hp);
        hintAnim = ObjectAnimator.ofFloat(hint, "alpha", 0.3f, 1f);
        hintAnim.setDuration(1300);
        hintAnim.setRepeatCount(ValueAnimator.INFINITE);
        hintAnim.setRepeatMode(ValueAnimator.REVERSE);

        // الكشاف
        final FrameLayout torch = new FrameLayout(ctx);
        final Icons torchIc = new Icons(ctx, Icons.TORCH, Color.WHITE);
        torch.addView(torchIc, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        torch.setBackground(null);
        torch.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleTorch();
                torch.setBackground(torchOn ? Util.oval(0xFFFFFFFF) : null);
                torchIc.setColor(torchOn ? 0xFF1C1C1E : Color.WHITE);
            }
        });
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(dp(54), dp(54),
                Gravity.BOTTOM | Gravity.LEFT);
        tp.setMargins(dp(36), 0, 0, dp(48));
        content.addView(torch, tp);

        // الكاميرا
        FrameLayout cam = new FrameLayout(ctx);
        cam.addView(new Icons(ctx, Icons.CAM, Color.WHITE),
                new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        cam.setBackground(null);
        cam.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (pinHash.length() > 0) {
                    requestUnlock();
                    return;
                }
                hideNow();
                try {
                    Intent ci = new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
                    ci.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(ci);
                } catch (Throwable t) { }
            }
        });
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(dp(54), dp(54),
                Gravity.BOTTOM | Gravity.RIGHT);
        cp.setMargins(0, 0, dp(36), dp(48));
        content.addView(cam, cp);

        // مؤشر الصفحة الرئيسية
        View bar = new View(ctx);
        bar.setBackground(Util.round(0xE6FFFFFF, dp(3)));
        FrameLayout.LayoutParams bpl = new FrameLayout.LayoutParams(dp(136), dp(5),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bpl.setMargins(0, 0, 0, dp(12));
        content.addView(bar, bpl);

        // السحب للأعلى
        root.setOnTouchListener(new View.OnTouchListener() {
            float startY;
            float dy;
            public boolean onTouch(View v, MotionEvent e) {
                if (pinLayer.getVisibility() == View.VISIBLE) return false;
                int height = root.getHeight();
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = e.getRawY();
                        dy = 0;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        dy = startY - e.getRawY();
                        if (dy > 0) {
                            content.setTranslationY(-dy);
                            content.setAlpha(Math.max(0f, 1f - dy / (height * 0.9f)));
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dy > height * 0.22f) {
                            requestUnlock();
                        } else {
                            content.animate().translationY(0).alpha(1f).setDuration(350)
                                    .setInterpolator(new OvershootInterpolator()).start();
                        }
                        return true;
                }
                return true;
            }
        });

        buildPinLayer();
    }

    // ------------------------------------------------------------ الرمز

    private void buildPinLayer() {
        pinLayer = new FrameLayout(ctx);
        pinLayer.setVisibility(View.GONE);
        pinLayer.setClickable(true);
        root.addView(pinLayer, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        pinLayer.addView(col, new FrameLayout.LayoutParams(-1, -1));

        TextView title = new TextView(ctx);
        title.setText("أدخل رمز القفل");
        title.setTextSize(19);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER);
        col.addView(title);

        dotsRow = new LinearLayout(ctx);
        dotsRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dp0 = new LinearLayout.LayoutParams(-2, -2);
        dp0.setMargins(0, dp(20), 0, dp(28));
        col.addView(dotsRow, dp0);
        int n = Math.max(pinLen, 4);
        for (int i = 0; i < n; i++) {
            View d = new View(ctx);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(14), dp(14));
            p.setMargins(dp(8), 0, dp(8), 0);
            d.setBackground(Util.oval(0x55FFFFFF));
            dotsRow.addView(d, p);
        }

        String[][] keys = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"إلغاء", "0", "⌫"}};
        for (int r = 0; r < keys.length; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setGravity(Gravity.CENTER);
            for (int c = 0; c < 3; c++) {
                final String k = keys[r][c];
                TextView b = new TextView(ctx);
                b.setText(k);
                b.setTextColor(Color.WHITE);
                b.setGravity(Gravity.CENTER);
                boolean digit = k.length() == 1 && Character.isDigit(k.charAt(0));
                b.setTextSize(digit ? 28 : 15);
                b.setBackground(Util.oval(digit ? 0x33FFFFFF : 0x00000000));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(76), dp(76));
                p.setMargins(dp(10), dp(6), dp(10), dp(6));
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { onKey(k); }
                });
                row.addView(b, p);
            }
            col.addView(row);
        }
    }

    private void onKey(String k) {
        if (k.equals("إلغاء")) {
            cancelPin();
            return;
        }
        if (k.equals("⌫")) {
            if (entered.length() > 0) entered.setLength(entered.length() - 1);
            updateDots();
            return;
        }
        if (entered.length() < pinLen) entered.append(k);
        updateDots();
        if (entered.length() == pinLen) {
            if (Util.hash(entered.toString()).equals(pinHash)) {
                dismiss("pin");
            } else {
                ObjectAnimator.ofFloat(dotsRow, "translationX", 0, -dp(16), dp(16), -dp(12), dp(12), -dp(6), dp(6), 0)
                        .setDuration(450).start();
                entered.setLength(0);
                h.postDelayed(new Runnable() {
                    public void run() { updateDots(); }
                }, 350);
            }
        }
    }

    private void updateDots() {
        for (int i = 0; i < dotsRow.getChildCount(); i++) {
            dotsRow.getChildAt(i).setBackground(Util.oval(i < entered.length() ? 0xFFFFFFFF : 0x55FFFFFF));
        }
    }

    private void requestUnlock() {
        if (pinHash.length() > 0 && pinLen > 0) {
            entered.setLength(0);
            updateDots();
            content.animate().translationY(-root.getHeight()).alpha(0f).setDuration(280).start();
            pinLayer.setAlpha(0f);
            pinLayer.setVisibility(View.VISIBLE);
            pinLayer.animate().alpha(1f).setDuration(300).start();
        } else {
            content.animate().translationY(-root.getHeight()).alpha(0f).setDuration(250).start();
            dismiss("swipe");
        }
    }

    private void cancelPin() {
        pinLayer.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
            public void run() { pinLayer.setVisibility(View.GONE); }
        }).start();
        content.animate().translationY(0).alpha(1f).setDuration(350)
                .setInterpolator(new OvershootInterpolator()).start();
    }

    private void toggleTorch() {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            torchOn = !torchOn;
            Util.ignoreUntil = android.os.SystemClock.elapsedRealtime() + 4000;
            cm.setTorchMode(cm.getCameraIdList()[0], torchOn);
        } catch (Exception e) {
            torchOn = false;
        }
    }

    private static class LockIcon extends View {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        LockIcon(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(2.2f * d);
            stroke.setColor(0xFFFFFFFF);
            fill.setColor(0xFFFFFFFF);
        }

        @Override
        protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            r.set(4.5f * d, 1.5f * d, 15.5f * d, 14f * d);
            c.drawArc(r, 180, 180, false, stroke);
            c.drawLine(4.5f * d, 8f * d, 4.5f * d, 11f * d, stroke);
            c.drawLine(15.5f * d, 8f * d, 15.5f * d, 11f * d, stroke);
            r.set(1f * d, 10f * d, 19f * d, 23f * d);
            c.drawRoundRect(r, 3.5f * d, 3.5f * d, fill);
        }
    }

    // ------------------------------------------------------------ تخصيص الساعة (ضغط مطوّل على الساعة)

    private static final int[] CLOCK_COLORS = {0xF2FFFFFF, 0xFFFF8FA3, 0xFFFFB066, 0xFFFFE066,
            0xFF8BE28B, 0xFF7BE0E0, 0xFF7FB2FF, 0xFFC9A0FF};
    private static final String[] CLOCK_FONTS = {"sans-serif-black", "sans-serif-medium", "sans-serif-light"};
    private static final String[] CLOCK_FONT_NAMES = {"ثقيل", "عادي", "خفيف"};

    private void applyClockStyle(TextClock clock) {
        int color = Util.prefs(ctx).getInt("clockColor", 0xF2FFFFFF);
        int font = Util.prefs(ctx).getInt("clockFont", 0);
        if (font < 0 || font >= CLOCK_FONTS.length) font = 0;
        clock.setTextColor(color);
        clock.setTypeface(Typeface.create(CLOCK_FONTS[font], Typeface.NORMAL));
    }

    private void showClockEditor(final TextClock clock) {
        if (content == null) return;
        final LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(NoteCard.glass(ctx, 26, 0xCC1C1C1E));
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        panel.setClickable(true);

        TextView title = new TextView(ctx);
        title.setText("الخط واللون");
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        title.setGravity(Gravity.CENTER);
        panel.addView(title, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout fonts = new LinearLayout(ctx);
        fonts.setGravity(Gravity.CENTER);
        for (int i = 0; i < CLOCK_FONTS.length; i++) {
            final int idx = i;
            TextView b = new TextView(ctx);
            b.setText(CLOCK_FONT_NAMES[i]);
            b.setTextColor(Color.WHITE);
            b.setTextSize(15);
            b.setTypeface(Typeface.create(CLOCK_FONTS[i], Typeface.NORMAL));
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(18), dp(8), dp(18), dp(8));
            b.setBackground(NoteCard.glass(ctx, 16, 0x33FFFFFF));
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Util.prefs(ctx).edit().putInt("clockFont", idx).apply();
                    applyClockStyle(clock);
                }
            });
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.setMargins(dp(5), dp(10), dp(5), dp(6));
            fonts.addView(b, bp);
        }
        panel.addView(fonts, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout colors = new LinearLayout(ctx);
        colors.setGravity(Gravity.CENTER);
        for (int i = 0; i < CLOCK_COLORS.length; i++) {
            final int col = CLOCK_COLORS[i];
            View d = new View(ctx);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(col);
            g.setStroke(dp(2), 0x66FFFFFF);
            d.setBackground(g);
            d.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Util.prefs(ctx).edit().putInt("clockColor", col).apply();
                    applyClockStyle(clock);
                }
            });
            LinearLayout.LayoutParams dpp = new LinearLayout.LayoutParams(dp(30), dp(30));
            dpp.setMargins(dp(5), dp(8), dp(5), dp(8));
            colors.addView(d, dpp);
        }
        panel.addView(colors, new LinearLayout.LayoutParams(-1, -2));

        TextView ok = new TextView(ctx);
        ok.setText("تم");
        ok.setTextColor(0xFF0A84FF);
        ok.setTextSize(17);
        ok.setGravity(Gravity.CENTER);
        ok.setPadding(0, dp(8), 0, dp(2));
        ok.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                content.removeView(panel);
            }
        });
        panel.addView(ok, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        pp.setMargins(dp(16), 0, dp(16), dp(40));
        content.addView(panel, pp);
        panel.setAlpha(0f);
        panel.setTranslationY(dp(40));
        panel.animate().alpha(1f).translationY(0).setDuration(220).start();
    }
}
