package com.bashlucent.mira;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.ArrayList;
import java.util.Locale;

/** Voice Engine: speech to text with Android's recogniser, and text to speech with Android's voice. */
final class Voice implements RecognitionListener, TextToSpeech.OnInitListener {
    interface Listener {
        void onHeard(String text);

        void onPartial(String text);

        /** Nothing was said. */
        void onSilence();

        void onVoiceError(String why);

        /** Finished speaking. */
        void onSpoken();

        /** Microphone loudness while listening. */
        void onLevel(float rmsDb);
    }

    private final Listener l;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SpeechRecognizer rec;
    private final TextToSpeech tts;
    private boolean ttsReady;
    private boolean ttsFailed;
    private String waitingToSay;
    private boolean nigerianEnglish = true;
    private int said;

    Voice(Context ctx, Listener l) {
        this.l = l;
        rec = SpeechRecognizer.createSpeechRecognizer(ctx);
        rec.setRecognitionListener(this);
        tts = new TextToSpeech(ctx, this);
    }

    static boolean available(Context ctx) {
        return SpeechRecognizer.isRecognitionAvailable(ctx);
    }

    @Override
    public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS) {
            ttsFailed = true;
        } else {
            int r = tts.setLanguage(new Locale("en", "NG"));
            if (r < 0) tts.setLanguage(Locale.UK);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String id) {}

                @Override
                public void onDone(String id) {
                    main.post(l::onSpoken);
                }

                @Override
                public void onError(String id) {
                    main.post(l::onSpoken);
                }
            });
            ttsReady = true;
        }
        if (waitingToSay != null) {
            String s = waitingToSay;
            waitingToSay = null;
            speak(s);
        }
    }

    void listen() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        if (nigerianEnglish) i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-NG");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        rec.startListening(i);
    }

    void speak(String text) {
        if (ttsFailed) {
            main.post(l::onSpoken); // no voice on this phone: the words still show on screen
            return;
        }
        if (!ttsReady) {
            waitingToSay = text;
            return;
        }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "mira-" + (++said));
    }

    void stop() {
        rec.cancel();
        if (ttsReady) tts.stop();
    }

    void destroy() {
        rec.destroy();
        tts.shutdown();
    }

    @Override
    public void onResults(Bundle b) {
        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (r != null && !r.isEmpty() && !r.get(0).trim().isEmpty()) l.onHeard(r.get(0));
        else l.onSilence();
    }

    @Override
    public void onPartialResults(Bundle b) {
        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (r != null && !r.isEmpty()) l.onPartial(r.get(0));
    }

    @Override
    public void onError(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                l.onSilence();
                return;
            case 12: // ERROR_LANGUAGE_NOT_SUPPORTED
            case 13: // ERROR_LANGUAGE_UNAVAILABLE
                if (nigerianEnglish) {
                    nigerianEnglish = false; // fall back to the phone's own English
                    main.post(this::listen);
                    return;
                }
                l.onVoiceError("Speech recognition for English isn't available on this phone.");
                return;
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                l.onVoiceError("Mira needs the microphone permission.");
                return;
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                l.onVoiceError("I couldn't hear you properly because the network is slow.");
                return;
            default:
                l.onVoiceError("I had trouble hearing you.");
        }
    }

    @Override public void onReadyForSpeech(Bundle params) {}
    @Override public void onBeginningOfSpeech() {}
    @Override public void onRmsChanged(float rmsdB) {
        l.onLevel(rmsdB);
    }
    @Override public void onBufferReceived(byte[] buffer) {}
    @Override public void onEndOfSpeech() {}
    @Override public void onEvent(int eventType, Bundle params) {}
}
