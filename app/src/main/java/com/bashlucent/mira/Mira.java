package com.bashlucent.mira;

import android.content.Context;
import com.bashlucent.mira.core.Brain;
import com.bashlucent.mira.core.ConversationState;
import com.bashlucent.mira.core.OwnerSession;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Shared state for the whole app while it runs: the conversation, the owner check, and what the screen shows. */
final class Mira {
    private Mira() {}

    static final ConversationState state = new ConversationState();
    static final OwnerSession session = new OwnerSession();

    private static Brain brain;

    static synchronized Brain brain(Context c) {
        if (brain == null) {
            Context app = c.getApplicationContext();
            brain = new Brain(new AndroidContacts(app), new AndroidApps(app), new AndroidMemory(app), state, ZoneId.systemDefault());
        }
        return brain;
    }

    interface Ui {
        void changed();
    }

    static volatile Ui ui;
    private static final List<String> lines = new ArrayList<>();
    private static String status = "Tap the orb to talk";

    /** Test builds write the conversation to the device log so the emulator test can check every answer. */
    static volatile boolean testBuild;

    static synchronized void line(String l) {
        if (testBuild) android.util.Log.i("MiraChat", l);
        lines.add(l);
        while (lines.size() > 40) lines.remove(0);
        tell();
    }

    static synchronized List<String> lines() {
        return new ArrayList<>(lines);
    }

    static synchronized void status(String s) {
        if (testBuild) android.util.Log.i("MiraChat", "[status] " + s);
        status = s;
        tell();
    }

    static synchronized String status() {
        return status;
    }

    private static void tell() {
        Ui u = ui;
        if (u != null) u.changed();
    }
}
