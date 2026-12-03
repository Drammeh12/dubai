package com.bashlucent.mira;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Switch;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.bashlucent.mira.core.AppRef;
import com.bashlucent.mira.core.Apps;

/**
 * App Access Manager: the owner chooses, app by app, what Mira may do.
 * Full control: Mira may do anything it can, in every app. Or app by app: Off, Open, or Do anything.
 */
public final class AppAccessActivity extends Activity {
    private Store store;
    private AndroidApps apps;
    private LinearLayout list;
    private LinearLayout top;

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
        col.addView(Ui.text(this, "Choose what Mira may do. Calls and messages still need your fingerprint or phone lock "
                + "once every 5 minutes, so nobody else can use Mira on your phone.", 14, Ui.MUTED),
                Ui.wide(this, 6));

        top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        col.addView(top, Ui.wide(this, 6));

        LinearLayout row = new LinearLayout(this);
        Button allOpen = Ui.button(this, "Allow all to open", false);
        allOpen.setOnClickListener(v -> {
            for (AppRef a : apps.installed()) if (store.access(a.pkg) == Apps.Access.OFF) store.setAccess(a.pkg, Apps.Access.OPEN);
            fill();
        });
        Button allOff = Ui.button(this, "Switch all off", false);
        allOff.setOnClickListener(v -> {
            store.setFullControl(false);
            store.setAccess(AppRef.CALLS.pkg, Apps.Access.OFF);
            store.setAccess(AppRef.MESSAGES.pkg, Apps.Access.OFF);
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

    @Override
    protected void onResume() {
        super.onResume();
        fill(); // auto-send may have been switched on in Android settings
    }

    private void fill() {
        top.removeAllViews();
        list.removeAllViews();

        LinearLayout full = Ui.card(this);
        Switch sw = new Switch(this);
        sw.setText("Full control");
        sw.setTextColor(Ui.TEXT);
        sw.setTextSize(18);
        sw.setChecked(store.fullControl());
        sw.setOnCheckedChangeListener((v, on) -> {
            store.setFullControl(on);
            fill();
        });
        full.addView(sw);
        full.addView(Ui.text(this, "Mira may do anything you ask, in every app: call, end or answer calls, send messages, "
                + "open apps, and every new skill Mira learns.", 14, Ui.MUTED), Ui.wide(this, 4));
        top.addView(full, Ui.wide(this, 8));

        LinearLayout calls = Ui.card(this);
        Switch help = new Switch(this);
        help.setText("Help with incoming calls");
        help.setTextColor(Ui.TEXT);
        help.setTextSize(18);
        help.setChecked(store.callHelp());
        help.setOnCheckedChangeListener((v, isOn) -> store.setCallHelp(isOn));
        calls.addView(help);
        calls.addView(Ui.text(this, "When the phone rings, the Mira orb appears, says who is calling, and listens. "
                + "Say \"pick it\", \"decline\", or \"tell him I'm busy\" and Mira declines and texts them for you.",
                14, Ui.MUTED), Ui.wide(this, 4));
        top.addView(calls, Ui.wide(this, 10));

        LinearLayout auto = Ui.card(this);
        boolean on = MiraAccess.on();
        auto.addView(Ui.text(this, on ? "Phone control is on" : "Phone control is off", 17,
                on ? Ui.TEXT : Ui.WARN));
        auto.addView(Ui.text(this, on
                ? "Mira presses Send in WhatsApp after your yes and fingerprint, and can go back, go home, take screenshots "
                        + "and lock your phone when you ask."
                : "Turn it on so Mira can press Send in WhatsApp for you, and go back, go home, take screenshots and lock "
                        + "your phone by voice. Tap the button, choose \"Mira phone control\" and switch it on. If Android says "
                        + "it's restricted, tap \"App info\", then the 3 dots at the top, then \"Allow restricted settings\", "
                        + "and try again.", 14, Ui.MUTED),
                Ui.wide(this, 4));
        if (!on) {
            LinearLayout r = new LinearLayout(this);
            Button open = Ui.button(this, "Turn on", true);
            open.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            Button info = Ui.button(this, "App info", false);
            info.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()))));
            LinearLayout.LayoutParams a1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            LinearLayout.LayoutParams a2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            a2.leftMargin = Ui.dp(this, 10);
            r.addView(open, a1);
            r.addView(info, a2);
            auto.addView(r, Ui.wide(this, 8));
        }
        top.addView(auto, Ui.wide(this, 10));

        LinearLayout msgs = Ui.card(this);
        boolean reading = MiraNotifications.enabled(this);
        msgs.addView(Ui.text(this, reading ? "Read messages is on" : "Read messages is off", 17, reading ? Ui.TEXT : Ui.WARN));
        msgs.addView(Ui.text(this, "Lets Mira read new WhatsApp, SMS and other messages and emails out loud, and reply for you "
                + "(\"read my messages\", \"reply him I'm coming\"). Messages stay on this phone; Mira only reads them when you ask, "
                + "after your fingerprint." + (reading ? "" : " Tap the button and switch Mira on. If it's restricted, allow restricted "
                + "settings in App info first, like above."), 14, Ui.MUTED), Ui.wide(this, 4));
        if (!reading) {
            Button turnOn = Ui.button(this, "Turn on", true);
            turnOn.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
            msgs.addView(turnOn, Ui.wide(this, 8));
        }
        top.addView(msgs, Ui.wide(this, 10));

        if (store.fullControl()) return; // app-by-app choices don't matter while Full control is on

        list.addView(Ui.text(this, "Or choose app by app", 16, Ui.TEXT), Ui.wide(this, 10));
        Apps.Access[] levels = {Apps.Access.OFF, Apps.Access.OPEN, Apps.Access.FULL};
        String[] names = {"Off", "Open", "Do anything"};
        addRow(AppRef.CALLS, new Apps.Access[] {Apps.Access.OFF, Apps.Access.FULL}, new String[] {"Off", "Do anything"});
        addRow(AppRef.SMS, new Apps.Access[] {Apps.Access.OFF, Apps.Access.FULL}, new String[] {"Off", "Can text"});
        addRow(AppRef.MESSAGES, new Apps.Access[] {Apps.Access.OFF, Apps.Access.FULL}, new String[] {"Off", "Read and reply"});
        for (AppRef a : apps.installed()) addRow(a, levels, names);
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
