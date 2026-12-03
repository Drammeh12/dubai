package com.bashlucent.mira;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Mira's own reminders: kept encrypted on the phone, rung by Android's alarm service, restored after a restart. */
final class Reminders {
    private Reminders() {}

    static final class Item {
        final int id;
        final long at;
        final String text;

        Item(int id, long at, String text) {
            this.id = id;
            this.at = at;
            this.text = text;
        }
    }

    static synchronized List<Item> all(Context c) {
        List<Item> out = new ArrayList<>();
        try {
            String s = new Store(c).sealed("reminders");
            JSONArray a = s.isEmpty() ? new JSONArray() : new JSONArray(s);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Item(o.getInt("id"), o.getLong("at"), o.getString("text")));
            }
        } catch (JSONException ignored) {
            // treat as empty
        }
        out.sort((x, y) -> Long.compare(x.at, y.at));
        return out;
    }

    private static void save(Context c, List<Item> items) {
        JSONArray a = new JSONArray();
        try {
            for (Item i : items) a.put(new JSONObject().put("id", i.id).put("at", i.at).put("text", i.text));
        } catch (JSONException ignored) {
            // skip
        }
        new Store(c).putSealed("reminders", a.toString());
    }

    static synchronized void add(Context c, long at, String text) {
        List<Item> items = all(c);
        int id = (int) (System.currentTimeMillis() % 1_000_000_000L);
        items.add(new Item(id, at, text));
        save(c, items);
        schedule(c, id, at, text);
    }

    static synchronized void done(Context c, int id) {
        List<Item> items = all(c);
        items.removeIf(i -> i.id == id);
        save(c, items);
    }

    static synchronized void clear(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        for (Item i : all(c)) am.cancel(intent(c, i.id, i.text));
        save(c, new ArrayList<>());
    }

    /** After the phone restarts, Android forgets alarms; set them again. Past ones ring now. */
    static synchronized void rescheduleAll(Context c) {
        long now = System.currentTimeMillis();
        for (Item i : all(c)) schedule(c, i.id, Math.max(i.at, now + 5_000), i.text);
    }

    private static PendingIntent intent(Context c, int id, String text) {
        Intent i = new Intent(c, ReminderReceiver.class)
                .putExtra(ReminderReceiver.EXTRA_ID, id)
                .putExtra(ReminderReceiver.EXTRA_TEXT, text);
        return PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void schedule(Context c, int id, long at, String text) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = intent(c, id, text);
        boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }
}
