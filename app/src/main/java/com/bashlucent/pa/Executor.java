package com.bashlucent.pa;

import android.Manifest;
import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.provider.MediaStore;
import android.telecom.TelecomManager;
import android.telephony.SmsManager;
import android.os.Build;
import com.bashlucent.pa.core.Action;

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
                case WEB_SEARCH:
                    return search(a.text);
                case CAMERA:
                    return start(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "I couldn't open the camera.");
                default:
                    return "I can't do that yet.";
            }
        } catch (SecurityException e) {
            return "Android blocked that. Open P.A. and check its permissions.";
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

    private String call(Action a) {
        Uri tel = Uri.fromParts("tel", a.contact.number, null);
        boolean canCall = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        // Without the call permission, the dialler opens with the number and you tap call.
        Intent i = new Intent(canCall ? Intent.ACTION_CALL : Intent.ACTION_DIAL, tel);
        return start(i, "I couldn't start the call.");
    }

    @SuppressWarnings("deprecation")
    private String endCall() {
        if (ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
            return "P.A. needs permission to manage calls. Open P.A. and allow it.";
        }
        TelecomManager tm = ctx.getSystemService(TelecomManager.class);
        return tm.endCall() ? null : "There's no call to end.";
    }

    @SuppressWarnings("deprecation")
    private String answerCall() {
        if (ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
            return "P.A. needs permission to manage calls. Open P.A. and allow it.";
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
            return "I declined it, but P.A. needs the SMS permission to text them. Open P.A. and allow it.";
        }
        SmsManager sms = Build.VERSION.SDK_INT >= 31 ? ctx.getSystemService(SmsManager.class) : SmsManager.getDefault();
        sms.sendMultipartTextMessage(num, null, sms.divideMessage(a.text), null, null);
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
