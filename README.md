# Mira

Mira is a personal assistant for Android by Bash Lucent. You talk (or type), and Mira does the task on your phone. Before anything that reaches another person or your private messages, it asks for your "yes" and your fingerprint.

## What Mira can do

**Calls**
- "Call my wife", "call John Ade", "call him back", "return my last call", "who called me?"
- When the phone rings, the Mira orb appears, says who is calling, and listens: "pick it", "decline", or "tell him I'm busy". Mira declines and texts: "Hi Tunde, Saleem is busy right now and will call you back later."
- "End the call", "answer the call".

**Messages**
- "Tell my brother I'm on my way": Mira reads it back, waits for "yes", checks it's you, and sends it on WhatsApp.
- "Read my messages", "what did Aisha say?", "any new emails?", "read emails from NITDA".
- "Reply her I'll be there soon": replies straight from the notification, on WhatsApp, SMS, Telegram and more.

**Your day**
- "Wake me up at 6:30", "set a timer for 10 minutes".
- "Remind me to call Mum at 5", "remind me about my meeting tomorrow", "what are my reminders?"
- "Start recording", "pause recording", "stop recording": saved in Music, Mira.

**Your phone**
- Torch, camera, volume, silent and vibrate mode, battery level.
- Wi-Fi, Bluetooth, mobile data and location settings.
- "Go back", "go home", "take a screenshot", "lock my phone".
- "Open WhatsApp", or any app you allow.

**Out and about**
- "Take me to Ikeja City Mall", "play Burna Boy", "play Asake on Spotify", "search Google for sovereign AI".

**Memory**
- "My wife is Aisha" (then "call my wife" just works), "remember my car is parked at level 2", "where is my car?", "what do you remember?", "forget my wife".

**Smart answers (optional)**
- Add an AI key in Settings (OpenAI, Groq, OpenRouter or any OpenAI-compatible service) and Mira answers any question. The AI can only talk; it can never act on your phone.

It understands Nigerian English and some Pidgin: "abeg tell am say I go call am later", "oya send am".

## Safety

- Every app starts switched off. Turn on **Full control**, or choose app by app.
- Calls, messages and reading your messages need your fingerprint, face or phone lock (once every 5 minutes; locking the screen ends it). Voice alone never approves anything.
- Mira never stores passwords or PINs, and never moves money.
- Memory, reminders and the activity log are encrypted on the phone with Android Keystore. Nothing is sent to Bash Lucent.

## Install

1. On your Android phone, open the **Releases** page of this repo.
2. Download **Mira.apk** from "Mira test build" and open it.
3. Follow the setup steps in the app.

Needs Android 10 or newer. Mira is installed directly, not from Google Play.

Every push to `main` runs the tests, builds the app, then runs it on an Android emulator and publishes screenshots in the "Mira emulator screenshots" release.

## Code

- `app/src/main/java/com/bashlucent/mira/core`: the Brain, Continuous Context, time understanding, memory and security rules. Plain Java, unit-tested.
- `app/src/main/java/com/bashlucent/mira`: the Android side (voice, orb, service, executor, notifications, reminders, recorder, screens).
- `docs/ARCHITECTURE.md`: the design, data, permission model and roadmap.
