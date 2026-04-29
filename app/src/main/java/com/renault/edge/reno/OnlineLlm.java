package com.renault.edge.reno;

import android.util.Log;

import com.google.mediapipe.tasks.genai.llminference.ProgressListener;

import org.json.JSONObject;

import java.io.BufferedReader;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public class OnlineLlm implements LlmEngine {

    private static final String TAG = "OnlineLlm";
    private static final String LEGACY_STREAM_URL = "http://35.223.126.201:8005/v1/chat/stream";
    private static final String LEGACY_API_KEY = "R1eUtg4LllXjDTqvZEYnMF5MBsrRhqGL";
    private static final String GENERAL_STREAM_URL = "https://inventors.tail67b8d5.ts.net/v1/generate";
    private static final String GENERAL_API_KEY = "ultra_secure_key_123";
    private static final String USER_ID = "demo_validator";
    private static final String VIN = "MEERXK008SA000064";
    private static final String MODEL_CODE = "NEW_DUSTER";
    private static final int GENERAL_MAX_TOKENS = 200;
    private static final double GENERAL_TEMPERATURE = 0.7d;
    private static final double GENERAL_TOP_P = 0.95d;
    private static final MediaType JSON_MEDIA_TYPE = MediaType.parse("application/json; charset=utf-8");
    private static final AtomicLong SESSION_COUNTER = new AtomicLong(0L);

    private enum Backend {
        GENERAL_ASSISTANT,
        SERVICE_SUPPORT
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final OkHttpClient client;
    private final String streamUrl;
    private final Backend backend;

    // For cancellation and backend-specific conversation continuity
    private volatile okhttp3.Call activeCall = null;
    private volatile boolean generationCancelled = false;
    private volatile String sessionId;

    public OnlineLlm() {
        this(buildDefaultClient(), generateSessionId(), GENERAL_STREAM_URL, Backend.GENERAL_ASSISTANT);
    }

    OnlineLlm(OkHttpClient client, String initialSessionId) {
        this(client, initialSessionId, GENERAL_STREAM_URL, Backend.GENERAL_ASSISTANT);
    }

    public static OnlineLlm forGeneralAssistant() {
        return new OnlineLlm(buildDefaultClient(), generateSessionId(), GENERAL_STREAM_URL, Backend.GENERAL_ASSISTANT);
    }

    public static OnlineLlm forServiceSupport() {
        return new OnlineLlm(buildDefaultClient(), generateSessionId(), LEGACY_STREAM_URL, Backend.SERVICE_SUPPORT);
    }

    static OnlineLlm forGeneralAssistant(OkHttpClient client, String initialSessionId, String streamUrl) {
        return new OnlineLlm(client, initialSessionId, streamUrl, Backend.GENERAL_ASSISTANT);
    }

    static OnlineLlm forServiceSupport(OkHttpClient client, String initialSessionId, String streamUrl) {
        return new OnlineLlm(client, initialSessionId, streamUrl, Backend.SERVICE_SUPPORT);
    }

    private OnlineLlm(OkHttpClient client, String initialSessionId, String streamUrl, Backend backend) {
        this.client = client;
        this.sessionId = initialSessionId;
        this.backend = backend == null ? Backend.GENERAL_ASSISTANT : backend;
        this.streamUrl = resolveStreamUrl(streamUrl, this.backend);
        logInfo("Online assistant session started. backend=" + this.backend + " sessionId=" + sessionId);
    }

    @Override
    public void generateResponseAsync(String prompt, ProgressListener<String> listener) {
        generationCancelled = false;
        final String requestSessionId = sessionId;

        executor.execute(() -> {
            try {
                JSONObject json = buildPayload(prompt, requestSessionId, backend);
                RequestBody body = RequestBody.create(json.toString(), JSON_MEDIA_TYPE);

                logInfo("Sending online assistant request. backend=" + backend
                        + " sessionId=" + requestSessionId
                        + " promptLength=" + (prompt == null ? 0 : prompt.length()));
                Request.Builder requestBuilder = new Request.Builder()
                        .url(streamUrl)
                        .post(body);

                if (backend == Backend.SERVICE_SUPPORT) {
                    requestBuilder
                            .addHeader("Accept", "text/event-stream")
                            .addHeader("api-key", LEGACY_API_KEY);
                } else {
                    requestBuilder.addHeader("x-api-key", GENERAL_API_KEY);
                }

                Request request = requestBuilder.build();

                activeCall = client.newCall(request);

                try (Response response = activeCall.execute()) {
                    activeCall = null;

                    if (generationCancelled) {
                        listener.run("", true);
                        return;
                    }

                    if (response.body() == null) {
                        logError("Online request failed: empty response body");
                        listener.run("", true);
                        return;
                    }

                    if (!response.isSuccessful()) {
                        String responseBody = response.body().string();
                        logError("Online request failed: code=" + response.code()
                                + " body=" + responseBody);
                        listener.run("", true);
                        return;
                    }

                    if (backend == Backend.SERVICE_SUPPORT) {
                        streamLegacyResponse(response, listener);
                    } else {
                        streamPlainTextResponse(response, listener);
                    }

                } catch (java.io.IOException e) {
                    activeCall = null;
                    if (generationCancelled) {
                        logInfo("Online request cancelled");
                        listener.run("", true);
                    } else {
                        logError("Online request failed", e);
                        listener.run("", true);
                    }
                }

            } catch (Exception e) {
                activeCall = null;
                logError("Online request failed", e);
                listener.run("", true);
            }
        });
    }

    @Override
    public void cancelGeneration() {
        generationCancelled = true;
        okhttp3.Call call = activeCall;
        if (call != null && !call.isCanceled()) {
            call.cancel();
            logInfo("Online LLM call cancelled");
        }
        activeCall = null;
    }

    void resetSession() {
        sessionId = generateSessionId();
        logInfo("Online assistant session reset. backend=" + backend + " sessionId=" + sessionId);
    }

    void resetGeneralAssistantSession() {
        if (backend == Backend.GENERAL_ASSISTANT) {
            resetSession();
        }
    }

    String getSessionId() {
        return sessionId;
    }

    static JSONObject buildStreamPayload(String prompt, String sessionId) throws Exception {
        return buildLegacyStreamPayload(prompt, sessionId);
    }

    static JSONObject buildLegacyStreamPayload(String prompt, String sessionId) throws Exception {
        JSONObject json = new JSONObject();
        json.put("message", prompt == null ? "" : prompt);
        json.put("user_id", USER_ID);
        json.put("vin", VIN);
        json.put("model_code", MODEL_CODE);
        json.put("session_id", sessionId);
        return json;
    }

    static JSONObject buildGeneralStreamPayload(String prompt, String sessionId) throws Exception {
        JSONObject json = new JSONObject();
        json.put("user", USER_ID);
        json.put("prompt", prompt == null ? "" : prompt);
        json.put("sessionid", sessionId == null ? "" : sessionId);
        json.put("max_tokens", GENERAL_MAX_TOKENS);
        json.put("temperature", GENERAL_TEMPERATURE);
        json.put("top_p", GENERAL_TOP_P);
        json.put("stream", true);
        return json;
    }

    private static JSONObject buildPayload(String prompt, String sessionId, Backend backend) throws Exception {
        if (backend == Backend.SERVICE_SUPPORT) {
            return buildLegacyStreamPayload(prompt, sessionId);
        }
        return buildGeneralStreamPayload(prompt, sessionId);
    }

    private static String resolveStreamUrl(String requestedStreamUrl, Backend backend) {
        if (requestedStreamUrl != null && !requestedStreamUrl.isEmpty()) {
            return requestedStreamUrl;
        }
        return backend == Backend.SERVICE_SUPPORT ? LEGACY_STREAM_URL : GENERAL_STREAM_URL;
    }

    private void streamLegacyResponse(Response response, ProgressListener<String> listener) throws Exception {
        boolean completed = false;
        StringBuilder eventData = new StringBuilder();

        try (BufferedReader reader = new BufferedReader(response.body().charStream())) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (generationCancelled) {
                    listener.run("", true);
                    return;
                }

                if (line.isEmpty()) {
                    if (eventData.length() == 0) {
                        continue;
                    }

                    SseEvent event = parseSseEventData(eventData.toString());
                    eventData.setLength(0);

                    if (!event.chunk.isEmpty()) {
                        listener.run(event.chunk, false);
                    }

                    if (event.done) {
                        listener.run("", true);
                        completed = true;
                        return;
                    }
                    continue;
                }

                if (line.startsWith("data:")) {
                    String value = line.substring(5);
                    if (!value.isEmpty() && value.charAt(0) == ' ') {
                        value = value.substring(1);
                    }
                    if (eventData.length() > 0) {
                        eventData.append('\n');
                    }
                    eventData.append(value);
                }
            }
        }

        if (generationCancelled) {
            listener.run("", true);
            return;
        }

        if (eventData.length() > 0) {
            SseEvent event = parseSseEventData(eventData.toString());
            if (!event.chunk.isEmpty()) {
                listener.run(event.chunk, false);
            }
            completed = event.done;
        }

        if (!completed) {
            listener.run("", true);
        }
    }

    private void streamPlainTextResponse(Response response, ProgressListener<String> listener) throws Exception {
        try (BufferedReader reader = new BufferedReader(response.body().charStream())) {
            char[] buffer = new char[512];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                if (generationCancelled) {
                    listener.run("", true);
                    return;
                }

                if (read > 0) {
                    listener.run(new String(buffer, 0, read), false);
                }
            }
        }

        if (generationCancelled) {
            listener.run("", true);
            return;
        }

        listener.run("", true);
    }

    static String generateSessionId() {
        long now = System.currentTimeMillis();
        long suffix = SESSION_COUNTER.incrementAndGet();
        return String.valueOf(now) + suffix;
    }

    private static void logInfo(String message) {
        try {
            Log.i(TAG, message);
        } catch (RuntimeException ignored) {
        }
    }

    private static void logError(String message) {
        try {
            Log.e(TAG, message);
        } catch (RuntimeException ignored) {
        }
    }

    private static void logError(String message, Throwable throwable) {
        try {
            Log.e(TAG, message, throwable);
        } catch (RuntimeException ignored) {
        }
    }

    private static OkHttpClient buildDefaultClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build();
    }

    static SseEvent parseSseEventData(String eventData) throws Exception {
        if (eventData == null) {
            return new SseEvent("", false);
        }

        String trimmed = eventData.trim();
        if (trimmed.isEmpty()) {
            return new SseEvent("", false);
        }
        if ("[DONE]".equals(trimmed)) {
            return new SseEvent("", true);
        }

        JSONObject response = new JSONObject(trimmed);
        return new SseEvent(response.optString("chunk", ""), false);
    }

    static final class SseEvent {
        final String chunk;
        final boolean done;

        SseEvent(String chunk, boolean done) {
            this.chunk = chunk == null ? "" : chunk;
            this.done = done;
        }
    }


    @Override
    public void cleanup() {
        cancelGeneration();
        executor.shutdownNow();
    }
}
