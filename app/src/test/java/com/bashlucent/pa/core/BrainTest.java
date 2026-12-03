package com.bashlucent.pa.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;

public class BrainTest {
    static final Contact JOHN = new Contact("John Ade", "08031234567");
    static final Contact JOHNNY = new Contact("Johnny Bello", "+2348099990000");
    static final Contact MUM = new Contact("Mum", "08020000000");
    static final AppRef WHATSAPP = new AppRef("WhatsApp", "com.whatsapp");
    static final AppRef GMAIL = new AppRef("Gmail", "com.google.android.gm");

    static class Book implements ContactBook {
        List<Contact> people = new ArrayList<>(Arrays.asList(JOHN, MUM));

        public List<Contact> find(String name) {
            List<Contact> out = new ArrayList<>();
            for (Contact c : people) if (c.name.toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT))) out.add(c);
            return out;
        }
    }

    static class FakeApps implements Apps {
        Map<String, Access> access = new HashMap<>();

        public AppRef find(String spoken) {
            String s = spoken.replace(" ", "").replace("'", "");
            if (s.contains("whatsapp")) return WHATSAPP;
            if (s.contains("gmail") || s.equals("email") || s.equals("myemail")) return GMAIL;
            return null;
        }

        public Access access(AppRef app) {
            Access a = access.get(app.pkg);
            return a == null ? Access.OFF : a;
        }
    }

    Book book;
    FakeApps apps;
    Brain brain;
    long now = 1_000_000L;

    @Before
    public void setUp() {
        book = new Book();
        apps = new FakeApps();
        apps.access.put(WHATSAPP.pkg, Apps.Access.FULL);
        apps.access.put(AppRef.CALLS.pkg, Apps.Access.FULL);
        brain = new Brain(book, apps, new ConversationState(), ZoneId.of("Africa/Lagos"));
    }

    Reply say(String words) {
        now += 2000;
        return brain.handle(words, now);
    }

    @Test
    public void continuousContextWhatsAppConversation() {
        Reply r = say("P.A., open WhatsApp.");
        assertEquals("WhatsApp is open.", r.say);
        assertEquals(Action.Type.OPEN_APP, r.action.type);
        assertTrue(r.listen);

        r = say("Find John");
        assertEquals("I found John Ade. What would you like to do?", r.say);
        assertNull(r.action);

        r = say("Tell him I'll call him later");
        assertEquals("I've prepared the message to John Ade: \"I'll call you later.\" Should I send it?", r.say);
        assertNull("nothing is sent before yes", r.action);

        r = say("Yes");
        assertEquals("Sending.", r.say);
        assertEquals(Action.Type.WHATSAPP_MESSAGE, r.action.type);
        assertEquals("I'll call you later.", r.action.text);
        assertEquals(JOHN, r.action.contact);
        assertTrue(Security.needsOwner(r.action));
        assertFalse(r.listen);
    }

    @Test
    public void noCancelsTheDraft() {
        say("tell John I'm on my way");
        Reply r = say("no don't send it");
        assertEquals("Okay, I won't send it. Anything else?", r.say);
        assertNull(r.action);
        r = say("yes");
        assertNull("nothing left to send", r.action);
    }

    @Test
    public void changeTheDraft() {
        say("tell John I'm on my way");
        Reply r = say("change it to I'll be there at 5");
        assertTrue(r.say, r.say.contains("\"I'll be there at 5.\""));
        r = say("send it");
        assertEquals("I'll be there at 5.", r.action.text);
    }

    @Test
    public void draftExpiresAfterAMinute() {
        say("tell John hello");
        now += ConversationState.CONFIRM_MS + 1;
        Reply r = say("yes");
        assertNull(r.action);
    }

    @Test
    public void callByNameAndByPronoun() {
        Reply r = say("call Mum");
        assertEquals("Calling Mum.", r.say);
        assertEquals(Action.Type.CALL, r.action.type);
        assertEquals("08020000000", r.action.contact.number);
        assertFalse("no listening during a call", r.listen);

        say("find John");
        r = say("call him");
        assertEquals(JOHN, r.action.contact);
    }

    @Test
    public void severalPeopleAskWhichOne() {
        book.people.add(JOHNNY);
        Reply r = say("call John");
        assertEquals("I found 2 people: John Ade and Johnny Bello. Which one?", r.say);
        r = say("Bello");
        assertEquals(JOHNNY, r.action.contact);

        say("call john");
        r = say("the first one");
        assertEquals(JOHN, r.action.contact);
    }

    @Test
    public void askForMessageWords() {
        Reply r = say("send John a message");
        assertEquals("What should I tell John Ade?", r.say);
        r = say("I'm outside");
        assertEquals("I've prepared the message to John Ade: \"I'm outside.\" Should I send it?", r.say);
    }

    @Test
    public void messageForms() {
        assertTrue(say("send a message to Mum saying I'm coming home").say.contains("\"I'm coming home.\""));
        say("no");
        assertTrue(say("tell John that the meeting is at 3").say.contains("\"The meeting is at 3.\""));
        say("no");
        assertTrue(say("tell John to call me").say.contains("\"Please call me.\""));
        say("no");
        assertTrue(say("text Mum I'm on my way").say.contains("Mum: \"I'm on my way.\""));
    }

    @Test
    public void pidgin() {
        say("find John");
        Reply r = say("abeg tell am say I go call am later");
        assertTrue(r.say, r.say.contains("\"I go call you later.\""));
        r = say("oya send am");
        assertEquals(Action.Type.WHATSAPP_MESSAGE, r.action.type);
    }

    @Test
    public void appAccessIsRespected() {
        Reply r = say("open Gmail");
        assertTrue(r.say, r.say.contains("switched off"));
        assertNull(r.action);

        apps.access.put(GMAIL.pkg, Apps.Access.OPEN);
        r = say("open my email");
        assertEquals(Action.Type.OPEN_APP, r.action.type);

        apps.access.put(WHATSAPP.pkg, Apps.Access.OPEN);
        r = say("tell John hello");
        assertTrue(r.say, r.say.contains("switched off"));
        assertNull(brain.state().pending);

        apps.access.put(AppRef.CALLS.pkg, Apps.Access.OFF);
        r = say("call Mum");
        assertNull(r.action);
    }

    @Test
    public void torchCameraSearch() {
        assertEquals(Action.Type.TORCH_ON, say("turn on my flashlight").action.type);
        assertEquals(Action.Type.TORCH_OFF, say("off the torch").action.type);
        assertEquals(Action.Type.TORCH_ON, say("on light").action.type);
        assertEquals(Action.Type.CAMERA, say("open my camera").action.type);
        assertEquals(Action.Type.CAMERA, say("take a selfie").action.type);
        Reply r = say("search Google for sovereign AI");
        assertEquals(Action.Type.WEB_SEARCH, r.action.type);
        assertEquals("sovereign ai", r.action.text);
    }

    @Test
    public void unknownAppAndPerson() {
        assertEquals("I can't find an app called snapchat on this phone.", say("open snapchat").say);
        assertEquals("I couldn't find tunde in your contacts.", say("call Tunde").say);
        assertTrue(say("open recording").say.contains("isn't ready yet"));
    }

    @Test
    public void stopAndBye() {
        say("find John");
        Reply r = say("stop");
        assertFalse(r.listen);
        assertNull(brain.state().activeContact);
        assertFalse(say("thank you").listen);
    }

    @Test
    public void callControl() {
        assertEquals(Action.Type.END_CALL, say("end the call").action.type);
        assertEquals(Action.Type.END_CALL, say("hang up").action.type);
        assertEquals(Action.Type.END_CALL, say("abeg cut the call").action.type);
        assertEquals(Action.Type.ANSWER_CALL, say("answer the call").action.type);
        assertEquals(Action.Type.ANSWER_CALL, say("pick up").action.type);
        apps.access.put(AppRef.CALLS.pkg, Apps.Access.OFF);
        assertNull(say("end call").action);
    }

    @Test
    public void anyContactName() {
        book.people.add(new Contact("Aisha Musa", "08011112222"));
        Reply r = say("tell Aisha I'm outside");
        assertEquals("I've prepared the message to Aisha Musa: \"I'm outside.\" Should I send it?", r.say);
        assertEquals("2348011112222", say("yes").action.contact.whatsappNumber());
    }

    void ringing(Contact c) {
        brain.setOwnerName("Saleem");
        brain.state().incoming = c;
        brain.state().activeContact = c;
    }

    @Test
    public void busyReplyToCaller() {
        ringing(new Contact("Tunde Bakare", "08055556666"));
        Reply r = say("tell him I'm busy");
        assertEquals(Action.Type.BUSY_REPLY, r.action.type);
        assertEquals("Hi Tunde, Saleem is busy right now and will call you back later. (P.A., Saleem's assistant)", r.action.text);
        assertTrue(r.say, r.say.startsWith("Okay. I declined it and texted Tunde"));
        assertNull(brain.state().incoming);
    }

    @Test
    public void pickAndTellExplainsLimit() {
        ringing(new Contact("Mum", "08020000000"));
        Reply r = say("pick it and tell her I'll call her back by 5");
        assertEquals(Action.Type.BUSY_REPLY, r.action.type);
        assertTrue(r.action.text, r.action.text.contains("says: I'll call you back by 5."));
        assertTrue(r.say, r.say.startsWith("I can't speak inside a phone call"));
    }

    @Test
    public void pickOrDeclineRingingCall() {
        ringing(JOHN);
        assertEquals(Action.Type.ANSWER_CALL, say("pick it").action.type);
        ringing(JOHN);
        assertEquals(Action.Type.END_CALL, say("decline").action.type);
        ringing(JOHN);
        assertEquals(Action.Type.BUSY_REPLY, say("abeg tell am say I dey busy").action.type);
    }

    @Test
    public void unknownCallerAndNoOwnerName() {
        brain.state().incoming = new Contact("08099998888", "08099998888");
        Reply r = say("I'm busy");
        assertEquals("Hi, My boss is busy right now and will call you back later. (Sent by P.A.)", r.action.text);
        assertTrue(r.say.contains("texted the caller"));
    }

    @Test
    public void pronounWithoutContext() {
        assertEquals("Who do you mean? Say their name.", say("call him").say);
    }

    @Test
    public void contextExpires() {
        say("find John");
        now += ConversationState.CONTEXT_MS + 1;
        assertEquals("Who do you mean? Say their name.", say("call him").say);
    }

    @Test
    public void timeAndHelp() {
        assertTrue(say("what time is it").say.startsWith("It's "));
        assertNotNull(say("what can you do").say);
        assertTrue(say("blah blah").say.startsWith("Sorry"));
    }

    @Test
    public void phoneNumbersForWhatsApp() {
        assertEquals("2348031234567", Phone.forWhatsApp("0803 123 4567"));
        assertEquals("2348099990000", Phone.forWhatsApp("+234 809 999 0000"));
        assertEquals("447700900123", Phone.forWhatsApp("00447700900123"));
    }

    @Test
    public void ownerSession() {
        OwnerSession o = new OwnerSession();
        assertFalse(o.valid(100));
        o.verified(100);
        assertTrue(o.valid(100 + OwnerSession.WINDOW_MS - 1));
        assertFalse(o.valid(100 + OwnerSession.WINDOW_MS));
        o.verified(100);
        o.end();
        assertFalse(o.valid(200));
    }

    @Test
    public void reshape() {
        assertEquals("I'll call you later.", Text.reshape("i'll call him later"));
        assertEquals("Your phone is ringing.", Text.reshape("her phone is ringing"));
        assertEquals("You are late.", Text.reshape("she is late"));
        assertEquals("I am coming.", Text.reshape("i am coming"));
    }
}
