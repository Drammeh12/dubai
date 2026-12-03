package com.bashlucent.mira;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/** Settings: your name, smart answers (AI), what Mira remembers, and your reminders. */
public final class SettingsActivity extends Activity {
    private Store store;
    private AndroidMemory memory;
    private LinearLayout col;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        memory = new AndroidMemory(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        col.setPadding(pad, Ui.dp(this, 28), pad, pad);
        scroll.addView(col);
        setContentView(scroll);
        fill();
    }

    private EditText field(String hint, String value, boolean secret) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.MUTED);
        e.setSingleLine(true);
        e.setInputType(secret ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        return e;
    }

    private LinearLayout section(String title, String body) {
        LinearLayout c = Ui.card(this);
        TextView t = Ui.text(this, title, 18, Ui.TEXT);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        c.addView(t);
        if (body != null) c.addView(Ui.text(this, body, 14, Ui.MUTED), Ui.wide(this, 4));
        col.addView(c, Ui.wide(this, 12));
        return c;
    }

    private void fill() {
        col.removeAllViews();
        TextView title = Ui.text(this, "Settings", 28, Ui.TEXT);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        col.addView(title);

        // Your name
        LinearLayout me = section("Your name", "Mira uses it when it speaks or texts for you, like: Saleem is busy right now.");
        EditText name = field("Your name", store.ownerName(), false);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        me.addView(name, Ui.wide(this, 6));
        Button saveName = Ui.button(this, "Save name", true);
        saveName.setOnClickListener(v -> {
            if (!name.getText().toString().trim().isEmpty()) store.setOwnerName(name.getText().toString());
            fill();
        });
        me.addView(saveName, Ui.wide(this, 8));

        // Hey Mira
        boolean wakeOn = store.wakeOn();
        String phrase = Character.toUpperCase(store.wakeGreeting().charAt(0)) + store.wakeGreeting().substring(1) + " Mira";
        LinearLayout wk = section(wakeOn ? "\"" + phrase + "\" is on" : "Wake Mira with your voice",
                "Say \"" + phrase + "\" any time, even when the phone is in your pocket or on another app, and Mira starts "
                        + "listening. The wake engine runs on this phone only: nothing is recorded or sent. It uses a little "
                        + "battery, and Android shows a small notification while it waits.");
        android.widget.Switch wakeSwitch = new android.widget.Switch(this);
        wakeSwitch.setText("Wake with my voice");
        wakeSwitch.setTextColor(Ui.TEXT);
        wakeSwitch.setTextSize(16);
        wakeSwitch.setChecked(wakeOn);
        wakeSwitch.setOnCheckedChangeListener((v, yes) -> {
            store.setWakeOn(yes);
            if (yes) startForegroundService(new android.content.Intent(this, MiraService.class).setAction(MiraService.STANDBY));
            else startService(new android.content.Intent(this, MiraService.class).setAction(MiraService.WAKE_OFF));
            fill();
        });
        wk.addView(wakeSwitch, Ui.wide(this, 8));
        wk.addView(Ui.text(this, "Wake phrase", 13, Ui.MUTED), Ui.wide(this, 10));
        LinearLayout phrases = new LinearLayout(this);
        String[] greetings = {"hey", "hi", "hello"};
        for (int i = 0; i < greetings.length; i++) {
            String g = greetings[i];
            Button b = Ui.button(this, Character.toUpperCase(g.charAt(0)) + g.substring(1) + " Mira", g.equals(store.wakeGreeting()));
            b.setTextSize(13);
            b.setOnClickListener(v -> {
                store.setWakeGreeting(g);
                restartWake();
                fill();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = Ui.dp(this, 6);
            phrases.addView(b, lp);
        }
        wk.addView(phrases, Ui.wide(this, 4));
        wk.addView(Ui.text(this, "How easily Mira wakes", 13, Ui.MUTED), Ui.wide(this, 10));
        LinearLayout sens = new LinearLayout(this);
        Button high = Ui.button(this, "Very easily", store.wakeHigh());
        high.setOnClickListener(v -> {
            store.setWakeHigh(true);
            restartWake();
            fill();
        });
        Button normal = Ui.button(this, "Only my phrase", !store.wakeHigh());
        normal.setOnClickListener(v -> {
            store.setWakeHigh(false);
            restartWake();
            fill();
        });
        LinearLayout.LayoutParams s1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        LinearLayout.LayoutParams s2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        s2.leftMargin = Ui.dp(this, 6);
        sens.addView(high, s1);
        sens.addView(normal, s2);
        wk.addView(sens, Ui.wide(this, 4));
        wk.addView(Ui.text(this, store.wakeHigh()
                ? "Very easily: Mira wakes as soon as it hears hey, hi or hello Mira, even said quickly."
                : "Only my phrase: Mira wakes only for \"" + phrase + "\" said clearly, so it wakes by mistake less often.",
                13, Ui.MUTED), Ui.wide(this, 6));

        // Smart answers
        boolean on = Ai.ready(store);
        LinearLayout ai = section(on ? "Smart answers are on" : "Smart answers",
                "Mira can answer any question (news, maths, advice, translation) using an AI service you choose: OpenAI, Groq, "
                        + "OpenRouter or any OpenAI-compatible service. Your key is encrypted on this phone. Mira sends only your "
                        + "question and the notes you asked it to remember, never your messages, contacts or calls. "
                        + "The AI can only talk; it can't do anything on your phone.");
        EditText url = field("Service address", store.aiUrl(), false);
        EditText model = field("Model name", store.aiModel(), false);
        EditText key = field(on ? "Key saved. Type a new one to replace it" : "API key", "", true);
        ai.addView(Ui.text(this, "Service address", 13, Ui.MUTED), Ui.wide(this, 8));
        ai.addView(url);
        ai.addView(Ui.text(this, "Model", 13, Ui.MUTED), Ui.wide(this, 6));
        ai.addView(model);
        ai.addView(Ui.text(this, "API key", 13, Ui.MUTED), Ui.wide(this, 6));
        ai.addView(key);
        Button saveAi = Ui.button(this, "Save smart answers", true);
        saveAi.setOnClickListener(v -> {
            String u = url.getText().toString().trim();
            if (u.startsWith("https://")) store.putPlain("ai_url", u);
            if (!model.getText().toString().trim().isEmpty()) store.putPlain("ai_model", model.getText().toString().trim());
            if (!key.getText().toString().trim().isEmpty()) store.putSealed("ai_key", key.getText().toString().trim());
            fill();
        });
        ai.addView(saveAi, Ui.wide(this, 8));
        if (on) {
            Button off = Ui.button(this, "Remove key", false);
            off.setOnClickListener(v -> {
                store.putSealed("ai_key", "");
                Ai.forgetConversation();
                fill();
            });
            ai.addView(off, Ui.wide(this, 8));
        }

        // What Mira remembers
        Map<String, String> people = memory.people();
        List<String> notes = memory.notes();
        LinearLayout mem = section("What Mira remembers",
                people.isEmpty() && notes.isEmpty()
                        ? "Nothing yet. Say things like \"my wife is Aisha\" or \"remember my car is at level 2\"."
                        : "Kept encrypted on this phone only. Tap Forget to remove one.");
        for (Map.Entry<String, String> e : people.entrySet()) {
            String role = e.getKey();
            row(mem, "Your " + role + ": " + e.getValue(), () -> memory.forgetPerson(role));
        }
        for (String n : notes) row(mem, n, () -> memory.forgetNote(n));
        if (!people.isEmpty() || !notes.isEmpty()) {
            Button all = Ui.button(this, "Forget everything", false);
            all.setOnClickListener(v -> {
                memory.forgetEverything();
                fill();
            });
            mem.addView(all, Ui.wide(this, 10));
        }

        // Reminders
        List<Reminders.Item> rem = Reminders.all(this);
        LinearLayout r = section("Reminders", rem.isEmpty() ? "No reminders. Say: remind me to call Mum at 5." : null);
        long now = System.currentTimeMillis();
        for (Reminders.Item i : rem) {
            r.addView(Ui.text(this, i.text + ", " + com.bashlucent.mira.core.Times.when(i.at, now, ZoneId.systemDefault()), 15, Ui.TEXT),
                    Ui.wide(this, 6));
        }
        if (!rem.isEmpty()) {
            Button clear = Ui.button(this, "Cancel all reminders", false);
            clear.setOnClickListener(v -> {
                Reminders.clear(this);
                fill();
            });
            r.addView(clear, Ui.wide(this, 10));
        }

        section("Recordings", "Voice recordings are saved in Music, Mira, on this phone. Open them in your Files or music app.");
        section("Quick start", "Swipe down from the top of the screen, tap the pencil to edit your quick settings, "
                + "and drag the Mira button in. Then you can start Mira from anywhere with one tap.");
    }

    private void restartWake() {
        if (!store.wakeOn()) return;
        startService(new android.content.Intent(this, MiraService.class).setAction(MiraService.WAKE_OFF));
        store.setWakeOn(true);
        startForegroundService(new android.content.Intent(this, MiraService.class).setAction(MiraService.STANDBY));
    }

    private void row(LinearLayout parent, String text, Runnable forget) {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(this, text, 15, Ui.TEXT);
        Button b = Ui.button(this, "Forget", false);
        b.setTextSize(12);
        b.setOnClickListener(v -> {
            forget.run();
            fill();
        });
        line.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        line.addView(b);
        parent.addView(line, Ui.wide(this, 6));
    }
}
