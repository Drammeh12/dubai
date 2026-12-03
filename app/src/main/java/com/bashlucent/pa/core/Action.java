package com.bashlucent.pa.core;

/** Something P.A. does on the phone. The Brain decides it; the Android side carries it out. */
public final class Action {
    public enum Type { TORCH_ON, TORCH_OFF, OPEN_APP, CALL, END_CALL, ANSWER_CALL, BUSY_REPLY, WHATSAPP_MESSAGE, WEB_SEARCH, CAMERA }

    public final Type type;
    /** The app for OPEN_APP and WHATSAPP_MESSAGE, or AppRef.CALLS for CALL. */
    public final AppRef app;
    public final Contact contact;
    /** Message text for WHATSAPP_MESSAGE, or the search words for WEB_SEARCH. */
    public final String text;

    private Action(Type type, AppRef app, Contact contact, String text) {
        this.type = type;
        this.app = app;
        this.contact = contact;
        this.text = text;
    }

    public static Action torch(boolean on) { return new Action(on ? Type.TORCH_ON : Type.TORCH_OFF, null, null, null); }
    public static Action openApp(AppRef app) { return new Action(Type.OPEN_APP, app, null, null); }
    public static Action call(Contact c) { return new Action(Type.CALL, AppRef.CALLS, c, null); }
    public static Action endCall() { return new Action(Type.END_CALL, AppRef.CALLS, null, null); }
    public static Action answerCall() { return new Action(Type.ANSWER_CALL, AppRef.CALLS, null, null); }
    /** Decline the ringing call and text the caller. */
    public static Action busyReply(Contact caller, String text) { return new Action(Type.BUSY_REPLY, AppRef.CALLS, caller, text); }
    public static Action whatsapp(AppRef whatsapp, Contact c, String text) { return new Action(Type.WHATSAPP_MESSAGE, whatsapp, c, text); }
    public static Action search(String words) { return new Action(Type.WEB_SEARCH, null, null, words); }
    public static Action camera() { return new Action(Type.CAMERA, null, null, null); }

    public Action withText(String newText) { return new Action(type, app, contact, newText); }

    /** One line for the activity log. */
    public String describe() {
        switch (type) {
            case TORCH_ON: return "Torch on";
            case TORCH_OFF: return "Torch off";
            case OPEN_APP: return "Opened " + app.label;
            case CALL: return "Called " + contact.name;
            case END_CALL: return "Ended a call";
            case ANSWER_CALL: return "Answered a call";
            case BUSY_REPLY: return "Declined a call from " + contact.name + " and texted: " + text;
            case WHATSAPP_MESSAGE: return "WhatsApp to " + contact.name + ": " + text;
            case WEB_SEARCH: return "Searched Google: " + text;
            case CAMERA: return "Opened camera";
            default: return type.name();
        }
    }
}
