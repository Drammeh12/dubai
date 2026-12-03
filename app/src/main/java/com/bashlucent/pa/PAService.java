package com.bashlucent.pa;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import com.bashlucent.pa.core.Action;
import com.bashlucent.pa.core.Brain;
import com.bashlucent.pa.core.Contact;
import com.bashlucent.pa.core.Reply;
import com.bashlucent.pa.core.Security;

/**
 * Task Execution Engine: runs one conversation.
 * Listen, understand (Brain), check security, act, speak, and listen again for the follow-up.
 * It runs as a foreground service so P.A. keeps hearing you after it opens WhatsApp.
 */
public final class PAService extends Service implements Voice.Listener {
    static final String START = "com.bashlucent.pa.START";
    static final String STOP = "com.bashlucent.pa.STOP";
    static final String AUTH_RESULT = "com.bashlucent.pa.AUTH_RESULT";
    static final String EXTRA_OK = "ok";
    /** The phone is ringing: pop up and help. */
    static final String INCOMING = "com.bashlucent.pa.INCOMING";
    static final String CALL_OVER = "com.bashlucent.pa.CALL_OVER";
    static final String EXTRA_NUMBER = "number";

    private static final String CHANNEL = "pa-listening";

    /** What happens after P.A. finishes speaking. */
    private enum Next { LISTEN, END, VERIFY, RUN }

    private Voice voice;
    private Overlay overlay;
    private Executor exec;
    private Store store;
    private Brain brain;
    private boolean active;
    private boolean listening;
    /** This conversation started because the phone rang. */
    private boolean fromCall;
    private Next next = Next.END;
    private Reply waitingForOwner;
    private Reply toRun;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Action sending;
    private final Runnable giveUp = this::sendTimedOut;

    @Override
    public void onCreate() {
        super.onCreate();
        voice = new Voice(this, this);
        overlay = Overlay.get(this);
        overlay.onTap(() -> end("Stopped."));
        exec = new Executor(this);
        store = new Store(this);
        brain = PA.brain(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String what = intent == null ? null : intent.getAction();
        if (START.equals(what)) {
            begin();
        } else if (STOP.equals(what)) {
            end("Stopped.");
        } else if (INCOMING.equals(what)) {
            incoming(intent.getStringExtra(EXTRA_NUMBER));
        } else if (CALL_OVER.equals(what)) {
            callOver();
        } else if (AUTH_RESULT.equals(what)) {
            ownerChecked(intent.getBooleanExtra(EXTRA_OK, false));
        }
        return START_NOT_STICKY;
    }

    private void begin() {
        goForeground();
        brain.setOwnerName(store.ownerName());
        active = true;
        overlay.show();
        voice.stop();
        listen();
    }

    /** The phone is ringing. Say who it is, then listen for "pick it", "decline" or "tell him I'm busy". */
    private void incoming(String number) {
        goForeground();
        brain.setOwnerName(store.ownerName());
        Contact caller = null;
        if (number != null && !number.isEmpty()) caller = new AndroidContacts(this).byNumber(number);
        if (caller == null) caller = new Contact(number == null || number.isEmpty() ? "unknown" : number,
                number == null ? "" : number);
        PA.state.incoming = caller;
        PA.state.activeContact = caller;
        PA.state.lastAt = System.currentTimeMillis();
        active = true;
        fromCall = true;
        overlay.show();
        voice.stop();
        boolean known = !caller.name.equals(caller.number) && !caller.name.equals("unknown");
        say(known ? caller.name + " is calling." : "A number you haven't saved is calling.", Next.LISTEN);
    }

    /** The phone stopped ringing (answered, declined or missed). */
    private void callOver() {
        PA.state.incoming = null;
        if (!active) {
            stopSelf();
            return;
        }
        if (fromCall && listening) end(null);
    }

    private void goForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "P.A. listening", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, PAService.class).setAction(STOP),
                PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle("P.A. is listening")
                .setContentText("Say \"stop\", or tap Stop.")
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(1, n);
        }
    }

    private void listen() {
        if (!active) return;
        listening = true;
        overlay.mode(OrbView.LISTENING);
        overlay.set("Listening...");
        PA.status("Listening...");
        voice.listen();
    }

    private void say(String text, Next then) {
        next = then;
        listening = false;
        overlay.mode(OrbView.SPEAKING);
        PA.line("P.A.: " + text);
        overlay.set(text);
        PA.status("Speaking...");
        voice.speak(text);
    }

    // ---------- Voice events ----------

    @Override
    public void onPartial(String text) {
        overlay.set(text);
    }

    @Override
    public void onHeard(String text) {
        if (!active) return;
        listening = false;
        overlay.mode(OrbView.WORKING);
        PA.line("You: " + text);
        overlay.set(text);
        handle(brain.handle(text, System.currentTimeMillis()));
    }

    @Override
    public void onSilence() {
        // While the phone rings, keep listening: you may need a moment before you speak.
        if (active && fromCall && PA.state.incoming != null) {
            listen();
            return;
        }
        end(null);
    }

    @Override
    public void onLevel(float rmsDb) {
        overlay.level(rmsDb);
    }

    @Override
    public void onVoiceError(String why) {
        if (!active) return;
        say(why, Next.END);
    }

    @Override
    public void onSpoken() {
        Next n = next;
        next = Next.END;
        switch (n) {
            case LISTEN:
                listen();
                break;
            case VERIFY:
                askOwner();
                break;
            case RUN:
                Reply r = toRun;
                toRun = null;
                if (r != null) {
                    String err = runAndLog(r.action);
                    if (err != null) {
                        say(err, Next.END);
                        return;
                    }
                }
                end(null);
                break;
            default:
                end(null);
        }
    }

    // ---------- Security and actions ----------

    private void handle(Reply r) {
        Action a = r.action;
        if (a == null) {
            say(r.say, r.listen ? Next.LISTEN : Next.END);
            return;
        }
        if (Security.needsOwner(a) && !PA.session.valid(System.currentTimeMillis())) {
            waitingForOwner = r;
            say("Please confirm it's you.", Next.VERIFY);
            return;
        }
        perform(r);
    }

    private void perform(Reply r) {
        if (r.action.type == Action.Type.WHATSAPP_MESSAGE) {
            sendWhatsApp(r.action);
            return;
        }
        if (r.action.type == Action.Type.CALL) {
            // Speak first, then dial, so P.A.'s voice doesn't talk over the call.
            toRun = r;
            say(r.say, Next.RUN);
            return;
        }
        String err = runAndLog(r.action);
        if (err != null) say(err, Next.END);
        else say(r.say, r.listen ? Next.LISTEN : Next.END);
    }

    /** Opens the chat with the message typed. With auto-send on, P.A. also presses Send and checks it happened. */
    private void sendWhatsApp(Action a) {
        boolean auto = PAAccess.on();
        if (auto) {
            sending = a;
            PAAccess.expect(a.app.pkg, a.text, () -> {
                main.removeCallbacks(giveUp);
                sending = null;
                store.log("Sent " + a.describe());
                say("Message sent to " + a.contact.name + ".", Next.END);
            });
        }
        String err = exec.run(a);
        if (err != null) {
            PAAccess.cancel();
            sending = null;
            store.log("Failed: " + a.describe() + " (" + err + ")");
            say(err, Next.END);
            return;
        }
        if (!auto) {
            store.log("Typed, not sent: " + a.describe());
            say("It's ready in WhatsApp. Tap send. To let me press send, turn on auto-send in App Access.", Next.END);
            return;
        }
        overlay.set("Sending...");
        PA.status("Sending...");
        main.postDelayed(giveUp, 12_000);
    }

    private void sendTimedOut() {
        PAAccess.cancel();
        Action a = sending;
        sending = null;
        if (a == null) return;
        store.log("Typed, not sent: " + a.describe());
        say("I typed it in WhatsApp but couldn't press send. Check that " + a.contact.name
                + " uses WhatsApp, then tap send.", Next.END);
    }

    private String runAndLog(Action a) {
        String err = exec.run(a);
        store.log(err == null ? a.describe() : "Failed: " + a.describe() + " (" + err + ")");
        return err;
    }

    private void askOwner() {
        PA.status("Waiting for your fingerprint...");
        overlay.set("Confirm it's you");
        Intent i = new Intent(this, AuthActivity.class)
                .putExtra(AuthActivity.EXTRA_PURPOSE, AuthActivity.PURPOSE_TASK)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            ownerChecked(false);
        }
    }

    private void ownerChecked(boolean ok) {
        Reply r = waitingForOwner;
        waitingForOwner = null;
        if (r == null) {
            if (!active) stopSelf();
            return;
        }
        if (ok) {
            PA.session.verified(System.currentTimeMillis());
            perform(r);
        } else {
            store.log("Not done, owner not confirmed: " + r.action.describe());
            say("Okay, I didn't do it.", Next.END);
        }
    }

    // ---------- Ending ----------

    private void end(String finalWords) {
        if (finalWords != null) PA.line("P.A.: " + finalWords);
        active = false;
        listening = false;
        fromCall = false;
        waitingForOwner = null;
        toRun = null;
        sending = null;
        main.removeCallbacks(giveUp);
        PAAccess.cancel();
        voice.stop();
        overlay.hide();
        PA.status("Tap to talk");
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        overlay.hide();
        voice.destroy();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
