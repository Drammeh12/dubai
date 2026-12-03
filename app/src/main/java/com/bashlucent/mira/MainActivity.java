package com.bashlucent.mira;

import android.Manifest;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.bashlucent.mira.core.Apps;
import java.util.ArrayList;
import java.util.List;

/** Home screen: the Mira logo, the orb you tap to talk, a box to type to Mira, setup steps and the activity log. */
public final class MainActivity extends Activity implements Mira.Ui {
    private static final int REQ_PERMISSIONS = 1;
    private static final int REQ_REGISTER = 2;

    private Store store;
    private LinearLayout setup;
    private TextView hello;
    private TextView status;
    private TextView conversation;
    private TextView log;
    private FrameLayout talk;
    private EditText typeBox;
    private boolean showLog;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        store.installId();
        build();
        if (debuggable()) demo(getIntent());
        if (saved == null && ready() && getIntent().getStringExtra("demo_say") == null) talk();
    }

    /** Tapping the Mira icon again starts listening, like opening any assistant. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (debuggable() && demo(intent)) return;
        if (intent.hasCategory(Intent.CATEGORY_LAUNCHER) && ready()) talk();
    }

    private boolean debuggable() {
        return (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    /**
     * Test builds only (never in the app people install): lets the automatic emulator test set up an owner
     * and type commands, because an emulator has no fingerprint or microphone. Returns true if it did something.
     */
    private boolean demo(Intent i) {
        boolean did = false;
        String name = i.getStringExtra("demo_name");
        if (name != null) {
            store.setOwnerName(name);
            store.setOwnerVerified();
            store.setFullControl(true);
            Mira.session.verified(System.currentTimeMillis());
            did = true;
        }
        String say = i.getStringExtra("demo_say");
        if (say != null) {
            startService(new Intent(this, MiraService.class).setAction(MiraService.TYPED).putExtra(MiraService.EXTRA_TEXT, say));
            did = true;
        }
        if (i.getBooleanExtra("demo_wake", false)) {
            store.setWakeOn(true);
            startForegroundService(new Intent(this, MiraService.class).setAction(MiraService.STANDBY));
            did = true;
        }
        String open = i.getStringExtra("demo_open");
        if ("access".equals(open)) startActivity(new Intent(this, AppAccessActivity.class));
        if ("settings".equals(open)) startActivity(new Intent(this, SettingsActivity.class));
        if ("orb".equals(open)) {
            Overlay.get(this).show();
            Overlay.get(this).set("Listening...");
        }
        if ("log".equals(open)) {
            showLog = true;
            refresh();
        }
        return did || open != null;
    }

    private void build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        col.setPadding(pad, Ui.dp(this, 20), pad, pad);
        scroll.addView(col);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.mira_logo);
        logo.setAdjustViewBounds(true);
        logo.setContentDescription("Mira");
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(Ui.dp(this, 200), LinearLayout.LayoutParams.WRAP_CONTENT);
        logoLp.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(logo, logoLp);

        hello = Ui.text(this, "", 16, Ui.MUTED);
        hello.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(hello, Ui.wide(this, 2));

        setup = new LinearLayout(this);
        setup.setOrientation(LinearLayout.VERTICAL);
        col.addView(setup, Ui.wide(this, 4));

        // The orb: tap it and talk. It turns while Mira is listening.
        talk = new FrameLayout(this);
        talk.addView(new OrbView(this), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        talk.setOnClickListener(v -> talk());
        talk.setContentDescription("Tap to talk to Mira");
        talk.setClickable(true);
        int size = Ui.dp(this, 190);
        LinearLayout.LayoutParams orbLp = new LinearLayout.LayoutParams(size, size);
        orbLp.gravity = Gravity.CENTER_HORIZONTAL;
        orbLp.topMargin = Ui.dp(this, 12);
        col.addView(talk, orbLp);

        status = Ui.text(this, "", 15, Ui.MUTED);
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(status, Ui.wide(this, 4));

        LinearLayout typeRow = new LinearLayout(this);
        typeRow.setGravity(Gravity.CENTER_VERTICAL);
        typeBox = new EditText(this);
        typeBox.setHint("Or type to Mira");
        typeBox.setTextColor(Ui.TEXT);
        typeBox.setHintTextColor(Ui.MUTED);
        typeBox.setSingleLine(true);
        typeBox.setImeOptions(EditorInfo.IME_ACTION_SEND);
        typeBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        typeBox.setBackground(Ui.rounded(Ui.CARD, Ui.ACCENT, 14, this));
        typeBox.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        typeBox.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_SEND || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                sendTyped();
                return true;
            }
            return false;
        });
        Button send = Ui.button(this, "Send", true);
        send.setOnClickListener(v -> sendTyped());
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        sendLp.leftMargin = Ui.dp(this, 8);
        typeRow.addView(typeBox, boxLp);
        typeRow.addView(send, sendLp);
        LinearLayout talkCard = Ui.card(this);
        conversation = Ui.text(this, "", 15, Ui.TEXT);
        talkCard.addView(conversation);
        col.addView(talkCard, Ui.wide(this, 10));
        col.addView(typeRow, Ui.wide(this, 10));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button access = Ui.button(this, "App Access", false);
        access.setOnClickListener(v -> startActivity(new Intent(this, AppAccessActivity.class)));
        Button settings = Ui.button(this, "Settings", false);
        settings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        Button logBtn = Ui.button(this, "Activity", false);
        logBtn.setOnClickListener(v -> {
            showLog = !showLog;
            refresh();
        });
        for (int i = 0; i < 3; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = Ui.dp(this, 8);
            row.addView(i == 0 ? access : i == 1 ? settings : logBtn, lp);
        }
        col.addView(row, Ui.wide(this, 14));

        log = Ui.text(this, "", 13, Ui.MUTED);
        log.setOnLongClickListener(v -> {
            store.clearLog();
            refresh();
            return true;
        });
        col.addView(log, Ui.wide(this, 10));

        TextView id = Ui.text(this, "Mira by Bash Lucent. Installation " + store.installId().substring(0, 8), 12, Ui.MUTED);
        id.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(id, Ui.wide(this, 24));

        setContentView(scroll);
    }

    private void sendTyped() {
        String t = typeBox.getText().toString().trim();
        if (t.isEmpty()) return;
        if (store.ownerName().isEmpty() || !store.ownerVerified()) {
            Mira.line("Mira: Finish the setup steps above first.");
            return;
        }
        typeBox.setText("");
        startService(new Intent(this, MiraService.class).setAction(MiraService.TYPED).putExtra(MiraService.EXTRA_TEXT, t));
    }

    @Override
    protected void onResume() {
        super.onResume();
        Mira.ui = this;
        refresh();
        // Make sure "Hey Mira" is waiting (Android may have stopped it, for example after a restart).
        if (store.wakeOn() && ready()) {
            try {
                startForegroundService(new Intent(this, MiraService.class).setAction(MiraService.STANDBY));
            } catch (RuntimeException ignored) {
                // Android refused; it will be tried again next time
            }
        }
    }

    @Override
    protected void onPause() {
        Mira.ui = null;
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
        startForegroundService(new Intent(this, MiraService.class).setAction(MiraService.START));
    }

    private void refresh() {
        String name = store.ownerName();
        hello.setText(name.isEmpty() ? "Your personal assistant" : "Hello, " + name + ". Tap the orb and talk.");
        buildSetup();
        boolean ok = ready();
        talk.setAlpha(ok ? 1f : 0.4f);
        refreshLive();
        if (showLog) {
            List<String> lines = store.logLines();
            log.setText(lines.isEmpty() ? "Nothing yet. Everything Mira does will be listed here."
                    : String.join("\n", lines) + "\n\nPress and hold this list to clear it.");
            log.setVisibility(TextView.VISIBLE);
        } else {
            log.setVisibility(TextView.GONE);
        }
    }

    private void refreshLive() {
        status.setText(Mira.status());
        List<String> lines = Mira.lines();
        conversation.setText(lines.isEmpty()
                ? "Try: \"Call my wife\", \"Read my messages\", \"Remind me to call Mum at 5\", \"Tell John I'm on my way\", or \"What can you do?\""
                : String.join("\n", lines.subList(Math.max(0, lines.size() - 6), lines.size())));
    }

    /** Shows only the setup steps that are not done yet. */
    private void buildSetup() {
        setup.removeAllViews();
        if (store.ownerName().isEmpty()) {
            LinearLayout c = step("Step 1: your name", "So Mira knows what to call you.");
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
                            + "Mira only reads a contact when you ask for someone.");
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
                    "Lets the Mira orb stay at the top of the screen while WhatsApp or another app is open, "
                            + "so Mira can keep listening and finish the task.");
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
                        "Mira uses your phone's fingerprint, face or PIN to know it's you. Set a screen lock first.");
                Button b = Ui.button(this, "Open security settings", true);
                b.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)));
                c.addView(b, Ui.wide(this, 8));
                return;
            }
            LinearLayout c = step("Step 4: confirm you're the owner",
                    "Before Mira calls or sends a message, it asks for your fingerprint, face or phone lock. "
                            + "Mira never sees them; Android only says yes or no.");
            Button b = Ui.button(this, "Verify it's me", true);
            b.setOnClickListener(v -> startActivityForResult(new Intent(this, AuthActivity.class)
                    .putExtra(AuthActivity.EXTRA_PURPOSE, AuthActivity.PURPOSE_REGISTER), REQ_REGISTER));
            c.addView(b, Ui.wide(this, 8));
            return;
        }
        if (!Voice.available(this)) {
            step("Speech recognition missing",
                    "This phone has no speech recognition service. Install or update the Google app, then come back. "
                            + "You can still type to Mira below.");
            return;
        }
        if (!anyAppAllowed()) {
            LinearLayout c = step("Last step: App Access",
                    "Every app starts switched off. Turn on Full control so Mira can do anything you ask, or choose app by app.");
            Button b = Ui.button(this, "Open App Access", true);
            b.setOnClickListener(v -> startActivity(new Intent(this, AppAccessActivity.class)));
            c.addView(b, Ui.wide(this, 8));
            return;
        }
        if (!store.wakeOn() && ready()) {
            LinearLayout c = step("Wake Mira with your voice",
                    "Say \"Hey Mira\" any time, even from your pocket, and Mira starts listening. It runs on this phone only.");
            Button b = Ui.button(this, "Turn on Hey Mira", true);
            b.setOnClickListener(v -> {
                store.setWakeOn(true);
                startForegroundService(new Intent(this, MiraService.class).setAction(MiraService.STANDBY));
                refresh();
            });
            c.addView(b, Ui.wide(this, 8));
            return;
        }
        String[] callPerms = {Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG,
            Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.SEND_SMS};
        boolean missing = false;
        for (String p : callPerms) if (!granted(p)) missing = true;
        if (store.callHelp() && missing) {
            LinearLayout c = step("Help with calls",
                    "So Mira can say who is calling, pick or decline calls, and text \"I'm busy\" for you.");
            Button b = Ui.button(this, "Allow", true);
            b.setOnClickListener(v -> requestPermissions(callPerms, REQ_PERMISSIONS));
            c.addView(b, Ui.wide(this, 8));
        }
    }

    private boolean anyAppAllowed() {
        if (store.fullControl()) return true;
        if (store.access(com.bashlucent.mira.core.AppRef.CALLS.pkg) != Apps.Access.OFF) return true;
        for (com.bashlucent.mira.core.AppRef a : new AndroidApps(this).installed()) {
            if (store.access(a.pkg) != Apps.Access.OFF) return true;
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
