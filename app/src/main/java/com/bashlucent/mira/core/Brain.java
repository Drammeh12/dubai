package com.bashlucent.mira.core;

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
    private final Memory memory;
    private final Apps apps;
    private final ConversationState s;
    private final ZoneId zone;
    private String owner = "";

    public Brain(ContactBook book, Apps apps, Memory memory, ConversationState state, ZoneId zone) {
        this.book = book;
        this.memory = memory;
        this.apps = apps;
        this.s = state;
        this.zone = zone;
    }

    /** The owner's name, used when Mira speaks or writes for them ("Saleem is busy"). */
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
                return Reply.actEnd(a.type == Action.Type.SMS_MESSAGE ? "Message sent to " + a.contact.name + "." : "Sending.", a);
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

        // Mira asked "When should I remind you?"
        if (s.awaitingReminder != null) {
            String what = s.awaitingReminder;
            s.awaitingReminder = null;
            Times.Found f = Times.find(t, now, zone, false);
            if (f != null) return reminderReply(what, f.atMillis, now);
        }

        // 3. Mira asked "What should I tell John?"
        if (s.awaitingTextFor != null) {
            Contact c = s.awaitingTextFor;
            s.awaitingTextFor = null;
            return draft(c, t, now);
        }

        // 4. Mira asked "Which one?"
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
        if ((r = remember(t, now)) != null) return r;
        if ((r = reply(t, now)) != null) return r;
        if ((r = readMessages(t)) != null) return r;
        if ((r = callBack(t)) != null) return r;
        if ((r = clock(t, now)) != null) return r;
        if ((r = recording(t)) != null) return r;
        if ((r = deviceSettings(t)) != null) return r;
        if ((r = phoneControl(t)) != null) return r;
        if ((r = media(t)) != null) return r;
        if ((r = callControl(t)) != null) return r;
        if ((r = message(t, now)) != null) return r;
        if ((r = call(t, now)) != null) return r;
        if ((r = camera(t)) != null) return r;
        if ((r = webSearch(t)) != null) return r;
        if ((r = open(t)) != null) return r;
        if ((r = torch(t)) != null) return r;
        if ((r = find(t, now)) != null) return r;
        if ((r = small(t, now)) != null) return r;
        if ((r = recall(t)) != null) return r;
        // Anything else goes to the AI for a spoken answer, if the owner turned smart answers on.
        // The AI can only talk: it never gets to do anything on the phone.
        return Reply.act("", Action.askAi(heard.trim()));
    }

    // ---------- Messages ----------

    private static final Pattern TELL = Pattern.compile("^tell (.+)$");
    private static final Pattern SEND_TO = Pattern.compile(
            "^(?:send|write)(?: a| an)?(?: whatsapp| text)? (?:message|text|whatsapp|msg)(?: message)? to (.+)$");
    private static final Pattern SEND_PERSON = Pattern.compile(
            "^send (.+?) (?:a|an) (?:whatsapp |text )?(?:message|text|whatsapp|msg)(?: message)?(?: (.+))?$");
    private static final Pattern SEND_BARE = Pattern.compile(
            "^(?:send|write)(?: a| an)?(?: whatsapp| text)? (?:message|text|whatsapp|msg)(?: message)?$");
    private static final Pattern MESSAGE = Pattern.compile("^(?:message|text|whatsapp|sms) (.+)$");
    private static final Pattern SMS_TO = Pattern.compile("^send (?:an? )?(?:sms|text message) to (.+)$");
    /** The owner asked for SMS ("sms John...", "send a text message to..."), not WhatsApp. */
    private boolean bySms;

    private Reply message(String t, long now) {
        bySms = t.startsWith("sms ") || t.contains(" sms") || t.contains("text message") || t.endsWith(" by text");
        if (bySms) t = t.replaceFirst(" (?:by|via|on|through) (?:sms|text)$", "");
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
            else if ((m = SMS_TO.matcher(t)).matches()) rest = m.group(1);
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
        AppRef wa = bySms ? null : apps.find("whatsapp");
        bySms = false;
        // No WhatsApp (or the owner asked for SMS): send a normal text message instead.
        Action a = wa == null ? Action.sms(c, Text.reshape(rawText)) : Action.whatsapp(wa, c, Text.reshape(rawText));
        if (!Security.allowed(apps, a)) return blocked(a.app, "send messages");
        s.activeContact = c;
        s.pending = a;
        s.pendingAt = now;
        return confirm(a);
    }

    private static Reply confirm(Action a) {
        String kind = a.type == Action.Type.SMS_MESSAGE ? "text message" : "message";
        return Reply.talk("I've prepared the " + kind + " to " + a.contact.name + ": \"" + a.text + "\" Should I send it?");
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
        String sign = owner.isEmpty() ? " (Sent by Mira)" : " (Mira, " + owner + "'s assistant)";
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
        if (found.isEmpty()) {
            if (target.startsWith("my ")) {
                String role = target.substring(3);
                return Reply.talk("Who is your " + role + "? Say: my " + role + " is, then their name as saved in your contacts.");
            }
            return Reply.talk("I couldn't find " + target + " in your contacts.");
        }
        return resolved(verb, found, target, body, now);
    }

    private List<Contact> lookup(String name) {
        String n = name.trim();
        if (n.length() < 2) return new ArrayList<>();
        if (n.startsWith("my ") && n.length() > 4) {
            Contact c = memory.person(n.substring(3));
            if (c != null) return new ArrayList<>(java.util.Collections.singletonList(c));
        }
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
            case "alias":
                memory.rememberPerson(body, c);
                return Reply.talk("Got it. Your " + body + " is " + c.name + ".");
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
        return Reply.talk(app.label + " is switched off for Mira, so I can't " + what
                + ". You can allow it in App Access.");
    }

    // ---------- Personal memory ----------

    private static final Pattern MY_IS = Pattern.compile("^(?:remember |note |save |know )?(?:that )?my ([a-z' ]{2,30}?) (?:is|na) (.+)$");
    private static final Pattern REMEMBER = Pattern.compile("^(?:remember|note|keep in mind|don't forget|save a note)(?: that)? (.+)$");
    private static final Pattern FORGET = Pattern.compile("^(?:forget|delete|remove)(?: that| the note| about)? (.+)$");
    private static final Pattern WHO_IS_MY = Pattern.compile("^who(?: is|'s) my (.+)$");

    private Reply remember(String t, long now) {
        Matcher m;
        if (t.equals("what do you remember") || t.startsWith("what do you know about me") || t.equals("what have you remembered")
                || t.startsWith("what do you remember about me")) {
            List<String> parts = new ArrayList<>();
            for (java.util.Map.Entry<String, String> e : memory.people().entrySet()) {
                parts.add("your " + e.getKey() + " is " + e.getValue());
            }
            List<String> notes = memory.notes();
            for (int i = Math.max(0, notes.size() - 5); i < notes.size(); i++) parts.add(notes.get(i));
            if (parts.isEmpty()) return Reply.talk("Nothing yet. Tell me things like: my wife is Aisha, or remember my car is at level 2.");
            return Reply.talk("I remember that " + String.join("; ", parts) + ".");
        }
        if ((m = WHO_IS_MY.matcher(t)).matches()) {
            Contact c = memory.person(m.group(1).trim());
            if (c == null) return Reply.talk("You haven't told me who your " + m.group(1).trim() + " is.");
            s.activeContact = c;
            return Reply.talk("Your " + m.group(1).trim() + " is " + c.name + ".");
        }
        if ((m = FORGET.matcher(t)).matches()) {
            String what = m.group(1).trim();
            if (what.startsWith("my ") && memory.forgetPerson(what.substring(3))) return Reply.talk("Okay, I've forgotten who your " + what.substring(3) + " is.");
            if (memory.forgetNote(what)) return Reply.talk("Okay, I've forgotten that.");
            if (what.equals("everything") || what.equals("all")) return Reply.talk("To clear everything, open Mira, then What Mira remembers.");
            return null;
        }
        if ((m = MY_IS.matcher(t)).matches()) {
            String role = m.group(1).trim();
            String who = m.group(2).trim();
            List<Contact> found = who.split(" ").length <= 4 ? book.find(who) : new ArrayList<>();
            if (found.size() == 1 || (!found.isEmpty() && found.get(0).name.equalsIgnoreCase(who))) {
                memory.rememberPerson(role, found.get(0));
                s.activeContact = found.get(0);
                return Reply.talk("Got it. Your " + role + " is " + found.get(0).name + ".");
            }
            if (found.size() > 1) return resolved("alias", found, who, role, now);
            boolean explicit = t.startsWith("remember") || t.startsWith("note") || t.startsWith("save") || t.startsWith("know");
            if (!explicit && who.split(" ").length <= 3 && !who.contains(" at ") && !who.contains(" in ")) return null;
            memory.addNote("your " + role + " is " + who);
            return Reply.talk("I'll remember that your " + role + " is " + who + ".");
        }
        if ((m = REMEMBER.matcher(t)).matches()) {
            String note = Text.mine(m.group(1).trim());
            memory.addNote(note);
            return Reply.talk("I'll remember that " + note + ".");
        }
        return null;
    }

    private static final Set<String> SMALL_WORDS = new HashSet<>(java.util.Arrays.asList(
            "what", "where", "when", "who", "how", "is", "are", "my", "the", "did", "do", "i", "put", "keep", "a", "an",
            "you", "your", "me", "tell", "remember", "was", "it", "of", "to", "in", "on", "at"));

    /** "Where is my car?" answered from notes the owner asked Mira to keep. */
    private Reply recall(String t) {
        if (!t.matches("^(where|what|when|who|which|how|do you remember|tell me).*")) return null;
        String best = null;
        int bestScore = 0;
        for (String note : memory.notes()) {
            Set<String> nw = new HashSet<>(Text.words(note.toLowerCase(Locale.ROOT)));
            int score = 0;
            for (String w : Text.words(t)) if (w.length() > 2 && !SMALL_WORDS.contains(w) && nw.contains(w)) score++;
            if (score > bestScore) {
                bestScore = score;
                best = note;
            }
        }
        return best == null ? null : Reply.talk("You told me " + best + ".");
    }

    // ---------- Messages: read and reply ----------

    private static final Pattern READ = Pattern.compile(
            "^(?:read|check)(?: me)?(?: my| the| all)?(?: new| latest| last| unread| recent)?(?: whatsapp| text| sms)? (messages?|texts?|chats?|notifications?|emails?|mails?|mail)(?: from (.+))?$");
    private static final Pattern ANY_NEW = Pattern.compile(
            "^(?:do i have |any |have i got )(?:any )?(?:new |unread )?(messages?|texts?|emails?|mails?)(?: from (.+))?$");
    private static final Pattern WHAT_SAID = Pattern.compile("^what (?:did|does) (.+?) (?:say|send|write|text|want)(?: me)?$");
    private static final Pattern READ_FROM = Pattern.compile("^read (.+?)'s (?:message|messages|text|email|mail)s?$");

    private Reply readMessages(String t) {
        Matcher m;
        String kind = "messages";
        String from = null;
        if ((m = READ.matcher(t)).matches() || (m = ANY_NEW.matcher(t)).matches()) {
            if (m.group(1).startsWith("e") || m.group(1).startsWith("mail")) kind = "email";
            from = m.group(2);
        } else if ((m = WHAT_SAID.matcher(t)).matches()) {
            from = m.group(1);
        } else if ((m = READ_FROM.matcher(t)).matches()) {
            from = m.group(1);
        } else {
            return null;
        }
        if (from != null) {
            from = from.trim();
            if (Text.isPronoun(from)) from = s.lastSender != null ? s.lastSender : s.activeContact != null ? s.activeContact.name : null;
            else if (from.startsWith("my ")) {
                Contact c = memory.person(from.substring(3));
                if (c != null) from = c.name;
            }
        }
        Action a = Action.readMessages(kind, from);
        if (!Security.allowed(apps, a)) return blocked(AppRef.MESSAGES, "read your messages");
        return Reply.act("", a);
    }

    private static final Pattern REPLY = Pattern.compile(
            "^(?:reply|respond|answer|reply to|respond to)(?: (him|her|them|am|my \\w+|\\w+))?(?: (?:and )?(?:say|saying|that|tell (?:him|her|them|am)))? (.+)$");

    private Reply reply(String t, long now) {
        if (!t.startsWith("reply") && !t.startsWith("respond")) return null;
        Matcher m = REPLY.matcher(t);
        if (!m.matches()) return Reply.talk("What should I reply?");
        String who = m.group(1);
        String body = m.group(2);
        String name;
        if (who == null || Text.isPronoun(who)) {
            name = s.lastSender != null ? s.lastSender : s.activeContact != null ? s.activeContact.name : null;
            if (name == null) return Reply.talk("Who should I reply to? Say: read my messages first, or reply John, then the message.");
        } else if (who.startsWith("my ")) {
            Contact c = memory.person(who.substring(3));
            if (c == null) return Reply.talk("Who is your " + who.substring(3) + "?");
            name = c.name;
        } else {
            name = who;
        }
        Action a = Action.reply(name, Text.reshape(Text.stripSay(body)));
        if (!Security.allowed(apps, a)) return blocked(AppRef.MESSAGES, "reply to messages");
        s.pending = a;
        s.pendingAt = now;
        return Reply.talk("I'll reply to " + name + ": \"" + a.text + "\" Should I send it?");
    }

    // ---------- Calls: missed calls and call back ----------

    private Reply callBack(String t) {
        if (t.matches("^(?:who called(?: me)?(?: today)?|any missed calls?|did (?:anybody|anyone|somebody|someone) call(?: me)?|(?:read |check )?(?:my )?missed calls?)$")) {
            Action a = Action.missedCalls();
            if (!Security.allowed(apps, a)) return blocked(AppRef.CALLS, "check your calls");
            return Reply.act("", a);
        }
        if (t.matches("^(?:call back|call them back|return (?:the|my) (?:last )?call|call (?:the )?last (?:person|number|caller|call)|call back the last (?:person|caller|number))$")) {
            if (t.equals("call back") && s.activeContact != null) return callReply(s.activeContact);
            Action a = Action.callBack();
            if (!Security.allowed(apps, a)) return blocked(AppRef.CALLS, "make calls");
            return Reply.actEnd("Calling back your last caller.", a);
        }
        return null;
    }

    // ---------- Alarms, timers, reminders ----------

    private static final Pattern REMIND = Pattern.compile("^remind me(?: to| about| of| that)? (.+)$");

    private Reply clock(String t, long now) {
        Matcher m;
        if (t.matches("^(?:what are |read |show |list )?(?:my |all my )?reminders$") || t.equals("what are my reminders")
                || t.startsWith("do i have any reminders")) {
            return Reply.act("", Action.listReminders());
        }
        if (t.matches("^(?:cancel|delete|clear|remove) (?:all )?(?:my )?reminders?$")) {
            return Reply.act("Okay, I've cleared your reminders.", Action.clearReminders());
        }
        if (t.contains("timer") && (t.startsWith("set") || t.startsWith("start") || t.startsWith("timer") || t.startsWith("put")
                || t.matches("^\\d+ (?:minutes?|seconds?|hours?) timer$"))) {
            long secs = Times.duration(t);
            if (secs <= 0) return Reply.talk("For how long? Say: set a timer for 10 minutes.");
            return Reply.act("Timer set for " + Times.duration(secs) + ".", Action.timer(secs));
        }
        if (t.startsWith("wake me") || t.contains("alarm") && (t.startsWith("set") || t.startsWith("alarm") || t.startsWith("put")
                || t.startsWith("create") || t.startsWith("add") || t.startsWith("make"))) {
            Times.Found f = Times.find(t, now, zone, true);
            if (f == null) return Reply.talk("For what time? Say: wake me up at 6.");
            return Reply.act("Alarm set for " + Times.clock(f.minutesOfDay) + ".", Action.alarm(f.minutesOfDay, "Mira"));
        }
        if ((m = REMIND.matcher(t)).matches()) {
            Times.Found f = Times.find(m.group(1), now, zone, false);
            if (f == null) {
                s.awaitingReminder = cleanReminder(m.group(1));
                return Reply.talk("When should I remind you?");
            }
            String what = cleanReminder(f.rest);
            if (what.isEmpty()) {
                return Reply.talk("What should I remind you about?");
            }
            return reminderReply(what, f.atMillis, now);
        }
        return null;
    }

    private static String cleanReminder(String what) {
        String w = what.trim().replaceFirst("^(to|about|of|that) ", "").replaceFirst(" (to|about|of)$", "").trim();
        return Text.mine(w);
    }

    private Reply reminderReply(String what, long at, long now) {
        return Reply.act("Okay, I'll remind you " + Times.when(at, now, zone) + " to " + what + ".", Action.reminder(at, what));
    }

    // ---------- Recording ----------

    private static Reply recording(String t) {
        if (!t.contains("record") && !t.contains("voice note") && !t.contains("memo")) return null;
        if (t.matches("^(?:start|begin|start a|start the|start voice|start audio)?(?: a| the)? ?(?:voice |audio )?record(?:ing)?(?: a voice note| voice| audio| this| now)?$")
                || t.matches("^(?:record|take|make) (?:a )?(?:voice note|audio|voice memo|memo)$")) {
            return Reply.actEnd("Recording now. Open Mira and say stop recording when you're done.", Action.record(Action.Type.RECORD_START));
        }
        if (t.matches("^pause(?: the| my)? recording$")) return Reply.actEnd("Recording paused.", Action.record(Action.Type.RECORD_PAUSE));
        if (t.matches("^(?:resume|continue|unpause)(?: the| my)? recording$")) return Reply.actEnd("Recording again.", Action.record(Action.Type.RECORD_RESUME));
        if (t.matches("^(?:stop|end|finish|save)(?: the| my)? recording$")) return Reply.actEnd("", Action.record(Action.Type.RECORD_STOP));
        return null;
    }

    // ---------- Volume, ringer, battery, Wi-Fi and phone control ----------

    private static Reply deviceSettings(String t) {
        if (t.matches("^(?:volume up|increase(?: the)? volume|turn(?: the)? volume up|turn it up|louder|raise(?: the)? volume)$")) return Reply.act("Volume up.", Action.volume("up"));
        if (t.matches("^(?:volume down|reduce(?: the)? volume|decrease(?: the)? volume|lower(?: the)? volume|turn(?: the)? volume down|turn it down|quieter)$")) return Reply.act("Volume down.", Action.volume("down"));
        if (t.matches("^(?:max(?:imum)? volume|full volume|volume (?:to )?(?:max|full))$")) return Reply.act("Volume at maximum.", Action.volume("max"));
        if (t.matches("^(?:mute|mute(?: the)? (?:music|sound|media|volume))$")) return Reply.act("Muted.", Action.volume("mute"));
        if (t.equals("unmute")) return Reply.act("Sound is back on.", Action.volume("unmute"));
        if (t.matches("^(?:(?:put|turn|switch|set)(?: my| the)? phone (?:on|to) )?(?:silent|silence)(?: mode)?$|^silent my phone$")) return Reply.act("Your phone is on silent.", Action.ringer("silent"));
        if (t.matches("^(?:(?:put|turn|switch|set)(?: my| the)? phone (?:on|to) )?vibrat(?:e|ion)(?: mode)?$")) return Reply.act("Your phone is on vibrate.", Action.ringer("vibrate"));
        if (t.matches("^(?:ring(?:ing)? mode|normal mode|turn off silent(?: mode)?|unsilent|sound mode|general mode)$")) return Reply.act("Your phone will ring again.", Action.ringer("normal"));
        if (t.contains("battery") || t.equals("how much charge do i have") || t.startsWith("how much charge")) return Reply.act("", Action.battery());
        Matcher m = Pattern.compile("^(?:open|show|turn on|turn off|switch on|switch off|on|off|enable|disable)(?: the| my)? (wi ?fi|wifi|bluetooth|mobile data|data|internet|location|gps|hotspot|airplane mode|flight mode|settings)$").matcher(t);
        if (m.matches()) {
            String w = m.group(1).replace(" ", "");
            String key = w.startsWith("wi") ? "wifi" : w.equals("gps") ? "location" : w.contains("data") || w.equals("internet") ? "data"
                    : w.contains("plane") || w.contains("flight") ? "airplane" : w;
            String name = key.equals("wifi") ? "Wi-Fi" : key.equals("data") ? "mobile data" : key.equals("airplane") ? "airplane mode" : key;
            if (key.equals("settings")) return Reply.actEnd("Opening Settings.", Action.settings("settings"));
            return Reply.act("Here's " + name + ". Android only lets you switch it yourself, so tap it.", Action.settings(key));
        }
        return null;
    }

    private static Reply phoneControl(String t) {
        if (t.matches("^(?:go back|back|go to the previous screen)$")) return Reply.actEnd("", Action.phone("back"));
        if (t.matches("^(?:go home|home|home screen|go to (?:the )?home screen)$")) return Reply.actEnd("", Action.phone("home"));
        if (t.matches("^(?:take a screenshot|screenshot|take screenshot|capture(?: the)? screen|screen shot)$")) return Reply.actEnd("", Action.phone("screenshot"));
        if (t.matches("^(?:lock(?: the| my)? (?:phone|screen)|lock it)$")) return Reply.actEnd("Locking your phone.", Action.phone("lock"));
        if (t.matches("^(?:show|open|pull down)(?: my| the)? notifications$")) return Reply.actEnd("", Action.phone("notifications"));
        if (t.matches("^(?:show|open)?(?: my| the)? recent apps$|^recents$")) return Reply.actEnd("", Action.phone("recents"));
        return null;
    }

    // ---------- Directions and music ----------

    private static final Pattern NAV = Pattern.compile(
            "^(?:take me to|directions to|give me directions to|navigate to|how do i get to|show me the way to|drive to|route to|direct me to|show me how to get to|take me go) (.+)$");
    private static final Pattern PLAY = Pattern.compile(
            "^play(?: me)?(?: some| the song| the music| music by| songs by| song)? (.+?)(?: on (youtube music|youtube|spotify|audiomack|boomplay|apple music))?$");

    private Reply media(String t) {
        Matcher m = NAV.matcher(t);
        if (m.matches()) return Reply.actEnd("Getting directions to " + Text.title(m.group(1)) + ".", Action.navigate(m.group(1)));
        m = PLAY.matcher(t);
        if (m.matches()) {
            String what = m.group(1).trim();
            String where = m.group(2);
            if (what.equals("music") || what.equals("songs") || what.equals("something")) what = "music";
            if (where == null || where.equals("youtube")) return Reply.actEnd("Here's " + Text.title(what) + " on YouTube.", Action.play(what, where));
            String on = where.equals("youtube music") ? "YouTube Music" : Character.toUpperCase(where.charAt(0)) + where.substring(1);
            return Reply.actEnd("Playing " + Text.title(what) + " on " + on + ".", Action.play(what, where));
        }
        return null;
    }

    // ---------- Small talk ----------

    private Reply small(String t, long now) {
        if (t.contains("time") && (t.startsWith("what") || t.startsWith("wetin") || t.startsWith("tell") || t.equals("time")
                || t.startsWith("time now"))) {
            String time = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).format(Instant.ofEpochMilli(now).atZone(zone));
            return Reply.talk("It's " + time + ".");
        }
        if (t.equals("help") || t.startsWith("what can you do") || t.startsWith("wetin you fit do")) {
            return Reply.talk("I can call and text people, send WhatsApp messages, read and reply to your messages, "
                    + "handle incoming calls, set alarms, timers and reminders, record voice notes, play music, give directions, "
                    + "control volume, the torch and the camera, open apps, search Google, and remember things for you. "
                    + "Try: tell my wife I'm on my way.");
        }
        if (t.equals("hello") || t.equals("hi") || t.startsWith("how are you") || t.equals("good morning")
                || t.equals("good afternoon") || t.equals("good evening") || t.startsWith("how far")) {
            return Reply.talk("Hello! What can I do for you?");
        }
        if (t.startsWith("who are you") || t.startsWith("what's your name") || t.startsWith("what is your name")) {
            return Reply.talk("I'm Mira, your personal assistant from Bash Lucent.");
        }
        return null;
    }

    private static String join(List<String> w, int from, int to) {
        return String.join(" ", w.subList(from, to)).trim();
    }
}
