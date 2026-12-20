package com.iosisland.app;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.ComponentName;
import android.content.IntentFilter;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.view.KeyEvent;
import java.util.List;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.animation.Interpolator;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.TextView;

public class ControlCenter {

    private static final int FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;

    private static final int BLUE = 0xFF0A84FF;
    private static final int ORANGE = 0xFFFF9F0A;
    private static final int OFF = 0x4DFFFFFF;
    private static final int CARD = 0x40FFFFFF;
    private static final int BARE = 0x2EFFFFFF;   // بلاطة مطفأة: زجاج خفيف (لمعة + حافة)

    private final Context ctx;
    private final WindowManager wm;
    private final Handler h = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private LinearLayout panel;
    private boolean open;
    private boolean torchOn;
    private boolean askedWrite;
    // كتابة السطوع/الصوت في النظام تتم على خيط خلفي مع دمج التحديثات (آخر قيمة فقط) كي لا تعطّل الخيط الرئيسي
    private final android.os.HandlerThread sysThread = new android.os.HandlerThread("cc-sys");
    private Handler sysH;
    private final java.util.concurrent.atomic.AtomicInteger pendBright = new java.util.concurrent.atomic.AtomicInteger(-1);
    private final java.util.concurrent.atomic.AtomicInteger pendVol = new java.util.concurrent.atomic.AtomicInteger(-1);
    private volatile boolean modeSet;
    private int writeOk = -1;                // -1 غير معروف، 0 لا، 1 نعم (يُحسب مرة لكل فتح)
    private final Runnable brightTask = new Runnable() {
        public void run() {
            int b = pendBright.getAndSet(-1);
            if (b < 0) return;
            try {
                if (!modeSet) {
                    Settings.System.putInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    modeSet = true;
                }
                Settings.System.putInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, b);
            } catch (Throwable t) { }
        }
    };
    private final Runnable volTask = new Runnable() {
        public void run() {
            int v = pendVol.getAndSet(-1);
            if (v < 0) return;
            try {
                AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
            } catch (Throwable t) { }
        }
    };
    private FrameLayout bAir, bCell, bWifi, bBt, bTorch;
    private LinearLayout tRot, tDnd;
    private int circD = 116, miniD = 56, miniGap = 12;
    private TextView battText, mTitle, mSub;
    private Icons mPlay;
    private View blur;
    private String bgMode = "blur";      // blur | clear | solid | transparent
    private float prog;                 // 0 = مغلق، 1 = مفتوح؛ كل الحركة (فتح/إغلاق/سحب) تمر من applyProgress
    private ValueAnimator anim;
    private boolean attached;
    private boolean animStates;
    private int tileR, cardR, panelW;
    private int U_;                                   // مقاس البلاطة U كحقل (للاستعمال خارج build)
    private int icCircle, icTile, icMini, icPill;   // أحجام الأيقونات كنسب ثابتة من حجم الحاوية
    private final GlassFx fx;
    private boolean lensOn, lensTrial, trialPassed;
    private int lensStrikes;
    private boolean matOn, matTrial, matPassed;
    private int matStrikes;
    private boolean blurOn;
    private int strikes;                // مرات رُصد فيها بطء أثناء التمويه (للتعطيل التلقائي)
    private float travel;               // مسافة الانزلاق بالبكسل (تُحسب مرة واحدة، لا في كل إطار)

    public ControlCenter(Context c, WindowManager w) {
        ctx = c;
        wm = w;
        fx = new GlassFx(Util.dp(c, 3));
        GlassLens.init(c);
        GlassMaterial.init(c);
        // حارس الانهيار: بقاء علامة التجربة يعني أن الجلسة السابقة انتهت أثناء أول رسم للعدسة
        android.content.SharedPreferences sp0 = Util.prefs(c);
        if (sp0.contains("matTrial")) {      // انتهت الجلسة السابقة أثناء أول رسم للمادة المتقدمة
            sp0.edit().remove("matTrial").putBoolean("ccGlassPro", false).putBoolean("ccGlassProCrash", true).commit();
        }
        if (sp0.contains("lensTrial")) {
            sp0.edit().remove("lensTrial").putBoolean("ccLens", false).putBoolean("ccLensCrash", true).commit();
        }
        sysThread.start();
        sysH = new Handler(sysThread.getLooper());
        prewarm();
    }

    /** يجهّز خلفية التمويه في خيط جانبي كي لا يتعثر أول إطار عند الفتح */
    private void prewarm() {
        new Thread(new Runnable() {
            public void run() {
                try {
                    android.graphics.drawable.Drawable d = Util.blurredWallpaper(ctx);
                    if (d instanceof android.graphics.drawable.BitmapDrawable)
                        GlassTheme.compute(((android.graphics.drawable.BitmapDrawable) d).getBitmap());
                    GlassLens.prepare(ctx);
                } catch (Throwable t) { }
                GlassMaterial.prepare();
            }
        }).start();
    }

    public boolean isOpen() { return open; }

    private int dp(float v) { return Util.dp(ctx, v); }

    // ------------------------------------------------------------ عرض / إخفاء

    public void show() {
        if (open) return;
        open = true;
        askedWrite = false;
        writeOk = -1;
        modeSet = false;
        if (anim != null) { anim.cancel(); anim = null; }
        removeRoot();
        fx.forget();
        bgMode = Util.prefs(ctx).getString("ccBg", "blur");
        GlassTheme.profile = "clear".equals(bgMode) ? 1 : "solid".equals(bgMode) ? 2 : "transparent".equals(bgMode) ? 3 : 0;
        blurOn = GlassFx.supported() && Util.prefs(ctx).getBoolean("ccBlur", true);
        // العدسة تفترض أن ما حول الزجاج هو الخلفية المموّهة نفسها؛ في الأنماط الأخرى كانت ستظهر حافة فاصلة، فتُتخطى هناك فقط (التفضيل نفسه لا يتغير)
        lensOn = GlassLens.supported() && GlassLens.ready && "blur".equals(bgMode) && Util.prefs(ctx).getBoolean("ccLens", true);
        GlassLens.active = lensOn;
        matOn = GlassMaterial.supported() && GlassMaterial.ready && "solid".equals(bgMode)
                && Util.prefs(ctx).getBoolean("ccGlassPro", false);
        GlassMaterial.active = matOn;
        if (matOn && !matPassed && !matTrial) {
            matTrial = true;
            Util.prefs(ctx).edit().putLong("matTrial", System.currentTimeMillis()).commit();
        }
        if (lensOn && !trialPassed && !lensTrial) {
            lensTrial = true;
            Util.prefs(ctx).edit().putLong("lensTrial", System.currentTimeMillis()).commit();   // متزامن: يجب أن تصل للقرص قبل أي انهيار
        }
        try {
            build();
        } catch (Throwable t) {
            open = false;
            Util.saveError(ctx, "CC.build", t);
            return;
        }

        WindowManager.LayoutParams l = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, FLAGS, PixelFormat.TRANSLUCENT);
        Util.cutout(l);

        // الحالة الابتدائية (شفاف تماماً) تُضبط قبل إضافة النافذة لتفادي وميض إطار كامل
        applyProgress(0f);
        try {
            wm.addView(root, l);
            attached = true;
        } catch (Throwable t) {
            open = false;
            Util.saveError(ctx, "CC.add", t);
            return;
        }
        animStates = false;
        refresh();
        animStates = true;

        // فتح بنابض مخمّد خفيف: ينساب ويستقر بلا قفزة
        runAnim(1f, new Spring(0.92f, 12f), 600, null);
    }

    public void close() {
        if (!open) return;
        open = false;
        startClose();
    }

    private void startClose() {
        final View v = root;
        runAnim(0f, new Spring(0.99f, 10f), (long) (140 + 200 * c01(prog)), new Runnable() {
            public void run() { if (root == v) removeRoot(); }
        });
    }

    /** حماية الأداء: إن تكرر البطء (أقل من ~30 إطاراً/ث) مع التمويه نوقفه تلقائياً؛ الحركة الأساسية تبقى كما هي. */
    private void judgeBlur(int slowFrames) {
        if (slowFrames >= 5) strikes++;
        else if (slowFrames == 0 && strikes > 0) strikes--;
        if (strikes >= 2) {
            blurOn = false;
            strikes = 0;
            Util.prefs(ctx).edit().putBoolean("ccBlur", false).putBoolean("ccBlurAuto", true).apply();
            if (panel != null) fx.set(panel, 0);
        }
    }

    private void judgeMat(int slowFrames) {
        Util.prefs(ctx).edit().putInt("ccGlassProSlow", slowFrames).apply();     // يُعرض في الإعدادات للمقارنة
        if (slowFrames >= 5) matStrikes++;
        else if (slowFrames == 0 && matStrikes > 0) matStrikes--;
        if (matStrikes >= 2) {
            matStrikes = 0;
            matOn = false;
            GlassMaterial.active = false;
            Util.prefs(ctx).edit().putBoolean("ccGlassPro", false).putBoolean("ccGlassProAuto", true).apply();
            invalidateGlass(root);
        }
    }

    private void judgeLens(int slowFrames) {
        if (slowFrames >= 5) lensStrikes++;
        else if (slowFrames == 0 && lensStrikes > 0) lensStrikes--;
        if (lensStrikes >= 2) {
            lensStrikes = 0;
            lensOn = false;
            GlassLens.active = false;
            Util.prefs(ctx).edit().putBoolean("ccLens", false).putBoolean("ccLensAuto", true).apply();
            invalidateGlass(root);
        }
    }

    private void invalidateGlass(View v) {
        if (v == null) return;
        if (v.getBackground() instanceof Glass) v.invalidate();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) invalidateGlass(g.getChildAt(i));
        }
    }

    private void removeRoot() {
        if (attached && root != null) {
            try { wm.removeView(root); } catch (Exception e) { }
        }
        attached = false;
        prewarm();
    }

    private static float c01(float x) { return x < 0f ? 0f : (x > 1f ? 1f : x); }

    private void runAnim(final float to, Interpolator it, long dur, final Runnable end) {
        if (anim != null) anim.cancel();
        final float from = prog;
        final boolean measured = blurOn;
        final boolean measuredLens = lensOn;
        final boolean measuredMat = matOn;
        final int[] slow = new int[2];       // [0]=عدد الإطارات البطيئة، [1]=عدد التحديثات
        final long[] lastT = new long[1];
        final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setInterpolator(it);
        a.setDuration(dur);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator va) {
                applyProgress(from + (to - from) * (Float) va.getAnimatedValue());
                long now = System.nanoTime();
                if (slow[1]++ >= 2 && lastT[0] != 0 && (now - lastT[0]) > 34000000L) slow[0]++;
                lastT[0] = now;
                if (matTrial && slow[1] >= 6) {
                    matTrial = false;
                    matPassed = true;
                    Util.prefs(ctx).edit().remove("matTrial").apply();
                }
                if (lensTrial && slow[1] >= 6) {          // ست إطارات رُسمت بالعدسة دون انهيار: انتهت التجربة
                    lensTrial = false;
                    trialPassed = true;
                    Util.prefs(ctx).edit().remove("lensTrial").apply();
                }
            }
        });
        a.addListener(new AnimatorListenerAdapter() {
            boolean canceled;
            public void onAnimationCancel(Animator x) { canceled = true; }
            public void onAnimationEnd(Animator x) {
                if (canceled) return;
                applyProgress(to);
                if (anim == a) anim = null;
                if (measuredMat) judgeMat(slow[0]);
                else if (measuredLens) judgeLens(slow[0]);       // البطء يُنسب للعدسة أولاً ولا يُعطَّل التمويه بسببها
                else if (measured) judgeBlur(slow[0]);
                if (end != null) end.run();
            }
        });
        anim = a;
        a.start();
    }

    /** نقطة الحركة الوحيدة: كل عناصر اللوحة تُشتق من قيمة واحدة p (0 مغلق ← 1 مفتوح) فتبقى الحركات متصلة وتتبع الإصبع. */
    private void applyProgress(float p) {
        prog = p;
        if (panel == null) return;
        panel.setTranslationY(-(1f - p) * travel);
        float s = 0.92f + 0.08f * Math.max(-0.1f, Math.min(p, 1.04f));
        panel.setScaleX(s);
        panel.setScaleY(s);
        panel.setAlpha(c01(p * 1.35f));
        if (blur != null) blur.setAlpha(c01(p));
        if (blurOn && panel.isHardwareAccelerated()) {
            // ضبابي عند p منخفض، حاد قبل الاستقرار؛ خطوات قليلة مخزّنة مسبقاً
            fx.set(panel, Math.round(c01((1f - p) / 0.75f) * GlassFx.LEVELS));
        }
        int n = panel.getChildCount();
        for (int i = 0; i < n; i++) {
            float d = 0.045f * i;
            float lp = c01((p - d) / (1f - d));
            View c = panel.getChildAt(i);
            c.setAlpha(lp);
            float cs = 0.94f + 0.06f * lp;
            c.setScaleX(cs);
            c.setScaleY(cs);
        }
    }

    // ---- سحب للأعلى للإغلاق يتبع الإصبع
    private final class Root extends FrameLayout {
        private float downX, downY, baseY;
        private boolean drag;
        private VelocityTracker vt;
        private final int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();

        Root(Context c) {
            super(c);
            // بدون هذا تقصّ هذه الحاوية اللوحة عند حدودها، فتُقصّ حافة المنزلق الأيمن عند تكبيره باللمس
            setClipChildren(false);
            setClipToPadding(false);
        }

        private void track(MotionEvent e) {
            if (vt == null) vt = VelocityTracker.obtain();
            vt.addMovement(e);
        }

        private void reset() {
            if (vt != null) { vt.recycle(); vt = null; }
            drag = false;
        }

        private boolean wantsDrag(MotionEvent e) {
            float dy = e.getRawY() - downY, dx = e.getRawX() - downX;
            return open && dy < -slop && Math.abs(dy) > Math.abs(dx) * 1.2f;
        }

        private void begin(MotionEvent e) {
            drag = true;
            baseY = e.getRawY();
            if (anim != null) { anim.cancel(); anim = null; }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    reset();
                    downX = e.getRawX();
                    downY = e.getRawY();
                    track(e);
                    break;
                case MotionEvent.ACTION_MOVE:
                    track(e);
                    if (!drag && wantsDrag(e)) { begin(e); return true; }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    reset();
                    break;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    reset();
                    downX = e.getRawX();
                    downY = e.getRawY();
                    track(e);
                    break;
                case MotionEvent.ACTION_MOVE:
                    track(e);
                    if (!drag && wantsDrag(e)) begin(e);
                    if (drag) {
                        float d = e.getRawY() - baseY;           // سالب = للأعلى
                        // للأعلى: 1:1 مع الإصبع، للأسفل: مقاومة مطاطية
                        applyProgress(d < 0 ? 1f + d / travel : 1f + d / (travel * 6f));
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (drag) {
                        track(e);
                        vt.computeCurrentVelocity(1000);
                        float vy = vt.getYVelocity();
                        boolean cancel = e.getActionMasked() == MotionEvent.ACTION_CANCEL;
                        reset();
                        if (!cancel && (prog < 0.55f || vy < -800)) {
                            open = false;
                            startClose();
                        } else {
                            runAnim(1f, new Spring(0.88f, 12f), 520, null);
                        }
                        return true;
                    }
                    reset();
                    break;
            }
            return super.onTouchEvent(e);
        }
    }

    // ------------------------------------------------------------ بناء الواجهة

    private void build() {
        root = new Root(ctx);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        root.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { close(); }
        });
        if (!GlassTheme.ready) {            // أول فتح قبل اكتمال التجهيز الخلفي: حساب سريع (24×24 بكسل)
            try {
                android.graphics.drawable.Drawable d = Util.blurredWallpaper(ctx);
                if (d instanceof android.graphics.drawable.BitmapDrawable)
                    GlassTheme.compute(((android.graphics.drawable.BitmapDrawable) d).getBitmap());
            } catch (Throwable t) { }
        }
        blur = null;
        if ("clear".equals(bgMode)) blur = Util.sharpLayer(ctx, GlassTheme.dim);
        else if ("solid".equals(bgMode)) {
            blur = new View(ctx);
            // اللون الأساسي #1C1C24 مع تدرج خفيف جداً (متوسطه نفس اللون)
            blur.setBackground(new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{GlassMaterial.BG_TOP, GlassMaterial.BG_BOT}));
        } else if (!"transparent".equals(bgMode)) blur = Util.blurLayer(ctx, GlassTheme.dim);
        // «شفافة»: لا طبقة خلفية إطلاقاً، فيظهر ما تحت النافذة كما يرسمه النظام
        if (blur != null) root.addView(blur, new FrameLayout.LayoutParams(-1, -1));

        // قياسات مأخوذة من لقطة الآيفون (عرض 720px)، كنسب من عرض الشاشة:
        // هامش 71px، بلاطة 122px، فراغ 30px، دائرة الاتصال 98px، دائرة صغيرة 46px
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        final int M = Math.round(0.0986f * screenW);
        final int G = Math.round(0.0417f * screenW);
        final int U = Math.round(0.1694f * screenW);
        circD = Math.round(0.136f * screenW);
        miniD = Math.round(0.064f * screenW);
        miniGap = Math.round(0.0125f * screenW);
        final int topGap = Math.max(dp(6), Math.round(0.15f * screenH) - Util.statusBarHeight(ctx) - dp(10) - dp(44));
        final int W2 = 2 * U + G;
        U_ = U;
        tileR = Math.round(0.34f * U);
        icCircle = Math.round(circD * 0.50f);
        icTile = Math.round(U * 0.46f);
        icMini = Math.round(miniD * 0.60f);
        icPill = Math.round(U * 0.44f);
        cardR = Math.round(tileR * 1.3f);
        panelW = screenW - 2 * M;
        travel = dp(220);

        panel = new LinearLayout(ctx);
        // المنزلقان يكبران عند اللمس ويتمددان عند الحد؛ بدون هذا يقصّ الأب (panel/block) حوافهما الخارجية
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { }
        });
        panel.setPivotX(panelW / 2f);
        panel.setPivotY(dp(30));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-1, -2);
        pl.setMargins(M, Util.statusBarHeight(ctx) + dp(10), M, 0);
        root.addView(panel, pl);

        // الرأس: زر + (يسار)، نسبة البطارية، زر الطاقة (يمين) مثل iOS
        LinearLayout head = new LinearLayout(ctx);
        head.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout plus = headCircle(Icons.PLUS);
        head.addView(plus, new LinearLayout.LayoutParams(dp(34), dp(34)));
        View hs = new View(ctx);
        head.addView(hs, new LinearLayout.LayoutParams(0, 1, 1f));
        battText = new TextView(ctx);
        battText.setTextColor(Color.WHITE);
        battText.setTextSize(14);
        battText.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        battText.setPadding(0, 0, dp(6), 0);
        head.addView(battText);
        Icons bi = new Icons(ctx, Icons.BATTERY, Color.WHITE);
        bi.setTag("batt");
        head.addView(bi, new LinearLayout.LayoutParams(dp(26), dp(22)));
        FrameLayout pw = headCircle(Icons.POWER);
        LinearLayout.LayoutParams pwp = new LinearLayout.LayoutParams(dp(34), dp(34));
        pwp.setMarginStart(dp(12));
        head.addView(pw, pwp);
        panel.addView(head, new LinearLayout.LayoutParams(-1, dp(44)));
        on(plus, new Runnable() {
            public void run() {
                close();
                try {
                    Intent i = new Intent(ctx, MainActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                } catch (Throwable t) { }
            }
        });
        on(pw, new Runnable() {
            public void run() {
                close();
                IslandService s2 = IslandService.instance;
                if (s2 != null) s2.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_POWER_DIALOG);
            }
        });

        // الصف الأول: الاتصالات + الوسائط
        LinearLayout rowA = row(W2, topGap);
        LinearLayout conn = card();
        conn.setOrientation(LinearLayout.VERTICAL);
        conn.setPadding(0, 0, 0, 0);
        LinearLayout ca = new LinearLayout(ctx);
        LinearLayout cb = new LinearLayout(ctx);
        conn.addView(ca, new LinearLayout.LayoutParams(-1, 0, 1f));
        conn.addView(cb, new LinearLayout.LayoutParams(-1, 0, 1f));
        bAir = circle(Icons.AIR);
        bCell = circle(Icons.CELL);
        bWifi = circle(Icons.WIFI);
        bBt = miniCircle(Icons.BT);
        FrameLayout mCellS = miniCircle(Icons.CELL);
        FrameLayout mCast = miniCircle(Icons.MIRROR);
        FrameLayout mNfc = miniCircle(Icons.DEVICE);
        ca.addView(cell(bAir));
        ca.addView(cell(bCell));
        cb.addView(cell(bWifi));
        LinearLayout cluster = new LinearLayout(ctx);
        cluster.setOrientation(LinearLayout.VERTICAL);
        cluster.setGravity(Gravity.CENTER);
        LinearLayout c1 = new LinearLayout(ctx);
        c1.addView(bBt, new LinearLayout.LayoutParams(miniD, miniD));
        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(miniD, miniD);
        m1.setMarginStart(miniGap);
        c1.addView(mCellS, m1);
        LinearLayout c2 = new LinearLayout(ctx);
        c2.addView(mCast, new LinearLayout.LayoutParams(miniD, miniD));
        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(miniD, miniD);
        m2.setMarginStart(miniGap);
        c2.addView(mNfc, m2);
        cluster.addView(c1);
        LinearLayout.LayoutParams c2p = new LinearLayout.LayoutParams(-2, -2);
        c2p.topMargin = miniGap;
        cluster.addView(c2, c2p);
        FrameLayout clusterCell = new FrameLayout(ctx);
        clusterCell.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1f));
        clusterCell.addView(cluster, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        cb.addView(clusterCell);
        on(mCellS, new Runnable() { public void run() { openSettings(Settings.ACTION_DATA_ROAMING_SETTINGS); } });
        on(mCast, new Runnable() { public void run() { openSettings(Settings.ACTION_CAST_SETTINGS); } });
        on(mNfc, new Runnable() { public void run() { openSettings(Settings.ACTION_NFC_SETTINGS); } });
        rowA.addView(conn, new LinearLayout.LayoutParams(W2, -1));

        LinearLayout media = card();
        media.setOrientation(LinearLayout.VERTICAL);
        media.setPadding(dp(12), dp(12), dp(12), dp(6));
        LinearLayout mtop = new LinearLayout(ctx);
        mtop.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout art = new FrameLayout(ctx);
        art.setBackground(new Glass(dp(10), 0x33FFFFFF, 1f));
        art.addView(ic(Icons.MUSIC, 0x99FFFFFF, dp(20)), new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        mtop.addView(art, new LinearLayout.LayoutParams(dp(40), dp(40)));
        View ms = new View(ctx);
        mtop.addView(ms, new LinearLayout.LayoutParams(0, 1, 1f));
        FrameLayout cast = new FrameLayout(ctx);
        cast.setBackground(new Glass(-1f, 0x33FFFFFF, 1f));
        cast.addView(ic(Icons.MIRROR, Color.WHITE, icMini), new FrameLayout.LayoutParams(icMini, icMini, Gravity.CENTER));
        mtop.addView(cast, new LinearLayout.LayoutParams(miniD, miniD));
        media.addView(mtop, new LinearLayout.LayoutParams(-1, dp(40)));
        on(cast, new Runnable() { public void run() { openSettings(Settings.ACTION_CAST_SETTINGS); } });
        mTitle = new TextView(ctx);
        mTitle.setTextColor(Color.WHITE);
        size(mTitle, 14, true);
        mTitle.setSingleLine(true);
        mTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mTitle.setTypeface(semi());
        mTitle.setPadding(0, dp(8), 0, 0);
        mSub = new TextView(ctx);
        mSub.setTextColor(0xB8FFFFFF);          // أبيض 72٪: ثانوي لكنه مقروء فوق الزجاج
        size(mSub, 12, true);
        mSub.setPadding(0, dp(1), 0, 0);
        mSub.setSingleLine(true);
        mSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        media.addView(mTitle);
        media.addView(mSub);
        View grow = new View(ctx);
        media.addView(grow, new LinearLayout.LayoutParams(1, 0, 1f));
        LinearLayout ctl = new LinearLayout(ctx);
        ctl.setGravity(Gravity.CENTER);
        FrameLayout prev = iconButton(Icons.PREV, 24);
        FrameLayout play = iconButton(Icons.PLAY, 30);
        mPlay = (Icons) play.getChildAt(0);
        FrameLayout next = iconButton(Icons.NEXT, 24);
        ctl.addView(prev, new LinearLayout.LayoutParams(0, dp(44), 1f));
        ctl.addView(play, new LinearLayout.LayoutParams(0, dp(44), 1f));
        ctl.addView(next, new LinearLayout.LayoutParams(0, dp(44), 1f));
        media.addView(ctl, new LinearLayout.LayoutParams(-1, dp(44)));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(W2, -1);
        mp.setMargins(G, 0, 0, 0);
        rowA.addView(media, mp);
        panel.addView(rowA);
        on(prev, new Runnable() { public void run() { mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS); later(); } });
        on(play, new Runnable() { public void run() { mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); later(); } });
        on(next, new Runnable() { public void run() { mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT); later(); } });

        // كتلة التدوير/النسخ/التركيز + الشريطان: الشريطان عموديان يمتدان على صفّين (2U + G) بنسبة ≈ 1:2
        final int SH = 2 * U + G;
        LinearLayout block = new LinearLayout(ctx);
        block.setOrientation(LinearLayout.HORIZONTAL);
        block.setClipChildren(false);
        block.setClipToPadding(false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, SH);
        blp.setMargins(0, G, 0, 0);
        block.setLayoutParams(blp);

        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout rowB = new LinearLayout(ctx);
        tRot = tile(Icons.ROT, "");
        LinearLayout tMirror = tile(Icons.MIRROR, "");
        rowB.addView(tRot, new LinearLayout.LayoutParams(U, U));
        LinearLayout.LayoutParams mm = new LinearLayout.LayoutParams(U, U);
        mm.setMargins(G, 0, 0, 0);
        rowB.addView(tMirror, mm);
        left.addView(rowB, new LinearLayout.LayoutParams(W2, U));
        tDnd = pill(Icons.MOON, "تركيز");
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(W2, U);
        dp2.setMargins(0, G, 0, 0);
        left.addView(tDnd, dp2);
        block.addView(left, new LinearLayout.LayoutParams(W2, SH));

        VerticalSlider sb = new VerticalSlider(ctx, Icons.SUN);
        sb.setCornerRadius(cardR);
        sb.setValue(currentBrightness() / 255f);
        sb.setListener(new VerticalSlider.Listener() {
            private int last = -1;
            public void onChange(float v) {
                int b = Math.round(v * 255);
                if (b == last) return;
                last = b;
                setBrightness(b);
            }
        });
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(U, SH);
        sbp.setMargins(G, 0, 0, 0);
        block.addView(sb, sbp);

        final AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        final int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        VerticalSlider sv = new VerticalSlider(ctx, Icons.VOL);
        sv.setCornerRadius(cardR);
        sv.setValue(am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max);
        sv.setListener(new VerticalSlider.Listener() {
            private int last = -1;
            public void onChange(float v) {
                int step = Math.round(v * max);
                if (step == last) return;
                last = step;
                pendVol.set(step);
                sysH.removeCallbacks(volTask);
                sysH.post(volTask);
            }
        });
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(U, SH);
        vp.setMargins(G, 0, 0, 0);
        block.addView(sv, vp);
        panel.addView(block);

        // الصف الثالث: كشاف، مؤقت، حاسبة، كاميرا
        LinearLayout rowC = row(U, G);
        bTorch = square(Icons.TORCH);
        FrameLayout bClock = square(Icons.TIMER);
        FrameLayout bCalc = square(Icons.CALC);
        FrameLayout bCam = square(Icons.CAM);
        rowC.addView(bTorch, new LinearLayout.LayoutParams(U, U));
        FrameLayout[] rest = {bClock, bCalc, bCam};
        for (FrameLayout f : rest) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(U, U);
            lp.setMargins(G, 0, 0, 0);
            rowC.addView(f, lp);
        }
        panel.addView(rowC);

        LinearLayout rowQ = row(U, G);
        FrameLayout bQr = square(Icons.QR);
        rowQ.addView(bQr, new LinearLayout.LayoutParams(U, U));
        panel.addView(rowQ);
        on(bQr, new Runnable() { public void run() { launch(new Intent(MediaStore.ACTION_IMAGE_CAPTURE)); } });

        // الأحداث
        on(bAir, new Runnable() { public void run() { openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS); } });
        on(bCell, new Runnable() { public void run() { openSettings(Settings.ACTION_WIRELESS_SETTINGS); } });
        on(bWifi, new Runnable() { public void run() { toggleWifi(); } });
        on(bBt, new Runnable() { public void run() { toggleBluetooth(); } });
        on(tRot, new Runnable() { public void run() { toggleRotation(); } });
        on(tMirror, new Runnable() { public void run() { openSettings(Settings.ACTION_CAST_SETTINGS); } });
        on(tDnd, new Runnable() { public void run() { toggleDnd(); } });
        on(bTorch, new Runnable() { public void run() { toggleTorch(); } });
        on(bClock, new Runnable() { public void run() { launch(new Intent(AlarmClock.ACTION_SHOW_ALARMS)); } });
        on(bCalc, new Runnable() {
            public void run() {
                launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR));
            }
        });
        on(bCam, new Runnable() {
            public void run() { launch(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); }
        });
    }

    // ---- عناصر مساعدة جديدة

    private FrameLayout square(int icon) {
        FrameLayout f = new FrameLayout(ctx);
        f.setBackground(new Glass(tileR, BARE, 1f));
        Icons i = ic(icon, Color.WHITE, icTile);
        i.setTag("ic");
        f.addView(i, new FrameLayout.LayoutParams(icTile, icTile, Gravity.CENTER));
        return f;
    }

    private void squareState(FrameLayout f, boolean on) {
        glass(f, on ? 0xFFFFFFFF : BARE, on ? 0f : 1f, tileR);
        View ic = f.findViewWithTag("ic");
        if (ic instanceof Icons) ((Icons) ic).setColor(on ? 0xFF1C1C1E : Color.WHITE);
    }

    // ---- نظام الخطوط: أحجام sp تحترم إعداد حجم الخط في النظام حتى 130٪ في الحاويات الضيقة، وبلا سقف في غيرها
    private void size(TextView t, float sp, boolean capped) {
        float fs = ctx.getResources().getConfiguration().fontScale;
        if (capped && fs > 1.3f) t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, sp * 1.3f);
        else t.setTextSize(sp);
    }

    private android.graphics.Typeface semi() {
        if (android.os.Build.VERSION.SDK_INT >= 28)
            return android.graphics.Typeface.create(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL), 600, false);
        return android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL);
    }

    /** أيقونة بسمك خط متناسب مع حجمها: نسبة ثابتة، وحد أدنى مادي كي لا تبدو الصغيرة رفيعة جداً */
    private Icons ic(int type, int color, int sizePx) {
        Icons i = new Icons(ctx, type, color);
        i.setStroke(Math.max(2.1f, dp(1.7f) * 24f / sizePx));
        return i;
    }

    private FrameLayout iconButton(int icon, int size) {
        FrameLayout f = new FrameLayout(ctx);
        f.addView(ic(icon, Color.WHITE, dp(size)),
                new FrameLayout.LayoutParams(dp(size), dp(size), Gravity.CENTER));
        return f;
    }

    private LinearLayout pill(int icon, String label) {
        LinearLayout t = new LinearLayout(ctx);
        t.setGravity(Gravity.CENTER_VERTICAL);
        // مركز أيقونة «تركيز» يحاذي مركز أيقونة بلاطة التدوير فوقها
        t.setPadding(Math.max(dp(10), (U_ - icPill) / 2), 0, dp(14), 0);
        t.setBackground(new Glass(tileR, BARE, 1f));
        Icons i = ic(icon, Color.WHITE, icPill);
        i.setTag("ic");
        t.addView(i, new LinearLayout.LayoutParams(icPill, icPill));
        TextView l = new TextView(ctx);
        l.setText(label);
        size(l, 15, true);
        l.setTextColor(Color.WHITE);
        l.setTag("lb");
        l.setPadding(dp(10), 0, 0, 0);
        l.setTypeface(semi());
        t.addView(l);
        return t;
    }

    private void mediaKey(int code) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        } catch (Throwable t) { }
    }

    private void refreshMedia() {
        String title = "لا يوجد تشغيل";
        String sub = "";
        boolean playing = false;
        try {
            if (NoteListener.connected) {
                MediaSessionManager msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
                List<MediaController> cs = msm.getActiveSessions(new ComponentName(ctx, NoteListener.class));
                if (cs != null && !cs.isEmpty()) {
                    MediaController c = cs.get(0);
                    MediaMetadata md = c.getMetadata();
                    if (md != null) {
                        CharSequence t = md.getText(MediaMetadata.METADATA_KEY_TITLE);
                        CharSequence a = md.getText(MediaMetadata.METADATA_KEY_ARTIST);
                        if (t != null) title = t.toString();
                        if (a != null) sub = a.toString();
                    }
                    PlaybackState ps = c.getPlaybackState();
                    playing = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
                }
            }
        } catch (Throwable t) { }
        if (mTitle != null) mTitle.setText(title.equals("لا يوجد تشغيل") ? "لا يوجد تشغيل" : title);
        if (mSub != null) mSub.setText(sub);
        if (mPlay != null) mPlay.setType(playing ? Icons.PAUSE : Icons.PLAY);
    }

    private void refreshBattery() {
        try {
            Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null && battText != null) {
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                float f = level < 0 ? 0f : level / (float) scale;
                battText.setText(Math.round(f * 100) + " %  ");
                View bi = root.findViewWithTag("batt");
                if (bi instanceof Icons) ((Icons) bi).setLevel(f);
            }
        } catch (Throwable t) { }
    }

    private LinearLayout row(int height, int topMargin) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, height);
        p.setMargins(0, topMargin, 0, 0);
        r.setLayoutParams(p);
        return r;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(ctx);
        c.setBackground(new Glass(cardR, CARD, 1f));
        return c;
    }

    private FrameLayout circle(int icon) {
        FrameLayout f = new FrameLayout(ctx);
        f.setBackground(new Glass(-1f, OFF, 1f));
        Icons i = ic(icon, Color.WHITE, icCircle);
        i.setTag("ic");
        f.addView(i, new FrameLayout.LayoutParams(icCircle, icCircle, Gravity.CENTER));
        return f;
    }

    private FrameLayout miniCircle(int icon) {
        FrameLayout f = new FrameLayout(ctx);
        f.setBackground(new Glass(-1f, OFF, 1f));
        Icons i = ic(icon, Color.WHITE, icMini);
        i.setTag("ic");
        f.addView(i, new FrameLayout.LayoutParams(icMini, icMini, Gravity.CENTER));
        return f;
    }

    private FrameLayout headCircle(int icon) {
        FrameLayout f = new FrameLayout(ctx);
        f.setBackground(new Glass(-1f, 0x33FFFFFF, 1f));
        f.addView(ic(icon, Color.WHITE, dp(16)), new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
        return f;
    }

    private FrameLayout cell(FrameLayout circle) {
        FrameLayout f = new FrameLayout(ctx);
        f.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1f));
        f.addView(circle, new FrameLayout.LayoutParams(circD, circD, Gravity.CENTER));
        return f;
    }

    private LinearLayout tile(int icon, String label) {
        LinearLayout t = new LinearLayout(ctx);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setBackground(new Glass(tileR, BARE, 1f));
        Icons i = ic(icon, Color.WHITE, icTile);
        i.setTag("ic");
        t.addView(i, new LinearLayout.LayoutParams(icTile, icTile));
        if (label.length() > 0) {
            TextView l = new TextView(ctx);
            l.setText(label);
            size(l, 12, true);
            l.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            l.setTextColor(Color.WHITE);
            l.setTag("lb");
            l.setGravity(Gravity.CENTER);
            l.setPadding(0, dp(4), 0, 0);
            t.addView(l);
        }
        return t;
    }

    private void glass(View v, int fill, float sheen, float radius) {
        android.graphics.drawable.Drawable d = v.getBackground();
        if (d instanceof Glass) ((Glass) d).set(fill, sheen, animStates);
        else v.setBackground(new Glass(radius, fill, sheen));
    }

    private void on(View v, final Runnable r) {
        Touch.press(v);
        v.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                x.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                r.run();
            }
        });
    }

    // ------------------------------------------------------------ الحالات

    private void refresh() {
        circleState(bAir, airplaneOn(), ORANGE);
        circleState(bCell, false, BLUE);
        circleState(bWifi, wifiOn(), BLUE);
        circleState(bBt, btOn(), BLUE);
        squareState(bTorch, torchOn);
        refreshMedia();
        refreshBattery();
        tileState(tRot, rotationLocked());
        tileState(tDnd, dndOn());
    }

    private void circleState(FrameLayout v, boolean on, int color) {
        glass(v, on ? color : OFF, on ? 0.3f : 1f, -1f);
    }

    private void tileState(LinearLayout v, boolean on) {
        glass(v, on ? 0xFFFFFFFF : BARE, on ? 0f : 1f, tileR);
        int c = on ? Color.BLACK : Color.WHITE;
        View ic = v.findViewWithTag("ic");
        if (ic instanceof Icons) ((Icons) ic).setColor(c);
        View lb = v.findViewWithTag("lb");
        if (lb instanceof TextView) ((TextView) lb).setTextColor(c);
    }

    private void later() {
        h.postDelayed(new Runnable() {
            public void run() { if (open) refresh(); }
        }, 600);
    }

    private boolean airplaneOn() {
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), "airplane_mode_on", 0) != 0;
        } catch (Exception e) { return false; }
    }

    private boolean wifiOn() {
        try {
            WifiManager w = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            return w.isWifiEnabled();
        } catch (Exception e) { return false; }
    }

    private boolean btOn() {
        try {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            return a != null && a.isEnabled();
        } catch (Exception e) { return false; }
    }

    private boolean rotationLocked() {
        try {
            return Settings.System.getInt(ctx.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1) == 0;
        } catch (Exception e) { return false; }
    }

    private boolean dndOn() {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            int f = nm.getCurrentInterruptionFilter();
            return f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
        } catch (Exception e) { return false; }
    }

    // ------------------------------------------------------------ الإجراءات

    private void toggleWifi() {
        try {
            WifiManager w = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            boolean on = w.isWifiEnabled();
            if (!w.setWifiEnabled(!on)) openSettings(Settings.ACTION_WIFI_SETTINGS);
        } catch (Exception e) {
            openSettings(Settings.ACTION_WIFI_SETTINGS);
            return;
        }
        later();
    }

    private void toggleBluetooth() {
        try {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a == null) return;
            boolean ok = a.isEnabled() ? a.disable() : a.enable();
            if (!ok) openSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
        } catch (Exception e) {
            openSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
            return;
        }
        later();
    }

    private void toggleRotation() {
        if (!Settings.System.canWrite(ctx)) {
            openWriteSettings();
            return;
        }
        Settings.System.putInt(ctx.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION,
                rotationLocked() ? 1 : 0);
        later();
    }

    private void toggleDnd() {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (!nm.isNotificationPolicyAccessGranted()) {
                openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
                return;
            }
            nm.setInterruptionFilter(dndOn()
                    ? NotificationManager.INTERRUPTION_FILTER_ALL
                    : NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        } catch (Exception e) { }
        later();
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
        refresh();
    }

    private int currentBrightness() {
        try {
            return Settings.System.getInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS);
        } catch (Exception e) { return 128; }
    }

    private void setBrightness(int v) {
        if (writeOk < 0) writeOk = Settings.System.canWrite(ctx) ? 1 : 0;   // استدعاء Binder واحد لكل فتح
        if (writeOk == 0) {
            if (!askedWrite) {
                askedWrite = true;
                openWriteSettings();
            }
            return;
        }
        pendBright.set(Math.max(1, v));
        sysH.removeCallbacks(brightTask);
        sysH.post(brightTask);
    }

    private void openWriteSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
            i.setData(Uri.parse("package:" + ctx.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception e) { }
        close();
    }

    private void openSettings(String action) {
        launch(new Intent(action));
    }

    private void launch(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception e) { }
        close();
    }
}
