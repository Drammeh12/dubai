package com.bashlucent.mira.core;

/** Something Mira does on the phone. The Brain decides it; the Android side carries it out. */
public final class Action {
    public enum Type {
        TORCH_ON, TORCH_OFF, OPEN_APP, CAMERA, WEB_SEARCH,
        CALL, END_CALL, ANSWER_CALL, BUSY_REPLY, CALL_BACK, MISSED_CALLS,
        WHATSAPP_MESSAGE, SMS_MESSAGE, READ_MESSAGES, REPLY,
        ALARM, TIMER, REMINDER, LIST_REMINDERS, CLEAR_REMINDERS,
        RECORD_START, RECORD_PAUSE, RECORD_RESUME, RECORD_STOP,
        VOLUME, RINGER, BATTERY, NAVIGATE, PLAY, SETTINGS, PHONE,
        ASK_AI,
    }

    public final Type type;
    /** The app involved, or a stand-in like AppRef.CALLS. Null for device-only actions. */
    public final AppRef app;
    public final Contact contact;
    /** Message text, search words, reminder text, place, song, or the question for the AI. */
    public final String text;
    /** A small option: "up", "wifi", "back", "email", a sender's name... */
    public final String extra;
    /** A time: epoch milliseconds for reminders, minutes after midnight for alarms, seconds for timers. */
    public final long when;

    private Action(Type type, AppRef app, Contact contact, String text, String extra, long when) {
        this.type = type;
        this.app = app;
        this.contact = contact;
        this.text = text;
        this.extra = extra;
        this.when = when;
    }

    static Action of(Type t) { return new Action(t, null, null, null, null, 0); }
    static Action of(Type t, String text, String extra) { return new Action(t, null, null, text, extra, 0); }

    public static Action torch(boolean on) { return of(on ? Type.TORCH_ON : Type.TORCH_OFF); }
    public static Action openApp(AppRef app) { return new Action(Type.OPEN_APP, app, null, null, null, 0); }
    public static Action camera() { return of(Type.CAMERA); }
    public static Action search(String words) { return of(Type.WEB_SEARCH, words, null); }

    public static Action call(Contact c) { return new Action(Type.CALL, AppRef.CALLS, c, null, null, 0); }
    public static Action endCall() { return new Action(Type.END_CALL, AppRef.CALLS, null, null, null, 0); }
    public static Action answerCall() { return new Action(Type.ANSWER_CALL, AppRef.CALLS, null, null, null, 0); }
    /** Decline the ringing call and text the caller. */
    public static Action busyReply(Contact caller, String text) { return new Action(Type.BUSY_REPLY, AppRef.CALLS, caller, text, null, 0); }
    public static Action callBack() { return new Action(Type.CALL_BACK, AppRef.CALLS, null, null, null, 0); }
    public static Action missedCalls() { return new Action(Type.MISSED_CALLS, AppRef.CALLS, null, null, null, 0); }

    public static Action whatsapp(AppRef whatsapp, Contact c, String text) { return new Action(Type.WHATSAPP_MESSAGE, whatsapp, c, text, null, 0); }
    public static Action sms(Contact c, String text) { return new Action(Type.SMS_MESSAGE, AppRef.SMS, c, text, null, 0); }
    /** Read new messages. kind: "messages" or "email"; from: a sender's name, or null for everyone. */
    public static Action readMessages(String kind, String from) { return new Action(Type.READ_MESSAGES, AppRef.MESSAGES, null, from, kind, 0); }
    /** Reply through the message notification itself (WhatsApp, SMS, Telegram...). */
    public static Action reply(String toName, String text) { return new Action(Type.REPLY, AppRef.MESSAGES, null, text, toName, 0); }

    public static Action alarm(int minutesOfDay, String label) { return new Action(Type.ALARM, null, null, label, null, minutesOfDay); }
    public static Action timer(long seconds) { return new Action(Type.TIMER, null, null, null, null, seconds); }
    public static Action reminder(long atMillis, String text) { return new Action(Type.REMINDER, null, null, text, null, atMillis); }
    public static Action listReminders() { return of(Type.LIST_REMINDERS); }
    public static Action clearReminders() { return of(Type.CLEAR_REMINDERS); }

    public static Action record(Type t) { return of(t); }
    /** up, down, mute, unmute, max */
    public static Action volume(String how) { return of(Type.VOLUME, null, how); }
    /** silent, vibrate, normal */
    public static Action ringer(String mode) { return of(Type.RINGER, null, mode); }
    public static Action battery() { return of(Type.BATTERY); }
    public static Action navigate(String place) { return of(Type.NAVIGATE, place, null); }
    /** service: youtube, spotify, audiomack, boomplay, youtube music, or null for the default. */
    public static Action play(String what, String service) { return of(Type.PLAY, what, service); }
    /** wifi, bluetooth, data, location, hotspot, airplane, settings */
    public static Action settings(String which) { return of(Type.SETTINGS, null, which); }
    /** back, home, screenshot, lock, notifications, recents */
    public static Action phone(String what) { return of(Type.PHONE, null, what); }
    public static Action askAi(String question) { return of(Type.ASK_AI, question, null); }

    public Action withText(String newText) { return new Action(type, app, contact, newText, extra, when); }

    /** True for actions whose result is something Mira says (battery level, messages, missed calls...). */
    public boolean isQuestion() {
        switch (type) {
            case BATTERY:
            case READ_MESSAGES:
            case MISSED_CALLS:
            case LIST_REMINDERS:
                return true;
            default:
                return false;
        }
    }

    /** One line for the activity log. */
    public String describe() {
        switch (type) {
            case TORCH_ON: return "Torch on";
            case TORCH_OFF: return "Torch off";
            case OPEN_APP: return "Opened " + app.label;
            case CAMERA: return "Opened camera";
            case WEB_SEARCH: return "Searched Google: " + text;
            case CALL: return "Called " + contact.name;
            case END_CALL: return "Ended a call";
            case ANSWER_CALL: return "Answered a call";
            case BUSY_REPLY: return "Declined a call from " + contact.name + " and texted: " + text;
            case CALL_BACK: return "Called back the last caller";
            case MISSED_CALLS: return "Read missed calls";
            case WHATSAPP_MESSAGE: return "WhatsApp to " + contact.name + ": " + text;
            case SMS_MESSAGE: return "Text message to " + contact.name + ": " + text;
            case READ_MESSAGES: return "Read " + ("email".equals(extra) ? "emails" : "messages") + (text == null ? "" : " from " + text);
            case REPLY: return "Replied to " + extra + ": " + text;
            case ALARM: return "Alarm at " + Times.clock((int) when);
            case TIMER: return "Timer for " + Times.duration(when);
            case REMINDER: return "Reminder: " + text;
            case LIST_REMINDERS: return "Read reminders";
            case CLEAR_REMINDERS: return "Cleared reminders";
            case RECORD_START: return "Started recording";
            case RECORD_PAUSE: return "Paused recording";
            case RECORD_RESUME: return "Resumed recording";
            case RECORD_STOP: return "Saved recording";
            case VOLUME: return "Volume " + extra;
            case RINGER: return "Ringer " + extra;
            case BATTERY: return "Checked battery";
            case NAVIGATE: return "Directions to " + text;
            case PLAY: return "Played " + text;
            case SETTINGS: return "Opened " + extra + " settings";
            case PHONE: return "Phone: " + extra;
            case ASK_AI: return "Asked AI: " + text;
            default: return type.name();
        }
    }
}
