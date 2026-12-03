package com.bashlucent.pa;

import android.Manifest;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Home screen: setup steps, the talk button, the conversation, and the activity log. */
public final class MainActivity extends Activity implements PA.Ui {
    private static final int REQ_PERMISSIONS = 1;
    private static final int REQ_REGISTER = 2;

    private Store store;
    private LinearLayout setup;
    private TextView hello;
    private TextView status;
    private TextView conversation;
    private TextView log;
    private Button talk;
    private boolean showLog;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        store.installId();
        build();
        if (saved == null && ready()) talk();
    }

    private void build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        col.setPadding(pad, Ui.dp(this, 28), pad, pad);
        scroll.addView(col);

        TextView title = Ui.text(this, "P.A.", 34, Ui.TEXT);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        col.addView(title);
        hello = Ui.text(this, "", 16, Ui.MUTED);
        col.addView(hello);

        setup = new LinearLayout(this);
        setup.setOrientation(LinearLayout.VERTICAL);
        col.addView(setup, Ui.wide(this, 8));

        talk = new Button(this);
        talk.setText("Tap to talk");
        talk.setAllCaps(false);
        talk.setTextSize(18);
        talk.setTextColor(Color.WHITE);
        GradientDrawable orb = new GradientDrawable();
        orb.setShape(GradientDrawable.OVAL);
        orb.setColor(Ui.ACCENT);
        orb.setStroke(Ui.dp(this, 6), Color.parseColor("#2B4FA8"));
        talk.setBackground(orb);
        talk.setOnClickListener(v -> talk());
        int size = Ui.dp(this, 170);
        LinearLayout.LayoutParams orbLp = new LinearLayout.LayoutParams(size, size);
        orbLp.gravity = Gravity.CENTER_HORIZONTAL;
        orbLp.topMargin = Ui.dp(this, 24);
        col.addView(talk, orbLp);

        status = Ui.text(this, "", 15, Ui.MUTED);
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(status, Ui.wide(this, 12));

        LinearLayout talkCard = Ui.card(this);
        conversation = Ui.text(this, "", 15, Ui.TEXT);
        talkCard.addView(conversation);
        col.addView(talkCard, Ui.wide(this, 16));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button access = Ui.button(this, "App Access", false);
        access.setOnClickListener(v -> startActivity(new Intent(this, AppAccessActivity.class)));
        Button logBtn = Ui.button(this, "Activity log", false);
        logBtn.setOnClickListener(v -> {
            showLog = !showLog;
            refresh();
        });
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        half2.leftMargin = Ui.dp(this, 10);
        row.addView(access, half);
        row.addView(logBtn, half2);
        col.addView(row, Ui.wide(this, 16));

        log = Ui.text(this, "", 13, Ui.MUTED);
        log.setOnLongClickListener(v -> {
            store.clearLog();
            refresh();
            return true;
        });
        col.addView(log, Ui.wide(this, 10));

        TextView id = Ui.text(this, "Installation ID " + store.installId().substring(0, 8), 12, Ui.MUTED);
        id.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(id, Ui.wide(this, 24));

        setContentView(scroll);
    }

    /** Tapping the P.A. icon again starts listening, like opening any assistant. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.hasCategory(Intent.CATEGORY_LAUNCHER) && ready()) talk();
    }

    @Override
    protected void onResume() {
        super.onResume();
        PA.ui = this;
        refresh();
    }

    @Override
    protected void onPause() {
        PA.ui = null;
        super.onPause();
    }

    @Override
    public void changed() {
        runOnUiThread(this::refreshLive);
    }

    private boolean granted(String p) {
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean ready() {
        return !store.ownerName().isEmpty()
                && granted(Manifest.permission.RECORD_AUDIO)
                && granted(Manifest.permission.READ_CONTACTS)
                && Overlay.allowed(this)
                && store.ownerVerified()
                && Voice.available(this);
    }

    private void talk() {
        if (!ready()) {
            refresh();
            return;
        }
        startForegroundService(new Intent(this, PAService.class).setAction(PAService.START));
    }

    private void refresh() {
        String name = store.ownerName();
        hello.setText(name.isEmpty() ? "Your personal assistant" : "Hello, " + name);
        buildSetup();
        boolean ok = ready();
        talk.setEnabled(ok);
        talk.setAlpha(ok ? 1f : 0.35f);
        refreshLive();
        if (showLog) {
            List<String> lines = store.logLines();
            log.setText(lines.isEmpty() ? "Nothing yet. Everything P.A. does will be listed here."
                    : String.join("\n", lines) + "\n\nPress and hold this list to clear it.");
            log.setVisibility(TextView.VISIBLE);
        } else {
            log.setVisibility(TextView.GONE);
        }
    }

    private void refreshLive() {
        status.setText(PA.status());
        List<String> lines = PA.lines();
        conversation.setText(lines.isEmpty()
                ? "Try: \"Open WhatsApp\", then \"Find John\", then \"Tell him I'll call him later\"."
                : String.join("\n", lines.subList(Math.max(0, lines.size() - 12), lines.size())));
    }

    /** Shows only the setup steps that are not done yet. */
    private void buildSetup() {
        setup.removeAllViews();
        if (store.ownerName().isEmpty()) {
            LinearLayout c = step("Step 1: your name", "So P.A. knows what to call you.");
            EditText in = new EditText(this);
            in.setHint("Your first name");
            in.setTextColor(Ui.TEXT);
            in.setHintTextColor(Ui.MUTED);
            in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            c.addView(in, Ui.wide(this, 6));
            Button save = Ui.button(this, "Save", true);
            save.setOnClickListener(v -> {
                if (in.getText().toString().trim().isEmpty()) return;
                store.setOwnerName(in.getText().toString());
                refresh();
            });
            c.addView(save, Ui.wide(this, 8));
            return; // one step at a time
        }
        if (!granted(Manifest.permission.RECORD_AUDIO) || !granted(Manifest.permission.READ_CONTACTS)) {
            LinearLayout c = step("Step 2: permissions",
                    "Microphone to hear you, contacts to find people, phone to place, answer and end calls, "
                            + "call log to see who is calling, and SMS to text \"I'm busy\" replies. "
                            + "P.A. only reads a contact when you ask for someone.");
            Button b = Ui.button(this, "Allow", true);
            b.setOnClickListener(v -> {
                List<String> p = new ArrayList<>();
                p.add(Manifest.permission.RECORD_AUDIO);
                p.add(Manifest.permission.READ_CONTACTS);
                p.add(Manifest.permission.CALL_PHONE);
                p.add(Manifest.permission.ANSWER_PHONE_CALLS);
                p.add(Manifest.permission.READ_PHONE_STATE);
                p.add(Manifest.permission.READ_CALL_LOG);
                p.add(Manifest.permission.SEND_SMS);
                if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS);
                requestPermissions(p.toArray(new String[0]), REQ_PERMISSIONS);
            });
            c.addView(b, Ui.wide(this, 8));
            return;
        }
        if (!Overlay.allowed(this)) {
            LinearLayout c = step("Step 3: show over other apps",
                    "Lets P.A. keep a small bubble on screen while WhatsApp or another app is open, "
                            + "so it can keep listening and finish the task.");
            Button b = Ui.button(this, "Open setting", true);
            b.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()))));
            c.addView(b, Ui.wide(this, 8));
            return;
        }
        if (!store.ownerVerified()) {
            KeyguardManager km = getSystemService(KeyguardManager.class);
            if (!km.isDeviceSecure()) {
                LinearLayout c = step("Step 4: set a screen lock",
                        "P.A. uses your phone's fingerprint, face or PIN to know it's you. Set a screen lock first.");
                Button b = Ui.button(this, "Open security settings", true);
                b.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)));
                c.addView(b, Ui.wide(this, 8));
                return;
            }
            LinearLayout c = step("Step 4: confirm you're the owner",
                    "Before P.A. calls or sends a message, it asks for your fingerprint, face or phone lock. "
                            + "P.A. never sees them; Android only says yes or no.");
            Button b = Ui.button(this, "Verify it's me", true);
            b.setOnClickListener(v -> startActivityForResult(new Intent(this, AuthActivity.class)
                    .putExtra(AuthActivity.EXTRA_PURPOSE, AuthActivity.PURPOSE_REGISTER), REQ_REGISTER));
            c.addView(b, Ui.wide(this, 8));
            return;
        }
        if (!Voice.available(this)) {
            step("Speech recognition missing",
                    "This phone has no speech recognition service. Install or update the Google app, then come back.");
            return;
        }
        if (!anyAppAllowed()) {
            LinearLayout c = step("Last step: App Access",
                    "Every app starts switched off. Turn on Full control so P.A. can do anything you ask, or choose app by app.");
            Button b = Ui.button(this, "Open App Access", true);
            b.setOnClickListener(v -> startActivity(new Intent(this, AppAccessActivity.class)));
            c.addView(b, Ui.wide(this, 8));
            return;
        }
        String[] callPerms = {Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG,
            Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.SEND_SMS};
        boolean missing = false;
        for (String p : callPerms) if (!granted(p)) missing = true;
        if (store.callHelp() && missing) {
            LinearLayout c = step("Help with calls",
                    "So P.A. can say who is calling, pick or decline calls, and text \"I'm busy\" for you.");
            Button b = Ui.button(this, "Allow", true);
            b.setOnClickListener(v -> requestPermissions(callPerms, REQ_PERMISSIONS));
            c.addView(b, Ui.wide(this, 8));
        }
    }

    private boolean anyAppAllowed() {
        if (store.fullControl()) return true;
        if (store.access(com.bashlucent.pa.core.AppRef.CALLS.pkg) != com.bashlucent.pa.core.Apps.Access.OFF) return true;
        for (com.bashlucent.pa.core.AppRef a : new AndroidApps(this).installed()) {
            if (store.access(a.pkg) != com.bashlucent.pa.core.Apps.Access.OFF) return true;
        }
        return false;
    }

    private LinearLayout step(String title, String body) {
        LinearLayout c = Ui.card(this);
        TextView t = Ui.text(this, title, 17, Ui.WARN);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        c.addView(t);
        c.addView(Ui.text(this, body, 14, Ui.MUTED), Ui.wide(this, 4));
        setup.addView(c, Ui.wide(this, 12));
        return c;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        refresh();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        refresh();
    }
}
