package com.iosisland.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.BatteryManager;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class HomeActivity extends Activity {

    private static class AppItem {
        String label;
        String pkg;
        Intent intent;
        Drawable icon;
        int category;
    }

    private static final int HOME_PAGE = 1;

    private FrameLayout root;
    private HorizontalScrollView pager;
    private LinearLayout dotsRow;
    private View libDim;
    private boolean dotsActive;
    private final Runnable hideDots = new Runnable() {
        public void run() {
            dotsActive = false;
            if (dotsRow == null || searchPill == null) return;
            float vis = dockView != null ? dockView.getAlpha() : 1f;
            dotsRow.animate().alpha(0f).setDuration(220).start();
            if (searchPill.getVisibility() != View.GONE) {
                searchPill.setVisibility(View.VISIBLE);
                searchPill.animate().alpha(vis).setDuration(220).start();
            }
        }
    };
    private int pageW;
    private int pageCount;
    private int lastCount = -1;
    private final List<AppItem> allApps = new ArrayList<AppItem>();
    private final Handler h = new Handler();

    private final ArrayList<TextView> battTexts = new ArrayList<TextView>();
    private final ArrayList<Ring> rings = new ArrayList<Ring>();
    private final ArrayList<TextView> calWeeks = new ArrayList<TextView>();
    private final ArrayList<TextView> calDays = new ArrayList<TextView>();
    private TextView noteSummary;

    private FrameLayout folderLayer;
    private FrameLayout searchLayer;
    private View dockView;
    private View searchPill;
    private boolean safeMode;
    private boolean leaving;

    private int dp(float v) { return Util.dp(this, v); }

    // ------------------------------------------------------------ دورة الحياة

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Util.goFullscreen(this);
        root = new SafeFrame(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        setContentView(root);

        // حماية من حلقة الانهيار: إن بقي العلم مرفوعاً فالتشغيل السابق مات قبل onPause
        boolean prevCrashed = Util.prefs(this).getBoolean("homeRunning", false);
        boolean force = getIntent() != null && getIntent().getBooleanExtra("fullui", false);
        safeMode = prevCrashed && !force;
        Util.prefs(this).edit().putBoolean("homeRunning", true).commit();
        Util.mark(this, "Home.onCreate" + (safeMode ? " (safe)" : ""));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (safeMode) {
            buildSafe(null);
            return;
        }
        try {
            Util.mark(this, "Home.loadApps");
            List<AppItem> apps = loadApps();
            if (apps.size() != lastCount || pager == null) {
                lastCount = apps.size();
                allApps.clear();
                allApps.addAll(apps);
                build(apps);
            }
            playEnter();
            Util.mark(this, "Home.widgets");
            updateWidgets();
            Util.mark(this, "Home.ready");
        } catch (Throwable t) {
            Util.saveError(this, "Home", t);
            buildSafe(t);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // خروج طبيعي: نرفع علامة "التشغيل جارٍ"
        Util.prefs(this).edit().putBoolean("homeRunning", false).commit();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        closeFolder();
        goTo(HOME_PAGE, true);
    }

    @Override
    public void onBackPressed() {
        if (customizeMenu != null) { hideCustomizeMenu(); return; }
        if (searchLayer != null) {
            closeSearch();
            return;
        }
        if (folderLayer != null) {
            closeFolder();
            return;
        }
        goTo(HOME_PAGE, true);
    }

    /** عند الرجوع للرئيسية: الأيقونات تتقلّص من حجم أكبر إلى مكانها (حركة الإغلاق في iOS) */
    private void playEnter() {
        View[] fx = {pager, dockView, searchPill};
        if (dotsRow != null) dotsRow.setAlpha(0f);
        boolean fromApp = leaving;
        leaving = false;
        for (View v : fx) {
            if (v == null) continue;
            v.animate().cancel();
            if (fromApp) {
                v.setScaleX(1.14f);
                v.setScaleY(1.14f);
                v.setAlpha(0f);
                v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(340)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
            } else {
                v.setScaleX(1f);
                v.setScaleY(1f);
                v.setAlpha(1f);
            }
        }
    }

    private void goTo(int page, boolean smooth) {
        if (pager == null) return;
        if (smooth) pager.smoothScrollTo(page * pageW, 0);
        else pager.scrollTo(page * pageW, 0);
    }

    // ------------------------------------------------------------ التطبيقات

    private List<AppItem> loadApps() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN, null);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> ris = pm.queryIntentActivities(main, 0);
        List<AppItem> list = new ArrayList<AppItem>();
        HashSet<String> seen = new HashSet<String>();
        for (ResolveInfo ri : ris) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
            AppItem a = new AppItem();
            a.pkg = pkg;
            a.label = ri.loadLabel(pm).toString();
            a.icon = ri.loadIcon(pm);
            a.category = ri.activityInfo.applicationInfo.category;
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_LAUNCHER);
            i.setClassName(pkg, ri.activityInfo.name);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            a.intent = i;
            list.add(a);
        }
        Collections.sort(list, new Comparator<AppItem>() {
            public int compare(AppItem x, AppItem y) {
                return x.label.compareToIgnoreCase(y.label);
            }
        });
        // أيقونة التطبيق نفسه أولاً، تفتح الإعدادات
        try {
            AppItem me = new AppItem();
            me.pkg = getPackageName();
            me.label = "iOS Island";
            me.icon = pm.getApplicationIcon(getPackageName());
            Intent mi = new Intent(this, MainActivity.class);
            mi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            me.intent = mi;
            list.add(0, me);
        } catch (Throwable t) { }
        return list;
    }

    private AppItem resolveDock(Intent q, HashSet<String> used) {
        try {
            PackageManager pm = getPackageManager();
            List<String> pkgs = new ArrayList<String>();
            ResolveInfo def = pm.resolveActivity(q, PackageManager.MATCH_DEFAULT_ONLY);
            if (def != null && def.activityInfo != null) pkgs.add(def.activityInfo.packageName);
            List<ResolveInfo> all = pm.queryIntentActivities(q, PackageManager.MATCH_DEFAULT_ONLY);
            for (ResolveInfo r : all) pkgs.add(r.activityInfo.packageName);
            for (String pkg : pkgs) {
                if ("android".equals(pkg) || pkg.equals(getPackageName()) || used.contains(pkg)) continue;
                Intent li = pm.getLaunchIntentForPackage(pkg);
                if (li == null) continue;
                AppItem a = new AppItem();
                a.pkg = pkg;
                a.label = pkg;
                a.icon = pm.getApplicationIcon(pkg);
                a.intent = li;
                used.add(pkg);
                return a;
            }
        } catch (Exception e) { }
        return null;
    }

    private void bump(AppItem a) {
        try {
            String k = "cnt:" + a.pkg;
            Util.prefs(this).edit().putInt(k, Util.prefs(this).getInt(k, 0) + 1).apply();
        } catch (Throwable t) { }
    }

    // ------------------------------------------------------------ البناء

    private void build(List<AppItem> apps) {
        root.removeAllViews();
        folderLayer = null;
        battTexts.clear();
        rings.clear();
        calWeeks.clear();
        calDays.clear();
        pageW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        final int top = Util.statusBarHeight(this) + dp(26);

        libDim = new View(this);
        libDim.setBackgroundColor(0xB0000000);
        libDim.setAlpha(0f);
        root.addView(libDim, new FrameLayout.LayoutParams(-1, -1));

        pager = new HorizontalScrollView(this);
        pager.setHorizontalScrollBarEnabled(false);
        pager.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout pagesRow = new LinearLayout(this);
        pagesRow.setOrientation(LinearLayout.HORIZONTAL);
        pager.addView(pagesRow, new FrameLayout.LayoutParams(-2, -1));
        root.addView(pager, new FrameLayout.LayoutParams(-1, -1));

        Util.mark(this, "Home.build.today");
        // 0) اليوم
        pagesRow.addView(buildToday(top), new LinearLayout.LayoutParams(pageW, -1));

        Util.mark(this, "Home.build.pages");
        // 1..n) صفحات التطبيقات
        int rowH = dp(94);
        int availH = screenH - top - dp(215);
        int rowsFull = Math.max(3, availH / rowH);
        int rowsFirst = Math.max(2, (availH - dp(178)) / rowH);
        int idx = 0;
        int pageNo = 0;
        while (idx < apps.size() || pageNo == 0) {
            int cap = (pageNo == 0 ? rowsFirst : rowsFull) * 4;
            int end = Math.min(apps.size(), idx + cap);
            pagesRow.addView(buildPage(apps.subList(idx, end), pageNo == 0, top),
                    new LinearLayout.LayoutParams(pageW, -1));
            idx += cap;
            pageNo++;
        }

        Util.mark(this, "Home.build.library");
        // آخر صفحة) مكتبة التطبيقات
        pagesRow.addView(buildLibrary(apps, top), new LinearLayout.LayoutParams(pageW, -1));
        pageCount = pageNo + 2;

        // تمرير صفحة بصفحة
        pager.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int downPage;
            final Runnable lp = new Runnable() { public void run() { showCustomizeMenu(); } };
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getX() - downX) > dp(10) || Math.abs(e.getY() - downY) > dp(10)) v.removeCallbacks(lp);
                        break;
                    case MotionEvent.ACTION_DOWN:
                        downY = e.getY();
                        v.removeCallbacks(lp);
                        v.postDelayed(lp, 550);
                        downX = e.getX();
                        downPage = Math.round(pager.getScrollX() / (float) pageW);
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.removeCallbacks(lp);
                        float dx = downX - e.getX();
                        int target = downPage;
                        if (dx > pageW * 0.14f) target++;
                        else if (dx < -pageW * 0.14f) target--;
                        target = Math.max(0, Math.min(pageCount - 1, target));
                        pager.smoothScrollTo(target * pageW, 0);
                        return true;
                }
                return false;
            }
        });
        pager.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver.OnScrollChangedListener() {
            public void onScrollChanged() {
                if (Util.prefs(HomeActivity.this).getBoolean("dots", true)) {
                    dotsActive = true;
                    h.removeCallbacks(hideDots);
                    h.postDelayed(hideDots, 1000);
                }
                updateDots();
            }
        });

        Util.mark(this, "Home.build.bottom");
        buildBottom();
        pager.post(new Runnable() {
            public void run() {
                goTo(HOME_PAGE, false);
                updateDots();
            }
        });
    }

    private void buildBottom() {
        // نقاط الصفحات
        dotsRow = new LinearLayout(this);
        dotsRow.setGravity(Gravity.CENTER);
        for (int i = 0; i < pageCount - 1; i++) {
            View d = new View(this);
            d.setBackground(Util.oval(Color.WHITE));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(5), dp(5));
            lp.setMargins(dp(4), 0, dp(4), 0);
            dotsRow.addView(d, lp);
        }
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-1, dp(34), Gravity.BOTTOM);
        dl.bottomMargin = dp(112);
        root.addView(dotsRow, dl);
        dotsRow.setAlpha(0f);

        // زر البحث
        LinearLayout search = new LinearLayout(this);
        search.setGravity(Gravity.CENTER);
        search.setBackground(null);
        search.addView(new Icons(this, Icons.SEARCH, Color.WHITE), new LinearLayout.LayoutParams(dp(11), dp(11)));
        TextView sl = new TextView(this);
        sl.setText("بحث");
        sl.setTextSize(12);
        sl.setTextColor(Color.WHITE);
        sl.setPadding(dp(6), 0, 0, 0);
        search.addView(sl);
        search.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSearch(); }
        });
        searchPill = search;
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(dp(110), dp(34), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sp.bottomMargin = dp(112);
        root.addView(search, sp);

        buildDock();
    }

    private void updateDots() {
        if (dotsRow == null || pageW == 0) return;
        float pos = pager.getScrollX() / (float) pageW;
        // مثل iOS: الشريط السفلي والبحث يختفيان في مكتبة التطبيقات
        float lib = Math.max(0f, Math.min(1f, pos - (pageCount - 2)));
        float vis = 1f - lib;
        if (dockView != null) {
            dockView.setAlpha(vis);
            dockView.setVisibility(vis < 0.02f ? View.INVISIBLE : View.VISIBLE);
        }
        boolean useDots = Util.prefs(this).getBoolean("dots", true);
        boolean showDots = dotsActive && useDots;
        if (libDim != null) libDim.setAlpha(lib);
        if (searchPill != null) {
            searchPill.animate().cancel();
            float sv = showDots ? 0f : vis;
            searchPill.setAlpha(sv);
            searchPill.setVisibility(sv < 0.02f ? View.INVISIBLE : View.VISIBLE);
        }
        dotsRow.animate().cancel();
        dotsRow.setAlpha(showDots ? vis : 0f);
        for (int i = 0; i < dotsRow.getChildCount(); i++) {
            float near = Math.max(0f, 1f - Math.abs(pos - i));
            dotsRow.getChildAt(i).setAlpha(0.35f + 0.65f * near);
            float sc = 1f + 0.3f * near;
            dotsRow.getChildAt(i).setScaleX(sc);
            dotsRow.getChildAt(i).setScaleY(sc);
        }
    }

    // ------------------------------------------------------------ صفحة "اليوم"

    private LinearLayout buildToday(int top) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), top, dp(16), 0);

        TextView t = new TextView(this);
        t.setText("اليوم");
        t.setTextColor(Color.WHITE);
        t.setTextSize(26);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setShadowLayer(6, 0, 1, 0x66000000);
        page.addView(t);

        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(14), 0, 0);
        row.addView(widgetBox(calendarCard(), "التقويم"), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1f);
        bp.setMargins(dp(12), 0, 0, 0);
        row.addView(widgetBox(batteryCard(), "البطارية"), bp);
        page.addView(row, new LinearLayout.LayoutParams(-1, -2));

        // بطاقة الإشعارات
        LinearLayout nc = new LinearLayout(this);
        nc.setOrientation(LinearLayout.VERTICAL);
        nc.setBackground(Util.round(0xE61C1C1E, dp(26)));
        nc.setPadding(dp(16), dp(14), dp(16), dp(14));
        TextView nt = new TextView(this);
        nt.setText("الإشعارات");
        nt.setTextColor(0xFFFF453A);
        nt.setTextSize(12);
        nt.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        nc.addView(nt);
        noteSummary = new TextView(this);
        noteSummary.setTextColor(0xFFE5E5EA);
        noteSummary.setTextSize(14);
        noteSummary.setLineSpacing(0, 1.15f);
        noteSummary.setPadding(0, dp(6), 0, 0);
        nc.addView(noteSummary);
        nc.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (IslandService.instance != null) IslandService.instance.openNoticeCenter();
                else Toast.makeText(HomeActivity.this, "فعّل خدمة الجزيرة أولاً", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2);
        np.setMargins(0, dp(14), 0, 0);
        page.addView(nc, np);
        return page;
    }

    private View widgetBox(View card, String caption) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(card, new LinearLayout.LayoutParams(-1, dp(146)));
        TextView c = new TextView(this);
        c.setText(caption);
        c.setTextColor(Color.WHITE);
        c.setTextSize(11);
        c.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        c.setShadowLayer(4, 0, 1, 0x99000000);
        c.setPadding(0, dp(6), 0, 0);
        box.addView(c);
        return box;
    }

    private View batteryCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(6), dp(4), dp(6), 0);

        FrameLayout rf = new FrameLayout(this);
        Ring ring = new Ring(this);
        rings.add(ring);
        rf.addView(ring, new FrameLayout.LayoutParams(dp(58), dp(58)));
        rf.addView(new Icons(this, Icons.DEVICE, Color.WHITE),
                new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        c.addView(rf, new LinearLayout.LayoutParams(dp(58), dp(58)));

        View sp = new View(this);
        c.addView(sp, new LinearLayout.LayoutParams(1, 0, 1f));

        TextView batteryText = new TextView(this);
        battTexts.add(batteryText);
        batteryText.setTextColor(Color.WHITE);
        batteryText.setTextSize(36);
        batteryText.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        batteryText.setShadowLayer(6, 0, 1, 0x66000000);
        batteryText.setIncludeFontPadding(false);
        c.addView(batteryText, new LinearLayout.LayoutParams(-2, -2));
        return c;
    }

    private View calendarCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Util.round(0xFF1C1C1E, dp(26)));
        c.setPadding(dp(16), dp(14), dp(12), dp(14));

        TextView calWeek = new TextView(this);
        calWeeks.add(calWeek);
        calWeek.setTextColor(0xFFFF453A);
        calWeek.setTextSize(12);
        calWeek.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        c.addView(calWeek);

        TextView calDay = new TextView(this);
        calDays.add(calDay);
        calDay.setTextColor(Color.WHITE);
        calDay.setTextSize(40);
        calDay.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        calDay.setIncludeFontPadding(false);
        c.addView(calDay);

        View sp = new View(this);
        c.addView(sp, new LinearLayout.LayoutParams(1, 0, 1f));

        TextView ev = new TextView(this);
        ev.setText("لا توجد أحداث");
        ev.setTextColor(0xFF8E8E93);
        ev.setTextSize(14);
        c.addView(ev);
        return c;
    }

    private void updateWidgets() {
        try {
            Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                float f = level < 0 ? 0f : level / (float) scale;
                for (TextView t : battTexts) t.setText(Math.round(f * 100) + " %");
                for (Ring r : rings) r.set(f);
            }
        } catch (Throwable t) { }
        Date d = new Date();
        for (TextView t : calWeeks) t.setText(new SimpleDateFormat("EEEE").format(d).toUpperCase());
        for (TextView t : calDays) t.setText(new SimpleDateFormat("d").format(d));
        if (noteSummary != null) {
            ArrayList<Note> n = Notes.snapshot();
            if (n.isEmpty()) {
                noteSummary.setText("لا توجد إشعارات جديدة");
                noteSummary.setTextColor(0xFF8E8E93);
            } else {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(3, n.size()); i++) {
                    if (i > 0) sb.append('\n');
                    sb.append(n.get(i).app).append(": ").append(n.get(i).title);
                }
                noteSummary.setText(sb.toString());
                noteSummary.setTextColor(0xFFE5E5EA);
            }
        }
    }

    /** حلقة البطارية الخضراء */
    private static class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float v = 0.5f;

        Ring(android.content.Context c) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        void set(float f) {
            v = f;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = Util.dp(getContext(), 6);
            p.setStrokeWidth(w);
            r.set(w / 2, w / 2, getWidth() - w / 2, getHeight() - w / 2);
            p.setColor(0x3330D158);
            c.drawArc(r, 0, 360, false, p);
            p.setColor(0xFF30D158);
            c.drawArc(r, -90, 360 * v, false, p);
        }
    }

    // ------------------------------------------------------------ صفحة التطبيقات

    private LinearLayout buildPage(List<AppItem> items, boolean first, int top) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(0, top, 0, 0);

        if (first) {
            LinearLayout wr = new LinearLayout(this);
            wr.setOrientation(LinearLayout.HORIZONTAL);
            wr.setPadding(dp(16), 0, dp(16), dp(8));
            wr.addView(widgetBox(batteryCard(), "البطارية"), new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
            cp.setMargins(dp(12), 0, 0, 0);
            wr.addView(widgetBox(calendarCard(), "التقويم"), cp);
            page.addView(wr, new LinearLayout.LayoutParams(-1, -2));
        }

        int i = 0;
        while (i < items.size()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 4; c++) {
                if (i < items.size()) {
                    row.addView(cell(items.get(i)));
                    i++;
                } else {
                    row.addView(new View(this), new LinearLayout.LayoutParams(pageW / 4, dp(94)));
                }
            }
            page.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        return page;
    }

    private View cell(final AppItem a) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(0, dp(8), 0, 0);
        c.setLayoutParams(new LinearLayout.LayoutParams(pageW / 4, dp(94)));

        ImageView ic = icon(a.icon, dp(60));
        c.addView(ic, new LinearLayout.LayoutParams(dp(60), dp(60)));

        TextView t = new TextView(this);
        t.setText(a.label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(11);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setShadowLayer(4, 0, 1, 0x99000000);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(pageW / 4 - dp(8), -2);
        tp.setMargins(0, dp(5), 0, 0);
        c.addView(t, tp);

        pressable(c, ic, a);
        return c;
    }

    private ImageView icon(Drawable d, int size) {
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(new IosIcon(d));
        iv.setScaleType(ImageView.ScaleType.FIT_XY);
        return iv;
    }

    private void pressable(final View v, final View iconRef, final AppItem a) {
        v.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { launch(iconRef, a); }
        });
        v.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View x) {
                setDim(iconRef, false);
                showAppMenu(iconRef, a);
                return true;
            }
        });
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View x, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        setDim(iconRef, true);
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        setDim(iconRef, false);
                        break;
                }
                return false;
            }
        });
    }

    /** الأيقونة تغمق عند اللمس (كما في iOS) بدل أن تصغر */
    private void setDim(View ic, boolean dim) {
        if (ic instanceof ImageView) {
            Drawable d = ((ImageView) ic).getDrawable();
            if (d instanceof IosIcon) {
                ((IosIcon) d).setDim(dim);
                return;
            }
        }
        ic.setAlpha(dim ? 0.7f : 1f);
    }

    // ------------------------------------------------------------ فتح التطبيق

    /** نستعمل أنيميشن النظام الأصلي (تكبير من الأيقونة) بدل أنيميشن خاص يتعارض معه */
    private void launch(View iconRef, final AppItem a) {
        bump(a);
        leaving = true;
        // الصفحة تكبر وتتلاشى قليلاً أثناء فتح التطبيق (مثل iOS)
        if (pager != null) {
            View[] fx = {pager, dockView, searchPill, dotsRow};
            for (View v : fx) {
                if (v == null) continue;
                v.animate().scaleX(1.12f).scaleY(1.12f).alpha(0f).setDuration(260).start();
            }
        }
        try {
            android.app.ActivityOptions o = android.app.ActivityOptions.makeScaleUpAnimation(
                    iconRef, 0, 0, iconRef.getWidth(), iconRef.getHeight());
            startActivity(a.intent, o.toBundle());
        } catch (Exception e) {
            try {
                startActivity(a.intent);
            } catch (Exception e2) {
                Toast.makeText(this, "تعذّر فتح التطبيق", Toast.LENGTH_SHORT).show();
            }
        }
    }

    // ------------------------------------------------------------ الوضع الآمن

    private void buildSafe(Throwable t) {
        try {
            root.removeAllViews();
            root.setBackgroundColor(0xFF111111);
            ScrollView sv = new ScrollView(this);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(16), Util.statusBarHeight(this) + dp(12), dp(16), dp(40));
            sv.addView(col);

            TextView title = new TextView(this);
            title.setText("الوضع الآمن: تعذّر تشغيل الواجهة الكاملة");
            title.setTextColor(Color.WHITE);
            title.setTextSize(18);
            col.addView(title);

            final String diag = Util.diagnostics(this)
                    + (t != null ? "\n\n" + android.util.Log.getStackTraceString(t) : "");
            TextView err = new TextView(this);
            err.setText(diag.length() > 2500 ? diag.substring(0, 2500) : diag);
            err.setTextColor(0xFFFF9F0A);
            err.setTextSize(11);
            err.setTextIsSelectable(true);
            err.setPadding(0, dp(10), 0, dp(10));
            col.addView(err);

            col.addView(safeButton("نسخ الخطأ", new View.OnClickListener() {
                public void onClick(View v) {
                    android.content.ClipboardManager cm =
                            (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("err", diag));
                    Toast.makeText(HomeActivity.this, "تم النسخ", Toast.LENGTH_SHORT).show();
                }
            }));
            col.addView(safeButton("المحاولة بالواجهة الكاملة", new View.OnClickListener() {
                public void onClick(View v) {
                    Util.prefs(HomeActivity.this).edit().putBoolean("homeRunning", false).commit();
                    Intent i = new Intent(HomeActivity.this, HomeActivity.class);
                    i.putExtra("fullui", true);
                    i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    startActivity(i);
                    finish();
                }
            }));
            col.addView(safeButton("إعدادات iOS Island", new View.OnClickListener() {
                public void onClick(View v) {
                    startActivity(new Intent(HomeActivity.this, MainActivity.class));
                }
            }));

            TextView apps = new TextView(this);
            apps.setText("التطبيقات");
            apps.setTextColor(0xFF8E8E93);
            apps.setPadding(0, dp(18), 0, dp(6));
            col.addView(apps);

            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN, null);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(main, 0);
            for (ResolveInfo ri : ris) {
                final String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName())) continue;
                final Intent li = new Intent(Intent.ACTION_MAIN);
                li.addCategory(Intent.CATEGORY_LAUNCHER);
                li.setClassName(pkg, ri.activityInfo.name);
                li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                TextView row = new TextView(this);
                row.setText(ri.loadLabel(pm).toString());
                row.setTextColor(Color.WHITE);
                row.setTextSize(16);
                row.setPadding(dp(8), dp(10), dp(8), dp(10));
                row.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        try { startActivity(li); } catch (Exception e) { }
                    }
                });
                col.addView(row);
            }
            root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        } catch (Throwable x) {
            Util.saveError(this, "HomeSafe", x);
        }
    }

    private View safeButton(String label, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(15);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Util.round(0xFF0A84FF, dp(14)));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(46));
        lp.setMargins(0, dp(8), 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    // ------------------------------------------------------------ مكتبة التطبيقات

    private static final String[] CATS = {"اجتماعي", "ترفيه", "إبداع", "إنتاجية", "معلومات وقراءة", "ألعاب", "أدوات", "أخرى"};

    private int catIndex(AppItem a) {
        if (a.pkg.equals(getPackageName())) return 6;
        switch (a.category) {
            case ApplicationInfo.CATEGORY_SOCIAL: return 0;
            case ApplicationInfo.CATEGORY_AUDIO:
            case ApplicationInfo.CATEGORY_VIDEO: return 1;
            case ApplicationInfo.CATEGORY_IMAGE: return 2;
            case ApplicationInfo.CATEGORY_PRODUCTIVITY: return 3;
            case ApplicationInfo.CATEGORY_NEWS:
            case ApplicationInfo.CATEGORY_MAPS: return 4;
            case ApplicationInfo.CATEGORY_GAME: return 5;
            default: break;
        }
        String p = a.pkg.toLowerCase();
        if (has(p, "whatsapp", "telegram", "facebook", "instagram", "snapchat", "messenger", "tiktok", "twitter", "discord", "viber", "mms", "message", "dialer", "contacts")) return 0;
        if (has(p, "youtube", "netflix", "music", "spotify", "video", "player", "radio", "podcast")) return 1;
        if (has(p, "camera", "gallery", "photo", "editor", "draw")) return 2;
        if (has(p, "office", "docs", "sheets", "calendar", "mail", "note", "drive", "pdf", "word", "excel")) return 3;
        if (has(p, "news", "maps", "weather", "books", "reader", "browser", "chrome")) return 4;
        if (has(p, "game", "games")) return 5;
        if (has(p, "settings", "clock", "calculator", "file", "manager", "cleaner", "security", "flashlight", "recorder")) return 6;
        return 7;
    }

    private boolean has(String s, String... keys) {
        for (String k : keys) if (s.contains(k)) return true;
        return false;
    }

    private View buildLibrary(List<AppItem> apps, int top) {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), top, dp(20), dp(180));
        sv.addView(col);

        // حقل البحث العلوي
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        bar.setBackground(null);
        bar.addView(new Icons(this, Icons.SEARCH, Color.WHITE), new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView bt = new TextView(this);
        bt.setText("مكتبة التطبيقات");
        bt.setTextColor(Color.WHITE);
        bt.setTextSize(21);
        bt.setPadding(dp(8), 0, 0, 0);
        bar.addView(bt);
        bar.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSearch(); }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(40));
        bp.setMargins(0, 0, 0, dp(24));
        col.addView(bar, bp);

        // اقتراحات: الأكثر استخداماً
        ArrayList<AppItem> sug = new ArrayList<AppItem>(apps);
        Collections.sort(sug, new Comparator<AppItem>() {
            public int compare(AppItem x, AppItem y) {
                int cx = Util.prefs(HomeActivity.this).getInt("cnt:" + x.pkg, 0);
                int cy = Util.prefs(HomeActivity.this).getInt("cnt:" + y.pkg, 0);
                return cy - cx;
            }
        });
        LinkedHashMap<String, List<AppItem>> groups = new LinkedHashMap<String, List<AppItem>>();
        groups.put("اقتراحات", new ArrayList<AppItem>(sug.subList(0, Math.min(8, sug.size()))));
        for (String c : CATS) groups.put(c, new ArrayList<AppItem>());
        for (AppItem a : apps) groups.get(CATS[catIndex(a)]).add(a);

        ArrayList<String> names = new ArrayList<String>();
        for (Map.Entry<String, List<AppItem>> e : groups.entrySet()) {
            if (!e.getValue().isEmpty()) names.add(e.getKey());
        }
        int colW = (pageW - dp(40)) / 2;
        for (int i = 0; i < names.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            for (int k = 0; k < 2; k++) {
                if (i + k < names.size()) {
                    String n = names.get(i + k);
                    row.addView(libFolder(n, groups.get(n), colW), new LinearLayout.LayoutParams(colW, -2));
                } else {
                    row.addView(new View(this), new LinearLayout.LayoutParams(colW, 1));
                }
            }
            col.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        return sv;
    }

    private View libFolder(final String name, final List<AppItem> items, int colW) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, 0, 0, dp(18));

        int s = dp(58);
        int gap = dp(10);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int c = 0; c < 2; c++) {
                int idx = r * 2 + c;
                View slot = null;
                if (idx < 3 || (idx == 3 && items.size() == 4)) {
                    if (idx < items.size()) slot = smallApp(items.get(idx), s);
                } else if (idx == 3 && items.size() > 4) {
                    slot = miniCluster(items, s);
                }
                if (slot == null) slot = new View(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
                lp.setMargins(c == 1 ? gap : 0, r == 1 ? gap : 0, 0, 0);
                row.addView(slot, lp);
            }
            grid.addView(row);
        }
        box.addView(grid);

        TextView l = new TextView(this);
        l.setText(name);
        l.setTextColor(Color.WHITE);
        l.setTextSize(12);
        l.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        l.setShadowLayer(4, 0, 1, 0x99000000);
        l.setPadding(0, dp(8), 0, 0);
        l.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openFolder(name, items); }
        });
        box.addView(l);
        return box;
    }

    private View smallApp(final AppItem a, int s) {
        final ImageView ic = icon(a.icon, s);
        ic.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { launch(ic, a); }
        });
        return ic;
    }

    private View miniCluster(final List<AppItem> items, int s) {
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setBackground(Util.round(0x33FFFFFF, dp(13)));
        g.setPadding(dp(4), dp(4), dp(4), dp(4));
        int m = (s - dp(8) - dp(4)) / 2;
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int c = 0; c < 2; c++) {
                int idx = 3 + r * 2 + c;
                View v;
                if (idx < items.size()) v = icon(items.get(idx).icon, m);
                else v = new View(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(m, m);
                lp.setMargins(c == 1 ? dp(4) : 0, r == 1 ? dp(4) : 0, 0, 0);
                row.addView(v, lp);
            }
            g.addView(row);
        }
        final String title = "المزيد";
        g.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openFolder(title, items); }
        });
        return g;
    }

    private void openFolder(String name, List<AppItem> items) {
        closeFolder();
        folderLayer = new FrameLayout(this);
        folderLayer.setBackgroundColor(0xD0000000);
        folderLayer.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeFolder(); }
        });

        int screenH = getResources().getDisplayMetrics().heightPixels;
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), (int) (screenH * 0.26f), dp(16), 0);

        // العنوان الكبير على اليسار مثل iOS
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextColor(Color.WHITE);
        t.setTextSize(32);
        t.setGravity(Gravity.START);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setPadding(dp(4), 0, 0, dp(28));
        page.addView(t, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        sv.addView(grid);
        int i = 0;
        int w = (pageW - dp(32)) / 4;
        while (i < items.size()) {
            LinearLayout row = new LinearLayout(this);
            for (int c = 0; c < 4; c++) {
                if (i < items.size()) {
                    row.addView(folderCell(items.get(i), w));
                    i++;
                } else {
                    row.addView(new View(this), new LinearLayout.LayoutParams(w, dp(94)));
                }
            }
            grid.addView(row);
        }
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        folderLayer.addView(page, new FrameLayout.LayoutParams(-1, -1));
        root.addView(folderLayer, new FrameLayout.LayoutParams(-1, -1));

        // دخول: يتكبّر قليلاً مع ظهور تدريجي
        page.setScaleX(0.9f);
        page.setScaleY(0.9f);
        folderLayer.setAlpha(0f);
        folderLayer.animate().alpha(1f).setDuration(240).start();
        page.animate().scaleX(1f).scaleY(1f).setDuration(300)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
    }

    private View folderCell(final AppItem a, int w) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(0, dp(8), 0, 0);
        c.setLayoutParams(new LinearLayout.LayoutParams(w, dp(94)));
        final ImageView ic = icon(a.icon, dp(60));
        c.addView(ic, new LinearLayout.LayoutParams(dp(60), dp(60)));
        TextView t = new TextView(this);
        t.setText(a.label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(11);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(w - dp(6), -2);
        tp.setMargins(0, dp(5), 0, 0);
        c.addView(t, tp);
        c.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                launch(ic, a);
                closeFolder();
            }
        });
        return c;
    }

    private void closeFolder() {
        if (folderLayer != null) {
            try { root.removeView(folderLayer); } catch (Exception e) { }
            folderLayer = null;
        }
    }

    // ------------------------------------------------------------ البحث (على طريقة Spotlight)

    private void openSearch() {
        closeFolder();
        if (searchLayer != null) return;
        searchLayer = new FrameLayout(this);
        searchLayer.setBackgroundColor(0xF2000000);
        searchLayer.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { }
        });

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Util.statusBarHeight(this) + dp(8), 0, 0);

        // الشريط العلوي: 🔍 مكتبة التطبيقات + إلغاء (مثل الفيديو)
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(18), dp(8), dp(14), dp(10));
        bar.addView(new Icons(this, Icons.SEARCH, Color.WHITE), new LinearLayout.LayoutParams(dp(20), dp(20)));
        final EditText et = new EditText(this);
        et.setHint("مكتبة التطبيقات");
        et.setHintTextColor(0xFFE5E5EA);
        et.setTextColor(Color.WHITE);
        et.setTextSize(18);
        et.setSingleLine(true);
        et.setBackground(null);
        et.setPadding(dp(10), 0, 0, 0);
        bar.addView(et, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView cancel = new TextView(this);
        cancel.setText("إلغاء");
        cancel.setTextColor(Color.WHITE);
        cancel.setTextSize(16);
        cancel.setPadding(dp(14), dp(10), dp(4), dp(10));
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeSearch(); }
        });
        bar.addView(cancel);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list);
        FrameLayout body = new FrameLayout(this);
        body.addView(sv, new FrameLayout.LayoutParams(-1, -1));

        // الفهرس الأبجدي على الجانب
        final LinearLayout idx = new LinearLayout(this);
        idx.setOrientation(LinearLayout.VERTICAL);
        idx.setGravity(Gravity.CENTER);
        final String letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#";
        for (int i = 0; i < letters.length(); i++) {
            TextView t = new TextView(this);
            t.setText(String.valueOf(letters.charAt(i)));
            t.setTextColor(Color.WHITE);
            t.setTextSize(9);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            t.setGravity(Gravity.CENTER);
            idx.addView(t, new LinearLayout.LayoutParams(dp(18), 0, 1f));
        }
        idx.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                float f = e.getY() / Math.max(1, v.getHeight());
                int i = Math.max(0, Math.min(letters.length() - 1, (int) (f * letters.length())));
                View target = letterRows.get(letters.charAt(i));
                if (target == null) {
                    // أقرب حرف لاحق موجود
                    for (int k = i + 1; k < letters.length() && target == null; k++) target = letterRows.get(letters.charAt(k));
                }
                if (target != null) sv.scrollTo(0, target.getTop());
                return true;
            }
        });
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(22), dp(430), Gravity.END | Gravity.CENTER_VERTICAL);
        ip.rightMargin = dp(4);
        body.addView(idx, ip);
        col.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));

        searchLayer.addView(col, new FrameLayout.LayoutParams(-1, -1));
        root.addView(searchLayer, new FrameLayout.LayoutParams(-1, -1));
        searchEt = et;
        searchIdx = idx;
        fillSearch(list, "");
        et.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { fillSearch(list, e.toString()); }
        });

        // دخول: يظهر مع تكبير خفيف
        searchLayer.setAlpha(0f);
        searchLayer.setScaleX(1.05f);
        searchLayer.setScaleY(1.05f);
        searchLayer.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240).start();
        et.requestFocus();
        h.postDelayed(new Runnable() {
            public void run() {
                try {
                    android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager)
                            getSystemService(INPUT_METHOD_SERVICE);
                    im.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                } catch (Throwable t) { }
            }
        }, 160);
    }

    private final java.util.HashMap<Character, View> letterRows = new java.util.HashMap<Character, View>();
    private LinearLayout searchIdx;

    private EditText searchEt;

    private void closeSearch() {
        if (searchLayer == null) return;
        try {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager)
                    getSystemService(INPUT_METHOD_SERVICE);
            if (searchEt != null) im.hideSoftInputFromWindow(searchEt.getWindowToken(), 0);
        } catch (Throwable t) { }
        final FrameLayout layer = searchLayer;
        searchLayer = null;
        searchEt = null;
        layer.animate().alpha(0f).scaleX(1.05f).scaleY(1.05f).setDuration(200).withEndAction(new Runnable() {
            public void run() { try { root.removeView(layer); } catch (Exception e) { } }
        }).start();
    }

    private char bucket(String label) {
        if (label == null || label.length() == 0) return '#';
        char c = Character.toUpperCase(label.charAt(0));
        return (c >= 'A' && c <= 'Z') ? c : '#';
    }

    private void fillSearch(LinearLayout list, String q) {
        list.removeAllViews();
        letterRows.clear();
        q = q.trim().toLowerCase();
        ArrayList<AppItem> items = new ArrayList<AppItem>();
        for (AppItem a : allApps) {
            if (q.length() == 0 || a.label.toLowerCase().contains(q)) items.add(a);
        }
        Collections.sort(items, new Comparator<AppItem>() {
            public int compare(AppItem x, AppItem y) {
                char bx = bucket(x.label), by = bucket(y.label);
                if (bx == '#') bx = '~';
                if (by == '#') by = '~';
                if (bx != by) return bx - by;
                return x.label.compareToIgnoreCase(y.label);
            }
        });
        if (searchIdx != null) searchIdx.setVisibility(q.length() == 0 ? View.VISIBLE : View.GONE);
        if (items.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("لا توجد نتائج");
            t.setTextColor(0xFF8E8E93);
            t.setTextSize(15);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(40), 0, 0);
            list.addView(t);
            return;
        }
        for (AppItem a : items) {
            View row = searchRow(a);
            char bk = bucket(a.label);
            if (!letterRows.containsKey(bk)) letterRows.put(bk, row);
            list.addView(row);
            View sep = new View(this);
            sep.setBackgroundColor(0x33FFFFFF);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 1);
            sp.setMargins(dp(80), 0, dp(40), 0);
            list.addView(sep, sp);
        }
    }

    private View searchCell(final AppItem a) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        final ImageView ic = icon(a.icon, dp(56));
        c.addView(ic, new LinearLayout.LayoutParams(dp(56), dp(56)));
        TextView t = new TextView(this);
        t.setText(a.label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(11);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(5), 0, 0);
        c.addView(t, new LinearLayout.LayoutParams(-1, -2));
        c.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                launch(ic, a);
                closeSearch();
            }
        });
        return c;
    }

    private View searchRow(final AppItem a) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(8), dp(18), dp(8));
        final ImageView ic = icon(a.icon, dp(44));
        row.addView(ic, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView t = new TextView(this);
        t.setText(a.label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(17);
        t.setPadding(dp(14), 0, 0, 0);
        row.addView(t);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                launch(ic, a);
                closeSearch();
            }
        });
        return row;
    }

    // ------------------------------------------------------------ الشريط السفلي (Dock)

    private View stockIcon(int glyph, int c1, int c2, int glyphColor, int pad) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{c1, c2});
        g.setCornerRadius(dp(60) * 0.2237f);
        f.setBackground(g);
        f.addView(new Icons(this, glyph, glyphColor),
                new FrameLayout.LayoutParams(dp(60 - pad * 2), dp(60 - pad * 2), Gravity.CENTER));
        return f;
    }

    private void buildDock() {
        HashSet<String> used = new HashSet<String>();
        Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse("http://www.example.com"));
        browser.addCategory(Intent.CATEGORY_BROWSABLE);

        ArrayList<View> icons = new ArrayList<View>();
        ArrayList<AppItem> targets = new ArrayList<AppItem>();

        AppItem a;
        a = resolveDock(new Intent(Intent.ACTION_DIAL), used);
        if (a != null) {
            icons.add(stockIcon(Icons.PHONE, 0xFF67E580, 0xFF2EC94D, Color.WHITE, 14));
            targets.add(a);
        }
        a = resolveDock(browser, used);
        if (a != null) {
            icons.add(stockIcon(Icons.COMPASS, 0xFFFFFFFF, 0xFFF2F2F7, 0xFF0A84FF, 11));
            targets.add(a);
        }
        a = resolveDock(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING), used);
        if (a != null) {
            icons.add(stockIcon(Icons.MESSAGE, 0xFF67E580, 0xFF2EC94D, Color.WHITE, 13));
            targets.add(a);
        }
        a = resolveDock(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC), used);
        if (a != null) {
            icons.add(stockIcon(Icons.MUSIC, 0xFFFFFFFF, 0xFFF2F2F7, 0xFF1C1C1E, 13));
            targets.add(a);
        } else {
            a = resolveDock(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), used);
            if (a != null) {
                icons.add(stockIcon(Icons.CAM, 0xFFE5E5EA, 0xFFA8A8AD, 0xFF2C2C2E, 13));
                targets.add(a);
            }
        }
        if (icons.isEmpty()) return;

        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER);
        dock.setBackground(null);
        dock.setPadding(dp(8), dp(12), dp(8), dp(12));
        for (int i = 0; i < icons.size(); i++) {
            FrameLayout f = new FrameLayout(this);
            View ic = icons.get(i);
            f.addView(ic, new FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER));
            final AppItem target = targets.get(i);
            pressable(f, ic, target);
            dock.addView(f, new LinearLayout.LayoutParams(0, dp(60), 1f));
        }
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        dl.setMargins(dp(10), 0, dp(10), dp(24));
        dockView = dock;
        root.addView(dock, dl);
    }

    private static final int REQ_WP = 52;
    private View customizeMenu;

    /** قائمة التخصيص عند الضغط المطوّل على مكان فارغ (زجاجية على طريقة iOS) */
    private void showCustomizeMenu() {
        if (customizeMenu != null || root == null) return;
        try { root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); } catch (Throwable t) { }
        final FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(0x66000000);
        layer.setAlpha(0f);
        layer.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { hideCustomizeMenu(); }
        });
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xE62C2C2E);
        g.setCornerRadius(dp(22));
        g.setStroke(Math.max(1, dp(1)), 0x33FFFFFF);
        box.setBackground(g);
        box.setPadding(0, dp(6), 0, dp(6));
        boolean dotsOn = Util.prefs(this).getBoolean("dots", true);
        box.addView(menuRow("تغيير الخلفية", 0xFFFFFFFF, new Runnable() { public void run() { pickWallpaper(); } }));
        box.addView(menuRow(dotsOn ? "إخفاء نقاط الصفحات" : "إظهار نقاط الصفحات", 0xFFFFFFFF, new Runnable() { public void run() {
            boolean d = Util.prefs(HomeActivity.this).getBoolean("dots", true);
            Util.prefs(HomeActivity.this).edit().putBoolean("dots", !d).apply();
        } }));
        box.addView(menuRow("إضافة أداة (قريباً)", 0x80FFFFFF, new Runnable() { public void run() {
            Toast.makeText(HomeActivity.this, "الأدوات قريباً", Toast.LENGTH_SHORT).show();
        } }));
        box.addView(menuRow("إعدادات iOS Island", 0xFF0A84FF, new Runnable() { public void run() {
            startActivity(new Intent(HomeActivity.this, MainActivity.class));
        } }));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(260), -2, Gravity.CENTER);
        layer.addView(box, bp);
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        customizeMenu = layer;
        box.setScaleX(0.9f);
        box.setScaleY(0.9f);
        box.animate().scaleX(1f).scaleY(1f).setDuration(180).start();
        layer.animate().alpha(1f).setDuration(180).start();
    }

    private View menuRow(String text, int color, final Runnable r) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(17);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(14), dp(16), dp(14));
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                hideCustomizeMenu();
                r.run();
            }
        });
        return t;
    }

    private void hideCustomizeMenu() {
        final View m = customizeMenu;
        if (m == null) return;
        customizeMenu = null;
        m.animate().alpha(0f).setDuration(140).withEndAction(new Runnable() {
            public void run() { if (root != null) root.removeView(m); }
        }).start();
    }

    private void pickWallpaper() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            startActivityForResult(Intent.createChooser(i, "اختر خلفية"), REQ_WP);
        } catch (Throwable t) {
            Toast.makeText(this, "تعذّر فتح المعرض", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, final Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_WP || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        Toast.makeText(this, "جارٍ تطبيق الخلفية…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                final boolean ok = Util.saveWallpaper(HomeActivity.this, u);
                if (ok) Util.applySystemWallpaper(HomeActivity.this);
                runOnUiThread(new Runnable() {
                    public void run() {
                        Toast.makeText(HomeActivity.this, ok ? "تم تغيير الخلفية" : "فشل تغيير الخلفية", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }).start();
    }


    // ------------------------------------------------------------ قائمة الضغط المطوّل على أيقونة تطبيق

    private void showAppMenu(View iconRef, final AppItem a) {
        if (customizeMenu != null || root == null) return;
        try { root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); } catch (Throwable t) { }
        final FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(0x55000000);
        layer.setAlpha(0f);
        layer.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { hideCustomizeMenu(); }
        });

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xF01C1C1E);
        g.setCornerRadius(dp(20));
        box.setBackground(g);
        box.setPadding(dp(8), dp(10), dp(8), dp(8));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(appAction("📤", "مشاركة", new Runnable() { public void run() {
            try {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, a.label + " — https://play.google.com/store/apps/details?id=" + a.pkg);
                startActivity(Intent.createChooser(i, a.label));
            } catch (Throwable t) { }
        } }), new LinearLayout.LayoutParams(0, -2, 1f));
        actions.addView(appAction("🗑", "إلغاء التثبيت", new Runnable() { public void run() {
            try {
                startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)));
            } catch (Throwable t) { }
        } }), new LinearLayout.LayoutParams(0, -2, 1f));
        actions.addView(appAction("ℹ️", "معلومات", new Runnable() { public void run() {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)));
            } catch (Throwable t) { }
        } }), new LinearLayout.LayoutParams(0, -2, 1f));
        box.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        // اختصارات التطبيق (مثل "Settings" في الصورة) — تعمل لأننا اللانشر الافتراضي
        try {
            final android.content.pm.LauncherApps la = (android.content.pm.LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
            android.content.pm.LauncherApps.ShortcutQuery q = new android.content.pm.LauncherApps.ShortcutQuery();
            q.setPackage(a.pkg);
            q.setQueryFlags(android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                    | android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                    | android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
            List<android.content.pm.ShortcutInfo> list = la.getShortcuts(q, android.os.Process.myUserHandle());
            if (list != null && list.size() > 0) {
                View line = new View(this);
                line.setBackgroundColor(0x22FFFFFF);
                LinearLayout.LayoutParams lpp = new LinearLayout.LayoutParams(-1, 1);
                lpp.setMargins(dp(8), dp(8), dp(8), dp(2));
                box.addView(line, lpp);
                int n = 0;
                for (final android.content.pm.ShortcutInfo si : list) {
                    if (n++ >= 4) break;
                    CharSequence lab = si.getShortLabel();
                    TextView t = new TextView(this);
                    t.setText(lab == null ? "" : lab);
                    t.setTextColor(Color.WHITE);
                    t.setTextSize(16);
                    t.setPadding(dp(12), dp(12), dp(12), dp(12));
                    t.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            hideCustomizeMenu();
                            try { la.startShortcut(si, null, null); } catch (Throwable e) { }
                        }
                    });
                    box.addView(t, new LinearLayout.LayoutParams(-1, -2));
                }
            }
        } catch (Throwable t) { }

        int[] loc = new int[2];
        iconRef.getLocationOnScreen(loc);
        int bw = Math.min(dp(300), getResources().getDisplayMetrics().widthPixels - dp(24));
        int left = loc[0] + iconRef.getWidth() / 2 - bw / 2;
        left = Math.max(dp(12), Math.min(getResources().getDisplayMetrics().widthPixels - bw - dp(12), left));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(bw, -2);
        bp.leftMargin = left;
        bp.gravity = Gravity.TOP | Gravity.LEFT;
        int top = loc[1] - dp(110);
        boolean below = top < dp(40);
        bp.topMargin = below ? loc[1] + iconRef.getHeight() + dp(10) : top;
        layer.addView(box, bp);
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        customizeMenu = layer;
        box.setAlpha(0f);
        box.setScaleX(0.85f);
        box.setScaleY(0.85f);
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(170).start();
        layer.animate().alpha(1f).setDuration(170).start();
    }

    private View appAction(String glyph, String label, final Runnable r) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setPadding(0, dp(6), 0, dp(6));
        TextView g = new TextView(this);
        g.setText(glyph);
        g.setTextSize(22);
        g.setGravity(Gravity.CENTER);
        c.addView(g, new LinearLayout.LayoutParams(-2, -2));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(12);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        c.addView(t, new LinearLayout.LayoutParams(-2, -2));
        c.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                hideCustomizeMenu();
                r.run();
            }
        });
        return c;
    }
}
