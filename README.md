# P.A.

A personal assistant for Android by Bash Lucent. You talk, and P.A. does the task on your phone. Before anything risky, it asks for your "yes" and your fingerprint.

## What works in this build (milestone 1)

- Tap to talk. P.A. answers out loud and keeps listening for your follow-up.
- Continuous Context: "Open WhatsApp", then "Find John", then "Tell him I'll call him later", then "Yes".
- Call anyone in your contacts by the name you saved them with, or "call him" after you've mentioned them. "End the call", "Answer the call".
- Send a WhatsApp message to anyone in your contacts. P.A. reads it back, waits for "yes", checks it's you, opens the chat with the message typed, and (with auto-send on) presses Send and tells you it's sent.
- When the phone rings, the rolling P.A. orb appears at the top, says who is calling, and listens: "pick it", "decline", or "tell him I'm busy". P.A. declines and texts them: "Hi Tunde, Saleem is busy right now and will call you back later."
- Open any app you allow in App Access.
- Torch on and off, open the camera, search Google, tell the time.
- Some Pidgin: "abeg tell am say I go call am later", "oya send am".
- Full control: one switch lets P.A. do anything it can, in every app. Or choose app by app: Off, Open, or Do anything.
- Owner check with Android's fingerprint, face or phone lock. P.A. never sees them.
- An encrypted activity log of everything P.A. did.

## Install on your phone

1. Open the **Releases** page of this repo on your Android phone.
2. Download **PA.apk** from "P.A. test build".
3. Open it and allow installing from your browser if Android asks.
4. Follow the setup steps in the app.

Every push to `main` builds and tests the app on GitHub and replaces the test build. Needs Android 10 or newer. P.A. is installed directly, not from Google Play.

## Code

- `app/src/main/java/com/bashlucent/pa/core`: the Brain, Continuous Context and security rules. Plain Java, no Android, fully unit-tested.
- `app/src/main/java/com/bashlucent/pa`: the Android side (voice, service, executor, screens).
- `docs/ARCHITECTURE.md`: the full design, data, permission model and roadmap.

Run the tests: `gradle testDebugUnitTest`. Build the app: `gradle assembleDebug`.

The test signing key in `app/` is for test builds only. A real release key will be kept in GitHub secrets.
