package com.renault.edge.reno;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class OfflineAssistantTtsPlayer {

    private static final String TAG = "OfflineAssistantTts";

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, Runnable> completionCallbacks = new HashMap<>();
    private final List<SpeakRequest> pendingRequests = new ArrayList<>();

    private TextToSpeech textToSpeech;
    private boolean initRequested = false;
    private boolean initialized = false;
    private boolean initializationFailed = false;
    private boolean destroyed = false;
    private boolean speechActive = false;
    private int queuedUtteranceCount = 0;
    private long utteranceCounter = 0L;
    private Runnable queueDrainedListener;

    OfflineAssistantTtsPlayer(Context context) {
        this.appContext = context.getApplicationContext();
        mainHandler.post(this::ensureInitialized);
    }

    void speak(List<String> chunks, boolean interruptCurrent, Runnable afterPlayback) {
        List<String> sanitizedChunks = sanitizeChunks(chunks);
        if (sanitizedChunks.isEmpty()) {
            runCallback(afterPlayback);
            return;
        }

        mainHandler.post(() -> {
            if (destroyed) {
                runCallback(afterPlayback);
                return;
            }

            if (interruptCurrent) {
                stopInternal();
            }

            pendingRequests.add(new SpeakRequest(sanitizedChunks, afterPlayback));
            ensureInitialized();
            drainPendingRequests();
        });
    }

    void stop() {
        mainHandler.post(this::stopInternal);
    }

    void runWhenQueueDrained(Runnable callback) {
        mainHandler.post(() -> {
            if (callback == null) {
                queueDrainedListener = null;
                return;
            }

            if (isIdle()) {
                runCallback(callback);
                return;
            }

            queueDrainedListener = callback;
        });
    }

    void shutdown() {
        mainHandler.post(() -> {
            stopInternal();
            destroyed = true;
            if (textToSpeech != null) {
                textToSpeech.shutdown();
                textToSpeech = null;
            }
            initialized = false;
            initRequested = false;
        });
    }

    private void ensureInitialized() {
        if (destroyed || initRequested || textToSpeech != null) {
            return;
        }

        initRequested = true;
        initializationFailed = false;
        textToSpeech = new TextToSpeech(appContext, this::handleInitResult);
        textToSpeech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                mainHandler.post(() -> {
                    if (!speechActive) {
                        speechActive = true;
                    }
                });
            }

            @Override
            public void onDone(String utteranceId) {
                mainHandler.post(() -> handleUtteranceCompleted(utteranceId, null));
            }

            @Override
            public void onError(String utteranceId) {
                onError(utteranceId, TextToSpeech.ERROR);
            }

            @Override
            public void onError(String utteranceId, int errorCode) {
                mainHandler.post(() -> handleUtteranceCompleted(
                        utteranceId,
                        new IllegalStateException("TextToSpeech error=" + errorCode)
                ));
            }
        });
        textToSpeech.setAudioAttributes(
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
        );
    }

    private void handleInitResult(int status) {
        if (destroyed || textToSpeech == null) {
            return;
        }

        if (status != TextToSpeech.SUCCESS) {
            Log.e(TAG, "Failed to initialize Android TextToSpeech. status=" + status);
            initializationFailed = true;
            initialized = false;
            failPendingRequests();
            return;
        }

        int languageStatus = textToSpeech.setLanguage(Locale.US);
        if (languageStatus == TextToSpeech.LANG_MISSING_DATA
                || languageStatus == TextToSpeech.LANG_NOT_SUPPORTED) {
            Log.e(TAG, "Android TextToSpeech English voice is unavailable. status=" + languageStatus);
            initializationFailed = true;
            initialized = false;
            failPendingRequests();
            return;
        }

        textToSpeech.setSpeechRate(1.0f);
        textToSpeech.setPitch(1.0f);
        initialized = true;
        initializationFailed = false;
        Log.i(TAG, "Android offline TextToSpeech ready");
        drainPendingRequests();
    }

    private void drainPendingRequests() {
        if (destroyed || !initialized || initializationFailed || textToSpeech == null) {
            return;
        }

        while (!pendingRequests.isEmpty()) {
            SpeakRequest request = pendingRequests.remove(0);
            for (int i = 0; i < request.chunks.size(); i++) {
                String utteranceId = nextUtteranceId();
                if (i == request.chunks.size() - 1 && request.afterPlayback != null) {
                    completionCallbacks.put(utteranceId, request.afterPlayback);
                }

                Bundle params = new Bundle();
                int result = textToSpeech.speak(
                        request.chunks.get(i),
                        TextToSpeech.QUEUE_ADD,
                        params,
                        utteranceId
                );
                if (result == TextToSpeech.ERROR) {
                    Log.e(TAG, "Android TextToSpeech rejected utterance " + utteranceId);
                    Runnable callback = completionCallbacks.remove(utteranceId);
                    if (callback != null) {
                        runCallback(callback);
                    }
                    continue;
                }
                queuedUtteranceCount++;
            }
        }

        notifyQueueDrainedIfIdle();
    }

    private void handleUtteranceCompleted(String utteranceId, Exception error) {
        if (queuedUtteranceCount > 0) {
            queuedUtteranceCount--;
        }

        Runnable callback = completionCallbacks.remove(utteranceId);
        if (error != null) {
            Log.e(TAG, "Android TextToSpeech utterance failed: " + utteranceId, error);
        }
        if (callback != null) {
            runCallback(callback);
        }

        if (queuedUtteranceCount == 0) {
            speechActive = false;
        }

        notifyQueueDrainedIfIdle();
    }

    private void failPendingRequests() {
        List<Runnable> callbacks = new ArrayList<>();

        for (SpeakRequest request : pendingRequests) {
            if (request.afterPlayback != null) {
                callbacks.add(request.afterPlayback);
            }
        }
        pendingRequests.clear();

        callbacks.addAll(completionCallbacks.values());
        completionCallbacks.clear();
        if (queueDrainedListener != null) {
            callbacks.add(queueDrainedListener);
            queueDrainedListener = null;
        }
        queuedUtteranceCount = 0;
        speechActive = false;

        for (Runnable callback : callbacks) {
            runCallback(callback);
        }
    }

    private void stopInternal() {
        pendingRequests.clear();
        completionCallbacks.clear();
        queueDrainedListener = null;
        queuedUtteranceCount = 0;
        speechActive = false;

        if (textToSpeech != null) {
            try {
                textToSpeech.stop();
            } catch (RuntimeException e) {
                Log.w(TAG, "Android TextToSpeech stop failed", e);
            }
        }
    }

    private String nextUtteranceId() {
        utteranceCounter++;
        return "offline-tts-" + utteranceCounter;
    }

    private void notifyQueueDrainedIfIdle() {
        if (!isIdle() || queueDrainedListener == null) {
            return;
        }

        Runnable callback = queueDrainedListener;
        queueDrainedListener = null;
        runCallback(callback);
    }

    private boolean isIdle() {
        return queuedUtteranceCount == 0 && pendingRequests.isEmpty() && !speechActive;
    }

    private static List<String> sanitizeChunks(List<String> chunks) {
        List<String> sanitized = new ArrayList<>();
        if (chunks == null) {
            return sanitized;
        }
        for (String chunk : chunks) {
            if (chunk == null) {
                continue;
            }
            String trimmed = chunk.trim();
            if (!trimmed.isEmpty()) {
                sanitized.add(trimmed);
            }
        }
        return sanitized;
    }

    private void runCallback(Runnable callback) {
        if (callback == null) {
            return;
        }
        mainHandler.post(callback);
    }

    private static final class SpeakRequest {
        final List<String> chunks;
        final Runnable afterPlayback;

        SpeakRequest(List<String> chunks, Runnable afterPlayback) {
            this.chunks = chunks;
            this.afterPlayback = afterPlayback;
        }
    }
}
