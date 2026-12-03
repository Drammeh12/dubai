package com.bashlucent.pa;

import android.content.Context;
import com.bashlucent.pa.core.Brain;
import com.bashlucent.pa.core.ConversationState;
import com.bashlucent.pa.core.OwnerSession;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Shared state for the whole app while it runs: the conversation, the owner check, and what the screen shows. */
final class PA {
    private PA() {}

    static final ConversationState state = new ConversationState();
    static final OwnerSession session = new OwnerSession();

    private static Brain brain;

    static synchronized Brain brain(Context c) {
        if (brain == null) {
            Context app = c.getApplicationContext();
            brain = new Brain(new AndroidContacts(app), new AndroidApps(app), state, ZoneId.systemDefault());
        }
        return brain;
    }

    interface Ui {
        void changed();
    }

    static volatile Ui ui;
    private static final List<String> lines = new ArrayList<>();
    private static String status = "Tap to talk";

    static synchronized void line(String l) {
        lines.add(l);
        while (lines.size() > 40) lines.remove(0);
        tell();
    }

    static synchronized List<String> lines() {
        return new ArrayList<>(lines);
    }

    static synchronized void status(String s) {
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
