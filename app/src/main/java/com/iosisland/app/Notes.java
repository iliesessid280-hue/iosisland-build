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

/** مخزن الإشعارات الذي تعرضه الجزيرة ومركز الإشعارات وشاشة القفل. */
public class Notes {

    public static final ArrayList<Note> list = new ArrayList<Note>();
    private static NoteCallbacks listener;

    public static void setListener(NoteCallbacks l) { listener = l; }

    public static synchronized void post(Note n, boolean silent) {
        LockScreen.diag("Notes.post silent=" + silent);   // قياس فقط
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).key.equals(n.key)) {
                n.expanded = list.get(i).expanded;
                list.remove(i);
                break;
            }
        }
        list.add(0, n);
        while (list.size() > 40) list.remove(list.size() - 1);
        if (listener != null) listener.onPosted(n, silent);
    }

    public static synchronized void remove(String key) {
        LockScreen.diag("Notes.remove");   // قياس فقط
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).key.equals(key)) {
                Note n = list.remove(i);
                if (listener != null) listener.onRemoved(n);
                return;
            }
        }
    }

    public static synchronized void clear() {
        ArrayList<Note> copy = new ArrayList<Note>(list);
        list.clear();
        for (Note n : copy) {
            if (listener != null) listener.onRemoved(n);
        }
    }

    public static synchronized ArrayList<Note> snapshot() {
        return new ArrayList<Note>(list);
    }
}
