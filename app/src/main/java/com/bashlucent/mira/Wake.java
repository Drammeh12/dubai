package com.bashlucent.mira;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.Locale;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;
import org.vosk.android.StorageService;

/**
 * The "Hey Mira" wake engine. It runs completely on the phone (Vosk, open source): no sound is recorded,
 * saved or sent anywhere. It only listens for a few words: hey, hi or hello, then Mira.
 */
final class Wake implements RecognitionListener {
    interface Heard {
        void wake();
    }

    /** The only words the engine listens for. Anything else is heard as "[unk]" and ignored. */
    private static final String GRAMMAR = "[\"hey mirror\", \"hi mirror\", \"hello mirror\", \"hey mira\", \"hi mira\", "
            + "\"hello mira\", \"mirror\", \"mira\", \"hey\", \"hi\", \"hello\", \"[unk]\"]";

    private final Context ctx;
    private final Heard heard;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Model model;
    private SpeechService speech;
    private boolean want;
    private boolean loading;
    private String greeting = "hey";
    private boolean high = true;
    private String problem;

    Wake(Context ctx, Heard heard) {
        this.ctx = ctx.getApplicationContext();
        this.heard = heard;
    }

    /** Why the wake engine isn't running, or null. */
    String problem() {
        return problem;
    }

    boolean running() {
        return speech != null;
    }

    void start(String greeting, boolean high) {
        this.greeting = greeting;
        this.high = high;
        want = true;
        if (model == null) {
            load();
            return;
        }
        listen();
    }

    private void load() {
        if (loading) return;
        loading = true;
        // The model ships inside the app; the first time, it is copied to the phone's app storage.
        StorageService.unpack(ctx, "model-en-us", "model", m -> {
            loading = false;
            model = m;
            problem = null;
            if (want) listen();
        }, e -> {
            loading = false;
            problem = "The Hey Mira engine couldn't load.";
        });
    }

    private void listen() {
        if (speech != null || model == null) return;
        try {
            Recognizer r = new Recognizer(model, 16000.0f, GRAMMAR);
            speech = new SpeechService(r, 16000.0f);
            speech.startListening(this);
            problem = null;
        } catch (IOException | RuntimeException e) {
            speech = null;
            problem = "The microphone is busy, so Hey Mira is paused.";
            retryLater();
        }
    }

    void stop() {
        want = false;
        main.removeCallbacksAndMessages(null);
        if (speech != null) {
            speech.stop();
            speech.shutdown();
            speech = null;
        }
    }

    private void retryLater() {
        main.postDelayed(() -> {
            if (want) listen();
        }, 10_000);
    }

    private boolean matches(String said) {
        String t = said.toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty()) return false;
        boolean name = t.contains("mirror") || t.contains("mira");
        if (!name) return false;
        if (high) {
            // Any greeting before the name, or the name said alone at the start.
            return t.matches(".*\\b(hey|hi|hello)\\b.*") || t.startsWith("mir");
        }
        return t.startsWith(greeting + " mir");
    }

    private void fire() {
        AudioManager am = ctx.getSystemService(AudioManager.class);
        int mode = am.getMode();
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) return; // not during calls
        stop();
        main.post(heard::wake);
    }

    private static String field(String json, String key) {
        try {
            return new JSONObject(json).optString(key, "");
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void onPartialResult(String hypothesis) {
        if (high && matches(field(hypothesis, "partial"))) fire();
    }

    @Override
    public void onResult(String hypothesis) {
        if (matches(field(hypothesis, "text"))) fire();
    }

    @Override
    public void onFinalResult(String hypothesis) {
        if (matches(field(hypothesis, "text"))) fire();
    }

    @Override
    public void onError(Exception e) {
        if (speech != null) {
            speech.shutdown();
            speech = null;
        }
        problem = "Hey Mira stopped for a moment. It will try again.";
        retryLater();
    }

    @Override
    public void onTimeout() {
        if (speech != null) {
            speech.shutdown();
            speech = null;
        }
        if (want) listen();
    }
}
