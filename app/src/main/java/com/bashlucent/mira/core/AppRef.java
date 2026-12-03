package com.bashlucent.mira.core;

/** An installed app Mira may work with. */
public final class AppRef {
    /** Not a real app: stands for placing phone calls, so calls can be switched on or off like an app. */
    public static final AppRef CALLS = new AppRef("Phone calls", "mira.calls");
    /** Not a real app: stands for sending text messages (SMS). */
    public static final AppRef SMS = new AppRef("Text messages (SMS)", "mira.sms");
    /** Not a real app: stands for reading and replying to message notifications (WhatsApp, SMS, email...). */
    public static final AppRef MESSAGES = new AppRef("Read and reply to messages", "mira.messages");

    public final String label;
    public final String pkg;

    public AppRef(String label, String pkg) {
        this.label = label;
        this.pkg = pkg;
    }
}
