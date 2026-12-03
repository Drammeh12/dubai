package com.bashlucent.mira.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Text helpers for understanding what was said (English and some Pidgin). */
public final class Text {
    private Text() {}

    private static final String[] LEAD = {
        "hey ", "hi ", "hello ", "okay ", "ok ", "mira ", "meera ", "mirror ", "myra ", "mera ", "mila ", "please ", "abeg ", "kindly ",
        "can you ", "could you ", "will you ", "would you ", "i want you to ", "make you ", "help me ", "i need you to ",
    };

    private static final Set<String> WAKE = new HashSet<>(Arrays.asList(
            "mira", "meera", "mirror", "myra", "mera", "mila", "hey mira", "hey mirror", "hi mira", "hello mira"));

    /** Lower case, no punctuation (apostrophes kept), single spaces, wake word and "please" removed. */
    public static String normalize(String heard) {
        if (heard == null) return "";
        String t = heard.toLowerCase().replace('’', '\'').replace('‘', '\'');
        t = t.replaceAll("[^a-z0-9' ]", " ").replaceAll("\\s+", " ").trim();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String p : LEAD) {
                if (t.startsWith(p)) {
                    t = t.substring(p.length()).trim();
                    changed = true;
                }
            }
            if (WAKE.contains(t)) t = "";
        }
        for (String end : new String[] {" please", " abeg", " for me"}) {
            if (t.endsWith(end)) t = t.substring(0, t.length() - end.length()).trim();
        }
        return t;
    }

    public static List<String> words(String t) {
        return t.isEmpty() ? Arrays.asList() : Arrays.asList(t.split(" "));
    }

    private static Set<String> set(String... w) {
        return new HashSet<>(Arrays.asList(w));
    }

    private static final Set<String> YES_STRONG = set("yes", "yeah", "yep", "yup", "sure", "ok", "okay", "oya",
            "correct", "confirm", "send", "ahead", "alright", "do");
    private static final Set<String> YES_ALL = set("yes", "yeah", "yep", "yup", "sure", "ok", "okay", "oya", "correct",
            "confirm", "send", "it", "go", "ahead", "do", "now", "please", "am", "abeg", "right", "alright", "that's", "thats");

    /** "Yes", "send it", "go ahead", "oya send am". Only short confirmations, never a new command. */
    public static boolean isYes(String t) {
        return onlyWords(t, YES_ALL, YES_STRONG);
    }

    private static final Set<String> NO_STRONG = set("no", "nope", "don't", "dont", "not", "cancel", "nah", "wait", "stop");
    private static final Set<String> NO_ALL = set("no", "nope", "don't", "dont", "do", "not", "send", "it", "cancel",
            "stop", "wait", "nah", "never", "mind", "leave", "am", "abeg", "please", "yet");

    public static boolean isNo(String t) {
        return onlyWords(t, NO_ALL, NO_STRONG);
    }

    private static boolean onlyWords(String t, Set<String> allowed, Set<String> needOne) {
        List<String> w = words(t);
        if (w.isEmpty() || w.size() > 5) return false;
        boolean strong = false;
        for (String x : w) {
            if (!allowed.contains(x)) return false;
            if (needOne.contains(x)) strong = true;
        }
        return strong;
    }

    private static final Set<String> STOP = set("stop", "cancel", "never mind", "nevermind", "forget it", "leave it",
            "leave am", "stop listening", "be quiet", "quiet", "shut up", "start again");

    public static boolean isStop(String t) {
        return STOP.contains(t);
    }

    private static final Set<String> BYE = set("bye", "goodbye", "bye bye", "thank you", "thanks", "thank you very much",
            "that's all", "thats all", "that's it", "thats it", "nothing", "no thanks", "no thank you", "i'm done",
            "im done", "done", "nothing else");

    public static boolean isBye(String t) {
        return BYE.contains(t);
    }

    private static final Set<String> PRONOUN = set("him", "her", "them", "am", "he", "she", "they");

    public static boolean isPronoun(String w) {
        return PRONOUN.contains(w);
    }

    private static final Set<String> NOT_A_NOUN = set("later", "now", "back", "today", "tomorrow", "tonight", "again",
            "soon", "that", "to", "and", "when", "if", "so", "know", "please", "for", "with", "at", "in", "on", "too",
            "first", "after", "before", "o");

    /**
     * Turns what the user said about a person into what is said to that person.
     * "I'll call him later" becomes "I'll call you later." and "to call me" becomes "Please call me."
     */
    public static String reshape(String body) {
        List<String> w = new java.util.ArrayList<>(words(body.trim()));
        if (w.isEmpty()) return "";
        boolean please = false;
        if (w.get(0).equals("to") && w.size() > 1) {
            w.remove(0);
            please = true;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < w.size(); i++) {
            String x = w.get(i);
            String prev = i > 0 ? w.get(i - 1) : "";
            String next = i + 1 < w.size() ? w.get(i + 1) : "";
            boolean afterYou = prev.equals("he") || prev.equals("she") || prev.equals("they");
            String y;
            switch (x) {
                case "him": case "them": y = "you"; break;
                case "her": y = (!next.isEmpty() && !NOT_A_NOUN.contains(next)) ? "your" : "you"; break;
                case "his": case "their": y = "your"; break;
                case "hers": case "theirs": y = "yours"; break;
                case "himself": case "herself": y = "yourself"; break;
                case "he": case "she": case "they": y = "you"; break;
                case "he's": case "she's": case "they're": y = "you're"; break;
                case "he'll": case "she'll": case "they'll": y = "you'll"; break;
                case "is": y = afterYou ? "are" : x; break;
                case "was": y = afterYou ? "were" : x; break;
                case "has": y = afterYou ? "have" : x; break;
                case "am": y = prev.equals("i") ? x : "you"; break; // Pidgin: "I go call am" means "I go call you"
                case "i": y = "I"; break;
                case "i'll": y = "I'll"; break;
                case "i'm": y = "I'm"; break;
                case "i've": y = "I've"; break;
                case "i'd": y = "I'd"; break;
                default: y = x;
            }
            if (out.length() > 0) out.append(' ');
            out.append(y);
        }
        String s = out.toString();
        if (please) s = "please " + s;
        s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
        char last = s.charAt(s.length() - 1);
        if (last != '.' && last != '?' && last != '!') s += ".";
        return s;
    }

    /** Turns the owner's words into Mira's words about them: "my car" becomes "your car", "I parked" becomes "you parked". */
    public static String mine(String t) {
        List<String> w = words(t.trim());
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < w.size(); i++) {
            String x = w.get(i);
            String prev = i > 0 ? w.get(i - 1) : "";
            String y;
            switch (x) {
                case "my": y = "your"; break;
                case "mine": y = "yours"; break;
                case "myself": y = "yourself"; break;
                case "me": y = "you"; break;
                case "i": y = "you"; break;
                case "i'm": y = "you're"; break;
                case "i've": y = "you've"; break;
                case "i'll": y = "you'll"; break;
                case "i'd": y = "you'd"; break;
                case "am": y = prev.equals("i") ? "are" : x; break;
                case "was": y = prev.equals("i") ? "were" : x; break;
                default: y = x;
            }
            if (out.length() > 0) out.append(' ');
            out.append(y);
        }
        return out.toString();
    }

    /** "burna boy" becomes "Burna Boy", for names of songs, artists and places. */
    public static String title(String t) {
        StringBuilder b = new StringBuilder();
        for (String w : words(t.trim())) {
            if (b.length() > 0) b.append(' ');
            b.append(w.isEmpty() ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1));
        }
        return b.toString();
    }

    /** "John", "John and Ada", "John, Ada and Bola". */
    public static String joinNames(List<Contact> people) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < people.size(); i++) {
            if (i > 0) b.append(i == people.size() - 1 ? " and " : ", ");
            b.append(people.get(i).name);
        }
        return b.toString();
    }

    /** Removes a leading "that", "say", "saying" or "to say" before message words. */
    public static String stripSay(String s) {
        String t = s.trim();
        for (String p : new String[] {"to say that ", "to say ", "say that ", "saying that ", "saying ", "that ", "say "}) {
            if (t.startsWith(p)) return t.substring(p.length()).trim();
        }
        return t;
    }
}
