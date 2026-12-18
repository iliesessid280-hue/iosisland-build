package com.iosisland.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;

/** بطاقة إشعار زجاجية مشتركة (تُستعمل في شاشة القفل بنفس شكل مركز الإشعارات). */
public class NoteCard {

    public static GradientDrawable glass(Context ctx, float radiusDp, int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(Util.dp(ctx, radiusDp));
        g.setStroke(Math.max(1, Util.dp(ctx, 1)), 0x33FFFFFF);
        return g;
    }

    public static String timeText(long when) {
        long d = System.currentTimeMillis() - when;
        if (d < 60 * 1000) return "الآن";
        if (d < 60 * 60 * 1000) return "منذ " + (d / 60000) + " د";
        return new SimpleDateFormat("HH:mm").format(new Date(when));
    }

    public static View build(Context ctx, Note n) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(glass(ctx, 22, 0x55303038));
        c.setPadding(Util.dp(ctx, 14), Util.dp(ctx, 12), Util.dp(ctx, 14), Util.dp(ctx, 12));

        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ic = new ImageView(ctx);
        if (n.icon != null) ic.setImageDrawable(new IosIcon(n.icon));
        else ic.setBackground(Util.round(0x66FFFFFF, Util.dp(ctx, 6)));
        topRow.addView(ic, new LinearLayout.LayoutParams(Util.dp(ctx, 22), Util.dp(ctx, 22)));
        TextView app = new TextView(ctx);
        app.setText(n.app);
        app.setTextSize(12);
        app.setTextColor(0xCCFFFFFF);
        app.setSingleLine(true);
        app.setEllipsize(TextUtils.TruncateAt.END);
        app.setPadding(Util.dp(ctx, 8), 0, Util.dp(ctx, 8), 0);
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
        t.setPadding(0, Util.dp(ctx, 8), 0, 0);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(t);

        if (n.text != null && n.text.length() > 0) {
            TextView body = new TextView(ctx);
            body.setText(n.text);
            body.setTextSize(14);
            body.setTextColor(0xFFF2F2F7);
            body.setPadding(0, Util.dp(ctx, 3), 0, 0);
            body.setMaxLines(2);
            body.setEllipsize(TextUtils.TruncateAt.END);
            c.addView(body);
        }
        return c;
    }
}
