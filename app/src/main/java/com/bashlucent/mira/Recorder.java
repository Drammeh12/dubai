package com.bashlucent.mira;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Voice recordings, saved as audio files in Music/Mira on the phone. */
final class Recorder {
    private final Context ctx;
    private MediaRecorder rec;
    private Uri uri;
    private ParcelFileDescriptor pfd;
    private boolean paused;
    private long startedAt;
    private long pausedFor;
    private long pausedAt;

    Recorder(Context ctx) {
        this.ctx = ctx;
    }

    boolean active() {
        return rec != null;
    }

    boolean paused() {
        return paused;
    }

    /** Null when recording started; otherwise why not. */
    @SuppressWarnings("deprecation")
    String start() {
        if (rec != null) return paused ? resume() : null;
        ContentResolver cr = ctx.getContentResolver();
        ContentValues v = new ContentValues();
        String name = "Mira " + new SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ENGLISH).format(new Date()) + ".m4a";
        v.put(MediaStore.Audio.Media.DISPLAY_NAME, name);
        v.put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4");
        v.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Mira");
        v.put(MediaStore.Audio.Media.IS_PENDING, 1);
        try {
            uri = cr.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
            if (uri == null) return "I couldn't create the recording file.";
            pfd = cr.openFileDescriptor(uri, "w");
            rec = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(ctx) : new MediaRecorder();
            rec.setAudioSource(MediaRecorder.AudioSource.MIC);
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            rec.setAudioSamplingRate(44100);
            rec.setAudioEncodingBitRate(128000);
            rec.setOutputFile(pfd.getFileDescriptor());
            rec.prepare();
            rec.start();
            startedAt = System.currentTimeMillis();
            pausedFor = 0;
            paused = false;
            return null;
        } catch (Exception e) {
            cleanUp(true);
            return "I couldn't start recording. Another app may be using the microphone.";
        }
    }

    String pause() {
        if (rec == null) return "Nothing is recording.";
        if (!paused) {
            rec.pause();
            paused = true;
            pausedAt = System.currentTimeMillis();
        }
        return null;
    }

    String resume() {
        if (rec == null) return "Nothing is recording. Say start recording.";
        if (paused) {
            rec.resume();
            paused = false;
            pausedFor += System.currentTimeMillis() - pausedAt;
        }
        return null;
    }

    /** Stops and saves. Returns what to say. */
    String stop() {
        if (rec == null) return "Nothing is recording.";
        long length = (paused ? pausedAt : System.currentTimeMillis()) - startedAt - pausedFor;
        try {
            rec.stop();
        } catch (RuntimeException e) {
            cleanUp(true);
            return "The recording was too short to save.";
        }
        cleanUp(false);
        return "Saved your recording, " + com.bashlucent.mira.core.Times.duration(Math.max(1, length / 1000))
                + " long, in Music, Mira.";
    }

    private void cleanUp(boolean delete) {
        if (rec != null) rec.release();
        rec = null;
        paused = false;
        try {
            if (pfd != null) pfd.close();
        } catch (java.io.IOException ignored) {
            // closed
        }
        pfd = null;
        if (uri != null) {
            ContentResolver cr = ctx.getContentResolver();
            if (delete) {
                cr.delete(uri, null, null);
            } else {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Audio.Media.IS_PENDING, 0);
                cr.update(uri, v, null, null);
            }
        }
        uri = null;
    }
}
