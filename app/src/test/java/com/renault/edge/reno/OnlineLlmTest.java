package com.renault.edge.reno;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class OnlineLlmTest {

    @Test
    public void buildLegacyStreamPayload_includesSessionAndPromptFields() throws Exception {
        JSONObject payload = OnlineLlm.buildLegacyStreamPayload("hello reno", "session-123");

        assertEquals("hello reno", payload.getString("message"));
        assertEquals("session-123", payload.getString("session_id"));
        assertEquals("demo_validator", payload.getString("user_id"));
        assertEquals("MEERXK008SA000064", payload.getString("vin"));
        assertEquals("NEW_DUSTER", payload.getString("model_code"));
    }

    @Test
    public void buildGeneralStreamPayload_includesGenerateServerFields() throws Exception {
        JSONObject payload = OnlineLlm.buildGeneralStreamPayload("hello reno", "session-456");

        assertEquals("demo_validator", payload.getString("user"));
        assertEquals("hello reno", payload.getString("prompt"));
        assertEquals("session-456", payload.getString("sessionid"));
        assertEquals(200, payload.getInt("max_tokens"));
        assertEquals(0.7d, payload.getDouble("temperature"), 0.0d);
        assertEquals(0.95d, payload.getDouble("top_p"), 0.0d);
        assertTrue(payload.getBoolean("stream"));
    }

    @Test
    public void parseLegacySseEventData_extractsChunkAndDoneSignal() throws Exception {
        OnlineLlm.SseEvent chunkEvent = OnlineLlm.parseSseEventData("{\"chunk\":\"hello back\"}");
        OnlineLlm.SseEvent doneEvent = OnlineLlm.parseSseEventData("[DONE]");

        assertEquals("hello back", chunkEvent.chunk);
        assertFalse(chunkEvent.done);
        assertEquals("", doneEvent.chunk);
        assertTrue(doneEvent.done);
    }

    @Test
    public void generateResponseAsync_serviceSupportStreamsChunksAndSendsLegacyHeaders() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .setBody("data: {\"chunk\":\"Hel\"}\n\n"
                            + "data: {\"chunk\":\"lo\"}\n\n"
                            + "data: [DONE]\n\n"));
            server.start();

            OkHttpClient client = new OkHttpClient.Builder()
                    .readTimeout(5, TimeUnit.SECONDS)
                    .build();
            OnlineLlm onlineLlm = OnlineLlm.forServiceSupport(
                    client,
                    "session-123",
                    server.url("/v1/chat/stream").toString()
            );

            CountDownLatch doneLatch = new CountDownLatch(1);
            List<String> chunks = new ArrayList<>();
            List<Boolean> doneFlags = new ArrayList<>();

            onlineLlm.generateResponseAsync("hello reno", (chunk, done) -> {
                synchronized (chunks) {
                    chunks.add(chunk);
                    doneFlags.add(done);
                }
                if (done) {
                    doneLatch.countDown();
                }
            });

            assertTrue(doneLatch.await(5, TimeUnit.SECONDS));

            RecordedRequest request = server.takeRequest(5, TimeUnit.SECONDS);
            assertNotNull(request);
            assertEquals("POST", request.getMethod());
            assertEquals("/v1/chat/stream", request.getPath());
            assertEquals("R1eUtg4LllXjDTqvZEYnMF5MBsrRhqGL", request.getHeader("api-key"));
            assertEquals("text/event-stream", request.getHeader("Accept"));

            JSONObject requestBody = new JSONObject(request.getBody().readUtf8());
            assertEquals("hello reno", requestBody.getString("message"));
            assertEquals("session-123", requestBody.getString("session_id"));

            synchronized (chunks) {
                assertEquals(Arrays.asList("Hel", "lo", ""), chunks);
                assertEquals(Arrays.asList(false, false, true), doneFlags);
            }

            onlineLlm.cleanup();
        }
    }

    @Test
    public void generateResponseAsync_generalAssistantStreamsPlainTextAndSendsNewHeaders() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "text/plain")
                    .setBody("Hello from the new server"));
            server.start();

            OkHttpClient client = new OkHttpClient.Builder()
                    .readTimeout(5, TimeUnit.SECONDS)
                    .build();
            OnlineLlm onlineLlm = OnlineLlm.forGeneralAssistant(
                    client,
                    "session-456",
                    server.url("/v1/generate").toString()
            );

            CountDownLatch doneLatch = new CountDownLatch(1);
            List<String> chunks = new ArrayList<>();
            List<Boolean> doneFlags = new ArrayList<>();

            onlineLlm.generateResponseAsync("hello reno", (chunk, done) -> {
                synchronized (chunks) {
                    chunks.add(chunk);
                    doneFlags.add(done);
                }
                if (done) {
                    doneLatch.countDown();
                }
            });

            assertTrue(doneLatch.await(5, TimeUnit.SECONDS));

            RecordedRequest request = server.takeRequest(5, TimeUnit.SECONDS);
            assertNotNull(request);
            assertEquals("POST", request.getMethod());
            assertEquals("/v1/generate", request.getPath());
            assertEquals("ultra_secure_key_123", request.getHeader("x-api-key"));

            JSONObject requestBody = new JSONObject(request.getBody().readUtf8());
            assertEquals("demo_validator", requestBody.getString("user"));
            assertEquals("hello reno", requestBody.getString("prompt"));
            assertEquals("session-456", requestBody.getString("sessionid"));
            assertTrue(requestBody.getBoolean("stream"));

            synchronized (chunks) {
                assertEquals(Arrays.asList("Hello from the new server", ""), chunks);
                assertEquals(Arrays.asList(false, true), doneFlags);
            }

            onlineLlm.cleanup();
        }
    }

    @Test
    public void generateSessionId_returnsNonEmptyUniqueValues() {
        String first = OnlineLlm.generateSessionId();
        String second = OnlineLlm.generateSessionId();

        assertFalse(first.isEmpty());
        assertFalse(second.isEmpty());
        assertNotEquals(first, second);
    }
}
