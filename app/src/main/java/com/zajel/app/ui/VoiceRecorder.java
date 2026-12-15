package com.zajel.app.ui;

import android.content.Context;
import android.media.MediaRecorder;
import android.os.SystemClock;

import java.io.File;

/**
 * Records one voice message at a time into an AAC (.m4a) file.
 *
 * The caller must hold the RECORD_AUDIO permission before start()
 * and must call every method from the main thread.
 */
public final class VoiceRecorder {

    public static final String MIME_TYPE = "audio/mp4";

    private static final int MAX_DURATION_MS = 5 * 60 * 1000;
    private static final int MIN_DURATION_MS = 1000;

    public interface Listener {
        /** The maximum length was reached; call stop() to get the file. */
        void onLimitReached();
    }

    private final Context context;
    private final Listener listener;

    private MediaRecorder recorder;
    private File output;
    private long startedAt;
    private boolean limitReached;

    public VoiceRecorder(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    public boolean isRecording() {
        return recorder != null;
    }

    public long elapsedMillis() {
        return recorder == null
                ? 0
                : SystemClock.elapsedRealtime() - startedAt;
    }

    public void start() throws Exception {
        if (recorder != null) {
            return;
        }

        File folder = new File(context.getCacheDir(), "voice");

        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IllegalStateException("voice_folder_unavailable");
        }

        output = new File(
                folder,
                "voice_" + System.currentTimeMillis() + ".m4a"
        );

        limitReached = false;
        MediaRecorder next = new MediaRecorder();

        try {
            next.setAudioSource(MediaRecorder.AudioSource.MIC);
            next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            next.setAudioSamplingRate(44100);
            next.setAudioEncodingBitRate(64000);
            next.setMaxDuration(MAX_DURATION_MS);
            next.setOutputFile(output.getAbsolutePath());

            next.setOnInfoListener((source, what, extra) -> {
                if (what == MediaRecorder
                        .MEDIA_RECORDER_INFO_MAX_DURATION_REACHED
                        && source == recorder) {
                    limitReached = true;

                    if (listener != null) {
                        listener.onLimitReached();
                    }
                }
            });

            next.prepare();
            next.start();

        } catch (Exception error) {
            next.release();
            deleteOutput();
            throw error;
        }

        recorder = next;
        startedAt = SystemClock.elapsedRealtime();
    }

    /**
     * Finishes the recording.
     *
     * @return the audio file, or null when the recording is too short
     *         or could not be saved. The caller deletes it after use.
     */
    public File stop() {
        if (recorder == null) {
            return null;
        }

        long duration = elapsedMillis();
        boolean saved = true;

        try {
            recorder.stop();
        } catch (RuntimeException error) {
            // After the time limit the recorder is already stopped.
            saved = limitReached;
        } finally {
            release();
        }

        if (!saved
                || duration < MIN_DURATION_MS
                || output == null
                || output.length() == 0) {
            deleteOutput();
            return null;
        }

        File result = output;
        output = null;
        return result;
    }

    /** Stops and discards the current recording. */
    public void cancel() {
        if (recorder == null) {
            return;
        }

        try {
            recorder.stop();
        } catch (RuntimeException ignored) {
            // Nothing was captured yet.
        } finally {
            release();
            deleteOutput();
        }
    }

    private void release() {
        if (recorder != null) {
            recorder.release();
            recorder = null;
        }
    }

    private void deleteOutput() {
        if (output != null) {
            output.delete();
            output = null;
        }
    }
        }
