package com.bashlucent.pa.core;

/** Installed apps and what the owner allows P.A. to do with each (App Access Manager). */
public interface Apps {
    enum Access { OFF, OPEN, ACT }

    /** The installed app the user named ("whatsapp", "gmail"), or null if none matches. */
    AppRef find(String spoken);

    /** What the owner allows for this app. Apps start OFF until the owner switches them on. */
    Access access(AppRef app);
}
