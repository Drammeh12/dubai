package com.bashlucent.mira;

import android.content.Context;
import android.content.SharedPreferences;
import com.bashlucent.mira.core.Apps;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** What Mira keeps on the phone: installation ID, owner, App Access choices and the activity log (encrypted). */
final class Store {
    private static final int LOG_MAX = 200;
    private final SharedPreferences p;

    Store(Context c) {
        p = c.getApplicationContext().getSharedPreferences("mira", Context.MODE_PRIVATE);
    }

    /** A random ID made once per installation. It identifies this Mira, never the person. */
    String installId() {
        String id = p.getString("install_id", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            p.edit().putString("install_id", id).apply();
        }
        return id;
    }

    String ownerName() {
        return p.getString("owner_name", "");
    }

    void setOwnerName(String name) {
        p.edit().putString("owner_name", name.trim()).apply();
    }

    boolean ownerVerified() {
        return p.getBoolean("owner_verified", false);
    }

    void setOwnerVerified() {
        p.edit().putBoolean("owner_verified", true).putLong("owner_verified_at", System.currentTimeMillis()).apply();
    }

    /** Help with incoming calls: when the phone rings, Mira pops up and listens. On unless the owner turns it off. */
    boolean callHelp() {
        return p.getBoolean("call_help", true);
    }

    void setCallHelp(boolean on) {
        p.edit().putBoolean("call_help", on).apply();
    }

    /** "Hey Mira": always listening on the phone for the wake phrase. */
    boolean wakeOn() {
        return p.getBoolean("wake_on", false);
    }

    void setWakeOn(boolean on) {
        p.edit().putBoolean("wake_on", on).apply();
    }

    /** "hey", "hi" or "hello": which greeting wakes Mira. */
    String wakeGreeting() {
        return p.getString("wake_greeting", "hey");
    }

    void setWakeGreeting(String g) {
        p.edit().putString("wake_greeting", g).apply();
    }

    /** High: Mira wakes as soon as it hears the phrase, and accepts any greeting. Normal: only your chosen phrase, said clearly. */
    boolean wakeHigh() {
        return p.getBoolean("wake_high", true);
    }

    void setWakeHigh(boolean high) {
        p.edit().putBoolean("wake_high", high).apply();
    }

    /** Full control: Mira may do anything it can, in every app, without setting apps one by one. */
    boolean fullControl() {
        return p.getBoolean("full_control", false);
    }

    void setFullControl(boolean on) {
        p.edit().putBoolean("full_control", on).apply();
    }

    Apps.Access access(String pkg) {
        String v = p.getString("access_" + pkg, null);
        if (v == null) return Apps.Access.OFF;
        try {
            return Apps.Access.valueOf(v);
        } catch (IllegalArgumentException e) {
            return Apps.Access.OFF;
        }
    }

    void setAccess(String pkg, Apps.Access a) {
        p.edit().putString("access_" + pkg, a.name()).apply();
    }

    /** Encrypted value (Android Keystore), or "" when not set. */
    String sealed(String key) {
        String v = Crypto.open(p.getString(key, null));
        return v == null ? "" : v;
    }

    void putSealed(String key, String value) {
        if (value == null || value.isEmpty()) p.edit().remove(key).apply();
        else p.edit().putString(key, Crypto.seal(value)).apply();
    }

    String plain(String key, String fallback) {
        return p.getString(key, fallback);
    }

    void putPlain(String key, String value) {
        p.edit().putString(key, value).apply();
    }

    /** Smart answers: any OpenAI-compatible service (OpenAI, Groq, OpenRouter, Together...). */
    String aiUrl() {
        return plain("ai_url", "https://api.openai.com/v1");
    }

    String aiModel() {
        return plain("ai_model", "gpt-4o-mini");
    }

    String aiKey() {
        return sealed("ai_key");
    }

    synchronized void log(String what) {
        List<String> l = logLines();
        String when = new SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(new Date());
        l.add(0, when + "   " + what);
        while (l.size() > LOG_MAX) l.remove(l.size() - 1);
        p.edit().putString("log", Crypto.seal(String.join("\n", l))).apply();
    }

    synchronized List<String> logLines() {
        String plain = Crypto.open(p.getString("log", null));
        if (plain == null || plain.isEmpty()) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(plain.split("\n")));
    }

    synchronized void clearLog() {
        p.edit().remove("log").apply();
    }
}
