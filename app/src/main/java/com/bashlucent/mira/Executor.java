package com.bashlucent.mira;

import android.Manifest;
import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.provider.AlarmClock;
import android.provider.CallLog;
import android.provider.MediaStore;
import android.provider.Settings;
import com.bashlucent.mira.core.Contact;
import com.bashlucent.mira.core.Times;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import android.telecom.TelecomManager;
import android.telephony.SmsManager;
import android.os.Build;
import com.bashlucent.mira.core.Action;

/**
 * Device Control and Application Integration: carries out an Action on the phone.
 * Returns null when it worked, or a short sentence saying what went wrong.
 */
final class Executor {
    private final Context ctx;

    Executor(Context ctx) {
        this.ctx = ctx;
    }

    String run(Action a) {
        try {
            switch (a.type) {
                case TORCH_ON:
                    return torch(true);
                case TORCH_OFF:
                    return torch(false);
                case OPEN_APP:
                    return openApp(a);
                case CALL:
                    return call(a);
                case END_CALL:
                    return endCall();
                case ANSWER_CALL:
                    return answerCall();
                case BUSY_REPLY:
                    return busyReply(a);
                case WHATSAPP_MESSAGE:
                    return whatsapp(a);
                case SMS_MESSAGE:
                    return sms(a.contact.number, a.text);
                case WEB_SEARCH:
                    return search(a.text);
                case CAMERA:
                    return start(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "I couldn't open the camera.");
                case CALL_BACK:
                    return callBack();
                case REPLY:
                    if (!MiraNotifications.enabled(ctx)) return notificationsOff();
                    return MiraNotifications.reply(ctx, a.extra, a.text);
                case ALARM:
                    return start(new Intent(AlarmClock.ACTION_SET_ALARM)
                            .putExtra(AlarmClock.EXTRA_HOUR, (int) (a.when / 60))
                            .putExtra(AlarmClock.EXTRA_MINUTES, (int) (a.when % 60))
                            .putExtra(AlarmClock.EXTRA_MESSAGE, "Mira")
                            .putExtra(AlarmClock.EXTRA_SKIP_UI, true), "This phone has no alarm app I can use.");
                case TIMER:
                    return start(new Intent(AlarmClock.ACTION_SET_TIMER)
                            .putExtra(AlarmClock.EXTRA_LENGTH, (int) a.when)
                            .putExtra(AlarmClock.EXTRA_MESSAGE, "Mira")
                            .putExtra(AlarmClock.EXTRA_SKIP_UI, true), "This phone has no timer app I can use.");
                case REMINDER:
                    Reminders.add(ctx, a.when, a.text);
                    return null;
                case CLEAR_REMINDERS:
                    Reminders.clear(ctx);
                    return null;
                case VOLUME:
                    return volume(a.extra);
                case RINGER:
                    return ringer(a.extra);
                case NAVIGATE:
                    return navigate(a.text);
                case PLAY:
                    return play(a.text, a.extra);
                case SETTINGS:
                    return settings(a.extra);
                case PHONE:
                    return MiraAccess.global(a.extra);
                default:
                    return "I can't do that yet.";
            }
        } catch (SecurityException e) {
            return "Android blocked that. Open Mira and check its permissions.";
        } catch (Exception e) {
            return "Something went wrong, so I couldn't do that.";
        }
    }

    private String torch(boolean on) throws Exception {
        CameraManager cm = ctx.getSystemService(CameraManager.class);
        for (String id : cm.getCameraIdList()) {
            Boolean flash = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (Boolean.TRUE.equals(flash)) {
                cm.setTorchMode(id, on);
                return null;
            }
        }
        return "This phone has no torch I can use.";
    }

    private String openApp(Action a) {
        Intent i = ctx.getPackageManager().getLaunchIntentForPackage(a.app.pkg);
        if (i == null) return "I couldn't open " + a.app.label + ".";
        return start(i, "I couldn't open " + a.app.label + ".");
    }

    String call(Action a) {
        Uri tel = Uri.fromParts("tel", a.contact.number, null);
        boolean canCall = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        // Without the call permission, the dialler opens with the number and you tap call.
        Intent i = new Intent(canCall ? Intent.ACTION_CALL : Intent.ACTION_DIAL, tel);
        return start(i, "I couldn't start the call.");
    }

    /** For actions whose result is spoken: battery, messages, missed calls, reminders. */
    String answer(Action a) {
        try {
            switch (a.type) {
                case BATTERY:
                    return battery();
                case READ_MESSAGES:
                    return messages("email".equals(a.extra), a.text);
                case MISSED_CALLS:
                    return missedCalls();
                case LIST_REMINDERS:
                    return reminders();
                default:
                    return "I can't do that yet.";
            }
        } catch (SecurityException e) {
            return "Android blocked that. Open Mira and check its permissions.";
        } catch (Exception e) {
            return "Something went wrong, so I couldn't check that.";
        }
    }

    private String battery() {
        BatteryManager bm = ctx.getSystemService(BatteryManager.class);
        int level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        return "Your battery is at " + level + " percent" + (bm.isCharging() ? " and charging." : ".");
    }

    private static String notificationsOff() {
        return "To read and reply to messages, turn on Read messages in Mira's App Access first.";
    }

    private String messages(boolean email, String from) {
        if (!MiraNotifications.enabled(ctx)) return notificationsOff();
        List<MiraNotifications.Msg> list = MiraNotifications.find(email, from);
        String what = email ? "emails" : "messages";
        if (list.isEmpty()) return "No new " + what + (from == null ? "." : " from " + from + ".");
        StringBuilder b = new StringBuilder();
        b.append(list.size() == 1 ? "One new " + (email ? "email" : "message") : list.size() + " new " + what).append(". ");
        int n = Math.min(5, list.size());
        for (int i = 0; i < n; i++) {
            MiraNotifications.Msg m = list.get(i);
            if (email) b.append("From ").append(m.from).append(": ").append(m.text).append(". ");
            else b.append(m.from).append(" on ").append(m.app).append(" says: ").append(m.text).append(". ");
        }
        if (list.size() > n) b.append("And ").append(list.size() - n).append(" more.");
        MiraNotifications.Msg first = list.get(0);
        if (!email) {
            Mira.state.lastSender = first.from;
            Contact c = new AndroidContacts(ctx).exact(first.from);
            if (c != null) Mira.state.activeContact = c;
        }
        return b.toString().trim();
    }

    private String missedCalls() {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return "Mira needs the call log permission. Open Mira and allow it.";
        }
        long since = System.currentTimeMillis() - 24L * 3600 * 1000;
        String[] cols = {CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.DATE};
        List<String> said = new ArrayList<>();
        Contact first = null;
        try (android.database.Cursor c = ctx.getContentResolver().query(CallLog.Calls.CONTENT_URI, cols,
                CallLog.Calls.TYPE + "=? AND " + CallLog.Calls.DATE + ">?",
                new String[] {String.valueOf(CallLog.Calls.MISSED_TYPE), String.valueOf(since)},
                CallLog.Calls.DATE + " DESC")) {
            while (c != null && c.moveToNext() && said.size() < 5) {
                String name = c.getString(0);
                String num = c.getString(1);
                long at = c.getLong(2);
                String who = name != null && !name.isEmpty() ? name : num;
                if (first == null) first = new Contact(who, num);
                said.add(who + " " + Times.when(at, System.currentTimeMillis(), ZoneId.systemDefault()).replace("in ", "at "));
            }
        }
        if (said.isEmpty()) return "No missed calls in the last day.";
        Mira.state.activeContact = first;
        return "You missed " + (said.size() == 1 ? "a call from " : said.size() + " calls: ") + String.join(", ", said)
                + ". Say call back to return the first one.";
    }

    private String callBack() {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return "Mira needs the call log permission. Open Mira and allow it.";
        }
        String[] cols = {CallLog.Calls.NUMBER};
        try (android.database.Cursor c = ctx.getContentResolver().query(CallLog.Calls.CONTENT_URI, cols,
                CallLog.Calls.TYPE + " IN (?,?)",
                new String[] {String.valueOf(CallLog.Calls.INCOMING_TYPE), String.valueOf(CallLog.Calls.MISSED_TYPE)},
                CallLog.Calls.DATE + " DESC")) {
            if (c == null || !c.moveToFirst() || c.getString(0) == null || c.getString(0).isEmpty()) return "I can't find a recent call to return.";
            return call(Action.call(new Contact(c.getString(0), c.getString(0))));
        }
    }

    private String reminders() {
        List<Reminders.Item> all = Reminders.all(ctx);
        if (all.isEmpty()) return "You have no reminders.";
        List<String> parts = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Reminders.Item i : all.subList(0, Math.min(5, all.size()))) {
            parts.add(i.text + " " + Times.when(i.at, now, ZoneId.systemDefault()));
        }
        return (all.size() == 1 ? "One reminder: " : all.size() + " reminders: ") + String.join("; ", parts) + ".";
    }

    private String volume(String how) {
        AudioManager am = ctx.getSystemService(AudioManager.class);
        int s = AudioManager.STREAM_MUSIC;
        switch (how) {
            case "up":
                am.adjustStreamVolume(s, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
                am.adjustStreamVolume(s, AudioManager.ADJUST_RAISE, 0);
                return null;
            case "down":
                am.adjustStreamVolume(s, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
                am.adjustStreamVolume(s, AudioManager.ADJUST_LOWER, 0);
                return null;
            case "max":
                am.setStreamVolume(s, am.getStreamMaxVolume(s), AudioManager.FLAG_SHOW_UI);
                return null;
            case "mute":
                am.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI);
                return null;
            default:
                am.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI);
                return null;
        }
    }

    private String ringer(String mode) {
        AudioManager am = ctx.getSystemService(AudioManager.class);
        android.app.NotificationManager nm = ctx.getSystemService(android.app.NotificationManager.class);
        if (!nm.isNotificationPolicyAccessGranted()) {
            start(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), null);
            return "Android needs you to let Mira change Do Not Disturb. Switch Mira on in this list, then ask me again.";
        }
        am.setRingerMode(mode.equals("silent") ? AudioManager.RINGER_MODE_SILENT
                : mode.equals("vibrate") ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_NORMAL);
        return null;
    }

    private String navigate(String place) {
        Intent maps = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place)))
                .setPackage("com.google.android.apps.maps");
        if (start(maps, null) == null) return null;
        return start(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))), "I couldn't find a maps app.");
    }

    private String play(String what, String service) {
        if (service == null || service.equals("youtube")) {
            Intent yt = new Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra(SearchManager.QUERY, what);
            if (start(yt, null) == null) return null;
            return start(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(what))),
                    "I couldn't open YouTube.");
        }
        String pkg;
        switch (service) {
            case "spotify": pkg = "com.spotify.music"; break;
            case "audiomack": pkg = "com.audiomack"; break;
            case "boomplay": pkg = "com.afmobi.boomplayer"; break;
            case "apple music": pkg = "com.apple.android.music"; break;
            default: pkg = "com.google.android.apps.youtube.music";
        }
        Intent i = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(pkg)
                .putExtra(SearchManager.QUERY, what.equals("music") ? "" : what);
        if (start(i, null) == null) return null;
        Intent open = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
        if (open == null) return service + " isn't installed on this phone.";
        return start(open, "I couldn't open " + service + ".");
    }

    private String settings(String which) {
        String action;
        switch (which) {
            case "wifi": action = Settings.Panel.ACTION_WIFI; break;
            case "data": action = Settings.Panel.ACTION_INTERNET_CONNECTIVITY; break;
            case "bluetooth": action = Settings.ACTION_BLUETOOTH_SETTINGS; break;
            case "location": action = Settings.ACTION_LOCATION_SOURCE_SETTINGS; break;
            case "airplane": action = Settings.ACTION_AIRPLANE_MODE_SETTINGS; break;
            case "hotspot": action = Settings.ACTION_WIRELESS_SETTINGS; break;
            default: action = Settings.ACTION_SETTINGS;
        }
        return start(new Intent(action), "I couldn't open those settings.");
    }

    @SuppressWarnings("deprecation")
    private String endCall() {
        if (ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
            return "Mira needs permission to manage calls. Open Mira and allow it.";
        }
        TelecomManager tm = ctx.getSystemService(TelecomManager.class);
        return tm.endCall() ? null : "There's no call to end.";
    }

    @SuppressWarnings("deprecation")
    private String answerCall() {
        if (ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
            return "Mira needs permission to manage calls. Open Mira and allow it.";
        }
        TelecomManager tm = ctx.getSystemService(TelecomManager.class);
        android.media.AudioManager audio = ctx.getSystemService(android.media.AudioManager.class);
        if (audio.getMode() != android.media.AudioManager.MODE_RINGTONE) return "No call is ringing right now.";
        tm.acceptRingingCall();
        return null;
    }

    /** Declines the ringing call, then texts the caller. */
    @SuppressWarnings("deprecation")
    private String busyReply(Action a) {
        String err = endCall();
        if (err != null && !err.startsWith("There's no call")) return err;
        String num = a.contact.number == null ? "" : a.contact.number.trim();
        if (num.isEmpty()) return "I declined it, but the number was hidden, so I couldn't send a message.";
        if (ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return "I declined it, but Mira needs the SMS permission to text them. Open Mira and allow it.";
        }
        return sms(num, a.text);
    }

    /** Sends a normal text message. Null when sent; otherwise why not. */
    @SuppressWarnings("deprecation")
    private String sms(String number, String text) {
        if (number == null || number.trim().isEmpty()) return "That contact has no phone number saved.";
        if (ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return "Mira needs the SMS permission. Open Mira and allow it.";
        }
        SmsManager sms = Build.VERSION.SDK_INT >= 31 ? ctx.getSystemService(SmsManager.class) : SmsManager.getDefault();
        sms.sendMultipartTextMessage(number.trim(), null, sms.divideMessage(text), null, null);
        return null;
    }

    private String whatsapp(Action a) {
        String num = a.contact.whatsappNumber();
        if (num.isEmpty()) return a.contact.name + " has no phone number saved.";
        Uri u = Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(a.text));
        Intent i = new Intent(Intent.ACTION_VIEW, u).setPackage(a.app.pkg);
        String err = start(i, null);
        if (err == null) return null;
        return start(new Intent(Intent.ACTION_VIEW, u), "I couldn't open WhatsApp.");
    }

    private String search(String q) {
        Intent i = new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q);
        if (start(i, null) == null) return null;
        return start(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))),
                "I couldn't open a browser.");
    }

    /** Starts another app's screen. Null when it worked; otherwise the given error. */
    private String start(Intent i, String error) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(i);
            return null;
        } catch (ActivityNotFoundException e) {
            return error == null ? "not found" : error;
        }
    }
}
