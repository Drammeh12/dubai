package com.bashlucent.mira;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Smart answers: questions Mira can't handle on the phone go to an AI service the owner chooses
 * (any OpenAI-compatible service). The AI only talks; it can never act on the phone.
 * Sent: the question, the last few questions and answers, the owner's name and notes they asked Mira to keep.
 * Never sent: messages, contacts, calls or the activity log.
 */
final class Ai {
    private Ai() {}

    private static final List<String[]> history = new ArrayList<>();

    static boolean ready(Store s) {
        return !s.aiKey().isEmpty();
    }

    /** Runs on a background thread. Returns the spoken answer. */
    static String ask(Store store, List<String> notes, String question) throws Exception {
        String owner = store.ownerName();
        StringBuilder sys = new StringBuilder();
        sys.append("You are Mira, a personal voice assistant on an Android phone, made by Bash Lucent in Nigeria. ");
        sys.append("You are talking with your owner").append(owner.isEmpty() ? "" : ", " + owner).append(". ");
        sys.append("Today is ").append(new SimpleDateFormat("EEEE d MMMM yyyy, h:mm a", Locale.ENGLISH).format(new Date())).append(". ");
        sys.append("Reply in one to three short sentences that sound natural spoken aloud. No markdown, lists, links or emoji. ");
        sys.append("Understand Nigerian English and Pidgin. You cannot act on the phone from here; if asked to, say what the owner can say to Mira instead. ");
        if (!notes.isEmpty()) {
            sys.append("Things the owner asked you to remember: ");
            sys.append(String.join("; ", notes.subList(Math.max(0, notes.size() - 20), notes.size()))).append(". ");
        }
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", sys.toString()));
        synchronized (history) {
            for (String[] h : history) {
                messages.put(new JSONObject().put("role", "user").put("content", h[0]));
                messages.put(new JSONObject().put("role", "assistant").put("content", h[1]));
            }
        }
        messages.put(new JSONObject().put("role", "user").put("content", question));
        JSONObject body = new JSONObject().put("model", store.aiModel()).put("max_tokens", 300).put("messages", messages);

        HttpURLConnection c = (HttpURLConnection) new URL(store.aiUrl().replaceAll("/+$", "") + "/chat/completions").openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(30_000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Authorization", "Bearer " + store.aiKey());
        try (OutputStream out = c.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        String text = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
        if (code == 401 || code == 403) throw new Exception("The AI key was refused. Check it in Mira settings.");
        if (code == 429) throw new Exception("The AI service says too many requests or no credit left.");
        if (code >= 400) throw new Exception("The AI service had a problem (" + code + ").");
        String answer = new JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
        answer = answer.replaceAll("[*#_`>]", "").replaceAll("\\s+", " ").trim();
        synchronized (history) {
            history.add(new String[] {question, answer});
            while (history.size() > 4) history.remove(0);
        }
        return answer;
    }

    static void forgetConversation() {
        synchronized (history) {
            history.clear();
        }
    }

    private static String read(InputStream in) throws java.io.IOException {
        if (in == null) return "";
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }
}
