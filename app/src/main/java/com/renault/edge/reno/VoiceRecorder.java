package com.renault.edge.reno;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Voice recorder using AudioRecord (raw PCM) + WAV file output.
 * Mirrors the proven audio capture approach from the Alliance audiocontrol test app
 * which works correctly on AAOS hardware.
 *
 * Press mic to start, press again to stop. Audio is saved as WAV.
 */
public final class VoiceRecorder {

    private static final String TAG = "VoiceRecorder";
    private static final long MAX_RECORDING_MS = 30_000L;
    private static final String OUTPUT_MIME_TYPE = "audio/wav";
    private static final int SAMPLE_RATE = 48_000;
    private static final int CHANNELS = 1;
    private static final int CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO;
    private static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;

    public interface Callback {
        void onRecordingStarted(File outputFile);

        void onSpeechStarted();

        void onRecordingFinished(File outputFile, String mimeType);

        void onRecordingCancelled();

        void onRecordingError(String message, Exception exception);
    }

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private AudioRecord audioRecord;
    private Thread recordingThread;
    private File outputFile;
    private File tempPcmFile;
    private Callback activeCallback;
    private volatile boolean isRecording;
    private volatile boolean stopRequested;
    private long recordingStartedAtMs;
    private Runnable maxDurationRunnable;

    public VoiceRecorder(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public boolean isRecording() {
        return isRecording;
    }

    public void start(Callback callback) {
        if (isRecording) {
            postError(callback, "Voice recording is already active.", null);
            return;
        }

        try {
            activeCallback = callback;
            outputFile = new File(
                    appContext.getCacheDir(),
                    "voice-recording.wav");
            tempPcmFile = new File(
                    appContext.getCacheDir(),
                    "voice-recording.pcm");

            int minBufSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT);
            int bufferSize = Math.max(minBufSize * 2, SAMPLE_RATE * 2);

            // Use AudioRecord.Builder — same approach as Alliance audiocontrol test app
            audioRecord = new AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AUDIO_FORMAT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(CHANNEL_CONFIG)
                            .build())
                    .setBufferSizeInBytes(bufferSize)
                    .build();

            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IOException("AudioRecord failed to initialize (state="
                        + audioRecord.getState() + ")");
            }

            audioRecord.startRecording();

            if (audioRecord.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                throw new IOException("AudioRecord failed to start recording (recordState="
                        + audioRecord.getRecordingState() + ")");
            }

            isRecording = true;
            stopRequested = false;
            recordingStartedAtMs = SystemClock.elapsedRealtime();

            Log.i(TAG, "Recording started (AudioRecord): " + outputFile.getAbsolutePath()
                    + " sessionId=" + audioRecord.getAudioSessionId()
                    + " bufferSize=" + bufferSize);

            postStarted(callback, outputFile);
            postSpeechStarted(callback);

            // Start the recording thread that reads PCM data
            recordingThread = new Thread(() -> recordLoop(callback), "VoiceRecordThread");
            recordingThread.start();

            // Schedule max-duration safety stop
            maxDurationRunnable = () -> {
                Log.i(TAG, "Max recording duration reached (" + MAX_RECORDING_MS + "ms)");
                stop();
            };
            mainHandler.postDelayed(maxDurationRunnable, MAX_RECORDING_MS);

        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Failed to start recording", e);
            cleanupRecorder();
            deleteFileQuietly(outputFile);
            deleteFileQuietly(tempPcmFile);
            postError(callback, "Unable to start voice recording.", e);
        }
    }

    public void stop() {
        if (!isRecording) {
            return;
        }
        long elapsed = SystemClock.elapsedRealtime() - recordingStartedAtMs;
        Log.i(TAG, "Stop requested after " + elapsed + "ms");
        stopRequested = true;
    }

    public void cancel() {
        if (!isRecording) {
            return;
        }
        Log.i(TAG, "Recording cancelled by user");
        stopRequested = true;
        Callback cb = activeCallback;
        cleanupRecorder();
        deleteFileQuietly(outputFile);
        deleteFileQuietly(tempPcmFile);
        if (cb != null) {
            mainHandler.post(cb::onRecordingCancelled);
        }
    }

    public void release() {
        cancel();
    }

    /**
     * Recording loop running on a background thread.
     * Reads raw PCM data from AudioRecord, writes to temp PCM file,
     * then converts to WAV on finish.
     */
    private void recordLoop(Callback callback) {
        FileOutputStream pcmOutputStream = null;
        long totalBytesWritten = 0;

        try {
            pcmOutputStream = new FileOutputStream(tempPcmFile);
            short[] buffer = new short[SAMPLE_RATE / 5]; // ~200ms chunks
            int peakAmplitude = 0;
            VoiceAutoStopDetector autoStopDetector = new VoiceAutoStopDetector();

            Log.i(TAG, "Recording loop started");

            while (!stopRequested && isRecording) {
                int read = audioRecord.read(buffer, 0, buffer.length);
                if (read < 0) {
                    Log.e(TAG, "AudioRecord.read() returned error: " + read);
                    break;
                }
                if (read == 0) {
                    continue;
                }

                // Write PCM data as bytes (little-endian 16-bit)
                ByteBuffer byteBuffer = ByteBuffer.allocate(read * 2);
                byteBuffer.order(ByteOrder.LITTLE_ENDIAN);
                byteBuffer.asShortBuffer().put(buffer, 0, read);
                pcmOutputStream.write(byteBuffer.array(), 0, read * 2);
                totalBytesWritten += read * 2;

                // Calculate peak amplitude for logging
                int maxAmp = 0;
                for (int i = 0; i < read; i++) {
                    int abs = Math.abs(buffer[i]);
                    if (abs > maxAmp) maxAmp = abs;
                }
                if (maxAmp > peakAmplitude) peakAmplitude = maxAmp;

                // Check max duration
                long elapsed = SystemClock.elapsedRealtime() - recordingStartedAtMs;
                VoiceAutoStopDetector.Decision autoStopDecision =
                        autoStopDetector.update(maxAmp, elapsed);
                if (autoStopDecision.shouldStop) {
                    Log.i(TAG, "Auto-stopping after end-of-speech quiet tail. duration="
                            + elapsed + "ms quietMs=" + autoStopDecision.quietAfterSpeechMs
                            + " lastPeak=" + maxAmp
                            + " silenceThreshold=" + autoStopDecision.silencePeakThreshold
                            + " peakAmplitude=" + peakAmplitude);
                    break;
                }

                if (elapsed >= MAX_RECORDING_MS) {
                    Log.i(TAG, "Max recording duration reached in loop");
                    break;
                }
            }

            pcmOutputStream.flush();
            pcmOutputStream.close();
            pcmOutputStream = null;

            long elapsed = SystemClock.elapsedRealtime() - recordingStartedAtMs;
            Log.i(TAG, "Recording loop ended. duration=" + elapsed + "ms"
                    + " pcmBytes=" + totalBytesWritten
                    + " peakAmplitude=" + peakAmplitude);

            // Stop AudioRecord
            cleanupRecorder();

            // Convert PCM to WAV
            if (totalBytesWritten > 0) {
                convertPcmToWav(tempPcmFile, outputFile, totalBytesWritten);
                deleteFileQuietly(tempPcmFile);

                if (outputFile.exists() && outputFile.length() > 44) {
                    Log.i(TAG, "Recording finished: " + outputFile.getAbsolutePath()
                            + " size=" + outputFile.length()
                            + " peakAmplitude=" + peakAmplitude);
                    mainHandler.post(() -> callback.onRecordingFinished(outputFile, OUTPUT_MIME_TYPE));
                } else {
                    Log.e(TAG, "WAV file is empty or too small");
                    deleteFileQuietly(outputFile);
                    postError(callback, "Recorded audio file is empty.", null);
                }
            } else {
                Log.e(TAG, "No PCM data was captured");
                deleteFileQuietly(tempPcmFile);
                deleteFileQuietly(outputFile);
                postError(callback, "No audio was captured. Please check microphone.", null);
            }

        } catch (Exception e) {
            Log.e(TAG, "Recording loop error", e);
            cleanupRecorder();
            deleteFileQuietly(tempPcmFile);
            deleteFileQuietly(outputFile);
            if (pcmOutputStream != null) {
                try { pcmOutputStream.close(); } catch (IOException ignored) {}
            }
            postError(callback, "Voice recording failed.", e);
        }
    }

    /**
     * Convert raw PCM file to WAV format — same header format as Alliance WaveWriter.
     */
    private void convertPcmToWav(File pcmFile, File wavFile, long pcmDataLength)
            throws IOException {
        int bitsPerSample = 16;
        int blockAlign = CHANNELS * bitsPerSample / 8;
        long byteRate = (long) SAMPLE_RATE * blockAlign;

        try (FileInputStream fis = new FileInputStream(pcmFile);
             DataOutputStream dos = new DataOutputStream(new FileOutputStream(wavFile))) {

            long totalDataLen = pcmDataLength + 36;

            // Write WAV header
            dos.writeBytes("RIFF");
            dos.writeInt(Integer.reverseBytes((int) totalDataLen));
            dos.writeBytes("WAVE");
            dos.writeBytes("fmt ");
            dos.writeInt(Integer.reverseBytes(16)); // fmt chunk size
            dos.writeShort(Short.reverseBytes((short) 1)); // PCM format
            dos.writeShort(Short.reverseBytes((short) CHANNELS));
            dos.writeInt(Integer.reverseBytes(SAMPLE_RATE));
            dos.writeInt(Integer.reverseBytes((int) byteRate));
            dos.writeShort(Short.reverseBytes((short) blockAlign));
            dos.writeShort(Short.reverseBytes((short) bitsPerSample));
            dos.writeBytes("data");
            dos.writeInt(Integer.reverseBytes((int) pcmDataLength));

            // Copy PCM data
            byte[] buf = new byte[8192];
            int bytesRead;
            while ((bytesRead = fis.read(buf)) != -1) {
                dos.write(buf, 0, bytesRead);
            }
        }

        Log.i(TAG, "PCM→WAV conversion complete: " + wavFile.getAbsolutePath()
                + " size=" + wavFile.length());
    }

    private void cleanupRecorder() {
        isRecording = false;

        if (maxDurationRunnable != null) {
            mainHandler.removeCallbacks(maxDurationRunnable);
            maxDurationRunnable = null;
        }

        if (audioRecord != null) {
            try {
                if (audioRecord.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop();
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "AudioRecord stop failed", e);
            }
            audioRecord.release();
            audioRecord = null;
        }

        // Wait for recording thread to finish
        if (recordingThread != null &&
                recordingThread.isAlive() &&
                recordingThread != Thread.currentThread()) {
            try {
                recordingThread.join(2000);
            } catch (InterruptedException e) {
                Log.w(TAG, "Interrupted waiting for recording thread", e);
            }
        }
        recordingThread = null;

        activeCallback = null;
    }

    private void deleteFileQuietly(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (!file.delete()) {
            Log.w(TAG, "Unable to delete file " + file.getAbsolutePath());
        }
    }

    private void postStarted(Callback callback, File outputFile) {
        mainHandler.post(() -> callback.onRecordingStarted(outputFile));
    }

    private void postSpeechStarted(Callback callback) {
        mainHandler.post(callback::onSpeechStarted);
    }

    private void postError(Callback callback, String message, Exception exception) {
        mainHandler.post(() -> callback.onRecordingError(message, exception));
    }
}
