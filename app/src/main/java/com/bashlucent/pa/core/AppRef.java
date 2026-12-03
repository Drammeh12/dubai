package com.bashlucent.pa.core;

/** An installed app P.A. may work with. */
public final class AppRef {
    /** Not a real app: stands for placing phone calls, so calls can be switched on or off like an app. */
    public static final AppRef CALLS = new AppRef("Phone calls", "pa.calls");

    public final String label;
    public final String pkg;

    public AppRef(String label, String pkg) {
        this.label = label;
        this.pkg = pkg;
    }
}
