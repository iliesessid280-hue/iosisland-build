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

/** نابض مخمّد مثل حركات iOS: يبدأ سريعاً ويستقر بنعومة (مع ارتداد خفيف إن كان التخميد أقل من 1). */
public class Spring implements Interpolator {
    private final double z;
    private final double w;

    /** damping: 0.7 = ارتداد خفيف، 1.0 = بلا ارتداد. freq: سرعة الاستقرار (12 تقريباً) */
    public Spring(float damping, float freq) {
        z = Math.min(0.999, damping);
        w = freq;
    }

    public static Spring smooth() { return new Spring(0.86f, 13f); }
    public static Spring bouncy() { return new Spring(0.62f, 13f); }

    @Override
    public float getInterpolation(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        double wd = w * Math.sqrt(1 - z * z);
        double e = Math.exp(-z * w * t);
        return (float) (1 - e * (Math.cos(wd * t) + (z * w / wd) * Math.sin(wd * t)));
    }
}
