package com.bashlucent.mira;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import com.bashlucent.mira.core.Action;
import com.bashlucent.mira.core.Brain;
import com.bashlucent.mira.core.Contact;
import com.bashlucent.mira.core.Reply;
import com.bashlucent.mira.core.Security;

/**
 * Task Execution Engine: runs one conversation.
 * Listen (or read typed words), understand (Brain), check security, act, speak, and listen again for the follow-up.
 * It runs as a foreground service so Mira keeps hearing you after it opens WhatsApp,
 * and keeps a voice recording going after the conversation ends.
 */
public final class MiraService extends Service implements Voice.Listener {
    static final String START = "com.bashlucent.mira.START";
    static final String STOP = "com.bashlucent.mira.STOP";
    static final String TYPED = "com.bashlucent.mira.TYPED";
    static final String AUTH_RESULT = "com.bashlucent.mira.AUTH_RESULT";
    static final String INCOMING = "com.bashlucent.mira.INCOMING";
    static final String CALL_OVER = "com.bashlucent.mira.CALL_OVER";
    static final String REC_PAUSE = "com.bashlucent.mira.REC_PAUSE";
    static final String REC_RESUME = "com.bashlucent.mira.REC_RESUME";
    static final String REC_STOP = "com.bashlucent.mira.REC_STOP";
    /** Turn on "Hey Mira": wait quietly for the wake phrase. */
    static final String STANDBY = "com.bashlucent.mira.STANDBY";
    static final String WAKE_OFF = "com.bashlucent.mira.WAKE_OFF";
    static final String EXTRA_OK = "ok";
    static final String EXTRA_NUMBER = "number";
    static final String EXTRA_TEXT = "text";

    private static final String CHANNEL = "mira-listening";

    /** What happens after Mira finishes speaking. */
    private enum Next { LISTEN, END, VERIFY, RUN }

    private Voice voice;
    private Overlay overlay;
    private Executor exec;
    private Store store;
    private Brain brain;
    private AndroidMemory memory;
    private Recorder recorder;
    private Wake wake;
    private final Handler main = new Handler(Looper.getMainLooper());

    private boolean active;
    private boolean listening;
    /** Typed conversation: answer, but don't open the microphone. */
    private boolean typed;
    /** This conversation started because the phone rang. */
    private boolean fromCall;
    private Next next = Next.END;
    private Reply waitingForOwner;
    private Reply toRun;
    private Action sending;
    private final Runnable giveUp = this::sendTimedOut;
    /** Recording was paused automatically so Mira could hear you; carry on when the conversation ends. */
    private boolean resumeRecording;

    @Override
    public void onCreate() {
        super.onCreate();
        voice = new Voice(this, this);
        overlay = Overlay.get(this);
        overlay.onTap(() -> end("Stopped."));
        exec = new Executor(this);
        store = new Store(this);
        brain = Mira.brain(this);
        memory = new AndroidMemory(this);
        recorder = new Recorder(this);
        wake = new Wake(this, this::onWake);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String what = intent == null ? null : intent.getAction();
        if (START.equals(what)) begin();
        else if (STOP.equals(what)) end("Stopped.");
        else if (TYPED.equals(what)) typed(intent.getStringExtra(EXTRA_TEXT));
        else if (INCOMING.equals(what)) incoming(intent.getStringExtra(EXTRA_NUMBER));
        else if (CALL_OVER.equals(what)) callOver();
        else if (AUTH_RESULT.equals(what)) ownerChecked(intent.getBooleanExtra(EXTRA_OK, false));
        else if (REC_PAUSE.equals(what)) recordCommand(Action.Type.RECORD_PAUSE, false);
        else if (REC_RESUME.equals(what)) recordCommand(Action.Type.RECORD_RESUME, false);
        else if (REC_STOP.equals(what)) recordCommand(Action.Type.RECORD_STOP, false);
        else if (STANDBY.equals(what)) {
            if (!active && !recorder.active() && !standby()) stopSelf();
        } else if (WAKE_OFF.equals(what)) {
            store.setWakeOn(false);
            wake.stop();
            if (!active && !recorder.active()) {
                Mira.status("Tap the orb to talk");
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
            }
        } else if (!active && !recorder.active() && !standby()) stopSelf();
        return START_NOT_STICKY;
    }

    // ---------- Starting ----------

    private void begin() {
        wake.stop();
        goForeground(LISTENING);
        brain.setOwnerName(store.ownerName());
        if (recorder.active() && !recorder.paused()) {
            recorder.pause(); // the microphone can't record and listen at once
            resumeRecording = true;
        }
        active = true;
        typed = false;
        overlay.show();
        voice.stop();
        listen();
    }

    private void typed(String text) {
        if (text == null || text.trim().isEmpty()) return;
        wake.stop(); // so Mira's own voice can't wake it
        brain.setOwnerName(store.ownerName());
        active = true;
        typed = true;
        Mira.line("You: " + text.trim());
        handle(brain.handle(text, System.currentTimeMillis()));
    }

    /** The phone is ringing. Say who it is, then listen for "pick it", "decline" or "tell him I'm busy". */
    private void incoming(String number) {
        wake.stop();
        goForeground(LISTENING);
        brain.setOwnerName(store.ownerName());
        Contact caller = null;
        if (number != null && !number.isEmpty()) caller = new AndroidContacts(this).byNumber(number);
        if (caller == null) caller = new Contact(number == null || number.isEmpty() ? "unknown" : number, number == null ? "" : number);
        Mira.state.incoming = caller;
        Mira.state.activeContact = caller;
        Mira.state.lastAt = System.currentTimeMillis();
        active = true;
        typed = false;
        fromCall = true;
        overlay.show();
        voice.stop();
        boolean known = !caller.name.equals(caller.number) && !caller.name.equals("unknown");
        say(known ? caller.name + " is calling." : "A number you haven't saved is calling.", Next.LISTEN);
    }

    /** The phone stopped ringing (answered, declined or missed). */
    private void callOver() {
        Mira.state.incoming = null;
        if (!active) {
            if (!recorder.active() && !store.wakeOn()) stopSelf();
            return;
        }
        if (fromCall && listening) end(null);
    }

    private static final int LISTENING = 0;
    private static final int RECORDING = 1;
    private static final int WAITING = 2;

    /** Waits quietly for "Hey Mira", if the owner turned it on. False when it's off. */
    private boolean standby() {
        if (!store.wakeOn() || !store.ownerVerified()) return false;
        goForeground(WAITING);
        wake.start(store.wakeGreeting(), store.wakeHigh());
        Mira.status("Say \"" + phrase() + "\" or tap the orb");
        main.postDelayed(() -> {
            if (!active && wake.problem() != null) Mira.status(wake.problem());
        }, 8_000);
        return true;
    }

    private String phrase() {
        String g = store.wakeGreeting();
        return Character.toUpperCase(g.charAt(0)) + g.substring(1) + " Mira";
    }

    /** The wake engine heard "Hey Mira". */
    private void onWake() {
        if (active) return;
        // Give the wake engine a moment to free the microphone for full listening.
        main.postDelayed(this::begin, 250);
    }

    private void goForeground(int mode) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Mira", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentIntent(open)
                .setOngoing(true);
        if (mode == LISTENING) {
            b.setContentTitle("Mira is listening").setContentText("Say \"stop\", or tap Stop.")
                    .addAction(new Notification.Action.Builder(null, "Stop", service(STOP, 1)).build());
        } else if (mode == WAITING) {
            b.setContentTitle("Say \"" + phrase() + "\" to talk")
                    .setContentText("Mira listens for its name on this phone only. Nothing is recorded or sent.")
                    .addAction(new Notification.Action.Builder(null, "Turn off " + phrase(), service(WAKE_OFF, 4)).build());
        } else {
            boolean paused = recorder.paused();
            b.setContentTitle(paused ? "Recording paused" : "Mira is recording").setContentText("Saved to Music, Mira when you stop.")
                    .addAction(new Notification.Action.Builder(null, paused ? "Resume" : "Pause",
                            service(paused ? REC_RESUME : REC_PAUSE, 2)).build())
                    .addAction(new Notification.Action.Builder(null, "Stop and save", service(REC_STOP, 3)).build());
        }
        startForeground(1, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
    }

    private PendingIntent service(String action, int code) {
        return PendingIntent.getService(this, code, new Intent(this, MiraService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
    }

    // ---------- Listening and speaking ----------

    private void listen() {
        if (!active) return;
        if (typed) {
            end(null);
            return;
        }
        listening = true;
        overlay.mode(OrbView.LISTENING);
        overlay.set("Listening...");
        Mira.status("Listening...");
        voice.listen();
    }

    private void say(String text, Next then) {
        next = then;
        listening = false;
        overlay.mode(OrbView.SPEAKING);
        Mira.line("Mira: " + text);
        overlay.set(text);
        Mira.status("Speaking...");
        voice.speak(text);
    }

    @Override
    public void onPartial(String text) {
        overlay.set(text);
    }

    @Override
    public void onLevel(float rmsDb) {
        overlay.level(rmsDb);
    }

    @Override
    public void onHeard(String text) {
        if (!active) return;
        listening = false;
        overlay.mode(OrbView.WORKING);
        Mira.line("You: " + text);
        overlay.set(text);
        handle(brain.handle(text, System.currentTimeMillis()));
    }

    @Override
    public void onSilence() {
        // While the phone rings, keep listening: you may need a moment before you speak.
        if (active && fromCall && Mira.state.incoming != null) {
            listen();
            return;
        }
        end(null);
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
        if (Security.needsOwner(a) && !Mira.session.valid(System.currentTimeMillis())) {
            waitingForOwner = r;
            say("Please confirm it's you.", Next.VERIFY);
            return;
        }
        perform(r);
    }

    private void perform(Reply r) {
        Action a = r.action;
        switch (a.type) {
            case WHATSAPP_MESSAGE:
                sendWhatsApp(a);
                return;
            case ASK_AI:
                askAi(a.text);
                return;
            case RECORD_START:
            case RECORD_PAUSE:
            case RECORD_RESUME:
            case RECORD_STOP:
                recordCommand(a.type, true, r.say);
                return;
            case CALL:
            case CALL_BACK:
                // Speak first, then dial, so Mira's voice doesn't talk over the call.
                toRun = r;
                say(r.say, Next.RUN);
                return;
            case PHONE:
                // Hide the orb first, so it isn't in the screenshot and doesn't sit on the home screen.
                overlay.hide();
                main.postDelayed(() -> {
                    String err = runAndLog(a);
                    if (err != null) {
                        overlay.show();
                        say(err, Next.END);
                    } else {
                        end(null);
                    }
                }, 350);
                return;
            default:
                break;
        }
        if (a.isQuestion()) {
            String answer = exec.answer(a);
            store.log(a.describe());
            say(answer, Next.LISTEN);
            return;
        }
        String err = runAndLog(a);
        if (err != null) say(err, Next.END);
        else if (r.say.isEmpty()) end(null);
        else say(r.say, r.listen ? Next.LISTEN : Next.END);
    }

    private String runAndLog(Action a) {
        String err = exec.run(a);
        store.log(err == null ? a.describe() : "Failed: " + a.describe() + " (" + err + ")");
        return err;
    }

    /** Questions Mira can't handle on the phone go to the owner's chosen AI service, if they set one up. */
    private void askAi(String question) {
        if (!Ai.ready(store)) {
            say("I can't do that yet. Say what can you do to hear what I can do, or add an AI key in Mira's settings "
                    + "so I can answer any question.", Next.LISTEN);
            return;
        }
        overlay.mode(OrbView.WORKING);
        overlay.set("Thinking...");
        Mira.status("Thinking...");
        java.util.List<String> notes = memory.notes();
        new Thread(() -> {
            String answer;
            try {
                answer = Ai.ask(store, notes, question);
            } catch (java.io.IOException e) {
                answer = "I couldn't reach the AI service. Check your internet connection.";
            } catch (Exception e) {
                answer = e.getMessage() != null && e.getMessage().startsWith("The AI") ? e.getMessage()
                        : "The AI service sent an answer I couldn't read.";
            }
            String say = answer;
            main.post(() -> {
                if (active) say(say, Next.LISTEN);
            });
        }, "mira-ai").start();
    }

    private void recordCommand(Action.Type type, boolean inConversation) {
        recordCommand(type, inConversation, "");
    }

    /** Voice recording. In a conversation, recording starts or resumes only after Mira stops talking and listening. */
    private void recordCommand(Action.Type type, boolean inConversation, String words) {
        String say;
        switch (type) {
            case RECORD_START:
                if (recorder.active()) {
                    resumeRecording = true;
                    say = "You're already recording. I'll carry on.";
                } else {
                    resumeRecording = false;
                    say = words;
                    pendingStart = true;
                }
                break;
            case RECORD_PAUSE:
                say = recorder.pause();
                resumeRecording = false;
                if (say == null) say = words.isEmpty() ? "Recording paused." : words;
                break;
            case RECORD_RESUME:
                if (!recorder.active()) {
                    say = "Nothing is recording. Say start recording.";
                } else if (inConversation) {
                    resumeRecording = true; // after Mira stops listening
                    say = words.isEmpty() ? "Recording again." : words;
                } else {
                    String err = recorder.resume();
                    say = err == null ? "" : err;
                }
                break;
            default:
                resumeRecording = false;
                say = recorder.stop();
                store.log(say);
                break;
        }
        if (inConversation) {
            say(say, Next.END);
        } else {
            if (recorder.active()) goForeground(RECORDING);
            else if (!active && !standby()) {
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
            }
        }
    }

    private boolean pendingStart;

    /** Opens the chat with the message typed. With phone control on, Mira also presses Send and checks it happened. */
    private void sendWhatsApp(Action a) {
        boolean auto = MiraAccess.on();
        if (auto) {
            sending = a;
            MiraAccess.expect(a.app.pkg, a.text, () -> {
                main.removeCallbacks(giveUp);
                sending = null;
                store.log("Sent " + a.describe());
                say("Message sent to " + a.contact.name + ".", Next.END);
            });
        }
        String err = exec.run(a);
        if (err != null) {
            MiraAccess.cancel();
            sending = null;
            store.log("Failed: " + a.describe() + " (" + err + ")");
            say(err, Next.END);
            return;
        }
        if (!auto) {
            store.log("Typed, not sent: " + a.describe());
            say("It's ready in WhatsApp. Tap send. To let me press send, turn on phone control in App Access.", Next.END);
            return;
        }
        overlay.set("Sending...");
        Mira.status("Sending...");
        main.postDelayed(giveUp, 12_000);
    }

    private void sendTimedOut() {
        MiraAccess.cancel();
        Action a = sending;
        sending = null;
        if (a == null) return;
        store.log("Typed, not sent: " + a.describe());
        say("I typed it in WhatsApp but couldn't press send. Check that " + a.contact.name + " uses WhatsApp, then tap send.", Next.END);
    }

    private void askOwner() {
        Mira.status("Waiting for your fingerprint...");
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
            if (!active && !recorder.active() && !store.wakeOn()) stopSelf();
            return;
        }
        if (ok) {
            Mira.session.verified(System.currentTimeMillis());
            perform(r);
        } else {
            store.log("Not done, owner not confirmed: " + r.action.describe());
            say("Okay, I didn't do it.", Next.END);
        }
    }

    // ---------- Ending ----------

    private void end(String finalWords) {
        if (finalWords != null) Mira.line("Mira: " + finalWords);
        active = false;
        listening = false;
        fromCall = false;
        typed = false;
        waitingForOwner = null;
        toRun = null;
        sending = null;
        main.removeCallbacks(giveUp);
        MiraAccess.cancel();
        voice.stop();
        overlay.hide();
        Mira.status("Tap the orb to talk");

        if (pendingStart) {
            pendingStart = false;
            String err = recorder.start();
            if (err != null) {
                Mira.line("Mira: " + err);
                store.log("Failed: start recording (" + err + ")");
            } else {
                store.log("Started recording");
            }
        } else if (resumeRecording && recorder.active()) {
            recorder.resume();
        }
        resumeRecording = false;

        if (recorder.active()) {
            goForeground(RECORDING); // keep recording after the conversation
            Mira.status(recorder.paused() ? "Recording paused" : "Recording...");
            return;
        }
        if (standby()) return; // back to waiting for "Hey Mira"
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        wake.stop();
        overlay.hide();
        voice.destroy();
        if (recorder.active()) recorder.stop();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
