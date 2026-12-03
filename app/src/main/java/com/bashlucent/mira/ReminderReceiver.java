package com.bashlucent.mira;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Rings a reminder: a high-priority notification that says what to do. Also restores reminders after a restart. */
public final class ReminderReceiver extends BroadcastReceiver {
    static final String EXTRA_ID = "id";
    static final String EXTRA_TEXT = "text";
    private static final String CHANNEL = "mira-reminders";

    @Override
    public void onReceive(Context c, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            Reminders.rescheduleAll(c);
            Store store = new Store(c);
            if (store.wakeOn()) {
                // Android doesn't let an app start the microphone by itself after a restart: one tap turns it back on.
                NotificationManager nm = c.getSystemService(NotificationManager.class);
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH));
                PendingIntent on = PendingIntent.getActivity(c, 7, new Intent(c, ListenActivity.class)
                        .putExtra(ListenActivity.EXTRA_STANDBY, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_IMMUTABLE);
                String g = store.wakeGreeting();
                nm.notify(7, new Notification.Builder(c, CHANNEL)
                        .setSmallIcon(R.drawable.ic_mic)
                        .setContentTitle("Tap to turn " + Character.toUpperCase(g.charAt(0)) + g.substring(1) + " Mira back on")
                        .setContentText("Your phone restarted.")
                        .setContentIntent(on)
                        .setAutoCancel(true)
                        .build());
            }
            return;
        }
        int id = intent.getIntExtra(EXTRA_ID, 0);
        String text = intent.getStringExtra(EXTRA_TEXT);
        if (text == null) return;
        Reminders.done(c, id);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH);
        ch.enableVibration(true);
        nm.createNotificationChannel(ch);
        PendingIntent open = PendingIntent.getActivity(c, id, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        String line = Character.toUpperCase(text.charAt(0)) + text.substring(1);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle("Mira reminder")
                .setContentText(line)
                .setStyle(new Notification.BigTextStyle().bigText(line))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        nm.notify(id, n);
        new Store(c).log("Reminded: " + text);
    }
}
