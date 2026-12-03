package com.bashlucent.mira.core;

/** Installed apps and what the owner allows Mira to do with each (App Access Manager). */
public interface Apps {
    /** OFF: never touch it. OPEN: may open it. FULL: may do anything Mira can do with it. */
    enum Access { OFF, OPEN, FULL }

    /** The installed app the user named ("whatsapp", "gmail"), or null if none matches. */
    AppRef find(String spoken);

    /** What the owner allows for this app. Apps start OFF until the owner switches them on. */
    Access access(AppRef app);
}
