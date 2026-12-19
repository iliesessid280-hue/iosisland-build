package com.iosisland.app;

import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** ردّ فعل اللمس على الطريقة iOS: ينكمش العنصر بسرعة عند الضغط ويعود بنابض مرتدّ خفيف. لا يستهلك الحدث فيبقى النقر يعمل. */
public final class Touch {
    private Touch() { }

    public static void press(View v) { press(v, 0.93f); }

    public static void press(View v, final float to) {
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View x, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x.animate().cancel();
                        x.animate().scaleX(to).scaleY(to).setDuration(110)
                                .setInterpolator(new DecelerateInterpolator()).start();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        release(x);
                        break;
                }
                return false;
            }
        });
    }

    public static void release(View x) {
        x.animate().cancel();
        x.animate().scaleX(1f).scaleY(1f).setDuration(420)
                .setInterpolator(new Spring(0.82f, 13f)).start();
    }
}
