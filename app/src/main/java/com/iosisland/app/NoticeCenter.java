package com.iosisland.app;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;

/**
 * مركز الإشعارات بنفس شكل شاشة القفل: تاريخ وساعة كبيرة في الأعلى، والإشعارات في الأسفل زجاجية.
 * - عدة إشعارات تظهر مكدّسة؛ اسحب للأعلى (أو المس الرزمة) لتتوسع.
 * - سحبة جانبية صغيرة تُظهر زرّي «فتح» و«مسح»، وسحبة قوية تحذف الإشعار مباشرة.
 * - اسحب للأعلى من أي مكان آخر (أو من المؤشر السفلي) للإغلاق.
 */
public class NoticeCenter {

    private static final int FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;

    private final Context ctx;
    private final WindowManager wm;
    private FrameLayout root;
    private FrameLayout content;
    private LinearLayout bottom;
    private LinearLayout header;
    private ScrollView scroll;
    private LinearLayout col;
    private boolean open;
    private boolean expanded;
    private View bg, scrim;
    private float prog;
    private android.animation.ValueAnimator anim;

    public NoticeCenter(Context c, WindowManager w) {
        ctx = c;
        wm = w;
    }

    public boolean isOpen() { return open; }

    private int dp(float v) { return Util.dp(ctx, v); }

    // ------------------------------------------------------------ عرض / إخفاء

    public void show() {
        if (open) return;
        open = true;
        expanded = false;

        root = new FrameLayout(ctx) {
            float sy;
            boolean inList;

            @Override
            public boolean dispatchTouchEvent(MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sy = e.getRawY();
                        int[] loc = new int[2];
                        bottom.getLocationOnScreen(loc);
                        inList = e.getRawY() >= loc[1] && e.getRawY() <= loc[1] + bottom.getHeight() - 0;
                        break;
                    case MotionEvent.ACTION_UP:
                        float dy = sy - e.getRawY();
                        if (dy > dp(70)) {
                            int n = Notes.snapshot().size();
                            if (inList && !expanded && n > 1) {
                                expand(true);
                                return true;
                            }
                            boolean scrollable = scroll != null && expanded && col.getHeight() > scroll.getHeight();
                            if (!(inList && scrollable)) {
                                close();
                                return true;
                            }
                        }
                        break;
                }
                return super.dispatchTouchEvent(e);
            }
        };
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        root.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { close(); }
        });

        // الخلفية: طبقة واحدة (صورة الهاتف مموّهة، وإلا تدرج) + غشاء. لا خلفية على root نفسه:
        // كل الطبقات تبدأ شفافة وتظهر معاً بتقدّم واحد، فلا يُرى أي إطار وسيط (تدرج أو صورة ناقصة)
        bg = null;
        android.graphics.drawable.Drawable wp = Util.blurredWallpaper(ctx);
        if (wp instanceof android.graphics.drawable.BitmapDrawable) {
            ImageView wpv = new ImageView(ctx);
            wpv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            wpv.setImageDrawable(wp);
            wpv.setBackgroundColor(avgColor(((android.graphics.drawable.BitmapDrawable) wp).getBitmap()));
            bg = wpv;
        } else {
            View g = new View(ctx);
            g.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xFF0F0C29, 0xFF302B63, 0xFF24243E}));
            bg = g;
        }
        root.addView(bg, new FrameLayout.LayoutParams(-1, -1));
        scrim = new View(ctx);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x22000000, 0x22000000, 0x88000000}));
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        content = new FrameLayout(ctx) {
            @Override
            public boolean hasOverlappingRendering() { return false; }    // الشفافية على الأبناء مباشرة بلا طبقة بحجم الشاشة
        };
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));

        // التاريخ والساعة (نفس شاشة القفل)
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        top.setPadding(dp(20), Util.statusBarHeight(ctx) + dp(26), dp(20), 0);
        TextClock date = new TextClock(ctx);
        date.setFormat24Hour("EEEE d MMMM");
        date.setFormat12Hour("EEEE d MMMM");
        date.setTextSize(20);
        date.setTextColor(0x99FFFFFF);
        date.setGravity(Gravity.CENTER);
        date.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        top.addView(date, new LinearLayout.LayoutParams(-1, -2));
        TextClock clock = new TextClock(ctx);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("h:mm");
        clock.setTextSize(112);
        clock.setTextColor(0xF2FFFFFF);
        clock.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        clock.setLetterSpacing(-0.03f);
        clock.setGravity(Gravity.CENTER);
        clock.setIncludeFontPadding(false);
        clock.setShadowLayer(12, 0, 3, 0x33000000);
        top.addView(clock, new LinearLayout.LayoutParams(-1, -2));
        content.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // منطقة الإشعارات في الأسفل
        bottom = new LinearLayout(ctx);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(dp(14), 0, dp(14), 0);

        header = new LinearLayout(ctx);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView less = pillText("عرض أقل");
        less.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { expand(false); }
        });
        header.addView(less, new LinearLayout.LayoutParams(-2, -2));
        View hs = new View(ctx);
        header.addView(hs, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView clear = pillText("مسح الكل");
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                for (Note n : Notes.snapshot()) NoteListener.dismiss(n.key);
                Notes.clear();
                expanded = false;
                rebuild();
            }
        });
        header.addView(clear, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.setMargins(dp(4), 0, dp(4), dp(8));
        bottom.addView(header, hp);

        scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(col);
        bottom.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        bp.bottomMargin = dp(46);
        content.addView(bottom, bp);

        // مؤشر الإغلاق السفلي
        View bar = new View(ctx);
        bar.setBackground(Util.round(0xE6FFFFFF, dp(3)));
        FrameLayout.LayoutParams brp = new FrameLayout.LayoutParams(dp(136), dp(5), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        brp.bottomMargin = dp(12);
        content.addView(bar, brp);

        WindowManager.LayoutParams l = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, FLAGS, PixelFormat.TRANSLUCENT);
        Util.cutout(l);
        // مهم: كل الطبقات تبدأ شفافة (تقدّم 0) قبل إضافة النافذة، وإلا يظهر إطار كامل ثم يختفي (وميض)
        if (anim != null) { anim.cancel(); anim = null; }      // إن كان إغلاق سابق جارياً يُزال جذره الآن
        prog = 0f;
        applyProgress(0f);
        try {
            wm.addView(root, l);
        } catch (Throwable t) {
            open = false;
            Util.saveError(ctx, "NoticeShow", t);
            return;
        }
        rebuild();

        // نبدأ الحركة بعد أول رسم فعلي (الإطار الأول يحمل كلفة التخطيط ورفع الصورة؛ لو بدأنا قبله لقفز التقدّم)
        final View r0 = root;
        r0.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            public boolean onPreDraw() {
                r0.getViewTreeObserver().removeOnPreDrawListener(this);
                r0.postOnAnimation(new Runnable() {
                    public void run() { if (open && root == r0) runAnim(1f, new DecelerateInterpolator(1.8f), 380, null); }
                });
                return true;
            }
        });
    }

    public void close() {
        if (!open) return;
        open = false;
        final View v = root;
        runAnim(0f, new android.view.animation.AccelerateDecelerateInterpolator(), 240, v);
    }

    // ------------------------------------------------------------ حركة موحّدة
    // تقدّم واحد 0..1 يحرّك الخلفية والغشاء والمحتوى معاً (بدلاً من أربع حركات منفصلة بمدد مختلفة)

    private static float c01(float x) { return x < 0f ? 0f : (x > 1f ? 1f : x); }

    private void applyProgress(float p) {
        prog = p;
        if (bg != null) bg.setAlpha(c01(p * 1.8f));
        if (scrim != null) scrim.setAlpha(c01(p * 1.8f));
        if (content != null) {
            content.setTranslationY(-(1f - p) * dp(500));
            content.setAlpha(c01(p * 1.6f));
        }
    }

    /** يحرّك التقدّم إلى الهدف؛ removeView (إن وُجد) يُزال من النافذة عند النهاية أو الإلغاء */
    private void runAnim(final float to, android.animation.TimeInterpolator ip, long dur, final View removeView) {
        if (anim != null) { anim.cancel(); anim = null; }
        final android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(prog, to);
        va.setDuration(dur);
        va.setInterpolator(ip);
        va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                applyProgress((Float) a.getAnimatedValue());
            }
        });
        if (removeView != null) {
            va.addListener(new android.animation.AnimatorListenerAdapter() {
                private boolean done;
                private void fin() {
                    if (done) return;
                    done = true;
                    try { wm.removeView(removeView); } catch (Exception e) { }
                }
                public void onAnimationEnd(android.animation.Animator a) { fin(); }
                public void onAnimationCancel(android.animation.Animator a) { fin(); }
            });
        }
        anim = va;
        va.start();
    }

    private static int avgColor(android.graphics.Bitmap b) {
        try {
            android.graphics.Bitmap one = android.graphics.Bitmap.createScaledBitmap(b, 1, 1, true);
            int c = one.getPixel(0, 0);
            if (one != b) one.recycle();
            return c | 0xFF000000;
        } catch (Throwable t) { return 0xFF1C1C24; }
    }

    /** يُستدعى عند وصول إشعار جديد أو حذفه أثناء فتح اللوحة */
    public void refresh() {
        if (open) rebuild();
    }

    private void expand(boolean on) {
        expanded = on;
        rebuild();
        col.setTranslationY(dp(40));
        col.setAlpha(0.4f);
        col.animate().translationY(0).alpha(1f).setDuration(260).start();
    }

    // ------------------------------------------------------------ البناء

    private TextView pillText(String s) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setBackground(glass(dp(16), 0x44FFFFFF));
        t.setPadding(dp(14), dp(6), dp(14), dp(6));
        return t;
    }

    /** خلفية زجاجية: تعبئة شفافة + حد رفيع لامع */
    private GradientDrawable glass(float radius, int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        g.setStroke(Math.max(1, dp(1)), 0x33FFFFFF);
        return g;
    }

    private void rebuild() {
        if (col == null) return;
        col.removeAllViews();
        ArrayList<Note> items = Notes.snapshot();
        boolean stacked = !expanded && items.size() > 1;
        header.setVisibility(expanded && items.size() > 0 ? View.VISIBLE : View.GONE);

        int maxH = (int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.52f);
        LinearLayout.LayoutParams sp = (LinearLayout.LayoutParams) scroll.getLayoutParams();
        sp.height = -2;
        scroll.setLayoutParams(sp);

        if (items.isEmpty()) {
            TextView t = new TextView(ctx);
            t.setText("لا توجد إشعارات");
            t.setTextColor(0xB3FFFFFF);
            t.setTextSize(15);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(10), 0, dp(24));
            col.addView(t, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        if (stacked) {
            LinearLayout stack = new LinearLayout(ctx);
            stack.setOrientation(LinearLayout.VERTICAL);
            stack.addView(card(items.get(0), true), new LinearLayout.LayoutParams(-1, -2));
            View g1 = new View(ctx);
            g1.setBackground(glass(dp(12), 0x40303038));
            LinearLayout.LayoutParams g1p = new LinearLayout.LayoutParams(-1, dp(9));
            g1p.setMargins(dp(14), dp(3), dp(14), 0);
            stack.addView(g1, g1p);
            View g2 = new View(ctx);
            g2.setBackground(glass(dp(12), 0x2A303038));
            LinearLayout.LayoutParams g2p = new LinearLayout.LayoutParams(-1, dp(9));
            g2p.setMargins(dp(28), dp(3), dp(28), dp(6));
            stack.addView(g2, g2p);
            col.addView(stack, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        for (Note n : items) col.addView(card(n, false), cardParams());
        // ارتفاع محدود عند كثرة الإشعارات
        final int mh = maxH;
        scroll.post(new Runnable() {
            public void run() {
                if (scroll == null) return;
                LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) scroll.getLayoutParams();
                int want = col.getHeight() > mh ? mh : -2;
                if (p.height != want) {
                    p.height = want;
                    scroll.setLayoutParams(p);
                }
            }
        });
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, 0, 0, dp(8));
        return p;
    }

    private String timeText(long when) {
        long d = System.currentTimeMillis() - when;
        if (d < 60 * 1000) return "الآن";
        if (d < 60 * 60 * 1000) return "منذ " + (d / 60000) + " د";
        return new SimpleDateFormat("HH:mm").format(new Date(when));
    }

    /** خلية: طبقة أزرار خلفية (فتح/مسح) + البطاقة الزجاجية فوقها */
    private View card(final Note n, final boolean asStack) {
        final FrameLayout cell = new FrameLayout(ctx);

        // الأزرار الخلفية (تظهر عند السحب الجانبي الصغير)
        LinearLayout actions = new LinearLayout(ctx);
        actions.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        TextView open = actionBtn("فتح", 0xCC5E5CE6);
        open.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openNote(n); }
        });
        TextView del = actionBtn("مسح", 0xCCFF3B30);
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { removeCell(cell, n); }
        });
        actions.addView(open, new LinearLayout.LayoutParams(dp(68), dp(52)));
        LinearLayout.LayoutParams dp1 = new LinearLayout.LayoutParams(dp(68), dp(52));
        dp1.setMarginStart(dp(6));
        actions.addView(del, dp1);
        actions.setVisibility(View.INVISIBLE);
        cell.addView(actions, new FrameLayout.LayoutParams(-1, -1));

        final LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(glass(dp(22), 0x55303038));
        c.setPadding(dp(14), dp(12), dp(14), dp(12));

        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ic = new ImageView(ctx);
        if (n.icon != null) ic.setImageDrawable(new IosIcon(n.icon));
        else ic.setBackground(Util.round(0x66FFFFFF, dp(6)));
        topRow.addView(ic, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView app = new TextView(ctx);
        app.setText(n.app);
        app.setTextSize(12);
        app.setTextColor(0xCCFFFFFF);
        app.setSingleLine(true);
        app.setEllipsize(TextUtils.TruncateAt.END);
        app.setPadding(dp(8), 0, dp(8), 0);
        topRow.addView(app, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView time = new TextView(ctx);
        time.setText(timeText(n.when));
        time.setTextSize(12);
        time.setTextColor(0xB3FFFFFF);
        topRow.addView(time);
        c.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

        TextView t = new TextView(ctx);
        t.setText(n.title);
        t.setTextSize(15);
        t.setTextColor(Color.WHITE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setPadding(0, dp(8), 0, 0);
        t.setMaxLines(n.expanded ? 6 : 1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(t);

        TextView body = new TextView(ctx);
        body.setText(n.expanded ? n.fullText() : n.text);
        body.setTextSize(14);
        body.setTextColor(0xFFF2F2F7);
        body.setPadding(0, dp(3), 0, 0);
        body.setMaxLines(n.expanded ? 30 : 2);
        body.setEllipsize(TextUtils.TruncateAt.END);
        if (n.text.length() > 0 || n.expanded) c.addView(body);

        cell.addView(c, new FrameLayout.LayoutParams(-1, -2));
        attachSwipe(cell, c, n, asStack);
        return cell;
    }

    private TextView actionBtn(String label, int color) {
        TextView b = new TextView(ctx);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setGravity(Gravity.CENTER);
        b.setBackground(Util.round(color, dp(26)));
        return b;
    }

    // ------------------------------------------------------------ الإجراءات

    private void openNote(Note n) {
        boolean ok = false;
        try {
            if (n.intent != null) {
                n.intent.send();
                ok = true;
            }
        } catch (Throwable t) { }
        if (!ok) {
            try {
                Intent i = ctx.getPackageManager().getLaunchIntentForPackage(n.pkg);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                }
            } catch (Throwable t) { }
        }
        NoteListener.dismiss(n.key);
        close();
    }

    private void removeCell(final View cell, final Note n) {
        cell.animate().translationX(-cell.getWidth()).alpha(0f).setDuration(200).withEndAction(new Runnable() {
            public void run() {
                NoteListener.dismiss(n.key);
                if (Notes.snapshot().size() <= 1) expanded = false;
                rebuild();
            }
        }).start();
    }

    /**
     * نقر = توسيع النص (أو توسيع الرزمة إن كانت مكدّسة).
     * سحب لليسار: صغير يكشف «فتح/مسح»، قوي (أو سريع) يحذف. سحب لليمين قوي يحذف أيضاً.
     */
    private void attachSwipe(final FrameLayout cell, final View card, final Note n, final boolean asStack) {
        final int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        final int reveal = dp(154);
        card.setOnTouchListener(new View.OnTouchListener() {
            float dx0, dy0, base;
            boolean swiping, held;
            VelocityTracker vt;
            final Runnable longP = new Runnable() {
                public void run() {
                    if (swiping || asStack) return;
                    cell.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    swiping = true; // لا يُعتبر نقراً عند الرفع
                    held = true;
                    cell.getChildAt(0).setVisibility(View.VISIBLE);
                    card.animate().translationX(-reveal).setDuration(220).start();
                }
            };

            public boolean onTouch(View v, MotionEvent e) {
                if (vt == null) vt = VelocityTracker.obtain();
                vt.addMovement(e);
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dx0 = e.getRawX();
                        dy0 = e.getRawY();
                        base = v.getTranslationX();
                        swiping = false;
                        held = false;
                        v.postDelayed(longP, 500);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - dx0;
                        float dy = e.getRawY() - dy0;
                        if (Math.abs(dx) > slop || Math.abs(dy) > slop) v.removeCallbacks(longP);
                        if (!swiping && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                            swiping = true;
                            if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (swiping) {
                            float x = Math.min(0, base + dx);
                            v.setTranslationX(x);
                            cell.getChildAt(0).setVisibility(x < -dp(4) ? View.VISIBLE : View.INVISIBLE);
                            v.setAlpha(Math.max(0.35f, 1f - Math.max(0f, Math.abs(x) - reveal) / v.getWidth()));
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        v.removeCallbacks(longP);
                        if (held) {
                            held = false;
                            if (vt != null) { vt.recycle(); vt = null; }
                            v.animate().translationX(-reveal).setDuration(180).start();
                            return true;
                        }
                        vt.computeCurrentVelocity(1000);
                        float vx = vt.getXVelocity();
                        vt.recycle();
                        vt = null;
                        float mx = e.getRawX() - dx0;
                        float my = e.getRawY() - dy0;
                        float x = v.getTranslationX();
                        if (swiping) {
                            boolean strong = Math.abs(x) > v.getWidth() * 0.5f || vx < -2200 || vx > 2400;
                            if (strong) {
                                v.animate().translationX(x < 0 || vx < 0 ? -v.getWidth() : v.getWidth()).alpha(0f)
                                        .setDuration(170).withEndAction(new Runnable() {
                                    public void run() {
                                        NoteListener.dismiss(n.key);
                                        if (Notes.snapshot().size() <= 1) expanded = false;
                                        rebuild();
                                    }
                                }).start();
                            } else if (x < -dp(36)) {
                                v.animate().translationX(-reveal).alpha(1f).setDuration(200).start();
                            } else {
                                v.animate().translationX(0).alpha(1f).setDuration(200).withEndAction(new Runnable() { public void run() { cell.getChildAt(0).setVisibility(View.INVISIBLE); } }).start();
                            }
                        } else if (Math.abs(mx) < slop && Math.abs(my) < slop) {
                            if (v.getTranslationX() < -dp(10)) {
                                v.animate().translationX(0).setDuration(180).withEndAction(new Runnable() { public void run() { cell.getChildAt(0).setVisibility(View.INVISIBLE); } }).start();
                            } else if (asStack) {
                                expand(true);
                            } else {
                                openNote(n);
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        if (vt != null) { vt.recycle(); vt = null; }
                        v.animate().translationX(base).alpha(1f).setDuration(150).start();
                        if (base == 0) cell.getChildAt(0).setVisibility(View.INVISIBLE);
                        return true;
                }
                return true;
            }
        });
    }
}
