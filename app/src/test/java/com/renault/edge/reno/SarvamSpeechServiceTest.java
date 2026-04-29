package com.renault.edge.reno;

import org.json.JSONArray;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
public class SarvamSpeechServiceTest {

    @Test
    public void parseSpeechToTextResponse_extractsTranscriptAndLanguage() throws Exception {
        String response = "{\n" +
                "  \"request_id\": \"req-1\",\n" +
                "  \"transcript\": \"hello world\",\n" +
                "  \"language_code\": \"hi-IN\"\n" +
                "}";

        SarvamSpeechService.SpeechToTextResult result =
                SarvamSpeechService.parseSpeechToTextResponse(response);

        assertEquals("req-1", result.requestId);
        assertEquals("hello world", result.transcript);
        assertEquals("hi-IN", result.languageCode);
    }

    @Test
    public void parseTranslateResponse_extractsTranslatedText() throws Exception {
        String response = "{\n" +
                "  \"request_id\": \"req-2\",\n" +
                "  \"translated_text\": \"namaste\",\n" +
                "  \"source_language_code\": \"en-IN\"\n" +
                "}";

        SarvamSpeechService.TranslationResult result =
                SarvamSpeechService.parseTranslateResponse(response);

        assertEquals("req-2", result.requestId);
        assertEquals("namaste", result.translatedText);
        assertEquals("en-IN", result.sourceLanguageCode);
    }

    @Test
    public void decodeAudioPayload_joinsMultipleBase64Chunks() throws Exception {
        byte[] expected = "hello-audio".getBytes(StandardCharsets.UTF_8);
        String base64 = Base64.getEncoder().encodeToString(expected);

        JSONArray parts = new JSONArray();
        parts.put(base64.substring(0, base64.length() / 2));
        parts.put(base64.substring(base64.length() / 2));

        assertArrayEquals(expected, SarvamSpeechService.decodeAudioPayload(parts));
    }

    @Test
    public void detectAudioExtension_recognizesRiffWave() {
        byte[] wavHeader = "RIFFWAVE".getBytes(StandardCharsets.US_ASCII);
        assertEquals("wav", SarvamSpeechService.detectAudioExtension(wavHeader, ""));
    }

    @Test
    public void detectAudioExtension_prefersRequestedCodec() {
        byte[] wavHeader = "RIFFWAVE".getBytes(StandardCharsets.US_ASCII);
        assertEquals("mp3", SarvamSpeechService.detectAudioExtension(wavHeader, "mp3"));
    }

    @Test
    public void resolveReplyLanguageCode_usesSarvamEnglishAsIs() {
        assertEquals(
                "en-IN",
                SarvamSpeechService.resolveReplyLanguageCode("turn on the ac please", "en-IN")
        );
    }

    @Test
    public void resolveReplyLanguageCode_usesSarvamHindiEvenIfTranscriptLooksEnglish() {
        assertEquals(
                "hi-IN",
                SarvamSpeechService.resolveReplyLanguageCode("turn on the ac please", "hi-IN")
        );
    }

    @Test
    public void resolveReplyLanguageCode_usesSarvamTamilAsIs() {
        assertEquals(
                "ta-IN",
                SarvamSpeechService.resolveReplyLanguageCode("please navigate home", "ta-IN")
        );
    }

    @Test
    public void resolveReplyLanguageCode_defaultsToEnglishWhenSarvamLanguageMissing() {
        assertEquals(
                "en-IN",
                SarvamSpeechService.resolveReplyLanguageCode("मुझे घर ले चलो", "")
        );
    }
}
