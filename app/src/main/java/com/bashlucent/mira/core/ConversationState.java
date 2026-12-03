package com.bashlucent.mira.core;

import java.util.List;

/**
 * Continuous Context: the short-term memory of the current conversation.
 * It lets "him" mean John, and "yes" mean "send the message I just prepared".
 */
public final class ConversationState {
    /** Forget the conversation after this much silence. */
    public static final long CONTEXT_MS = 3 * 60_000L;
    /** A prepared message waits this long for "yes", then it is dropped. */
    public static final long CONFIRM_MS = 60_000L;

    /** The app the user opened last, for example "whatsapp". */
    public String activeApp;
    /** The person the user is talking about. */
    public Contact activeContact;

    /** An action waiting for the user's "yes". */
    public Action pending;
    public long pendingAt;

    /** Several people matched a name; the user is choosing one. */
    public List<Contact> choices;
    /** What to do once a person is chosen: "call", "message" or "find". */
    public String choiceVerb;
    /** Message text to use once a person is chosen. */
    public String choiceText;

    /** Mira asked "What should I tell John?" and waits for the words. */
    public Contact awaitingTextFor;

    /** The person calling right now, while the phone rings. "Tell him I'm busy" means this person. */
    public Contact incoming;

    /** Who sent the last message Mira read out, so "reply him" knows who. */
    public String lastSender;

    /** Mira asked "When should I remind you?"; this is what to remind about. */
    public String awaitingReminder;

    public long lastAt;

    public void expire(long now) {
        if (lastAt > 0 && now - lastAt > CONTEXT_MS) clear();
        if (pending != null && now - pendingAt > CONFIRM_MS) pending = null;
    }

    public void clear() {
        activeApp = null;
        activeContact = null;
        pending = null;
        clearChoices();
        awaitingTextFor = null;
        incoming = null;
        lastSender = null;
        awaitingReminder = null;
    }

    public void clearChoices() {
        choices = null;
        choiceVerb = null;
        choiceText = null;
    }
}
