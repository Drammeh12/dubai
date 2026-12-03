package com.bashlucent.mira;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import com.bashlucent.mira.core.AppRef;
import com.bashlucent.mira.core.Apps;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The apps installed on the phone, and the owner's App Access choices for each. */
final class AndroidApps implements Apps {
    private final Context ctx;
    private final Store store;
    private List<AppRef> cache;
    private long cachedAt;

    /** Spoken names that mean a specific app. */
    private static final Map<String, String> ALIAS = new HashMap<>();

    static {
        ALIAS.put("email", "com.google.android.gm");
        ALIAS.put("myemail", "com.google.android.gm");
        ALIAS.put("mail", "com.google.android.gm");
        ALIAS.put("myemails", "com.google.android.gm");
        ALIAS.put("browser", "com.android.chrome");
        ALIAS.put("internet", "com.android.chrome");
        ALIAS.put("google", "com.google.android.googlequicksearchbox");
        ALIAS.put("playstore", "com.android.vending");
        ALIAS.put("whatsappbusiness", "com.whatsapp.w4b");
    }

    AndroidApps(Context ctx) {
        this.ctx = ctx;
        this.store = new Store(ctx);
    }

    /** Every app with a launcher icon, sorted by name. Mira itself is left out. */
    synchronized List<AppRef> installed() {
        long now = System.currentTimeMillis();
        if (cache != null && now - cachedAt < 60_000) return cache;
        PackageManager pm = ctx.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> found = pm.queryIntentActivities(i, 0);
        List<AppRef> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo r : found) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(ctx.getPackageName()) || !seen.add(pkg)) continue;
            out.add(new AppRef(String.valueOf(r.loadLabel(pm)), pkg));
        }
        Collections.sort(out, (a, b) -> a.label.compareToIgnoreCase(b.label));
        cache = out;
        cachedAt = now;
        return out;
    }

    private static String key(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    @Override
    public AppRef find(String spoken) {
        String k = key(spoken);
        if (k.isEmpty()) return null;
        List<AppRef> apps = installed();
        String aliasPkg = ALIAS.get(k);
        if (aliasPkg != null) {
            for (AppRef a : apps) if (a.pkg.equals(aliasPkg)) return a;
        }
        for (AppRef a : apps) if (key(a.label).equals(k)) return a;
        for (AppRef a : apps) if (key(a.label).startsWith(k)) return a;
        if (k.length() >= 4) {
            for (AppRef a : apps) if (key(a.label).contains(k)) return a;
        }
        return null;
    }

    @Override
    public Access access(AppRef app) {
        if (store.fullControl()) return Access.FULL;
        return store.access(app.pkg);
    }
}
