package com.iosisland.app;

import android.app.Notification;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashSet;

/**
 * يقرأ الإشعارات الحقيقية (العنوان، النص الكامل، الأيقونة، وإجراء الفتح)،
 * ويخفي الأصلي من النظام عند تفعيل الخيار حتى لا يتكرر مع الجزيرة.
 */
public class NoteListener extends NotificationListenerService {

    public static NoteListener instance;
    public static boolean connected;

    /** مفاتيح ألغيناها نحن، حتى لا نحذفها من مخزننا عند وصول onNotificationRemoved */
    private static final HashSet<String> hidden = new HashSet<String>();

    @Override
    public void onListenerConnected() {
        instance = this;
        connected = true;
        try {
            StatusBarNotification[] act = getActiveNotifications();
            if (act != null) {
                for (int i = act.length - 1; i >= 0; i--) {
                    Note n = build(act[i]);
                    if (n != null) Notes.post(n, true);
                }
            }
        } catch (Throwable t) {
            Util.saveError(this, "NoteListener.connect", t);
        }
    }

    @Override
    public void onListenerDisconnected() {
        connected = false;
        instance = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        connected = false;
        instance = null;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            // إشعارات تطبيقنا نفسه (مثل «الجزيرة تعمل») ليست إشعارات للمستخدم
            if (getPackageName().equals(sbn.getPackageName())) return;
            Note n = build(sbn);
            if (n == null) return;
            boolean silent = android.os.SystemClock.elapsedRealtime() < Util.ignoreUntil;
            Notes.post(n, silent);
            if (shouldHide(sbn)) {
                hidden.add(sbn.getKey());
                cancelNotification(sbn.getKey());
            }
        } catch (Throwable t) {
            Util.saveError(this, "NoteListener.posted", t);
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        try {
            String k = sbn.getKey();
            if (hidden.remove(k)) return; // ألغيناه نحن: يبقى في قائمتنا
            Notes.remove(k);
        } catch (Throwable t) { }
    }

    /** حذف الإشعار نهائياً (من الجزيرة أو من النظام إن كان ما زال ظاهراً) */
    public static void dismiss(String key) {
        Notes.remove(key);
        NoteListener l = instance;
        if (l != null) {
            try { l.cancelNotification(key); } catch (Throwable t) { }
        }
    }

    private boolean shouldHide(StatusBarNotification sbn) {
        if (IslandService.instance == null) return false; // الجزيرة متوقفة: لا نخفي شيئاً
        if (!Util.prefs(this).getBoolean("hideorig", true)) return false;
        return sbn.isClearable() && !isSkipped(sbn);
    }

    private boolean isSkipped(StatusBarNotification sbn) {
        if (sbn.getPackageName().equals(getPackageName())) return true;
        Notification n = sbn.getNotification();
        if (n == null) return true;
        int f = n.flags;
        if ((f & Notification.FLAG_ONGOING_EVENT) != 0) return true;
        if ((f & Notification.FLAG_FOREGROUND_SERVICE) != 0) return true;
        if ((f & Notification.FLAG_GROUP_SUMMARY) != 0) return true;
        String cat = n.category;
        if (cat != null) {
            if (cat.equals(Notification.CATEGORY_CALL)) return true;
            if (cat.equals(Notification.CATEGORY_ALARM)) return true;
            if (cat.equals(Notification.CATEGORY_TRANSPORT)) return true;
            if (cat.equals(Notification.CATEGORY_PROGRESS)) return true;
            if (cat.equals(Notification.CATEGORY_SERVICE)) return true;
        }
        return false;
    }

    private Note build(StatusBarNotification sbn) {
        if (isSkipped(sbn)) return null;
        Notification n = sbn.getNotification();
        Bundle ex = n.extras;
        String title = "";
        String text = "";
        String big = "";
        if (ex != null) {
            CharSequence t = ex.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence b = ex.getCharSequence(Notification.EXTRA_TEXT);
            CharSequence bg = ex.getCharSequence(Notification.EXTRA_BIG_TEXT);
            CharSequence[] lines = ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if (t != null) title = t.toString();
            if (b != null) text = b.toString();
            if (bg != null) big = bg.toString();
            if (big.length() == 0 && lines != null && lines.length > 0) {
                StringBuilder sb = new StringBuilder();
                for (CharSequence l : lines) {
                    if (l != null) sb.append(l).append('\n');
                }
                big = sb.toString().trim();
            }
        }
        String app = appName(sbn.getPackageName());
        if (title.length() == 0) title = app;
        if (title.length() == 0 && text.length() == 0) return null;

        Note r = new Note();
        r.key = sbn.getKey();
        r.pkg = sbn.getPackageName();
        r.app = app;
        r.title = title;
        r.text = text;
        r.big = big;
        r.when = sbn.getPostTime();
        r.intent = n.contentIntent;
        r.icon = appIcon(sbn.getPackageName());
        return r;
    }

    private String appName(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private Drawable appIcon(String pkg) {
        try {
            return getPackageManager().getApplicationIcon(pkg);
        } catch (Exception e) {
            return null;
        }
    }
}
