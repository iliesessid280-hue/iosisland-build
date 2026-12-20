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

/** أيقونات مرسومة بالكود على شبكة 24x24 (بدون إيموجي). */
public class Icons extends View {

    public static final int WIFI = 1, BT = 2, AIR = 3, CELL = 4, TORCH = 5, SUN = 6,
            VOL = 7, MOON = 8, ROT = 9, TIMER = 10, CALC = 11, CAM = 12, SEARCH = 13,
            BATTERY = 14, BOLT = 15, CHEVRON_UP = 16, CLOSE = 17, BELL = 18, OPEN = 19,
            PHONE = 20, MESSAGE = 21, COMPASS = 22, MUSIC = 23, PLAY = 24, PAUSE = 25,
            NEXT = 26, PREV = 27, MIRROR = 28, DEVICE = 29, GRID = 30, PLUS = 31, POWER = 32, QR = 33;

    private int type;
    private int color = 0xFFFFFFFF;
    private float level = 1f;
    private float strokeW = 2f;        // سمك الخط على شبكة 24 (الافتراضي كما كان؛ مركز التحكم يضبطه حسب حجم الأيقونة)
    private final Paint st = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fl = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path p = new Path();

    public Icons(Context c, int type, int color) {
        super(c);
        this.type = type;
        this.color = color;
        st.setStyle(Paint.Style.STROKE);
        st.setStrokeWidth(2f);
        st.setStrokeCap(Paint.Cap.ROUND);
        st.setStrokeJoin(Paint.Join.ROUND);
        fl.setStyle(Paint.Style.FILL);
    }

    public void setStroke(float w) {
        if (w == strokeW) return;
        strokeW = w;
        invalidate();
    }

    public void setColor(int c) {
        color = c;
        invalidate();
    }

    public void setType(int t) {
        type = t;
        invalidate();
    }

    /** لأيقونة البطارية: من 0 إلى 1 */
    public void setLevel(float v) {
        level = Math.max(0f, Math.min(1f, v));
        invalidate();
    }

    private void line(Canvas c, float a, float b, float d, float e) {
        c.drawLine(a, b, d, e, st);
    }

    @Override
    protected void onDraw(Canvas c) {
        try {
            drawIcon(c);
        } catch (Throwable t) { }
    }

    private void drawIcon(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) / 24f;
        if (s <= 0) return;
        c.save();
        c.translate((getWidth() - 24 * s) / 2f, (getHeight() - 24 * s) / 2f);
        c.scale(s, s);
        st.setColor(color);
        st.setStrokeWidth(strokeW);
        fl.setColor(color);
        switch (type) {
            case WIFI:
                for (int i = 0; i < 3; i++) {
                    float rad = 4.5f + i * 4.2f;
                    r.set(12 - rad, 19.5f - rad, 12 + rad, 19.5f + rad);
                    c.drawArc(r, 225, 90, false, st);
                }
                c.drawCircle(12, 19.2f, 1.7f, fl);
                break;
            case BT:
                p.reset();
                p.moveTo(6.5f, 7.5f);
                p.lineTo(17.5f, 16.5f);
                p.lineTo(12, 21.5f);
                p.lineTo(12, 2.5f);
                p.lineTo(17.5f, 7.5f);
                p.lineTo(6.5f, 16.5f);
                c.drawPath(p, st);
                break;
            case AIR:
                p.reset();
                p.moveTo(12, 2);
                p.cubicTo(13.2f, 2, 13.8f, 3, 13.8f, 4.2f);
                p.lineTo(13.8f, 9.2f);
                p.lineTo(22, 14);
                p.lineTo(22, 16.2f);
                p.lineTo(13.8f, 13.6f);
                p.lineTo(13.8f, 18.6f);
                p.lineTo(16.2f, 20.4f);
                p.lineTo(16.2f, 22);
                p.lineTo(12, 20.8f);
                p.lineTo(7.8f, 22);
                p.lineTo(7.8f, 20.4f);
                p.lineTo(10.2f, 18.6f);
                p.lineTo(10.2f, 13.6f);
                p.lineTo(2, 16.2f);
                p.lineTo(2, 14);
                p.lineTo(10.2f, 9.2f);
                p.lineTo(10.2f, 4.2f);
                p.cubicTo(10.2f, 3, 10.8f, 2, 12, 2);
                p.close();
                c.drawPath(p, fl);
                break;
            case CELL:
                for (int i = 0; i < 4; i++) {
                    float x = 3.5f + i * 4.6f;
                    float top = 18f - (i + 1) * 3.6f;
                    r.set(x, top, x + 3f, 20f);
                    c.drawRoundRect(r, 1.2f, 1.2f, fl);
                }
                break;
            case TORCH:
                r.set(7, 2, 17, 7.5f);
                c.drawRoundRect(r, 1.6f, 1.6f, fl);
                p.reset();
                p.moveTo(8, 8.6f);
                p.lineTo(16, 8.6f);
                p.lineTo(14.6f, 12);
                p.lineTo(14.6f, 20);
                p.quadTo(14.6f, 22, 12.6f, 22);
                p.lineTo(11.4f, 22);
                p.quadTo(9.4f, 22, 9.4f, 20);
                p.lineTo(9.4f, 12);
                p.close();
                c.drawPath(p, fl);
                break;
            case SUN:
                c.drawCircle(12, 12, 4.2f, fl);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    float cx = (float) Math.cos(a);
                    float cy = (float) Math.sin(a);
                    line(c, 12 + cx * 7.2f, 12 + cy * 7.2f, 12 + cx * 9.6f, 12 + cy * 9.6f);
                }
                break;
            case VOL:
                p.reset();
                p.moveTo(3, 9.2f);
                p.lineTo(7, 9.2f);
                p.lineTo(12, 4.8f);
                p.lineTo(12, 19.2f);
                p.lineTo(7, 14.8f);
                p.lineTo(3, 14.8f);
                p.close();
                c.drawPath(p, fl);
                r.set(12 - 5, 12 - 5, 12 + 5, 12 + 5);
                c.drawArc(r, -45, 90, false, st);
                r.set(12 - 9, 12 - 9, 12 + 9, 12 + 9);
                c.drawArc(r, -45, 90, false, st);
                break;
            case MOON:
                p.reset();
                p.addCircle(12, 12, 9, Path.Direction.CW);
                Path cut = new Path();
                cut.addCircle(17, 8, 8, Path.Direction.CW);
                p.op(cut, Path.Op.DIFFERENCE);
                c.drawPath(p, fl);
                break;
            case ROT:
                r.set(3, 3, 21, 21);
                c.drawArc(r, -60, 280, false, st);
                p.reset();
                p.moveTo(5.1f + 0.643f * 3.4f, 6.2f - 0.766f * 3.4f);
                p.lineTo(5.1f + 0.766f * 3f, 6.2f + 0.643f * 3f);
                p.lineTo(5.1f - 0.766f * 3f, 6.2f - 0.643f * 3f);
                p.close();
                c.drawPath(p, fl);
                r.set(9.2f, 11.4f, 14.8f, 16.4f);
                c.drawRoundRect(r, 1.2f, 1.2f, fl);
                r.set(10.2f, 8, 13.8f, 13);
                c.drawArc(r, 180, 180, false, st);
                break;
            case TIMER:
                c.drawCircle(12, 13, 8, st);
                line(c, 12, 13, 12, 8.5f);
                line(c, 12, 13, 15, 15);
                line(c, 9.5f, 2.8f, 14.5f, 2.8f);
                break;
            case CALC:
                r.set(5, 2.5f, 19, 21.5f);
                c.drawRoundRect(r, 2.6f, 2.6f, st);
                r.set(7.6f, 5, 16.4f, 9.2f);
                c.drawRoundRect(r, 1f, 1f, fl);
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) {
                        c.drawCircle(8.8f + i * 3.2f, 12.6f + j * 3f, 0.95f, fl);
                    }
                }
                break;
            case CAM:
                p.reset();
                p.moveTo(2.5f, 9);
                p.quadTo(2.5f, 6.8f, 4.7f, 6.8f);
                p.lineTo(7.4f, 6.8f);
                p.lineTo(9, 4.2f);
                p.lineTo(15, 4.2f);
                p.lineTo(16.6f, 6.8f);
                p.lineTo(19.3f, 6.8f);
                p.quadTo(21.5f, 6.8f, 21.5f, 9);
                p.lineTo(21.5f, 17.6f);
                p.quadTo(21.5f, 19.8f, 19.3f, 19.8f);
                p.lineTo(4.7f, 19.8f);
                p.quadTo(2.5f, 19.8f, 2.5f, 17.6f);
                p.close();
                c.drawPath(p, st);
                c.drawCircle(12, 13, 3.8f, st);
                break;
            case SEARCH:
                c.drawCircle(10.5f, 10.5f, 6.5f, st);
                line(c, 15.4f, 15.4f, 21, 21);
                break;
            case BATTERY:
                r.set(2, 7, 19.5f, 17);
                c.drawRoundRect(r, 3f, 3f, st);
                r.set(20.6f, 10.4f, 22.2f, 13.6f);
                c.drawRoundRect(r, 0.8f, 0.8f, fl);
                r.set(4, 9, 4 + 13.5f * level, 15);
                c.drawRoundRect(r, 1.6f, 1.6f, fl);
                break;
            case BOLT:
                p.reset();
                p.moveTo(13.5f, 2);
                p.lineTo(5, 13.2f);
                p.lineTo(11, 13.2f);
                p.lineTo(10, 22);
                p.lineTo(19, 10.2f);
                p.lineTo(13, 10.2f);
                p.close();
                c.drawPath(p, fl);
                break;
            case CHEVRON_UP:
                p.reset();
                p.moveTo(5.5f, 15);
                p.lineTo(12, 8.5f);
                p.lineTo(18.5f, 15);
                c.drawPath(p, st);
                break;
            case PLUS:
                line(c, 12, 5, 12, 19);
                line(c, 5, 12, 19, 12);
                break;
            case POWER:
                r.set(5.5f, 5.5f, 18.5f, 18.5f);
                c.drawArc(r, -60, 300, false, st);
                line(c, 12, 3.5f, 12, 11.5f);
                break;
            case QR:
                line(c, 3.5f, 8, 3.5f, 3.5f); line(c, 3.5f, 3.5f, 8, 3.5f);
                line(c, 16, 3.5f, 20.5f, 3.5f); line(c, 20.5f, 3.5f, 20.5f, 8);
                line(c, 3.5f, 16, 3.5f, 20.5f); line(c, 3.5f, 20.5f, 8, 20.5f);
                line(c, 20.5f, 16, 20.5f, 20.5f); line(c, 20.5f, 20.5f, 16, 20.5f);
                r.set(7.5f, 7.5f, 11, 11); c.drawRect(r, fl);
                r.set(13, 7.5f, 16.5f, 11); c.drawRect(r, fl);
                r.set(7.5f, 13, 11, 16.5f); c.drawRect(r, fl);
                r.set(13, 13, 16.5f, 16.5f); c.drawRect(r, fl);
                break;
            case CLOSE:
                line(c, 6, 6, 18, 18);
                line(c, 18, 6, 6, 18);
                break;
            case BELL:
                p.reset();
                p.moveTo(5.5f, 17.5f);
                p.lineTo(6.5f, 16.2f);
                p.lineTo(6.5f, 10.5f);
                p.cubicTo(6.5f, 7, 8.8f, 5, 12, 5);
                p.cubicTo(15.2f, 5, 17.5f, 7, 17.5f, 10.5f);
                p.lineTo(17.5f, 16.2f);
                p.lineTo(18.5f, 17.5f);
                p.close();
                c.drawPath(p, st);
                r.set(10, 18.6f, 14, 21.6f);
                c.drawArc(r, 0, 180, false, st);
                break;
            case OPEN:
                p.reset();
                p.moveTo(10, 5);
                p.lineTo(5.5f, 5);
                p.lineTo(5.5f, 18.5f);
                p.lineTo(19, 18.5f);
                p.lineTo(19, 14);
                c.drawPath(p, st);
                line(c, 11, 13, 20, 4);
                p.reset();
                p.moveTo(14.5f, 4);
                p.lineTo(20, 4);
                p.lineTo(20, 9.5f);
                c.drawPath(p, st);
                break;
            case PHONE:
                c.drawPath(phonePath(), fl);
                break;
            case MESSAGE:
                r.set(2.5f, 4f, 21.5f, 17.5f);
                c.drawOval(r, fl);
                p.reset();
                p.moveTo(5.5f, 14.5f);
                p.lineTo(3f, 20.5f);
                p.lineTo(10f, 17f);
                p.close();
                c.drawPath(p, fl);
                break;
            case COMPASS:
                c.drawCircle(12, 12, 9.5f, st);
                p.reset();
                p.moveTo(16.8f, 7.2f);
                p.lineTo(13.4f, 13.4f);
                p.lineTo(7.2f, 16.8f);
                p.lineTo(10.6f, 10.6f);
                p.close();
                c.drawPath(p, fl);
                break;
            case MUSIC:
                c.drawCircle(7.6f, 18.2f, 3.4f, fl);
                r.set(9.8f, 3.5f, 12.2f, 18.2f);
                c.drawRect(r, fl);
                p.reset();
                p.moveTo(12.2f, 3.5f);
                p.lineTo(19.5f, 5.6f);
                p.lineTo(19.5f, 9.6f);
                p.lineTo(12.2f, 7.5f);
                p.close();
                c.drawPath(p, fl);
                break;
            case PLAY:
                p.reset();
                p.moveTo(7, 4.5f);
                p.lineTo(19.5f, 12);
                p.lineTo(7, 19.5f);
                p.close();
                c.drawPath(p, fl);
                break;
            case PAUSE:
                r.set(6, 4.5f, 10.4f, 19.5f);
                c.drawRoundRect(r, 1.2f, 1.2f, fl);
                r.set(13.6f, 4.5f, 18, 19.5f);
                c.drawRoundRect(r, 1.2f, 1.2f, fl);
                break;
            case NEXT:
                p.reset();
                p.moveTo(3, 5.5f);
                p.lineTo(12, 12);
                p.lineTo(3, 18.5f);
                p.close();
                p.moveTo(12, 5.5f);
                p.lineTo(21, 12);
                p.lineTo(12, 18.5f);
                p.close();
                c.drawPath(p, fl);
                break;
            case PREV:
                p.reset();
                p.moveTo(21, 5.5f);
                p.lineTo(12, 12);
                p.lineTo(21, 18.5f);
                p.close();
                p.moveTo(12, 5.5f);
                p.lineTo(3, 12);
                p.lineTo(12, 18.5f);
                p.close();
                c.drawPath(p, fl);
                break;
            case MIRROR:
                r.set(3.5f, 3.5f, 17f, 14.5f);
                c.drawRoundRect(r, 2.2f, 2.2f, st);
                r.set(8f, 9f, 20.5f, 20f);
                c.drawRoundRect(r, 2.2f, 2.2f, st);
                break;
            case DEVICE:
                r.set(7.5f, 2.5f, 16.5f, 21.5f);
                c.drawRoundRect(r, 2.4f, 2.4f, st);
                line(c, 10.5f, 5.2f, 13.5f, 5.2f);
                break;
            case GRID:
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) {
                        r.set(3.5f + i * 6.4f, 3.5f + j * 6.4f, 7.5f + i * 6.4f, 7.5f + j * 6.4f);
                        c.drawRoundRect(r, 1.2f, 1.2f, fl);
                    }
                }
                break;
            default:
                break;
        }
        c.restore();
    }

    // ---------------- مسار الهاتف (SVG مبسّط) ----------------
    private static Path phoneCache;

    private static Path phonePath() {
        if (phoneCache == null) {
            phoneCache = svg("M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 "
                    + "1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 "
                    + "0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z");
        }
        return phoneCache;
    }

    /** يدعم الأوامر M m L l H h V v C c Z z */
    private static Path svg(String d) {
        Path path = new Path();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("[MmLlHhVvCcZz]|-?(?:\\d+\\.?\\d*|\\.\\d+)").matcher(d);
        java.util.ArrayList<String> tok = new java.util.ArrayList<String>();
        while (m.find()) tok.add(m.group());
        int i = 0;
        char cmd = 'M';
        float x = 0, y = 0;
        while (i < tok.size()) {
            String t = tok.get(i);
            if (Character.isLetter(t.charAt(0))) {
                cmd = t.charAt(0);
                i++;
                if (cmd == 'Z' || cmd == 'z') {
                    path.close();
                    continue;
                }
            }
            boolean rel = Character.isLowerCase(cmd);
            char u = Character.toUpperCase(cmd);
            try {
                if (u == 'M') {
                    float a = Float.parseFloat(tok.get(i++)), b = Float.parseFloat(tok.get(i++));
                    x = rel ? x + a : a;
                    y = rel ? y + b : b;
                    path.moveTo(x, y);
                    cmd = rel ? 'l' : 'L';
                } else if (u == 'L') {
                    float a = Float.parseFloat(tok.get(i++)), b = Float.parseFloat(tok.get(i++));
                    x = rel ? x + a : a;
                    y = rel ? y + b : b;
                    path.lineTo(x, y);
                } else if (u == 'H') {
                    float a = Float.parseFloat(tok.get(i++));
                    x = rel ? x + a : a;
                    path.lineTo(x, y);
                } else if (u == 'V') {
                    float b = Float.parseFloat(tok.get(i++));
                    y = rel ? y + b : b;
                    path.lineTo(x, y);
                } else if (u == 'C') {
                    float[] v = new float[6];
                    for (int k = 0; k < 6; k++) v[k] = Float.parseFloat(tok.get(i++));
                    if (rel) {
                        path.cubicTo(x + v[0], y + v[1], x + v[2], y + v[3], x + v[4], y + v[5]);
                        x += v[4];
                        y += v[5];
                    } else {
                        path.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]);
                        x = v[4];
                        y = v[5];
                    }
                } else {
                    i++;
                }
            } catch (Exception e) {
                break;
            }
        }
        return path;
    }
}
