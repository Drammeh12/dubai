package com.bashlucent.mira;

import android.content.Context;
import com.bashlucent.mira.core.Contact;
import com.bashlucent.mira.core.Memory;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Personal memory kept on the phone, encrypted with the Android Keystore key. Never leaves the phone. */
final class AndroidMemory implements Memory {
    private final Store store;

    AndroidMemory(Context c) {
        store = new Store(c);
    }

    private JSONObject peopleJson() {
        try {
            String s = store.sealed("mem_people");
            return s.isEmpty() ? new JSONObject() : new JSONObject(s);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private JSONArray notesJson() {
        try {
            String s = store.sealed("mem_notes");
            return s.isEmpty() ? new JSONArray() : new JSONArray(s);
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private static String key(String role) {
        return role.trim().toLowerCase(Locale.ROOT);
    }

    @Override
    public synchronized Contact person(String role) {
        JSONObject p = peopleJson().optJSONObject(key(role));
        return p == null ? null : new Contact(p.optString("name"), p.optString("number"));
    }

    @Override
    public synchronized void rememberPerson(String role, Contact c) {
        try {
            JSONObject all = peopleJson();
            all.put(key(role), new JSONObject().put("name", c.name).put("number", c.number));
            store.putSealed("mem_people", all.toString());
        } catch (JSONException ignored) {
            // nothing saved
        }
    }

    @Override
    public synchronized boolean forgetPerson(String role) {
        JSONObject all = peopleJson();
        if (all.remove(key(role)) == null) return false;
        store.putSealed("mem_people", all.toString());
        return true;
    }

    @Override
    public synchronized Map<String, String> people() {
        Map<String, String> out = new LinkedHashMap<>();
        JSONObject all = peopleJson();
        Iterator<String> it = all.keys();
        while (it.hasNext()) {
            String k = it.next();
            JSONObject p = all.optJSONObject(k);
            if (p != null) out.put(k, p.optString("name"));
        }
        return out;
    }

    @Override
    public synchronized List<String> notes() {
        JSONArray a = notesJson();
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    @Override
    public synchronized void addNote(String note) {
        JSONArray a = notesJson();
        a.put(note);
        while (a.length() > 100) a.remove(0);
        store.putSealed("mem_notes", a.toString());
    }

    @Override
    public synchronized boolean forgetNote(String words) {
        String w = words.toLowerCase(Locale.ROOT);
        JSONArray a = notesJson();
        JSONArray kept = new JSONArray();
        boolean removed = false;
        for (int i = 0; i < a.length(); i++) {
            String n = a.optString(i);
            if (n.toLowerCase(Locale.ROOT).contains(w)) removed = true;
            else kept.put(n);
        }
        if (removed) store.putSealed("mem_notes", kept.toString());
        return removed;
    }

    synchronized void forgetEverything() {
        store.putSealed("mem_people", "");
        store.putSealed("mem_notes", "");
    }
}
