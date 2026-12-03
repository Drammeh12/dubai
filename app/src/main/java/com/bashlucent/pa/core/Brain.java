package com.bashlucent.pa.core;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Intelligence Engine, fast path: understands common commands on the phone, with no internet,
 * and keeps the conversation going (Continuous Context).
 *
 * It only decides. It never touches the phone itself: it returns a Reply with an Action,
 * and the Android side carries the Action out after the security checks.
 */
public final class Brain {
    private final ContactBook book;
    private final Apps apps;
    private final ConversationState s;
    private final ZoneId zone;
    private String owner = "";

    public Brain(ContactBook book, Apps apps, ConversationState state, ZoneId zone) {
        this.book = book;
        this.apps = apps;
        this.s = state;
        this.zone = zone;
    }

    /** The owner's name, used when P.A. speaks or writes for them ("Saleem is busy"). */
    public void setOwnerName(String name) {
        owner = name == null ? "" : name.trim();
    }

    public ConversationState state() {
        return s;
    }

    public Reply handle(String heard, long now) {
        s.expire(now);
        s.lastAt = now;
        String t = Text.normalize(heard);
        if (t.isEmpty()) return Reply.talk("Yes? I'm listening.");

        // 1. A prepared message is waiting for "yes".
        if (s.pending != null) {
            if (Text.isYes(t)) {
                Action a = s.pending;
                s.pending = null;
                return Reply.actEnd("Sending.", a);
            }
            if (Text.isNo(t) || Text.isStop(t)) {
                s.pending = null;
                return Reply.talk("Okay, I won't send it. Anything else?");
            }
            String change = changeTo(t);
            if (change != null && !change.isEmpty()) {
                s.pending = s.pending.withText(Text.reshape(change));
                s.pendingAt = now;
                return confirm(s.pending);
            }
            s.pending = null; // a new request replaces the draft
        }

        if (Text.isStop(t)) {
            s.clear();
            return Reply.end("Okay, stopped.");
        }
        if (Text.isBye(t)) return Reply.end("Okay. I'm here when you need me.");

        // 2. The phone is ringing: "pick it", "decline", "tell him I'm busy".
        Reply call = incoming(t);
        if (call != null) return call;

        // 3. P.A. asked "What should I tell John?"
        if (s.awaitingTextFor != null) {
            Contact c = s.awaitingTextFor;
            s.awaitingTextFor = null;
            return draft(c, t, now);
        }

        // 4. P.A. asked "Which one?"
        if (s.choices != null) {
            Contact c = pick(s.choices, t);
            String verb = s.choiceVerb;
            String text = s.choiceText;
            s.clearChoices();
            if (c != null) {
                s.activeContact = c;
                return doVerb(verb, c, text, now);
            }
        }

        if (Text.isYes(t)) return Reply.talk("There's nothing waiting for a yes right now.");
        if (Text.isNo(t)) return Reply.talk("Okay. Anything else?");

        Reply r;
        if ((r = callControl(t)) != null) return r;
        if ((r = message(t, now)) != null) return r;
        if ((r = call(t, now)) != null) return r;
        if ((r = camera(t)) != null) return r;
        if ((r = webSearch(t)) != null) return r;
        if ((r = open(t)) != null) return r;
        if ((r = torch(t)) != null) return r;
        if ((r = find(t, now)) != null) return r;
        if ((r = small(t, now)) != null) return r;
        return Reply.talk("Sorry, I can't do that yet. Say \"what can you do\" to hear what I can do.");
    }

    // ---------- Messages ----------

    private static final Pattern TELL = Pattern.compile("^tell (.+)$");
    private static final Pattern SEND_TO = Pattern.compile(
            "^(?:send|write)(?: a| an)?(?: whatsapp| text)? (?:message|text|whatsapp|msg)(?: message)? to (.+)$");
    private static final Pattern SEND_PERSON = Pattern.compile(
            "^send (.+?) (?:a|an) (?:whatsapp |text )?(?:message|text|whatsapp|msg)(?: message)?(?: (.+))?$");
    private static final Pattern SEND_BARE = Pattern.compile(
            "^(?:send|write)(?: a| an)?(?: whatsapp| text)? (?:message|text|whatsapp|msg)(?: message)?$");
    private static final Pattern MESSAGE = Pattern.compile("^(?:message|text|whatsapp) (.+)$");

    private Reply message(String t, long now) {
        Matcher m;
        String target;
        String body;
        if ((m = SEND_PERSON.matcher(t)).matches()) {
            target = m.group(1);
            body = m.group(2) == null ? "" : Text.stripSay(m.group(2));
        } else if (SEND_BARE.matcher(t).matches()) {
            if (s.activeContact != null) return doVerb("message", s.activeContact, "", now);
            return Reply.talk("Who should I send the message to?");
        } else {
            String rest = null;
            if ((m = SEND_TO.matcher(t)).matches()) rest = m.group(1);
            else if ((m = TELL.matcher(t)).matches()) rest = m.group(1);
            else if ((m = MESSAGE.matcher(t)).matches()) rest = m.group(1);
            if (rest == null) return null;
            String[] tb = splitTargetBody(rest);
            target = tb[0];
            body = tb[1];
        }
        if (target.equals("me") || target.equals("us")) return null; // "tell me a joke" is not a message
        return toPerson(target, "message", body, now);
    }

    /** "john i'll call him later" becomes {"john", "i'll call him later"}. */
    private String[] splitTargetBody(String rest) {
        List<String> w = Text.words(rest);
        if (Text.isPronoun(w.get(0))) return new String[] {w.get(0), Text.stripSay(join(w, 1, w.size()))};
        for (String sep : new String[] {" that ", " saying ", " say "}) {
            int i = rest.indexOf(sep);
            if (i > 0 && Text.words(rest.substring(0, i)).size() <= 3) {
                return new String[] {rest.substring(0, i), rest.substring(i + sep.length()).trim()};
            }
        }
        for (int n = Math.min(3, w.size()); n >= 1; n--) {
            String name = join(w, 0, n);
            if (!lookup(name).isEmpty()) return new String[] {name, Text.stripSay(join(w, n, w.size()))};
        }
        return new String[] {w.get(0), Text.stripSay(join(w, 1, w.size()))};
    }

    private Reply draft(Contact c, String rawText, long now) {
        AppRef wa = apps.find("whatsapp");
        if (wa == null) return Reply.talk("WhatsApp isn't installed on this phone.");
        Action a = Action.whatsapp(wa, c, Text.reshape(rawText));
        if (!Security.allowed(apps, a)) return blocked(wa, "send messages");
        s.activeContact = c;
        s.pending = a;
        s.pendingAt = now;
        return confirm(a);
    }

    private static Reply confirm(Action a) {
        return Reply.talk("I've prepared the message to " + a.contact.name + ": \"" + a.text + "\" Should I send it?");
    }

    private static final Pattern CHANGE = Pattern.compile(
            "^(?:change it to|change the message to|change am to|make it|instead say|say) (.+?)(?: instead)?$");

    private static String changeTo(String t) {
        Matcher m = CHANGE.matcher(t);
        if (m.matches()) return m.group(1);
        if (t.endsWith(" instead") && t.length() > 8) return t.substring(0, t.length() - 8);
        return null;
    }

    // ---------- Calls ----------

    private static final Pattern CALL = Pattern.compile("^(?:call|ring|dial|phone)(?: up)?(?: (.+?))?(?: now| back| for me)?$");

    private Reply call(String t, long now) {
        Matcher m = CALL.matcher(t);
        if (!m.matches()) return null;
        String target = m.group(1) == null ? "" : m.group(1).trim();
        if (target.isEmpty()) {
            if (s.activeContact != null) return doVerb("call", s.activeContact, null, now);
            return Reply.talk("Who should I call?");
        }
        return toPerson(target, "call", null, now);
    }

    private static final Pattern END_CALL = Pattern.compile(
            "^(?:(?:end|cut|drop|close|finish|stop)(?: the| this| my)? call|hang up(?: the call)?|cut am|end am)$");
    private static final Pattern ANSWER_CALL = Pattern.compile(
            "^(?:(?:answer|pick|pick up|accept|receive)(?: the| this| my)? (?:call|phone)|pick up|answer(?: it)?|pick am)$");

    private Reply callControl(String t) {
        if (s.incoming != null && ANSWER_CALL.matcher(t).matches()) s.incoming = null;
        Action a;
        String say;
        if (END_CALL.matcher(t).matches()) {
            a = Action.endCall();
            say = "Ending the call.";
        } else if (ANSWER_CALL.matcher(t).matches()) {
            a = Action.answerCall();
            say = "Answering.";
        } else {
            return null;
        }
        if (!Security.allowed(apps, a)) return blocked(AppRef.CALLS, "control calls");
        return Reply.actEnd(say, a);
    }

    // ---------- Incoming calls ----------

    private static final Pattern PICK = Pattern.compile(
            "^(?:pick|pick up|answer|accept|receive)(?: it| the call| this call| am| the phone)?$");
    private static final Pattern DECLINE = Pattern.compile(
            "^(?:(?:decline|reject|ignore|cut|end|drop|cancel)(?: it| the call| this call| am| call)?|hang up)$");
    private static final Pattern THEN = Pattern.compile(
            "^(pick|pick up|answer|accept|decline|reject|cut|end)(?: it| the call| am)? and (.+)$");
    private static final Pattern TELL_CALLER = Pattern.compile(
            "^(?:tell|text|message) (?:him|her|them|am|the person|the caller|" + "\\w+" + ")(?: that| say)? (.+)$");
    private static final Set<String> BUSY = new HashSet<>(java.util.Arrays.asList(
            "i'm busy", "i am busy", "busy", "i dey busy", "am busy", "i'm busy now", "i'm busy right now",
            "i'm very busy", "he's busy", "she's busy", "my boss is busy", "i no fit talk now", "i can't talk now",
            "i cannot talk now", "i can't talk"));

    private Reply incoming(String t) {
        Contact c = s.incoming;
        if (c == null) return null;
        if (PICK.matcher(t).matches()) return callControl("answer the call");
        if (DECLINE.matcher(t).matches()) {
            Action a = Action.endCall();
            if (!Security.allowed(apps, a)) return blocked(AppRef.CALLS, "handle calls");
            s.incoming = null;
            return Reply.actEnd("Declined.", a);
        }
        String rest = t;
        boolean wantedPick = false;
        Matcher m = THEN.matcher(t);
        if (m.matches()) {
            rest = m.group(2);
            wantedPick = !m.group(1).matches("decline|reject|cut|end");
        }
        String body = null;
        if ((m = TELL_CALLER.matcher(rest)).matches()) body = m.group(1);
        else if (rest.startsWith("say ")) body = rest.substring(4);
        else if (BUSY.contains(rest)) body = rest;
        if (body == null) return null;
        String text = busyText(c, Text.stripSay(body));
        Action a = Action.busyReply(c, text);
        if (!Security.allowed(apps, a)) return blocked(AppRef.CALLS, "handle calls");
        s.incoming = null;
        String lead = wantedPick ? "I can't speak inside a phone call, so I declined it and texted "
                : "Okay. I declined it and texted ";
        return Reply.actEnd(lead + firstName(c) + ": \"" + text + "\"", a);
    }

    private String busyText(Contact c, String body) {
        String boss = owner.isEmpty() ? "My boss" : owner;
        String sign = owner.isEmpty() ? " (Sent by P.A.)" : " (P.A., " + owner + "'s assistant)";
        boolean known = !c.name.equals(c.number);
        String hi = known ? "Hi " + firstName(c) + ", " : "Hi, ";
        if (BUSY.contains(body)) return hi + boss + " is busy right now and will call you back later." + sign;
        return hi + boss + " can't take your call right now and says: " + Text.reshape(body) + sign;
    }

    private static String firstName(Contact c) {
        if (c.name.equals(c.number)) return "the caller";
        return c.name.trim().split("\\s+")[0];
    }

    private Reply callReply(Contact c) {
        Action a = Action.call(c);
        if (!Security.allowed(apps, a)) return blocked(AppRef.CALLS, "make calls");
        return Reply.actEnd("Calling " + c.name + ".", a);
    }

    // ---------- Finding people ----------

    private static final Pattern FIND = Pattern.compile("^(?:find|look for|search for|search|look up|check for)(?: me)? (.+)$");

    private Reply find(String t, long now) {
        Matcher m = FIND.matcher(t);
        if (!m.matches()) return null;
        String who = m.group(1).trim();
        if (Text.isPronoun(who) && s.activeContact != null) return doVerb("find", s.activeContact, null, now);
        List<Contact> found = lookup(who);
        if (found.isEmpty()) {
            if (t.startsWith("search") && s.activeApp == null) return searchReply(who);
            return Reply.talk("I couldn't find " + who + " in your contacts.");
        }
        return resolved("find", found, who, null, now);
    }

    /** Works out who "him", "John" or "my mum" is, then does the verb. */
    private Reply toPerson(String target, String verb, String body, long now) {
        if (Text.isPronoun(target)) {
            if (s.activeContact != null) return doVerb(verb, s.activeContact, body, now);
            return Reply.talk("Who do you mean? Say their name.");
        }
        List<Contact> found = lookup(target);
        if (found.isEmpty()) return Reply.talk("I couldn't find " + target + " in your contacts.");
        return resolved(verb, found, target, body, now);
    }

    private List<Contact> lookup(String name) {
        String n = name.trim();
        if (n.length() < 2) return new ArrayList<>();
        List<Contact> found = book.find(n);
        if (found.isEmpty() && n.startsWith("my ") && n.length() > 4) found = book.find(n.substring(3));
        return found;
    }

    private Reply resolved(String verb, List<Contact> found, String said, String body, long now) {
        if (found.size() == 1) {
            s.activeContact = found.get(0);
            return doVerb(verb, found.get(0), body, now);
        }
        for (Contact c : found) {
            if (c.name.equalsIgnoreCase(said)) {
                s.activeContact = c;
                return doVerb(verb, c, body, now);
            }
        }
        List<Contact> top = new ArrayList<>(found.subList(0, Math.min(3, found.size())));
        s.choices = top;
        s.choiceVerb = verb;
        s.choiceText = body;
        String lead = found.size() > 3 ? "I found " + found.size() + " people, like " : "I found " + found.size() + " people: ";
        return Reply.talk(lead + Text.joinNames(top) + ". Which one?");
    }

    private Reply doVerb(String verb, Contact c, String body, long now) {
        switch (verb) {
            case "call":
                return callReply(c);
            case "message":
                if (body == null || body.trim().isEmpty()) {
                    s.awaitingTextFor = c;
                    return Reply.talk("What should I tell " + c.name + "?");
                }
                return draft(c, body, now);
            default:
                return Reply.talk("I found " + c.name + ". What would you like to do?");
        }
    }

    private static Contact pick(List<Contact> choices, String t) {
        List<String> w = Text.words(t);
        Set<String> said = new HashSet<>(w);
        int idx = -1;
        if (said.contains("first") || said.contains("one") || said.contains("1")) idx = 0;
        if (said.contains("second") || said.contains("two") || said.contains("2")) idx = 1;
        if (said.contains("third") || said.contains("three") || said.contains("3")) idx = 2;
        if (said.contains("last")) idx = choices.size() - 1;
        if (idx >= 0 && idx < choices.size()) return choices.get(idx);
        Contact hit = null;
        for (Contact c : choices) {
            for (String part : c.name.toLowerCase(Locale.ROOT).split("\\s+")) {
                if (part.length() < 2 || !said.contains(part)) continue;
                boolean shared = true;
                for (Contact o : choices) {
                    if (!o.name.toLowerCase(Locale.ROOT).contains(part)) shared = false;
                }
                if (shared) continue;
                if (hit != null && hit != c) return null; // still unclear
                hit = c;
            }
        }
        return hit;
    }

    // ---------- Apps, torch, camera, search ----------

    private static final Pattern OPEN = Pattern.compile("^(?:open|launch|start|go to|show me)(?: the| my)? (.+?)(?: app)?$");

    private Reply open(String t) {
        Matcher m = OPEN.matcher(t);
        if (!m.matches()) return null;
        String name = m.group(1).trim();
        if (name.contains("record")) return Reply.talk("Voice recording isn't ready yet. It's coming in the next update.");
        AppRef app = apps.find(name);
        if (app == null) return Reply.talk("I can't find an app called " + name + " on this phone.");
        Action a = Action.openApp(app);
        if (!Security.allowed(apps, a)) return blocked(app, "open it");
        s.activeApp = app.label.toLowerCase(Locale.ROOT);
        return Reply.act(app.label + " is open.", a);
    }

    private static final Pattern CAMERA = Pattern.compile(
            "^(?:(?:open|launch|start)(?: the| my)? camera(?: app)?|take (?:a |my )?(?:photo|picture|pic|selfie)|snap (?:a |me )?(?:photo|picture|pic)?.*|camera)$");

    private static Reply camera(String t) {
        if (!CAMERA.matcher(t).matches()) return null;
        return Reply.actEnd("Opening the camera.", Action.camera());
    }

    private static final Set<String> LIGHT = new HashSet<>(java.util.Arrays.asList(
            "torch", "touch", "flashlight", "flash", "light", "lights", "torchlight", "touchlight"));

    private static Reply torch(String t) {
        List<String> w = Text.words(t);
        boolean light = false;
        for (String x : w) if (LIGHT.contains(x)) light = true;
        if (!light || w.size() > 7) return null;
        // "touch" is a common mishearing of "torch", but only count it with on/off.
        boolean off = w.contains("off");
        boolean on = w.contains("on") || w.contains("switch") || w.contains("turn") || w.contains("put");
        if (!off && !on && !(w.contains("torch") || w.contains("flashlight") || w.contains("torchlight"))) return null;
        return off ? Reply.act("Torch off.", Action.torch(false)) : Reply.act("Torch on.", Action.torch(true));
    }

    private static final Pattern[] SEARCH = {
        Pattern.compile("^google (?:for )?(.+)$"),
        Pattern.compile("^search (?:on )?(?:google|the web|the internet|online) (?:for )?(.+)$"),
        Pattern.compile("^search for (.+) on (?:google|the internet|the web)$"),
    };

    private static Reply webSearch(String t) {
        for (Pattern p : SEARCH) {
            Matcher m = p.matcher(t);
            if (m.matches()) return searchReply(m.group(1).trim());
        }
        return null;
    }

    private static Reply searchReply(String q) {
        return Reply.actEnd("Searching Google for " + q + ".", Action.search(q));
    }

    private static Reply blocked(AppRef app, String what) {
        return Reply.talk(app.label + " is switched off for P.A., so I can't " + what
                + ". You can allow it in App Access.");
    }

    // ---------- Small talk ----------

    private Reply small(String t, long now) {
        if (t.contains("time") && (t.startsWith("what") || t.startsWith("wetin") || t.startsWith("tell") || t.equals("time")
                || t.startsWith("time now"))) {
            String time = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).format(Instant.ofEpochMilli(now).atZone(zone));
            return Reply.talk("It's " + time + ".");
        }
        if (t.equals("help") || t.startsWith("what can you do") || t.startsWith("wetin you fit do")) {
            return Reply.talk("I can call people, prepare WhatsApp messages, open apps, turn the torch on and off, "
                    + "open the camera, and search Google. Try: call John, or tell John I'm on my way.");
        }
        if (t.equals("hello") || t.equals("hi") || t.startsWith("how are you") || t.equals("good morning")
                || t.equals("good afternoon") || t.equals("good evening") || t.startsWith("how far")) {
            return Reply.talk("Hello! What can I do for you?");
        }
        if (t.startsWith("who are you") || t.startsWith("what's your name") || t.startsWith("what is your name")) {
            return Reply.talk("I'm P.A., your personal assistant from Bash Lucent.");
        }
        return null;
    }

    private static String join(List<String> w, int from, int to) {
        return String.join(" ", w.subList(from, to)).trim();
    }
}
