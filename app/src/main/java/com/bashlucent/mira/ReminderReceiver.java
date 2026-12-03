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
