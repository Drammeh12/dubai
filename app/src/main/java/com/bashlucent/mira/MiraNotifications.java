package com.bashlucent.mira;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.RemoteInput;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lets Mira read new messages and emails out loud, and reply through the notification itself
 * (the same way a smartwatch replies). Messages are kept in memory only, never saved or sent anywhere.
 */
public final class MiraNotifications extends NotificationListenerService {
    static final class Msg {
        final String key;
        final String pkg;
        final String app;
        final String from;
        final String text;
        final boolean email;
        final Notification.Action reply;

        Msg(String key, String pkg, String app, String from, String text, boolean email, Notification.Action reply) {
            this.key = key;
            this.pkg = pkg;
            this.app = app;
            this.from = from;
            this.text = text;
            this.email = email;
            this.reply = reply;
        }
    }

    private static final Set<String> EMAIL = new HashSet<>(Arrays.asList(
            "com.google.android.gm", "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail",
            "com.samsung.android.email.provider", "ch.protonmail.android", "com.google.android.gm.lite"));
    private static final Set<String> CHAT = new HashSet<>(Arrays.asList(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.google.android.apps.messaging",
            "com.samsung.android.messaging", "com.android.mms", "com.facebook.orca", "com.instagram.android",
            "com.snapchat.android", "com.twitter.android", "com.linkedin.android", "com.truecaller", "com.imo.android.imoim",
            "com.Slack", "com.microsoft.teams", "org.thoughtcrime.securesms"));

    private static final List<Msg> recent = new ArrayList<>();

    static boolean enabled(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        return nm.isNotificationListenerAccessGranted(new ComponentName(c, MiraNotifications.class));
    }

    @Override
    public void onListenerConnected() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) for (StatusBarNotification sbn : active) add(sbn);
        } catch (RuntimeException ignored) {
            // nothing to load
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        add(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        synchronized (recent) {
            recent.removeIf(m -> m.key.equals(sbn.getKey()));
        }
    }

    private void add(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (pkg.equals(getPackageName())) return;
        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        boolean email = EMAIL.contains(pkg) || Notification.CATEGORY_EMAIL.equals(n.category);
        boolean chat = CHAT.contains(pkg) || Notification.CATEGORY_MESSAGE.equals(n.category);
        if (!email && !chat) return;

        Bundle x = n.extras;
        CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (text == null) text = x.getCharSequence(Notification.EXTRA_TEXT);
        Parcelable[] msgs = x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            CharSequence t = last.getCharSequence("text");
            if (t != null) text = t;
        }
        if (title == null || text == null) return;

        Notification.Action reply = null;
        if (n.actions != null) {
            for (Notification.Action a : n.actions) {
                RemoteInput[] ri = a.getRemoteInputs();
                if (ri != null && ri.length > 0) {
                    reply = a;
                    break;
                }
            }
        }
        String app = pkg;
        try {
            PackageManager pm = getPackageManager();
            app = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (PackageManager.NameNotFoundException ignored) {
            // keep the package name
        }
        Msg m = new Msg(sbn.getKey(), pkg, app, title.toString(), text.toString(), email, reply);
        synchronized (recent) {
            recent.removeIf(o -> o.key.equals(m.key));
            recent.add(0, m);
            while (recent.size() > 40) recent.remove(recent.size() - 1);
        }
    }

    private static boolean sameName(String a, String b) {
        String x = a.toLowerCase(Locale.ROOT);
        String y = b.toLowerCase(Locale.ROOT);
        return x.contains(y) || y.contains(x);
    }

    /** Newest first. kind: "email" or "messages"; from: part of a sender's name, or null. */
    static List<Msg> find(boolean email, String from) {
        List<Msg> out = new ArrayList<>();
        synchronized (recent) {
            for (Msg m : recent) {
                if (m.email != email) continue;
                if (from != null && !sameName(m.from, from)) continue;
                out.add(m);
            }
        }
        return out;
    }

    /** Replies through the newest notification from this person. Null when sent; otherwise why not. */
    static String reply(Context c, String toName, String text) {
        Msg target = null;
        synchronized (recent) {
            for (Msg m : recent) {
                if (!m.email && m.reply != null && sameName(m.from, toName)) {
                    target = m;
                    break;
                }
            }
        }
        if (target == null) return "I can't find a new message from " + toName + " to reply to. Say: tell " + toName + ", then your message.";
        RemoteInput[] inputs = target.reply.getRemoteInputs();
        Intent i = new Intent();
        Bundle b = new Bundle();
        for (RemoteInput ri : inputs) b.putCharSequence(ri.getResultKey(), text);
        RemoteInput.addResultsToIntent(inputs, i, b);
        try {
            target.reply.actionIntent.send(c, 0, i);
            return null;
        } catch (android.app.PendingIntent.CanceledException e) {
            return "That message is no longer there to reply to.";
        }
    }
}
