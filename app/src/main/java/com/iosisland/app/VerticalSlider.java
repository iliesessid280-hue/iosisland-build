package com.iosisland.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * شريط عمودي على طريقة iOS:
 *  - السحب نسبي (لا يقفز المستوى عند اللمس، بل يتحرك بمقدار حركة الإصبع)
 *  - المستوى المعروض يلحق الإصبع بتنعيم قصير (بلا تأخر ملحوظ)
 *  - عند اللمس: يكبر قليلاً مع توهّج خفيف عند حافة التعبئة، ويعود بنابض عند الإفلات
 *  - عند تجاوز الحد: يتمدد الشريط مطاطياً بمقاومة ثم يرتد (rubber band) مع نبضة لمس عند الوصول للحد
 */
public class VerticalSlider extends View {

    public interface Listener {
        void onChange(float value);
    }

    private static final float PRESS_SCALE = 0.04f;   // تكبير أقصى عند اللمس
    private static final float MAX_STRETCH = 0.06f;   // تمدد مطاطي أقصى عند الحد

    private float value;        // الهدف (0..1)
    private float shown;        // المعروض (يلحق الهدف)
    private float startValue, startRawY;
    private boolean moved;          // هل تجاوز الإصبع عتبة الحركة؟ (الضغط بلا حركة لا يغيّر القيمة)
    private float deadZone;
    private float engage;       // 0..1 : حالة اللمس (تكبير + توهج)
    private float stretch;      // تمدد مطاطي موقّع (+ للأعلى، - للأسفل)
    private boolean atLimit;
    private long lastSent;
    private float lastSentValue = -1f;
    private ValueAnimator anim;

    private final Icons icon;
    private Listener listener;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path clip = new Path();
    private final float glowH;
    private float radius;
    private float cornerR;          // نصف القطر المطلوب (يُضبط من مركز التحكم ليتبع نظام الزوايا الموحّد)
    private int iconColor;
    private int iconSz;
    private float iconX, iconY, iconFlip;   // موضع الأيقونة قرب الأسفل، وعتبة تبدّل لونها (نسبة التعبئة)
    private float lastEngage = -1f, lastStretch = Float.NaN;

    public VerticalSlider(Context c, int iconType) {
        super(c);
        this.icon = new Icons(c, iconType, 0xFF8E8E93);
        fill.setColor(0xF2FFFFFF);
        glowH = Util.dp(c, 46);
        deadZone = Util.dp(c, 3);
        cornerR = Util.dp(c, 26);
        setBackground(new Glass(cornerR, 0x40FFFFFF, 1f));
    }

    public void setListener(Listener l) { listener = l; }

    /** يُستدعى قبل أول قياس: يوحّد نصف القطر مع نظام الزوايا (الشكل والأبعاد وحساسية السحب لا تتغير) */
    public void setCornerRadius(float px) {
        cornerR = px;
        setBackground(new Glass(px, 0x40FFFFFF, 1f));
    }

    public void setValue(float v) {
        value = shown = Math.max(0f, Math.min(1f, v));
        lastSentValue = value;      // القيمة الابتدائية معروفة للنظام: لا نعيد إرسالها
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        // مسار القص يُبنى مرة واحدة هنا (نفس نصف قطر خلفية الزجاج) بدل إعادة بنائه في كل إطار
        radius = Math.min(cornerR, Math.min(w, h) / 2f);
        rf.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(rf, radius, radius, Path.Direction.CW);
        glowP.setShader(new LinearGradient(0, 0, 0, glowH, 0x70FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        setPivotX(w / 2f);          // محور ثابت في المنتصف دائماً (تغيير المحور كان يسبب القفزات)
        setPivotY(h / 2f);
        iconSz = Util.dp(getContext(), 30);
        icon.layout(0, 0, iconSz, iconSz);            // مرة واحدة بدل كل إطار
        // الأيقونة قرب الأسفل: الهامش السفلي = الهامش الجانبي فتبدو متزنة، وتُحسب الإحداثيات مرة واحدة
        float pad = (w - iconSz) / 2f;
        iconX = pad;
        iconY = h - pad - iconSz;
        iconFlip = (pad + iconSz / 2f) / Math.max(1f, h);   // تغمر التعبئة مركز الأيقونة عند هذه النسبة
    }

    @Override
    protected void onDraw(Canvas c) {
        // المعروض يلحق الهدف بسرعة (≈ 3 إطارات) فيبدو الإحساس ناعماً لا متأخراً
        float diff = value - shown;
        if (Math.abs(diff) > 0.002f) {
            shown += diff * 0.6f;
            postInvalidateOnAnimation();
        } else {
            shown = value;
        }

        float w = getWidth();
        float h = getHeight();
        float top = h * (1f - shown);
        c.save();
        c.clipPath(clip);
        c.drawRect(0, top, w, h, fill);
        // توهج خفيف عند حافة التعبئة أثناء اللمس فقط
        if (engage > 0.01f && shown > 0.02f && shown < 0.995f) {
            glowP.setAlpha(Math.round(255 * Math.min(1f, engage)));
            c.save();
            c.translate(0, top);
            c.clipRect(0, 0, w, Math.min(glowH, h - top));
            c.drawRect(0, 0, w, glowH, glowP);
            c.restore();
        }
        c.restore();
        int sz = iconSz;
        int ic = shown > iconFlip ? 0xFF48484A : 0xFF9A9AA0;
        if (ic != iconColor) { iconColor = ic; icon.setColor(ic); }   // لا نستدعي setColor إلا عند تغيّر اللون فعلاً
        c.save();
        c.translate(iconX, iconY);
        icon.draw(c);
        c.restore();
    }

    // ------------------------------------------------------------ اللمس

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                startRawY = e.getRawY();     // إحداثيات الشاشة: لا تتأثر بتكبير الـView أثناء الضغط
                startValue = value;
                moved = false;
                atLimit = false;
                animateTo(1f, 0f, 120, new DecelerateInterpolator());
                return true;
            case MotionEvent.ACTION_MOVE: {
                float ry = e.getRawY();
                if (!moved) {
                    if (Math.abs(ry - startRawY) < deadZone) return true;   // اهتزاز الإصبع أثناء الضغط لا يغيّر شيئاً
                    moved = true;
                    startRawY = ry;           // نبدأ من الموضع الحالي بلا قفزة
                    startValue = value;
                }
                float raw = startValue + (startRawY - ry) / Math.max(1f, getHeight());
                float clamped = Math.max(0f, Math.min(1f, raw));
                float over = raw - clamped;                      // + فوق الحد الأعلى، - تحت الأدنى
                boolean limit = over != 0f || clamped == 0f || clamped == 1f;
                if (limit && !atLimit) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                atLimit = limit;
                float a = Math.abs(over);
                float ns = Math.signum(over) * MAX_STRETCH * (1f - 1f / (1f + a * 3f));
                boolean valueChanged = clamped != value;
                value = clamped;
                if (ns != stretch) { stretch = ns; applyLook(); }
                if (valueChanged) { invalidate(); send(false); }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (moved) send(true);        // الرفع بلا حركة لا يكتب شيئاً
                animateTo(0f, 0f, 460, new Spring(0.85f, 13f));
                return true;
        }
        return true;
    }

    private void send(boolean force) {
        if (listener == null) return;
        long now = SystemClock.uptimeMillis();
        if (!force && now - lastSent < 33) return;      // لا نكتب في النظام أكثر من ~30 مرة بالثانية
        if (value == lastSentValue) return;
        lastSent = now;
        lastSentValue = value;
        listener.onChange(value);
    }

    private void animateTo(final float tEngage, final float tStretch, long dur, android.view.animation.Interpolator it) {
        if (anim != null) anim.cancel();
        final float e0 = engage, s0 = stretch;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(dur);
        anim.setInterpolator(it);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                float f = (Float) a.getAnimatedValue();
                engage = Math.max(0f, e0 + (tEngage - e0) * f);
                stretch = s0 + (tStretch - s0) * f;
                applyLook();
                invalidate();
            }
        });
        anim.start();
    }

    /** التكبير عند اللمس + التمدد المطاطي، بتحويلات فقط (بلا إعادة تخطيط) */
    private void applyLook() {
        if (engage == lastEngage && stretch == lastStretch) return;   // لا شيء تغيّر: لا نلمس الـView
        lastEngage = engage;
        lastStretch = stretch;
        float press = 1f + PRESS_SCALE * engage;
        // التكبير عند اللمس متماثل حول المنتصف. التمدد المطاطي يُثبّت الحافة المقابلة للدفع بإزاحة خطية
        // مستمرة (تمر بالصفر دون قفزة)، بدل تبديل المحور بين الأعلى والأسفل عند تغيّر إشارة التمدد.
        setScaleX(press);
        setScaleY(press * (1f + Math.abs(stretch)));
        setTranslationY(-press * stretch * getHeight() / 2f);
    }
}
