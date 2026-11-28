package tv.home.cleaner;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.provider.Settings;
import android.os.storage.StorageManager;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A small "cleaner" for this TV: shows each app's storage, the system memory meter, and a Boost
 * that stops unnecessary background apps to free RAM. It can also stop or open the App info of one
 * app. It never kills the launcher, this app, the Netflix remote helper, Chromecast or the remote
 * services, so the TV keeps working.
 *
 * What Android allows a normal app to do here:
 *  - read every app's storage size (needs the one-time "Usage access" grant);
 *  - read the system's total / free RAM;
 *  - stop other apps' BACKGROUND processes (killBackgroundProcesses) to free memory.
 * It cannot read another app's live RAM (Android hides that from normal apps), so the list is by
 * storage and the RAM freed is shown after a Boost.
 */
public class CleanerActivity extends Activity {

    // Apps a Boost must never stop, or the TV would misbehave.
    private static final Set<String> PROTECT = new HashSet<>(Arrays.asList(
            "tv.home.cleaner", "tv.home.glass", "tv.home.remote",
            "com.google.android.apps.mediashell",          // Chromecast
            "com.google.android.tv.remote.service", "com.vs.phoneremote.google",
            "com.vs.phone.remote.search.assistants", "com.vstv.input"));

    // Maker bloat that was disabled during debloat. If one is found enabled again it is flagged,
    // and its background is always stopped on a Boost.
    private static final Set<String> BLOAT = new HashSet<>(Arrays.asList(
            "tv.cloudwalker.channels", "com.vstv.appstore", "com.vstv.tv.assistant",
            "com.vstv.hi.ota", "com.vstv.upgradecenter", "com.twitter.android",
            "com.facebook.katana", "com.boost.airplay.receiver", "com.ionitech.airscreen",
            "de.twokit.castbrowser", "com.android.bips", "com.vstv.pisces.launcher"));

    private static final int BG = 0xFF0A0B0D, CARD = 0xFF16181C, ROWON = 0xFF262A31;
    private static final int BLUE = 0xFF4F8CFF, GREEN = 0xFF35C28A, AMBER = 0xFFE7A94F;
    private static final int TXT = 0xFFFFFFFF, SUB = 0xB3FFFFFF, FAINT = 0x80FFFFFF;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private float density;
    private Typeface light, regular, medium;

    private Bar ramBar, storageBar;
    private TextView ramText, storageText, boostSub, scanText;
    private LinearLayout list;
    private View boostBtn;
    private FrameLayout root, overlay;

    private final List<App> apps = new ArrayList<>();
    private boolean busy;

    private int px(float dp) { return Math.round(dp * density); }

    /** One installed app with its storage size and state. */
    private static final class App {
        String pkg, label;
        Drawable icon;
        long size = -1;
        boolean bloat, enabled = true, system;
    }

    // ------------------------------------------------------------------ lifecycle

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        DisplayMetrics m = getResources().getDisplayMetrics();
        density = m.density;
        light = Fonts.outfit(this, 300);
        regular = Fonts.outfit(this, 400);
        medium = Fonts.outfit(this, 600);
        buildUi();
        scan();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshMeters();
    }

    // ------------------------------------------------------------------ UI

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        setContentView(root);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(48), px(36), px(48), px(40));
        sv.addView(col, new FrameLayout.LayoutParams(-1, -2));

        TextView title = text(26, medium, TXT);
        title.setText("Storage & Memory");
        col.addView(title);
        scanText = text(14, regular, FAINT);
        scanText.setText("Scanning apps…");
        scanText.setPadding(0, px(4), 0, 0);
        col.addView(scanText);

        // meters card
        LinearLayout meters = card();
        meters.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = px(18);
        meters.setLayoutParams(mlp);
        meters.addView(meterBlock(true), half());
        View spacer = new View(this);
        meters.addView(spacer, new LinearLayout.LayoutParams(px(28), 1));
        meters.addView(meterBlock(false), half());
        col.addView(meters);

        // boost button
        boostBtn = boostButton();
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, px(84));
        blp.topMargin = px(18);
        boostBtn.setLayoutParams(blp);
        col.addView(boostBtn);

        TextView apphdr = text(15, regular, SUB);
        apphdr.setText("Apps by storage");
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
        hlp.topMargin = px(26);
        hlp.bottomMargin = px(8);
        apphdr.setLayoutParams(hlp);
        col.addView(apphdr);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list, new LinearLayout.LayoutParams(-1, -2));

        overlay = new FrameLayout(this);
        overlay.setVisibility(View.GONE);
        overlay.setBackgroundColor(0xCC000000);
        overlay.setClickable(true);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        handler.post(new Runnable() { @Override public void run() { boostBtn.requestFocus(); } });
    }

    private LinearLayout.LayoutParams half() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        return lp;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(px(18));
        c.setBackground(g);
        c.setPadding(px(22), px(18), px(22), px(20));
        return c;
    }

    /** One of the two meter blocks (RAM or storage). */
    private View meterBlock(boolean ram) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        TextView head = text(14, regular, SUB);
        head.setText(ram ? "Memory" : "Storage");
        b.addView(head);
        Bar bar = new Bar(this, ram ? BLUE : GREEN);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, px(10));
        lp.topMargin = px(10);
        lp.bottomMargin = px(10);
        b.addView(bar, lp);
        TextView val = text(15, medium, TXT);
        b.addView(val);
        if (ram) { ramBar = bar; ramText = val; } else { storageBar = bar; storageText = val; }
        return b;
    }

    private View boostButton() {
        final FrameLayout b = new FrameLayout(this);
        b.setFocusable(true);
        setBoostBg(b, false);
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView t = text(22, medium, 0xFF1A1206);
        t.setText("Boost now");
        t.setGravity(Gravity.CENTER);
        inner.addView(t);
        boostSub = text(13, regular, 0xCC2A1E08);
        boostSub.setText("Stop background apps and free memory");
        boostSub.setGravity(Gravity.CENTER);
        inner.addView(boostSub);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(-2, -2);
        ilp.gravity = Gravity.CENTER;
        b.addView(inner, ilp);
        b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean f) {
                setBoostBg(b, f);
                v.animate().scaleX(f ? 1.02f : 1f).scaleY(f ? 1.02f : 1f).setDuration(140)
                        .setInterpolator(new DecelerateInterpolator()).start();
            }
        });
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { boost(); }
        });
        return b;
    }

    private void setBoostBg(View v, boolean focused) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                focused ? new int[]{0xFFFFC978, AMBER} : new int[]{0xFFE7A94F, 0xFFD9923C});
        g.setCornerRadius(px(16));
        if (focused) g.setStroke(px(2), 0xFFFFFFFF);
        v.setBackground(g);
    }

    private TextView text(float sp, Typeface tf, int color) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    // ------------------------------------------------------------------ scanning

    private void scan() {
        new Thread(new Runnable() {
            @Override public void run() {
                final List<App> found = loadApps();
                handler.post(new Runnable() {
                    @Override public void run() {
                        apps.clear();
                        apps.addAll(found);
                        buildRows();
                        refreshMeters();
                        int enabledBloat = 0;
                        for (App a : found) if (a.bloat && a.enabled) enabledBloat++;
                        long used = 0;
                        for (App a : found) if (a.size > 0) used += a.size;
                        String s = found.size() + " apps · " + fmt(used) + " used by apps";
                        if (enabledBloat > 0) s += "  ·  ⚠ " + enabledBloat + " bloat app(s) re-enabled";
                        scanText.setTextColor(enabledBloat > 0 ? AMBER : FAINT);
                        scanText.setText(s);
                    }
                });
            }
        }).start();
    }

    private List<App> loadApps() {
        PackageManager pm = getPackageManager();
        StorageStatsManager ssm = (StorageStatsManager) getSystemService(Context.STORAGE_STATS_SERVICE);
        UserHandle user = Process.myUserHandle();
        List<App> out = new ArrayList<>();
        for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
            boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
            boolean launchable = pm.getLaunchIntentForPackage(ai.packageName) != null;
            boolean bloat = BLOAT.contains(ai.packageName);
            // Show user-facing apps, plus any bloat even if it has no launcher icon.
            if (system && !launchable && !bloat) continue;
            App a = new App();
            a.pkg = ai.packageName;
            a.label = String.valueOf(pm.getApplicationLabel(ai));
            a.bloat = bloat;
            a.enabled = ai.enabled;
            a.system = system;
            try { a.icon = pm.getApplicationIcon(ai); } catch (Throwable ignored) { }
            try {
                StorageStats st = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, a.pkg, user);
                a.size = st.getAppBytes() + st.getDataBytes();
            } catch (Throwable t) { a.size = -1; }
            out.add(a);
        }
        Collections.sort(out, new Comparator<App>() {
            @Override public int compare(App x, App y) { return Long.compare(y.size, x.size); }
        });
        return out;
    }

    private void buildRows() {
        list.removeAllViews();
        for (final App a : apps) list.addView(row(a));
    }

    private View row(final App a) {
        final LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setFocusable(true);
        r.setPadding(px(14), px(10), px(16), px(10));
        setRowBg(r, false);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.bottomMargin = px(6);
        r.setLayoutParams(rlp);

        ImageView ic = new ImageView(this);
        if (a.icon != null) ic.setImageDrawable(a.icon);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(px(42), px(42));
        ilp.rightMargin = px(16);
        r.addView(ic, ilp);

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView nm = text(16, regular, TXT);
        nm.setText(a.label);
        names.addView(nm);
        TextView tag = text(12, regular, FAINT);
        tag.setText(tagFor(a));
        if (a.bloat) tag.setTextColor(a.enabled ? AMBER : 0x8035C28A);
        names.addView(tag);
        r.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView size = text(15, medium, SUB);
        size.setText(a.size >= 0 ? fmt(a.size) : "—");
        r.addView(size);

        r.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean f) { setRowBg(r, f); }
        });
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openDetail(a); }
        });
        return r;
    }

    private String tagFor(App a) {
        if (a.bloat) return a.enabled ? "Bloat · re-enabled, slows the TV" : "Bloat · disabled";
        if (!a.enabled) return "Disabled";
        if (a.system) return "System app";
        return a.pkg;
    }

    private void setRowBg(View v, boolean focused) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(focused ? ROWON : 0x00000000);
        g.setCornerRadius(px(12));
        if (focused) g.setStroke(px(1), 0x33FFFFFF);
        v.setBackground(g);
    }

    // ------------------------------------------------------------------ meters

    private void refreshMeters() {
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long usedRam = mi.totalMem - mi.availMem;
        if (ramBar != null) ramBar.setFraction(mi.totalMem == 0 ? 0 : (float) usedRam / mi.totalMem);
        if (ramText != null)
            ramText.setText(fmt(usedRam) + " / " + fmt(mi.totalMem) + "  ·  " + fmt(mi.availMem) + " free");
        try {
            StorageManager sm = (StorageManager) getSystemService(Context.STORAGE_SERVICE);
            StorageStatsManager ssm = (StorageStatsManager) getSystemService(Context.STORAGE_STATS_SERVICE);
            long total = ssm.getTotalBytes(StorageManager.UUID_DEFAULT);
            long free = ssm.getFreeBytes(StorageManager.UUID_DEFAULT);
            if (storageBar != null) storageBar.setFraction(total == 0 ? 0 : (float) (total - free) / total);
            if (storageText != null)
                storageText.setText(fmt(total - free) + " / " + fmt(total) + "  ·  " + fmt(free) + " free");
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ boost

    private void boost() {
        if (busy) return;
        busy = true;
        boostSub.setText("Stopping background apps…");
        final ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo before = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(before);
        final long availBefore = before.availMem;
        new Thread(new Runnable() {
            @Override public void run() {
                int stopped = 0;
                for (App a : new ArrayList<>(apps)) {
                    if (PROTECT.contains(a.pkg)) continue;
                    if (a.system && !a.bloat) continue;        // leave core system apps alone
                    try { am.killBackgroundProcesses(a.pkg); stopped++; } catch (Throwable ignored) { }
                }
                // let the system settle, then measure
                try { Thread.sleep(700); } catch (InterruptedException ignored) { }
                ActivityManager.MemoryInfo after = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(after);
                final long freed = Math.max(0, after.availMem - availBefore);
                final int count = stopped;
                handler.post(new Runnable() {
                    @Override public void run() {
                        busy = false;
                        boostSub.setText("Stop background apps and free memory");
                        refreshMeters();
                        String msg = "Boosted · freed " + fmt(freed) + " · " + count + " apps stopped";
                        Toast.makeText(CleanerActivity.this, msg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------------ one-app detail

    private void openDetail(final App a) {
        overlay.removeAllViews();
        LinearLayout c = card();
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = (GradientDrawable) c.getBackground();
        g.setStroke(px(1), 0x22FFFFFF);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(px(520), -2);
        clp.gravity = Gravity.CENTER;
        c.setPadding(px(28), px(24), px(28), px(24));

        TextView nm = text(22, medium, TXT);
        nm.setText(a.label);
        c.addView(nm);
        TextView sz = text(14, regular, SUB);
        sz.setText(a.size >= 0 ? "Storage used: " + fmt(a.size) : "Storage used: unknown");
        sz.setPadding(0, px(6), 0, 0);
        c.addView(sz);
        TextView note = text(12, regular, FAINT);
        note.setText("Android hides per-app live RAM from apps. “Stop” ends its background work; "
                + "“App info” opens the system page for a full force-stop or clearing its cache.");
        note.setPadding(0, px(10), 0, px(18));
        c.addView(note);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        View stop = pillButton("Stop background", AMBER, 0xFF1A1206);
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                    am.killBackgroundProcesses(a.pkg);
                    Toast.makeText(CleanerActivity.this, "Stopped " + a.label, Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    Toast.makeText(CleanerActivity.this, "Could not stop this app", Toast.LENGTH_SHORT).show();
                }
                hideOverlay();
                refreshMeters();
            }
        });
        View info = pillButton("App info", 0xFF2A2E35, TXT);
        info.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + a.pkg));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Throwable t) {
                    Toast.makeText(CleanerActivity.this, "No settings page for this app", Toast.LENGTH_SHORT).show();
                }
                hideOverlay();
            }
        });
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, px(56), 1f);
        lp1.rightMargin = px(10);
        btns.addView(stop, lp1);
        btns.addView(info, new LinearLayout.LayoutParams(0, px(56), 1f));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = px(6);
        c.addView(btns, blp);

        overlay.addView(c, clp);
        overlay.setVisibility(View.VISIBLE);
        stop.requestFocus();
    }

    private View pillButton(String label, final int bg, int fg) {
        final TextView t = text(16, medium, fg);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        applyPill(t, bg, false);
        t.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean f) { applyPill(t, bg, f); }
        });
        return t;
    }

    private void applyPill(View v, int bg, boolean focused) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(px(12));
        if (focused) g.setStroke(px(2), 0xFFFFFFFF);
        v.setBackground(g);
        v.animate().scaleX(focused ? 1.03f : 1f).scaleY(focused ? 1.03f : 1f).setDuration(120).start();
    }

    private void hideOverlay() {
        overlay.setVisibility(View.GONE);
        overlay.removeAllViews();
    }

    @Override public void onBackPressed() {
        if (overlay.getVisibility() == View.VISIBLE) { hideOverlay(); return; }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------ helpers

    private static String fmt(long bytes) {
        if (bytes < 0) return "—";
        double kb = bytes / 1024.0, mb = kb / 1024.0, gb = mb / 1024.0;
        if (gb >= 1) return String.format("%.1f GB", gb);
        if (mb >= 1) return String.format("%.0f MB", mb);
        if (kb >= 1) return String.format("%.0f KB", kb);
        return bytes + " B";
    }
}
