package com.bashlucent.mira.core;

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

    static class FakeMemory implements Memory {
        Map<String, Contact> people = new HashMap<>();
        List<String> notes = new ArrayList<>();
        public Contact person(String role) { return people.get(role); }
        public void rememberPerson(String role, Contact c) { people.put(role, c); }
        public boolean forgetPerson(String role) { return people.remove(role) != null; }
        public Map<String, String> people() {
            Map<String, String> m = new HashMap<>();
            for (Map.Entry<String, Contact> e : people.entrySet()) m.put(e.getKey(), e.getValue().name);
            return m;
        }
        public List<String> notes() { return notes; }
        public void addNote(String note) { notes.add(note); }
        public boolean forgetNote(String words) { return notes.removeIf(n -> n.contains(words)); }
    }

    Book book;
    FakeApps apps;
    FakeMemory memory;
    Brain brain;
    long now = 1_000_000L;

    @Before
    public void setUp() {
        book = new Book();
        apps = new FakeApps();
        memory = new FakeMemory();
        apps.access.put(WHATSAPP.pkg, Apps.Access.FULL);
        apps.access.put(AppRef.CALLS.pkg, Apps.Access.FULL);
        apps.access.put(AppRef.MESSAGES.pkg, Apps.Access.FULL);
        apps.access.put(AppRef.SMS.pkg, Apps.Access.FULL);
        brain = new Brain(book, apps, memory, new ConversationState(), ZoneId.of("Africa/Lagos"));
    }

    Reply say(String words) {
        now += 2000;
        return brain.handle(words, now);
    }

    @Test
    public void continuousContextWhatsAppConversation() {
        Reply r = say("Mira, open WhatsApp.");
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
        assertEquals("Hi Tunde, Saleem is busy right now and will call you back later. (Mira, Saleem's assistant)", r.action.text);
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
        assertEquals("Hi, My boss is busy right now and will call you back later. (Sent by Mira)", r.action.text);
        assertTrue(r.say.contains("texted the caller"));
    }

    // 2026-12-03 06:30 in Lagos
    static final long MORNING = java.time.ZonedDateTime.of(2026, 12, 3, 6, 30, 0, 0, ZoneId.of("Africa/Lagos")).toInstant().toEpochMilli();

    @Test
    public void memoryOfPeople() {
        book.people.add(new Contact("Aisha Musa", "08011112222"));
        assertEquals("Got it. Your wife is Aisha Musa.", say("my wife is Aisha").say);
        Reply r = say("call my wife");
        assertEquals("Aisha Musa", r.action.contact.name);
        r = say("tell my wife I'm on my way");
        assertTrue(r.say, r.say.contains("Aisha Musa: \"I'm on my way.\""));
        say("no");
        assertEquals("Your wife is Aisha Musa.", say("who is my wife").say);
        assertTrue(say("what do you remember").say.contains("your wife is Aisha Musa"));
        assertTrue(say("forget my wife").say.contains("forgotten"));
        assertTrue(say("call my wife").say.startsWith("Who is your wife?"));
    }

    @Test
    public void notesAndRecall() {
        assertEquals("I'll remember that your car is parked at level 2.", say("remember my car is parked at level 2").say);
        assertEquals("You told me your car is parked at level 2.", say("where is my car").say);
        assertTrue(say("forget car").say.contains("forgotten"));
        assertEquals(Action.Type.ASK_AI, say("where is my car").action.type);
    }

    @Test
    public void alarmsTimersReminders() {
        now = MORNING;
        Reply r = say("wake me up at 6 30 am");
        assertEquals(Action.Type.ALARM, r.action.type);
        assertEquals(6 * 60 + 30, r.action.when);
        assertEquals("Alarm set for 6:30 AM.", r.say);
        assertEquals(7 * 60, say("set an alarm for 7").action.when);
        assertEquals(19 * 60, say("set alarm for 7 pm").action.when);

        r = say("set a timer for 10 minutes");
        assertEquals(600, r.action.when);
        assertEquals("Timer set for 10 minutes.", r.say);
        assertEquals(5400, say("set a timer for 1 hour 30 minutes").action.when);

        r = say("remind me to call mum at 5 pm");
        assertEquals(Action.Type.REMINDER, r.action.type);
        assertEquals("call mum", r.action.text);
        assertEquals("Okay, I'll remind you at 5:00 PM to call mum.", r.say);

        r = say("remind me in 20 minutes to check the food");
        assertEquals("check the food", r.action.text);
        assertTrue(r.say, r.say.contains("in 20 minutes"));

        r = say("remind me about my meeting tomorrow");
        assertEquals("your meeting", r.action.text);
        assertTrue(r.say, r.say.contains("tomorrow at 9:00 AM"));

        r = say("remind me to pay the electricity bill");
        assertEquals("When should I remind you?", r.say);
        r = say("tonight at 8");
        assertEquals("pay the electricity bill", r.action.text);
        assertTrue(r.say, r.say.contains("at 8:00 PM"));

        assertEquals(Action.Type.LIST_REMINDERS, say("what are my reminders").action.type);
    }

    @Test
    public void recordingVolumeSettingsPhone() {
        assertEquals(Action.Type.RECORD_START, say("start recording").action.type);
        assertEquals(Action.Type.RECORD_PAUSE, say("pause recording").action.type);
        assertEquals(Action.Type.RECORD_RESUME, say("continue recording").action.type);
        assertEquals(Action.Type.RECORD_STOP, say("stop recording").action.type);
        assertEquals("up", say("volume up").action.extra);
        assertEquals("silent", say("put my phone on silent").action.extra);
        assertEquals(Action.Type.BATTERY, say("how much battery do I have").action.type);
        assertEquals("wifi", say("turn on wifi").action.extra);
        assertEquals("bluetooth", say("open bluetooth").action.extra);
        assertEquals("back", say("go back").action.extra);
        assertEquals("screenshot", say("take a screenshot").action.extra);
        assertEquals("lock", say("lock my phone").action.extra);
    }

    @Test
    public void musicAndDirections() {
        Reply r = say("play Burna Boy on Spotify");
        assertEquals("burna boy", r.action.text);
        assertEquals("spotify", r.action.extra);
        assertEquals("Playing Burna Boy on Spotify.", r.say);
        assertNull(say("play Asake").action.extra);
        r = say("take me to Ikeja City Mall");
        assertEquals(Action.Type.NAVIGATE, r.action.type);
        assertEquals("ikeja city mall", r.action.text);
    }

    @Test
    public void readAndReplyMessages() {
        Reply r = say("read my messages");
        assertEquals(Action.Type.READ_MESSAGES, r.action.type);
        assertEquals("messages", r.action.extra);
        assertTrue(Security.needsOwner(r.action));
        assertEquals("email", say("any new emails").action.extra);
        assertEquals("nitda", say("read emails from NITDA").action.text);
        assertEquals("john", say("what did John say").action.text);

        brain.state().lastSender = "John Ade";
        r = say("reply him I'll be there soon");
        assertEquals("I'll reply to John Ade: \"I'll be there soon.\" Should I send it?", r.say);
        r = say("yes");
        assertEquals(Action.Type.REPLY, r.action.type);
        assertEquals("John Ade", r.action.extra);
    }

    @Test
    public void missedCallsAndCallBack() {
        assertEquals(Action.Type.MISSED_CALLS, say("who called me").action.type);
        assertEquals(Action.Type.CALL_BACK, say("return my last call").action.type);
        say("find John");
        assertEquals(JOHN, say("call him back").action.contact);
    }

    @Test
    public void wakeName() {
        assertEquals(Action.Type.TORCH_ON, say("Hey Mira, turn on the torch").action.type);
        assertEquals(Action.Type.TORCH_OFF, say("Mirror off the torch").action.type);
        assertEquals("Yes? I'm listening.", say("Mira").say);
    }

    @Test
    public void smsWhenAskedOrNoWhatsApp() {
        Reply r = say("sms John I'm outside");
        assertEquals("I've prepared the text message to John Ade: \"I'm outside.\" Should I send it?", r.say);
        r = say("yes");
        assertEquals(Action.Type.SMS_MESSAGE, r.action.type);
        assertEquals("Message sent to John Ade.", r.say);
        assertTrue(Security.needsOwner(r.action));

        r = say("send a text message to Mum saying I'm home");
        assertEquals(Action.Type.SMS_MESSAGE, say("yes").action.type);

        assertEquals(Action.Type.WHATSAPP_MESSAGE, (say("tell John hi") != null ? say("yes") : null).action.type);
        assertEquals("Here's Burna Boy on YouTube.", say("play burna boy").say);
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
        Reply r = say("who won the world cup in 2022");
        assertEquals(Action.Type.ASK_AI, r.action.type);
        assertEquals("who won the world cup in 2022", r.action.text);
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
