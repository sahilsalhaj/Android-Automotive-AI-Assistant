# Sarathee Pipeline Overview

Sarathee follows a text-first assistant pipeline with strong semantic routing. Voice is converted to text early, and the rest of the system operates on structured strings so routing, retrieval, prompting, and action handling stay fast, controllable, and accurate.

## End-to-end flow

1. User input
   - Voice input is captured with `VoiceRecorder` as WAV audio.
   - Text input can also enter directly as a user query.

2. Speech layer
   - Online path: `SarvamSpeechService` performs speech-to-text and returns transcript + detected language.
   - Offline path: Android offline speech recognition is used when internet is unavailable.

3. Query normalization
   - The transcript becomes the canonical text query.
   - Personalization, confirmation state, connectivity state, and short follow-up context are attached before routing.

4. Semantic routing
   - `RetrieverVector` generates embeddings with MiniLM and also supports semantic manual retrieval.
   - `UnifiedIntentClassifier` performs domain-first intent parsing using semantic similarity, token boosts/penalties, thresholds, and ambiguity checks.
   - Main route families are:
     - `GENERAL`
     - `VEHICLE_RAG`
     - `SERVICE_RSA`
     - app launch / control intents such as maps, music, HVAC, fan, and sunroof

5. Retrieval and action selection
   - Vehicle/manual questions use semantic similarity search over chunked manual data.
   - Retrieval combines dense vector similarity with lexical scoring for more reliable matches.
   - Actionable commands are either executed directly or gated by confirmation for safety-critical in-vehicle controls.

6. Response generation
   - Online responses stream through `OnlineLlm`.
   - Offline responses stream through local `LlmRunner` using the on-device Gemma `.task` model.
   - Manual chunks can be injected as context for RAG or as optional grounding for borderline/general questions.

7. Output layer
   - Text is streamed live into the UI.
   - Online speech output: English response -> translation if needed -> Sarvam TTS -> `AudioReplyPlayer`.
   - Offline speech output: response chunks -> Android TTS via `OfflineAssistantTtsPlayer`.

## Practical routing summary

- Navigation / apps: semantic route -> app intent or Spotify flow
- Vehicle controls: semantic route -> optional confirmation -> VHAL action
- Vehicle knowledge: semantic route -> manual retrieval -> grounded answer
- Service/RSA: semantic route -> service backend, with short follow-up continuity
- General assistant chat: semantic route -> online or offline LLM response
