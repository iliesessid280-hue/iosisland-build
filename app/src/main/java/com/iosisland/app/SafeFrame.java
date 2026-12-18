package com.iosisland.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/** حاوية تلتقط أي خطأ أثناء القياس أو الرسم، فتعرضه على الشاشة بدل أن ينهار التطبيق. */
public class SafeFrame extends FrameLayout {

    private boolean failed;

    public SafeFrame(Context c) {
        super(c);
    }

    private void fail(final Throwable t) {
        if (failed) return;
        failed = true;
        try { Util.saveError(getContext(), "Layout", t); } catch (Throwable x) { }
        post(new Runnable() {
            public void run() {
                try {
                    removeAllViews();
                    setBackgroundColor(0xFF000000);
                    TextView tv = new TextView(getContext());
                    tv.setTextIsSelectable(true);
                    tv.setTextColor(Color.WHITE);
                    tv.setTextSize(11);
                    tv.setPadding(40, 120, 40, 40);
                    tv.setText("خطأ في رسم الواجهة (أرسل لي هذا النص):\n\n" + Log.getStackTraceString(t));
                    addView(tv, new FrameLayout.LayoutParams(-1, -1, Gravity.TOP));
                } catch (Throwable x) { }
            }
        });
    }

    @Override
    protected void onMeasure(int w, int h) {
        try {
            super.onMeasure(w, h);
        } catch (Throwable t) {
            setMeasuredDimension(View.MeasureSpec.getSize(w), View.MeasureSpec.getSize(h));
            fail(t);
        }
    }

    @Override
    protected void onLayout(boolean c, int l, int t, int r, int b) {
        try {
            super.onLayout(c, l, t, r, b);
        } catch (Throwable e) {
            fail(e);
        }
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        try {
            super.dispatchDraw(c);
        } catch (Throwable e) {
            fail(e);
        }
    }
}
