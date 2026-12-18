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

/** إشعار واحد كما تعرضه الجزيرة ومركز الإشعارات. */
public class Note {
    public String key = "";
    public String pkg = "";
    public String app = "";
    public String title = "";
    public String text = "";
    public String big = "";
    public long when;
    public PendingIntent intent;
    public Drawable icon;
    public boolean expanded;

    /** النص الكامل للعرض عند التوسيع */
    public String fullText() {
        if (big != null && big.length() > text.length()) return big;
        return text;
    }
}
