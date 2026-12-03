package com.bashlucent.pa;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.bashlucent.pa.core.AppRef;
import com.bashlucent.pa.core.Apps;

/**
 * App Access Manager: the owner chooses, app by app, what P.A. may do.
 * Off: never touch it. Open: may open it. Act: may also call or prepare messages (still asks first).
 */
public final class AppAccessActivity extends Activity {
    private Store store;
    private AndroidApps apps;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        apps = new AndroidApps(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        col.setPadding(pad, Ui.dp(this, 28), pad, pad);
        scroll.addView(col);

        TextView title = Ui.text(this, "App Access", 28, Ui.TEXT);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        col.addView(title);
        col.addView(Ui.text(this, "Choose what P.A. may do with each app. Calls and messages always need your \"yes\" "
                + "and your fingerprint or phone lock. If an app has its own PIN, it still asks you for it.", 14, Ui.MUTED),
                Ui.wide(this, 6));

        LinearLayout row = new LinearLayout(this);
        Button allOpen = Ui.button(this, "Allow all to open", false);
        allOpen.setOnClickListener(v -> {
            for (AppRef a : apps.installed()) if (store.access(a.pkg) == Apps.Access.OFF) store.setAccess(a.pkg, Apps.Access.OPEN);
            fill();
        });
        Button allOff = Ui.button(this, "Switch all off", false);
        allOff.setOnClickListener(v -> {
            store.setAccess(AppRef.CALLS.pkg, Apps.Access.OFF);
            for (AppRef a : apps.installed()) store.setAccess(a.pkg, Apps.Access.OFF);
            fill();
        });
        LinearLayout.LayoutParams h1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        LinearLayout.LayoutParams h2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        h2.leftMargin = Ui.dp(this, 10);
        row.addView(allOpen, h1);
        row.addView(allOff, h2);
        col.addView(row, Ui.wide(this, 14));

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list, Ui.wide(this, 6));
        setContentView(scroll);
        fill();
    }

    private static boolean canAct(String pkg) {
        return pkg.equals("com.whatsapp") || pkg.equals("com.whatsapp.w4b");
    }

    private void fill() {
        list.removeAllViews();
        addRow(AppRef.CALLS, new Apps.Access[] {Apps.Access.OFF, Apps.Access.ACT}, new String[] {"Off", "Can call"});
        for (AppRef a : apps.installed()) {
            if (canAct(a.pkg)) {
                addRow(a, new Apps.Access[] {Apps.Access.OFF, Apps.Access.OPEN, Apps.Access.ACT},
                        new String[] {"Off", "Open", "Open + message"});
            } else {
                addRow(a, new Apps.Access[] {Apps.Access.OFF, Apps.Access.OPEN}, new String[] {"Off", "Open"});
            }
        }
    }

    private void addRow(AppRef app, Apps.Access[] levels, String[] names) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, app.label, 16, Ui.TEXT));
        LinearLayout opts = new LinearLayout(this);
        Apps.Access now = store.access(app.pkg);
        for (int i = 0; i < levels.length; i++) {
            Apps.Access level = levels[i];
            Button b = Ui.button(this, names[i], level == now);
            b.setTextSize(13);
            b.setOnClickListener(v -> {
                store.setAccess(app.pkg, level);
                fill();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = Ui.dp(this, 8);
            opts.addView(b, lp);
        }
        card.addView(opts, Ui.wide(this, 8));
        list.addView(card, Ui.wide(this, 10));
    }
}
