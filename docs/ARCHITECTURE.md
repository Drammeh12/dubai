# Mira architecture

Mira is an Android-first personal assistant by Bash Lucent. It understands spoken requests, carries out real tasks on the phone, and asks the owner before anything risky. This file is the technical design. Each section says what is built now (milestone 1) and what comes later.

## 1. System overview

One request flows through the engines in this order:

1. **Voice** hears you and turns speech into text.
2. **Reasoning** (the Brain) works out what you want, using Continuous Context.
3. **Memory** fills in personal details: contacts now, nicknames and routines later.
4. **Permission & Security** checks App Access, asks for "yes", and asks for the owner's fingerprint, face or phone lock.
5. **Task Execution** runs the steps through **Device Control** or **App Integration**.
6. **Voice** speaks the result. If a follow-up is likely, Mira listens again.

## 2. Module boundaries

| Engine | Code | Depends on Android? |
|---|---|---|
| Reasoning, Continuous Context | `core/Brain`, `core/Text`, `core/ConversationState` | No: plain Java, unit-tested |
| Permission & Security rules | `core/Security`, `core/OwnerSession`, `core/Apps` | No |
| Voice | `Voice` (SpeechRecognizer, TextToSpeech) | Yes |
| Task Execution | `PAService` (foreground service: the conversation loop) | Yes |
| Device Control, App Integration | `Executor` | Yes |
| Personal Memory | `AndroidContacts`, `Store` | Yes |
| Owner check | `AuthActivity` (BiometricPrompt) | Yes |
| App Access Manager | `AppAccessActivity`, `AndroidApps` | Yes |

Rule: `core` never imports Android. It decides; the Android side acts. This keeps the decision logic testable on any computer and lets an AI provider be added behind the same `Reply`/`Action` contract.

## 3. Data stored on the phone

All data stays on the phone. Nothing is sent to Bash Lucent.

| Key (SharedPreferences "pa") | What | Protection |
|---|---|---|
| `install_id` | Random UUID made once per install. Identifies this Mira, not the person. | App-private storage |
| `owner_name` | What Mira calls you | App-private |
| `owner_verified`, `owner_verified_at` | Setup passed the phone-lock check | App-private |
| `full_control` | Full control switch: Mira may do anything it can, in every app | App-private |
| `access_<package>` | App Access level when Full control is off: OFF, OPEN or FULL | App-private |
| `log` | Activity log, last 200 entries | AES-256-GCM, key in Android Keystore |
| `mem_people`, `mem_notes` | Personal memory: "my wife is Aisha Musa", "your car is at level 2" | AES-256-GCM, Keystore |
| `reminders` | Upcoming reminders (id, time, text) | AES-256-GCM, Keystore |
| `ai_url`, `ai_model`, `ai_key` | Smart answers service; the key is sealed | Key: AES-256-GCM, Keystore |
| `call_help` | Help with incoming calls on or off | App-private |

Messages read from notifications are kept in memory only (last 40) and dropped when the notification goes away. Recordings are audio files in Music/Mira.

Never stored: passwords, app PINs, the phone PIN, fingerprints, BVN, card numbers. In-memory only: the conversation state and the owner session (gone when the app closes).

Later, when memory grows (nicknames, routines, reminders), the store moves to an encrypted SQLite database with tables `memory(id, kind, key, value, created_at)`, `routine(id, name, steps_json)` and `log(id, at, action, result)`, all encrypted with the same Keystore key.

## 4. Contracts between engines

```
Brain.handle(String heard, long now) -> Reply
Reply   { String say; Action action (or null); boolean listen }
Action  { Type type; AppRef app; Contact contact; String text }
Type    = TORCH_ON | TORCH_OFF | OPEN_APP | CALL | END_CALL | ANSWER_CALL | WHATSAPP_MESSAGE | WEB_SEARCH | CAMERA
Executor.run(Action) -> null when done, or a sentence saying what failed
ContactBook.find(String name) -> List<Contact>
Apps.find(String spoken) -> AppRef or null;  Apps.access(AppRef) -> OFF | OPEN | FULL
```

AI provider layer (milestone 3): `Reasoner.plan(String heard, ConversationState s, List<Tool> tools) -> Reply`. The fast on-phone Brain answers first. Only requests it doesn't understand go to the AI provider, which may only return the same `Action` types. So the AI can never do something the security rules don't allow.

## 5. Permission model

Every action has a risk level, an App Access need, and an owner-check rule:

| Action | Risk | App Access needed | Says "yes"? | Owner check? |
|---|---|---|---|---|
| Torch, camera, Google search | Low | none | no | no |
| Open an app | Medium | OPEN | no | no |
| Call someone | Medium | Phone calls: FULL | no | yes |
| End or answer a call | Medium | Phone calls: FULL | no | no |
| Decline a ringing call and text the caller "busy" | Medium | Phone calls: FULL | no | no (only ever texts the person calling right now) |
| WhatsApp message | High | WhatsApp: FULL | yes | yes |

- Every app starts OFF. The owner turns on **Full control** (Mira may do anything it can, in every app) or chooses app by app.
- A prepared message waits 60 seconds for "yes", then it is dropped.
- The conversation context is forgotten after 3 minutes of silence, or on "stop".

## 6. Owner identity and authentication

- **Installation ID:** a random UUID on first run.
- **Owner registration:** name, then one successful check with the phone's own lock (fingerprint, face, PIN, pattern or password). Mira needs a screen lock to be set.
- **Owner check for risky tasks:** Android BiometricPrompt (BIOMETRIC_STRONG or the device lock). Mira never sees the fingerprint or PIN; Android only returns yes or no.
- **Session:** after a check, risky tasks run without asking again for 5 minutes. Turning the screen off ends the session at once.
- **Voice alone never authorises anything.** Voice match (milestone 4) will be an extra signal: a stranger's voice is refused before the fingerprint step.
- **Mira PIN (milestone 2):** a backup typed PIN, stored only as a salted PBKDF2 hash. It never replaces the phone's lock screen and is never spoken.
- **Not done, on purpose:** storing or auto-typing other apps' passwords or PINs. It would make Mira a master key, Google Play forbids it, and banks forbid it.

## 7. Android platform limits

| Limit | What Mira does |
|---|---|
| Apps can't open screens from the background (Android 10+) | Mira shows a small bubble over other apps while talking. That bubble is what lets it keep working while WhatsApp is open. |
| The microphone in the background needs a foreground service | Mira runs a "Mira is listening" service only during a conversation. |
| WhatsApp has no public API for sending personal messages | Mira opens the chat with the message typed. With the owner's "Mira auto-send" Accessibility switch on, it checks the box holds exactly the approved message and presses Send, then reports "sent" only if the press worked. It watches WhatsApp only, and only for 12 seconds after an approved send. |
| Sideloaded apps can't turn on Accessibility at first (Android 13+) | The owner taps App info, then the 3 dots, then "Allow restricted settings". Mira is installed directly, not from Google Play, for now. |
| Hearing you during a phone call | Android gives the call the microphone, so "end the call" by voice may not be heard on some phones. To be tested on real phones. |
| An app can't speak into a phone call | When you say "pick it and tell him I'm busy", Mira declines and texts the caller by SMS instead, and tells you why. |
| Knowing the phone is ringing | A PHONE_STATE receiver shows the orb, then a split-second invisible screen starts the listening service, because Android only allows the microphone to start from a visible screen. |
| A wake word needs an always-on audio engine | Milestone 4, on-device only. Until then: tap to talk. |
| SMS and call-log permissions are restricted by Google Play | Only used if Mira becomes the default assistant, or left out. |

## 8. Roadmap

1. **Done:** tap, quick-settings tile or type to talk; voice in and out; Continuous Context; calls (call, end, answer, call back, missed calls); incoming-call help with "busy" texts; WhatsApp messages with "yes", fingerprint and auto-send; read and reply to messages and emails from notifications; alarms, timers and reminders; voice recording; volume, silent mode, battery, Wi-Fi and Bluetooth panels; back, home, screenshot and lock; directions and music; personal memory; smart answers through any OpenAI-compatible service; Full control and App Access; owner registration; encrypted activity log; the Mira orb and brand; emulator test with screenshots on every push.
2. **Next:** custom "busy" messages per person, Mira PIN, Calendar events, email by voice (compose), reading the screen ("what's on my screen?").
3. **Then:** Gmail search through Google sign-in, AI that can plan multi-step tasks using Mira's own skills (still asking before anything risky).
4. **Later:** wake word "Hey Mira" on the phone, voice match, Pidgin speech model, then Yoruba, Hausa and Igbo.
5. **Then:** test with 20 people for two weeks, fix what they find hard, and prepare for Google Play.
