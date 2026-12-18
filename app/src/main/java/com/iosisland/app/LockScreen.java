package com.iosisland.app;

import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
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
        build();

        WindowManager.LayoutParams l = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        Util.cutout(l);
        wm.addView(root, l);

        if (!hasWallpaper) bgAnim.start();
        hintAnim.start();
        h.post(guard);
    }

    // ------------------------------------------------------------ فتح قفل النظام

    /** قُفل النظام الأصلي فُتح (بصمة أو غيرها): نفتح شاشتنا معه بدون سحب أو رمز */
    public void unlockFromSystem() {
        if (!showing || root == null) return;
        try { content.animate().translationY(-root.getHeight()).alpha(0f).setDuration(250).start(); } catch (Throwable t) { }
        try { pinLayer.setVisibility(View.GONE); } catch (Throwable t) { }
        dismiss();
    }

    public void hideNow() {
        if (!showing) return;
        removeView();
    }

    private void dismiss() {
        root.animate().alpha(0f).scaleX(1.08f).scaleY(1.08f).setDuration(260)
                .withEndAction(new Runnable() {
                    public void run() { removeView(); }
                }).start();
    }

    private void removeView() {
        showing = false;
        try { bgAnim.cancel(); } catch (Exception e) { }
        try { hintAnim.cancel(); } catch (Exception e) { }
        h.removeCallbacksAndMessages(null);
        try { wm.removeView(root); } catch (Exception e) { }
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
            root.setVisibility(call ? View.GONE : View.VISIBLE);
            h.postDelayed(this, 800);
        }
    };

    // ------------------------------------------------------------ البناء

    private void build() {
        root = new FrameLayout(ctx);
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
                dismiss();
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
            dismiss();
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
