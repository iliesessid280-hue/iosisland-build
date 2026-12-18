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

/** يحوّل أي أيقونة أندرويد (حتى الدائرية) إلى مربع بحواف iOS الناعمة. */
public class IosIcon extends Drawable {

    private final Drawable src;
    private final Path clip = new Path();
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean dim;

    public void setDim(boolean d) {
        dim = d;
        invalidateSelf();
    }

    public IosIcon(Drawable src) {
        this.src = src;
        bg.setColor(0xFFF2F2F7);
        dimPaint.setColor(0x66000000);
        edge.setStyle(Paint.Style.STROKE);
        edge.setColor(0x22000000);
        edge.setStrokeWidth(1.2f);
    }

    @Override
    protected void onBoundsChange(Rect b) {
        float r = Math.min(b.width(), b.height()) * 0.2237f;
        rf.set(b);
        clip.reset();
        clip.addRoundRect(rf, r, r, Path.Direction.CW);
    }

    @Override
    public void draw(Canvas c) {
        try {
            drawSafe(c);
        } catch (Throwable t) { }
    }

    private void drawSafe(Canvas c) {
        Rect b = getBounds();
        if (b.isEmpty() || src == null) return;
        int save = c.save();
        c.clipPath(clip);
        if (src instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable ad = (AdaptiveIconDrawable) src;
            // الطبقات 108 وحدة والمنطقة المرئية 72: نكبّرها 1.5 مرة لتملأ المربع
            int w = b.width();
            int h = b.height();
            Rect big = new Rect(b.left - w / 4, b.top - h / 4, b.right + w / 4, b.bottom + h / 4);
            Drawable back = ad.getBackground();
            Drawable fore = ad.getForeground();
            if (back != null) {
                back.setBounds(big);
                back.draw(c);
            } else {
                c.drawRect(rf, bg);
            }
            if (fore != null) {
                fore.setBounds(big);
                fore.draw(c);
            }
        } else {
            c.drawRect(rf, bg);
            int pad = (src instanceof android.graphics.drawable.BitmapDrawable) ? 0 : (int) (b.width() * 0.08f);
            src.setBounds(b.left + pad, b.top + pad, b.right - pad, b.bottom - pad);
            src.draw(c);
        }
        if (dim) c.drawRect(rf, dimPaint);
        c.restoreToCount(save);
        float r = Math.min(b.width(), b.height()) * 0.2237f;
        c.drawRoundRect(rf, r, r, edge);
    }

    @Override public void setAlpha(int a) { bg.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
