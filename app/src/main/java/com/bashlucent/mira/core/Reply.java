package com.bashlucent.mira.core;

/** What Mira says back, what it does, and whether it keeps listening for a follow-up. */
public final class Reply {
    public final String say;
    public final Action action;
    /** True: listen again after speaking (Continuous Context). False: the conversation ends. */
    public final boolean listen;

    private Reply(String say, Action action, boolean listen) {
        this.say = say;
        this.action = action;
        this.listen = listen;
    }

    public static Reply talk(String say) { return new Reply(say, null, true); }
    public static Reply act(String say, Action a) { return new Reply(say, a, true); }
    public static Reply end(String say) { return new Reply(say, null, false); }
    public static Reply actEnd(String say, Action a) { return new Reply(say, a, false); }
}
