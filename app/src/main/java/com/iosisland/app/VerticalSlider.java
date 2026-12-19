package com.iosisland.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

public class VerticalSlider extends View {

    public interface Listener {
        void onChange(float value);
    }

    private float value;
    private final Icons icon;
    private final int iconType;
    private Listener listener;
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path clip = new Path();

    public VerticalSlider(Context c, int iconType) {
        super(c);
        this.iconType = iconType;
        this.icon = new Icons(c, iconType, 0xFF8E8E93);
        bg.setColor(0x40FFFFFF);
        fill.setColor(0xF2FFFFFF);
        setBackground(new Glass(Util.dp(c, 26), 0x40FFFFFF, 1f));
    }

    public void setListener(Listener l) { listener = l; }

    public void setValue(float v) {
        value = Math.max(0f, Math.min(1f, v));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float r = Math.min(Util.dp(getContext(), 26), Math.min(w, h) / 2f);
        rf.set(0, 0, w, h);
        c.save();
        clip.reset();
        clip.addRoundRect(rf, r, r, Path.Direction.CW);
        c.clipPath(clip);
        c.drawRect(0, h * (1f - value), w, h, fill);
        c.restore();
        int sz = Util.dp(getContext(), 30);
        icon.setColor(value > 0.12f ? 0xFF48484A : 0xFF9A9AA0);
        icon.layout(0, 0, sz, sz);
        c.save();
        c.translate((w - sz) / 2f, (h - sz) / 2f);
        icon.draw(c);
        c.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            setValue(1f - e.getY() / getHeight());
            if (listener != null) listener.onChange(value);
        }
        return true;
    }
}
