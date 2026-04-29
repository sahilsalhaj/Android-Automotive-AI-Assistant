package com.renault.edge.reno;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class SarvamSpeechService {

    private static final String TAG = "SarvamSpeech";
    private static final String BASE_URL = "https://api.sarvam.ai";
    private static final String STT_TRANSLATE_PATH = "/speech-to-text-translate";
    private static final String TRANSLATE_PATH = "/translate";
    private static final String TTS_PATH = "/text-to-speech";
    private static final String STT_MODEL = "saaras:v2.5";
    static final String ENGLISH_LANGUAGE_CODE = "en-IN";
    private static final String TRANSLATE_MODE = "formal";
    private static final String SPEAKER_GENDER = "Male";
    private static final String TTS_OUTPUT_CODEC = "mp3";

    private static final MediaType JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8");
    private static final MediaType FORM_MEDIA_TYPE = MediaType.get("multipart/form-data");

    private final Context appContext;
    private final OkHttpClient client;
    private final List<Call> activeCalls = new ArrayList<>();

    public SarvamSpeechService(Context context) {
        this.appContext = context.getApplicationContext();
        this.client = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build();
    }

    public SpeechToTextResult transcribeRecordedSpeech(File audioFile, String mimeType)
            throws IOException, JSONException {
        if (audioFile == null || !audioFile.exists()) {
            throw new IOException("Recorded audio file does not exist.");
        }

        Log.i(TAG, "Uploading recorded speech for translation. file=" +
                audioFile.getAbsolutePath() + " size=" + audioFile.length() + " mimeType=" + mimeType);

        RequestBody fileBody = RequestBody.create(audioFile, MediaType.get(mimeType));
        RequestBody multipartBody = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("model", STT_MODEL)
                .addFormDataPart("file", audioFile.getName(), fileBody)
                .build();

        Request request = new Request.Builder()
                .url(BASE_URL + STT_TRANSLATE_PATH)
                .addHeader("api-subscription-key", requireApiKey())
                .post(multipartBody)
                .build();

        String responseBody = executeForBody(request, "speech-to-text-translate");
        SpeechToTextResult result = parseSpeechToTextResponse(responseBody);
        Log.i(TAG, "STT requestId=" + result.requestId +
                " language=" + result.languageCode +
                " transcriptLength=" + result.transcript.length());
        return result;
    }

    public TranslationResult translateAssistantResponse(String englishText, String targetLanguageCode)
            throws IOException, JSONException {
        // Skip translation when source and target are the same language
        if (ENGLISH_LANGUAGE_CODE.equalsIgnoreCase(targetLanguageCode)) {
            Log.i(TAG, "Skipping translation — source and target are both " + targetLanguageCode);
            return new TranslationResult("no-op", englishText, ENGLISH_LANGUAGE_CODE);
        }

        JSONObject body = new JSONObject();
        body.put("input", englishText);
        body.put("source_language_code", ENGLISH_LANGUAGE_CODE);
        body.put("target_language_code", targetLanguageCode);
        body.put("mode", TRANSLATE_MODE);
        body.put("speaker_gender", SPEAKER_GENDER);

        Log.i(TAG, "Translating assistant response. targetLanguage=" + targetLanguageCode +
                " textLength=" + englishText.length());

        Request request = new Request.Builder()
                .url(BASE_URL + TRANSLATE_PATH)
                .addHeader("api-subscription-key", requireApiKey())
                .addHeader("Content-Type", "application/json")
                .post(RequestBody.create(body.toString(), JSON_MEDIA_TYPE))
                .build();

        String responseBody = executeForBody(request, "translate");
        TranslationResult result = parseTranslateResponse(responseBody);
        Log.i(TAG, "Translate requestId=" + result.requestId +
                " translatedLength=" + result.translatedText.length());
        return result;
    }

    public SynthesizedAudio synthesizeSpeech(String text, String targetLanguageCode)
            throws IOException, JSONException {
        JSONObject body = new JSONObject();
        body.put("text", text);
        body.put("target_language_code", targetLanguageCode);
        body.put("output_audio_codec", TTS_OUTPUT_CODEC);

        Log.i(TAG, "Synthesizing assistant speech. targetLanguage=" + targetLanguageCode +
                " codec=" + TTS_OUTPUT_CODEC + " textLength=" + text.length());

        Request request = new Request.Builder()
                .url(BASE_URL + TTS_PATH)
                .addHeader("api-subscription-key", requireApiKey())
                .addHeader("Content-Type", "application/json")
                .post(RequestBody.create(body.toString(), JSON_MEDIA_TYPE))
                .build();

        String responseBody = executeForBody(request, "text-to-speech");
        SynthesizedAudio audio = parseTtsResponse(responseBody, appContext.getCacheDir(), TTS_OUTPUT_CODEC);
        Log.i(TAG, "TTS requestId=" + audio.requestId +
                " outputFile=" + audio.audioFile.getAbsolutePath() +
                " bytes=" + audio.audioFile.length());
        return audio;
    }

    public void cancelAll() {
        synchronized (activeCalls) {
            for (Call call : activeCalls) {
                if (!call.isCanceled()) {
                    call.cancel();
                }
            }
            activeCalls.clear();
        }
        Log.i(TAG, "Cancelled all active Sarvam requests");
    }

    static SpeechToTextResult parseSpeechToTextResponse(String responseBody) throws JSONException {
        JSONObject jsonObject = new JSONObject(responseBody);
        return new SpeechToTextResult(
                jsonObject.optString("request_id"),
                jsonObject.optString("transcript").trim(),
                normalizeLanguageCode(jsonObject.optString("language_code"))
        );
    }

    static TranslationResult parseTranslateResponse(String responseBody) throws JSONException {
        JSONObject jsonObject = new JSONObject(responseBody);
        return new TranslationResult(
                jsonObject.optString("request_id"),
                jsonObject.optString("translated_text").trim(),
                jsonObject.optString("source_language_code", ENGLISH_LANGUAGE_CODE)
        );
    }

    static SynthesizedAudio parseTtsResponse(String responseBody, File cacheDirectory, String requestedCodec)
            throws JSONException, IOException {
        JSONObject jsonObject = new JSONObject(responseBody);
        String requestId = jsonObject.optString("request_id");
        JSONArray audios = jsonObject.optJSONArray("audios");
        if (audios == null || audios.length() == 0) {
            throw new JSONException("TTS response does not contain any audio payload.");
        }

        byte[] audioBytes = decodeAudioPayload(audios);
        String extension = detectAudioExtension(audioBytes, requestedCodec);
        File outputFile = new File(cacheDirectory, "sarvam-tts-" + System.currentTimeMillis() + "." + extension);

        try (FileOutputStream outputStream = new FileOutputStream(outputFile)) {
            outputStream.write(audioBytes);
        }

        return new SynthesizedAudio(requestId, outputFile, extension, audioBytes.length);
    }

    static byte[] decodeAudioPayload(JSONArray audioParts) throws JSONException {
        StringBuilder joinedBase64 = new StringBuilder();
        for (int i = 0; i < audioParts.length(); i++) {
            joinedBase64.append(audioParts.getString(i));
        }
        return Base64.getDecoder().decode(joinedBase64.toString());
    }

    static String detectAudioExtension(byte[] bytes, String requestedCodec) {
        if (requestedCodec != null && !requestedCodec.trim().isEmpty()) {
            return requestedCodec.toLowerCase(Locale.US);
        }

        if (startsWith(bytes, "RIFF")) {
            return "wav";
        }
        if (startsWith(bytes, "ID3") || looksLikeMp3Frame(bytes)) {
            return "mp3";
        }
        if (startsWith(bytes, "OggS")) {
            return "ogg";
        }
        if (startsWith(bytes, "fLaC")) {
            return "flac";
        }

        return "bin";
    }

    static String normalizeLanguageCode(String languageCode) {
        if (languageCode == null || languageCode.trim().isEmpty()
                || "null".equalsIgnoreCase(languageCode.trim())) {
            return ENGLISH_LANGUAGE_CODE;
        }
        return languageCode.trim();
    }

    static String resolveReplyLanguageCode(String transcript, String detectedLanguageCode) {
        return normalizeLanguageCode(detectedLanguageCode);
    }

    private String executeForBody(Request request, String operationName) throws IOException {
        Call call = client.newCall(request);
        synchronized (activeCalls) {
            activeCalls.add(call);
        }

        try (Response response = call.execute()) {
            ResponseBody body = response.body();
            String responseText = body != null ? body.string() : "";

            if (!response.isSuccessful()) {
                Log.e(TAG, operationName + " failed with code=" + response.code() + " body=" + responseText);
                throw new IOException(operationName + " failed with HTTP " + response.code());
            }

            return responseText;
        } finally {
            synchronized (activeCalls) {
                activeCalls.remove(call);
            }
        }
    }

    private String requireApiKey() {
        String apiKey = BuildConfig.SARVAM_API_KEY;
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new IllegalStateException("Sarvam API key is missing from BuildConfig.");
        }
        return apiKey;
    }

    private static boolean startsWith(byte[] bytes, String signature) {
        byte[] signatureBytes = signature.getBytes(StandardCharsets.US_ASCII);
        if (bytes == null || bytes.length < signatureBytes.length) {
            return false;
        }
        for (int i = 0; i < signatureBytes.length; i++) {
            if (bytes[i] != signatureBytes[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean looksLikeMp3Frame(byte[] bytes) {
        return bytes != null
                && bytes.length >= 2
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xE0) == 0xE0;
    }

    public static final class SpeechToTextResult {
        public final String requestId;
        public final String transcript;
        public final String languageCode;

        SpeechToTextResult(String requestId, String transcript, String languageCode) {
            this.requestId = requestId;
            this.transcript = transcript;
            this.languageCode = languageCode;
        }
    }

    public static final class TranslationResult {
        public final String requestId;
        public final String translatedText;
        public final String sourceLanguageCode;

        TranslationResult(String requestId, String translatedText, String sourceLanguageCode) {
            this.requestId = requestId;
            this.translatedText = translatedText;
            this.sourceLanguageCode = sourceLanguageCode;
        }
    }

    public static final class SynthesizedAudio {
        public final String requestId;
        public final File audioFile;
        public final String audioExtension;
        public final int byteCount;

        SynthesizedAudio(String requestId, File audioFile, String audioExtension, int byteCount) {
            this.requestId = requestId;
            this.audioFile = audioFile;
            this.audioExtension = audioExtension;
            this.byteCount = byteCount;
        }
    }
}
