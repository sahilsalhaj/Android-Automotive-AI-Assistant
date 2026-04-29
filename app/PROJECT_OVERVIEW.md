# Sarathee Project Overview

This file is the developer handoff manual for the Sarathee/Reno Android Automotive project. It explains how the app works end to end, how the Android and AI pieces fit together, where the important files live, how to build and run it, and how future developers should modify it without breaking the assistant pipeline.

The project is not a normal consumer Android app. It is an Android Automotive OS assistant intended for privileged/internal vehicle environments, with local AI, online AI, voice interaction, Spotify/app launching, vehicle-property controls, and vendor VHAL diagnostic modules.

## Table Of Contents

1. [Quick Orientation](#quick-orientation)
2. [Repository Map](#repository-map)
3. [Build, Install, And Run](#build-install-and-run)
4. [Runtime Startup Flow](#runtime-startup-flow)
5. [End-To-End User Request Flow](#end-to-end-user-request-flow)
6. [MainActivity Guide](#mainactivity-guide)
7. [AI Architecture](#ai-architecture)
8. [Voice, Speech, And Audio](#voice-speech-and-audio)
9. [Routing, Intents, And Actions](#routing-intents-and-actions)
10. [Vehicle And VHAL Integration](#vehicle-and-vhal-integration)
11. [Spotify And Music Integration](#spotify-and-music-integration)
12. [Navigation And Maps](#navigation-and-maps)
13. [Quiz Launch Flow](#quiz-launch-flow)
14. [UI, Theme, Splash, And Personalization](#ui-theme-splash-and-personalization)
15. [Assets And Data Files](#assets-and-data-files)
16. [Configuration, Secrets, And Backend Endpoints](#configuration-secrets-and-backend-endpoints)
17. [Tests And Verification](#tests-and-verification)
18. [How To Modify Common Features](#how-to-modify-common-features)
19. [Scalability And Production Hardening](#scalability-and-production-hardening)
20. [Troubleshooting Playbook](#troubleshooting-playbook)
21. [Known Gaps And Handoff Risks](#known-gaps-and-handoff-risks)
22. [Important File Reference](#important-file-reference)

## Quick Orientation

Sarathee is a voice-first in-car assistant. The visible app is a chat-style cockpit UI backed by a semantic router and two generation engines:

- Local/on-device AI: MediaPipe `tasks-genai` through [LlmRunner.java](./src/main/java/com/renault/edge/reno/LlmRunner.java).
- Online AI: HTTP streaming through [OnlineLlm.java](./src/main/java/com/renault/edge/reno/OnlineLlm.java).
- Semantic routing and manual retrieval: MiniLM ONNX embeddings through [RetrieverVector.java](./src/main/java/com/renault/edge/reno/RetrieverVector.java), [UnifiedIntentClassifier.java](./src/main/java/com/renault/edge/reno/UnifiedIntentClassifier.java), and [intent_chunks.json](./src/main/assets/intent_chunks.json).
- Voice and audio: Android `SpeechRecognizer`, Android `TextToSpeech`, plus a Sarvam cloud STT/TTS service class that currently exists but is not the primary mic-button path.
- Vehicle controls: `CarPropertyManager` inside [MainActivity.java](./src/main/java/com/renault/edge/reno/MainActivity.java).
- Spotify/music: [spotify-module](../spotify-module) plus app-side orchestration in `MainActivity.trySpotifyPlayOrLaunch`.
- Vendor diagnostics: [plugin-property](../plugins/property) and [plugin-vucs](../plugins/vucs).

The high-level runtime path is:

```text
User taps mic
  -> Android SpeechRecognizer produces transcript
  -> MainActivity.askUserQuestion(transcript)
  -> RetrieverVector.embed(transcript)
  -> UnifiedIntentClassifier.classify(transcript, embedding)
  -> route to app action, VHAL action, service/RSA, manual RAG, or general chat
  -> stream text to chat bubble
  -> stream speakable chunks to Android TextToSpeech
```

Important current-state note: [VoiceRecorder.java](./src/main/java/com/renault/edge/reno/VoiceRecorder.java) and [SarvamSpeechService.java](./src/main/java/com/renault/edge/reno/SarvamSpeechService.java) still implement a `VoiceRecorder -> Sarvam STT -> transcript` flow, but the current mic button calls `startOfflineVoiceCapture()` even when online. Other confirmation/onboarding flows call `startVoiceCaptureForCurrentMode()`, which also delegates to `startOfflineVoiceCapture()`. In other words, the normal mic path now uses Android `SpeechRecognizer`; Sarvam STT/TTS is mostly dormant unless developers re-enable it.

Another current-state note: [activity_main.xml](./src/main/res/layout/activity_main.xml) contains a toolbar/include/upload-FAB shell, but `MainActivity.onCreate()` sets [content_main.xml](./src/main/res/layout/content_main.xml) directly. Treat `activity_main.xml` as legacy or unfinished unless you intentionally wire it back in.

## Repository Map

The Gradle project is defined by [settings.gradle.kts](../settings.gradle.kts):

```text
Reno_dev/
|-- app/                         Main Android application
|-- spotify-module/              Standalone Spotify integration library
|-- plugins/base/                Base classes for vendor diagnostic fragments
|-- plugins/property/            VHAL property browser/read/write/subscribe UI
|-- plugins/vucs/                JNI VUC server test UI
|-- sepolicy/                    Vendor SEPolicy snippets
|-- gradle/libs.versions.toml    Version catalog
|-- build.gradle.kts             Root Gradle config
|-- gradle.properties            Build-time properties and current secrets
`-- default.keystore             Internal debug/release signing keystore
```

Gradle modules:

| Module | Type | Purpose |
| --- | --- | --- |
| `:app` | Android application | Main Sarathee assistant |
| `:spotify-module` | Android library | Spotify App Remote, Spotify Auth, MediaBrowser, fallback intents |
| `:plugin-base` | Android library | Shared base classes for plugin fragments |
| `:plugin-property` | Android library | AIDL/HIDL VHAL property inspection and mutation UI |
| `:plugin-vucs` | Android library | JNI VUC message registration/send/receive tester |

Main app source is under [src/main/java/com/renault/edge/reno](./src/main/java/com/renault/edge/reno). Important app resources are under [src/main/res](./src/main/res). AI assets are under [src/main/assets](./src/main/assets).

Companion docs:

- [README.md](../README.md) is a broader repository overview. It is useful, but some wording still describes older typed-input and Sarvam-first voice assumptions.
- [PIPELINE_OVERVIEW.md](./PIPELINE_OVERVIEW.md) is a shorter text-first pipeline summary. Treat this `PROJECT_OVERVIEW.md` as the more current handoff source because it was verified against the present code.
- [IMPROVEMENTS.md](../IMPROVEMENTS.md) documents the LLM model-loading robustness branch and is useful when debugging MediaPipe model provisioning.

## Build, Install, And Run

Toolchain from [app/build.gradle.kts](./build.gradle.kts), [gradle/libs.versions.toml](../gradle/libs.versions.toml), and [gradle-wrapper.properties](../gradle/wrapper/gradle-wrapper.properties):

| Item | Value |
| --- | --- |
| Android Gradle Plugin | `8.13.1` |
| Gradle wrapper | `8.13` |
| Java source/target | `11` |
| compileSdk | `36` |
| targetSdk | `36` |
| minSdk | `30` |
| ABIs | `arm64-v8a`, `x86_64` |
| Main package | `com.renault.edge.reno` |

Build debug APK:

```bash
./gradlew :app:assembleDebug
```

Run unit tests:

```bash
./gradlew :app:testDebugUnitTest
```

Install on a connected target:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Launch the launcher activity normally:

```bash
adb shell am start -n com.renault.edge.reno/.SplashActivity
```

Launch the main activity directly:

```bash
adb shell am start -n com.renault.edge.reno/.MainActivity
```

Useful logs:

```bash
adb logcat -s Reno RenoVoice RenoRouter UnifiedClassifier RetrieverVector OnlineLlm Performance SpotifyRemote SpotifyMediaBrowser
```

Signing and build-variant notes:

- [app/build.gradle.kts](./build.gradle.kts) signs both debug and release builds with [default.keystore](../default.keystore). This is suitable for repeatable internal bring-up, not public release security.
- Release minification is currently disabled (`isMinifyEnabled = false`). [proguard-rules.pro](./proguard-rules.pro) only contains the default template comments, so there are no custom keep rules today.
- [src/debug/AndroidManifest.xml](./src/debug/AndroidManifest.xml) removes `android:sharedUserId`. Debug APKs can therefore behave differently from privileged/system-image builds that depend on system UID or platform permissions.
- The repo also contains Soong/Make files such as [plugins/property/src/main/Android.bp](../plugins/property/src/main/Android.bp), [plugins/vucs/src/main/Android.bp](../plugins/vucs/src/main/Android.bp), and [plugins/vucs/src/main/jni/Android.bp_](../plugins/vucs/src/main/jni/Android.bp_). Android Studio/Gradle developers normally do not touch them, but platform integrators need them for system image builds.
- [app/libs/android.car.jar](./libs/android.car.jar) and the vendor jars under [plugins/property/libs](../plugins/property/libs) are compile-time/platform integration support. Runtime behavior still depends on the target AAOS image exposing the matching services and permissions.

### Local LLM Model Provisioning

The APK ships embedding/RAG assets, but it does not ship the large MediaPipe generation `.task` file. The app expects a file named `gemma3-1b-it-int4.task` by default.

Default device path:

```bash
adb shell mkdir -p /data/local/tmp/llm
adb push gemma3-1b-it-int4.task /data/local/tmp/llm/
```

Discovery is implemented in `MainActivity.ensureLlmPath()` and `MainActivity.printAllFiles()`. It checks:

1. Mounted storage volumes via `StorageManager`, looking for top-level `.task` files.
2. `/data/local/tmp/llm/gemma3-1b-it-int4.task`.
3. Recursive `/data/local/tmp` search up to depth 3.

When `LlmRunner` finds a valid source model, it copies it into app-private files storage before initializing MediaPipe. This avoids SELinux/file-context problems when native MediaPipe code tries to read a shell-owned file directly.

## Runtime Startup Flow

Startup begins with [SplashActivity.java](./src/main/java/com/renault/edge/reno/SplashActivity.java):

1. Uses [activity_splash.xml](./src/main/res/layout/activity_splash.xml).
2. Hides system bars for an immersive AAOS splash screen.
3. Runs logo/ripple animations.
4. After `SPLASH_DURATION_MS`, opens `MainActivity`.

Then [MainActivity.onCreate](./src/main/java/com/renault/edge/reno/MainActivity.java) performs the real setup:

1. Sets [content_main.xml](./src/main/res/layout/content_main.xml) as the content view.
2. Loads theme state through [ThemeManager.java](./src/main/java/com/renault/edge/reno/ThemeManager.java).
3. Loads saved personalization from `SharedPreferences`.
4. Starts background `.task` model discovery.
5. Registers a `ConnectivityManager.NetworkCallback`.
6. Initializes [RetrieverVector.java](./src/main/java/com/renault/edge/reno/RetrieverVector.java), loading MiniLM, tokenizer, chunks, and vectors.
7. Creates [UnifiedIntentClassifier.java](./src/main/java/com/renault/edge/reno/UnifiedIntentClassifier.java) and initializes it on the executor.
8. Binds chat, mic, Wi-Fi, Lottie, and personalization UI views.
9. Initializes voice/audio support with `initializeVoiceStack()`.
10. Requests `RECORD_AUDIO`.
11. Creates two online LLM clients:
    - general assistant: `OnlineLlm.forGeneralAssistant()`
    - service/RSA support: `OnlineLlm.forServiceSupport()`
12. Configures Spotify through [SpotifyConfig.java](../spotify-module/src/main/java/com/spotify/integration/SpotifyConfig.java).
13. Connects to Android Car and obtains `CarPropertyManager`.
14. Probes HVAC and speed properties and registers property callbacks where available.

After audio permission is granted, `initializeLlmRunner(llm_path)` creates [LlmRunner.java](./src/main/java/com/renault/edge/reno/LlmRunner.java). If local model initialization fails, UI still stays enabled so online features can work.

## End-To-End User Request Flow

The central request method is `MainActivity.askUserQuestion(String question)`.

```text
Transcript
  -> pending confirmation check
  -> quiz trigger check
  -> service/RSA follow-up check
  -> RetrieverVector.embed
  -> UnifiedIntentClassifier.classify
  -> action switch
  -> route method or executeAction
  -> runStreamingPrompt for generated answers
```

Current route families:

| Classified action | Main method | Result |
| --- | --- | --- |
| `GENERAL` | `routeGeneral` | online LLM if online, local LLM if offline |
| `RAG` | `routeRag` or `routeRagWithDisclaimer` | manual-grounded answer |
| `SERVICE_RSA` | `routeServiceSupport` | service backend when online, local guidance when offline |
| `LAUNCH_MAP` | `sendMapIntent` | Google Maps search/navigation |
| `LAUNCH_MUSIC` | `trySpotifyPlayOrLaunch` | Spotify or generic music app |
| `LAUNCH_SETTINGS` | `sendSettingsIntent` | Android Settings |
| `HVAC_*` | `executeAction` or `handleTemperatureCommand` | car property writes |
| `FAN_*` | `executeAction` | fan speed property write |
| `SUNROOF_*` | `openSunroof` / `closeSunroof` | currently scaffolded, not complete |

Streaming answer flow is centralized in `runStreamingPrompt(String finalPrompt, LlmEngine engine)`:

1. Starts an AI bubble with thinking placeholder text.
2. Calls `engine.generateResponseAsync`.
3. Appends streamed chunks to the bubble.
4. Feeds chunks into [AssistantTtsChunker.java](./src/main/java/com/renault/edge/reno/AssistantTtsChunker.java).
5. Speaks chunked output through [OfflineAssistantTtsPlayer.java](./src/main/java/com/renault/edge/reno/OfflineAssistantTtsPlayer.java).
6. On completion, renders final markdown using Markwon.
7. If startup throws synchronously, it tries to swap engines: online failure -> local, local failure -> online if internet exists.

## MainActivity Guide

[MainActivity.java](./src/main/java/com/renault/edge/reno/MainActivity.java) is the project hub. Future maintainers should understand its responsibilities before editing:

| Area | Important methods / fields |
| --- | --- |
| Lifecycle | `onCreate`, `onResume`, `onPause`, `onDestroy`, `onNewIntent`, `onActivityResult` |
| Model discovery | `printAllFiles`, `ensureLlmPath`, `searchForTaskFiles`, `initializeLlmRunner` |
| Voice input | `onVoiceButtonPressed`, `startOfflineVoiceCapture`, `buildVoiceRecognizerIntent`, `prepareOfflineSpeechModelIfNeeded` |
| Legacy Sarvam STT | `startVoiceCapture`, `handleRecordedVoiceInput` |
| TTS and audio | `speakActionMessage`, `speakAssistantResponseWithOfflineTts`, `speakAssistantChunkWithOfflineTts`, Sarvam TTS methods |
| Chat UI | `addUserMessage`, `startAiStreamingBubble`, `updateAiStreamingBubble`, `addAiMessage` |
| Personalization | `showPersonalizationDialog`, `showFirstLaunchOnboardingDialog`, `persistAssistantPersonalization`, `personalizeAssistantPrompt` |
| Routing | `askUserQuestion`, `maybeRouteVehicleRagFallback`, `maybeRouteGeneralWithManualContext`, `routeGeneral`, `routeRag` |
| Confirmations | `startConfirmationVoiceCapture`, `handleConfirmationResponse`, `executeAction` |
| Apps | `sendMapIntent`, `sendSettingsIntent`, `sendMusicIntent`, `trySpotifyPlayOrLaunch` |
| VHAL | `turnOnAC`, `turnOffAC`, `setHvacTemperature`, `openSunroof`, `closeSunroof` |
| Cancellation | `stopSpeakingAndGeneration`, `stopOfflineGenerationAndAudio`, `pauseSpotifyPlayback` |
| Network UI | `isInternetAvailable`, `updateWifiIcon`, `showOfflineModePopup`, `dismissOfflineModeDialog` |

Because `MainActivity` owns many unrelated responsibilities, the biggest long-term refactor opportunity is to split it into small managers:

- `VoiceInputController`
- `SpeechOutputController`
- `AssistantRouter`
- `VehicleActionController`
- `SpotifyActionController`
- `PersonalizationController`
- `ModelManager`

That refactor should be behavior-preserving and backed by tests.

## AI Architecture

### LlmEngine Contract

[LlmEngine.java](./src/main/java/com/renault/edge/reno/LlmEngine.java) is the shared interface used by both local and online generation:

```java
public interface LlmEngine {
    void generateResponseAsync(String prompt, ProgressListener<String> listener);
    void cancelGeneration();
    void cleanup();
}
```

This contract lets `MainActivity.runStreamingPrompt()` treat [LlmRunner.java](./src/main/java/com/renault/edge/reno/LlmRunner.java) and [OnlineLlm.java](./src/main/java/com/renault/edge/reno/OnlineLlm.java) the same way.

### Local LLM: MediaPipe `.task`

[LlmRunner.java](./src/main/java/com/renault/edge/reno/LlmRunner.java) wraps MediaPipe `LlmInference`:

- Expected model filename in app storage: `gemma3-1b-it-int4.task`.
- Source model path is discovered by `MainActivity`.
- Preferred backend: `Backend.CPU`.
- Session options:
  - `topK = 50`
  - `temperature = 0.1f`
- New `LlmInferenceSession` is created for each query.
- Initialization retries up to 5 times.
- It detects model copy-in-progress by sampling file size twice.
- It rejects files smaller than 100 KB.
- It caches the copied private model using `SharedPreferences` metadata.

When changing the local model:

1. Ensure the model is MediaPipe `tasks-genai` compatible.
2. Update `MODEL_FILENAME` in `LlmRunner` if the canonical filename changes.
3. Update `MainActivity.llm_path` and `ensureLlmPath()` if the source path changes.
4. Re-test first-run copy, second-run cache reuse, and cancellation.

### Online LLM

[OnlineLlm.java](./src/main/java/com/renault/edge/reno/OnlineLlm.java) provides two backend modes:

| Backend | Factory | Request style | Streaming parser |
| --- | --- | --- | --- |
| General assistant | `forGeneralAssistant()` | `prompt`, `user`, `sessionid`, `max_tokens`, `temperature`, `top_p`, `stream` | plain text chunks |
| Service support | `forServiceSupport()` | legacy `message`, `user_id`, `vin`, `model_code`, `session_id` | Server-Sent Events with JSON `chunk` |

It uses OkHttp with:

- 30 second connect timeout.
- 30 second write timeout.
- 90 second read timeout.
- `Call.cancel()` for cancellation.

The online client currently contains hardcoded endpoints and API keys. Future production work should move those into secure build configuration or runtime configuration.

### Embedding Layer

[RetrieverVector.java](./src/main/java/com/renault/edge/reno/RetrieverVector.java) loads:

- [minilm.onnx](./src/main/assets/minilm.onnx)
- [tokenizer/vocab.txt](./src/main/assets/tokenizer/vocab.txt)
- [vecdb/chunks.json](./src/main/assets/vecdb/chunks.json)
- [vecdb/vectors.npy](./src/main/assets/vecdb/vectors.npy)

Embedding flow:

```text
text
  -> WordPieceTokenizer.tokenize
  -> ONNX tensors: input_ids, attention_mask, token_type_ids
  -> ONNX MiniLM session
  -> mean-pool token embeddings
  -> L2 normalize
```

[WordPieceTokenizer.java](./src/main/java/com/renault/edge/reno/WordPieceTokenizer.java) does accent stripping, lowercasing, punctuation pre-tokenization, and greedy longest-match WordPiece splitting.

[NumpyParser.java](./src/main/java/com/renault/edge/reno/NumpyParser.java) is a small `.npy` parser that supports little-endian float32 2D arrays.

### Unified Intent Classifier

[UnifiedIntentClassifier.java](./src/main/java/com/renault/edge/reno/UnifiedIntentClassifier.java) is data-driven by [intent_chunks.json](./src/main/assets/intent_chunks.json). It classifies in two stages:

```text
query embedding
  -> score broad domains
  -> if domain is GENERAL, VEHICLE_RAG, or SERVICE_RSA, return default action
  -> otherwise score leaf intents inside the winning domain
  -> return domain, intent, action, confidence, confirmation, ambiguity flags
```

Broad domains:

| Domain | Default action | Purpose |
| --- | --- | --- |
| `VEHICLE_RAG` | `RAG` | manual, warning lights, vehicle handbook Q&A |
| `SERVICE_RSA` | `SERVICE_RSA` | roadside assistance, service booking/history |
| `GENERAL` | `GENERAL` | general chat and knowledge |
| `APP` | none | maps, music, settings |
| `CLIMATE` | none | AC and temperature |
| `FAN` | none | blower speed |
| `SUNROOF` | none | roof open/close intent layer |

Scoring uses:

- max similarity to positive examples
- average top-3 positive similarity
- centroid similarity
- negative-example penalty
- lexical boost tokens
- lexical penalty tokens

Domain score:

```text
0.42 * max_similarity
+ 0.26 * avg_top3_similarity
+ 0.32 * centroid_similarity
- 0.10 * negative_penalty
+ lexical_signal
```

Intent score:

```text
0.52 * max_similarity
+ 0.28 * avg_top3_similarity
+ 0.20 * centroid_similarity
- 0.10 * negative_penalty
+ lexical_signal
```

To add or tune routing, start with [intent_chunks.json](./src/main/assets/intent_chunks.json), not Java. Java changes are needed only when a new `action` string requires a new runtime behavior.

Example intent entry:

```json
{
  "domain": "CLIMATE",
  "intent": "TEMP_SET",
  "action": "HVAC_TEMP_SET",
  "threshold": 0.52,
  "requiresConfirmation": false,
  "confirmation": "",
  "boostTokens": ["set", "degrees", "degree", "temperature"],
  "penaltyTokens": ["increase", "decrease"],
  "examples": ["set temperature to 22 degrees"],
  "negativeExamples": ["raise the temperature"]
}
```

### Manual RAG

Manual retrieval lives in [RetrieverVector.java](./src/main/java/com/renault/edge/reno/RetrieverVector.java).

Current constants:

```text
DENSE_CANDIDATES = 12
RETURN_TOPK = 4
DENSE_WEIGHT = 0.35
LEX_WEIGHT = 0.45
```

Retrieval flow:

1. Reuse the query embedding from classification when available.
2. Compute cosine against all manual chunk vectors.
3. Keep top 12 dense candidates.
4. Compute lexical score over the dense candidates.
5. Penalize contradiction pairs such as `front/rear`, `left/right`, `open/close`, and `increase/decrease`.
6. Sort by combined score.
7. Return top chunks.

Prompt routes:

- `routeRag`: strict manual answer.
- `routeRagWithDisclaimer`: manual context may be relevant, but classification was ambiguous.
- `routeGeneralWithOptionalManualContext`: general answer with manual excerpts only if useful.

Important current behavior: when online, `routeRag()` currently uses the online LLM with a concise manual-style prompt but does not inject retrieved chunk text. Offline RAG injects chunks into the local prompt through `buildManualContext()`. If exact manual grounding is required online, update `routeRag()` to include `buildManualContext(chunks)` for online prompts too.

### Service/RSA Flow

`SERVICE_RSA` routes to `routeServiceSupport()`:

- Online: sends the raw question to `serviceOnlineLlm`, marks `activeFollowUpRoute = SERVICE_RSA`, and lets short yes/no follow-ups stay on the service backend.
- Offline: clears the follow-up route and uses local LLM with a prompt explaining that live service/RSA data is unavailable.

Short service follow-ups are detected by `maybeRouteServiceFollowUp()` and `isShortServiceFollowUp()`.

## Voice, Speech, And Audio

### Current Mic Path

The normal mic button path starts in `onVoiceButtonPressed()`:

```text
voice button
  -> stop current speech/generation if needed
  -> startOfflineVoiceCapture()
  -> Android SpeechRecognizer
  -> onResults transcript
  -> addUserMessage(transcript)
  -> askUserQuestion(transcript)
```

Despite the method name `startOfflineVoiceCapture`, this path is used online and offline in the current code. It prefers on-device recognition when available:

- Android S and above: `SpeechRecognizer.createOnDeviceSpeechRecognizer` if available.
- Otherwise: `SpeechRecognizer.createSpeechRecognizer`.
- Intent language: `en-US`.
- Partial results: enabled.
- Offline preference: true when no internet is available.

Offline support readiness is checked with [OfflineSpeechSupport.java](./src/main/java/com/renault/edge/reno/OfflineSpeechSupport.java), which classifies English speech resources as `READY`, `TRY_START`, `DOWNLOADABLE`, `PENDING`, or `UNAVAILABLE`.

### Legacy Sarvam STT Path

[VoiceRecorder.java](./src/main/java/com/renault/edge/reno/VoiceRecorder.java) records 48 kHz mono PCM through `AudioRecord`, writes a WAV file, and auto-stops after silence using [VoiceAutoStopDetector.java](./src/main/java/com/renault/edge/reno/VoiceAutoStopDetector.java).

[SarvamSpeechService.java](./src/main/java/com/renault/edge/reno/SarvamSpeechService.java) can:

- upload recorded WAV audio to Sarvam speech-to-text-translate
- translate English assistant output to a target language
- synthesize speech and save it to a cache audio file

But the normal button no longer calls `startVoiceCapture()`. To re-enable Sarvam STT as the online path:

1. Change `onVoiceButtonPressed()` so the online branch calls `startVoiceCapture()`.
2. Keep offline branch on `startOfflineVoiceCapture()`.
3. Re-test `handleRecordedVoiceInput()` and Sarvam API key configuration.
4. Confirm multilingual reply behavior, because `replyLanguageCode` is only set from Sarvam STT results in the legacy path.

### Current Speech Output

Current generated answer speech is Android offline TTS through [OfflineAssistantTtsPlayer.java](./src/main/java/com/renault/edge/reno/OfflineAssistantTtsPlayer.java).

In `runStreamingPrompt()`:

```java
final boolean shouldStreamSarvamTts = false;
final boolean shouldStreamOfflineTts = true;
```

So generated answers stream to Android `TextToSpeech` chunk by chunk. Sarvam TTS methods still exist (`speakAssistantResponseWithSarvam`, `speakAssistantChunkWithSarvam`) but are currently disabled in the main streaming path.

The TTS chunking algorithm is in [AssistantTtsChunker.java](./src/main/java/com/renault/edge/reno/AssistantTtsChunker.java):

- emits complete sentences as soon as punctuation arrives
- avoids splitting decimals such as `22.5`
- avoids splitting common abbreviations such as `Dr.`
- supports Indic danda punctuation
- in offline mode, can split on commas for faster perceived speech

### Interruption And Cancellation

`stopSpeakingAndGeneration()` is called when the user interrupts. It:

- cancels active speech recognizer/recorder state
- stops `AudioReplyPlayer`
- stops Android TTS
- cancels Sarvam calls when relevant
- deletes temporary audio files
- pauses Spotify/media playback
- cancels the active `LlmEngine`

This is important in a car: when the mic starts, music and assistant speech should stop so the recognizer does not capture its own output or music playback.

## Routing, Intents, And Actions

The source of truth for recognized semantic actions is [intent_chunks.json](./src/main/assets/intent_chunks.json). Runtime handling is in `MainActivity.askUserQuestion()`.

### App Launch Actions

| Action | Method | Behavior |
| --- | --- | --- |
| `LAUNCH_MAP` | `sendMapIntent` | Extract destination and open Google Maps |
| `LAUNCH_MUSIC` | `trySpotifyPlayOrLaunch` | Use Spotify fallback stack, then generic music |
| `LAUNCH_SETTINGS` | `sendSettingsIntent` | Open Android system settings |

### Confirmation-Gated Actions

Most vehicle-impacting commands require confirmation from the classifier JSON:

- `HVAC_AC_ON`
- `HVAC_AC_OFF`
- `HVAC_TEMP_UP`
- `HVAC_TEMP_DOWN`
- `SUNROOF_OPEN`
- `SUNROOF_CLOSE`
- `FAN_INCREASE`
- `FAN_DECREASE`

Flow:

```text
classified action with requiresConfirmation=true
  -> store pendingAction
  -> show and speak confirmation
  -> start confirmation mic capture
  -> handleConfirmationResponse
  -> executeAction only on clear yes
```

The yes/no parser supports English and some Hindi affirmative/negative terms. Ambiguous replies are safety-first: do not execute the vehicle action.

### Temperature Short-Circuit

Before the switch statement, exact numeric temperature requests are detected:

```text
HVAC_TEMP_UP / HVAC_TEMP_DOWN / HVAC_TEMP_SET
  + query contains number 10..35
  -> handleTemperatureCommand
```

`handleTemperatureCommand()` clamps actual set values to `16.0..26.0` C.

## Vehicle And VHAL Integration

### Manifest And Privilege Assumptions

[AndroidManifest.xml](./src/main/AndroidManifest.xml) declares:

- `coreApp="true"`
- `android:sharedUserId="android.uid.system"`
- Android Car permissions for speed, HVAC, climate, info, windows, powertrain, exterior environment
- `RECORD_AUDIO`, `INTERNET`, `ACCESS_NETWORK_STATE`
- external storage permissions for model discovery or older file workflows
- queries for Spotify, Google Maps, Ignite IVI, media apps, and speech recognition

[src/debug/AndroidManifest.xml](./src/debug/AndroidManifest.xml) removes `android:sharedUserId` in debug builds. This helps debug installs on devices where shared UID/system signing would block normal installation.

The app also calls `useLibrary("android.car")` in [app/build.gradle.kts](./build.gradle.kts) and includes [app/libs/android.car.jar](./libs/android.car.jar).

### Main App VHAL Controls

`MainActivity` uses Android Car API directly:

```java
car = Car.createCar(this);
carPropertyManager = (CarPropertyManager) car.getCarManager(Car.PROPERTY_SERVICE);
```

Important property IDs:

| Feature | Property |
| --- | --- |
| AC on/off | `VehiclePropertyIds.HVAC_AC_ON` |
| Temperature | `VehiclePropertyIds.HVAC_TEMPERATURE_SET` |
| Fan speed | `VehiclePropertyIds.HVAC_FAN_SPEED` |
| Vehicle speed callback | `VehiclePropertyIds.PERF_VEHICLE_SPEED` |
| Sunroof scaffold | `VehiclePropertyIds.WINDOW_MOVE`, `VehiclePropertyIds.WINDOW_POS` |

Hardcoded HVAC areas:

```java
private static final int HVAC_AREA_DRIVER = 68;
private static final int HVAC_AREA_PASSENGER = 49;
```

If a target vehicle uses different area IDs, update these constants or, better, derive them from `CarPropertyConfig.getAreaIds()`.

### HVAC Behavior

AC:

- `turnOnAC()` finds the first `HVAC_AC_ON` area and writes `true`.
- `turnOffAC()` writes `false`.
- `isACOn()` reads the first available area.

Temperature:

- exact number: set driver or passenger to requested value clamped to `16..26`.
- relative warmer/cooler: read current temp and add/subtract `2`.
- if current value looks invalid (`< 0`) or at LO/HI boundary, use a safe default.

Fan:

- reads first `HVAC_FAN_SPEED` area.
- increase clamps to max 7.
- decrease clamps to min 1.

### Sunroof Current State

Sunroof routing and methods exist, but actual control is not complete:

- `openSunroof()` checks `WINDOW_MOVE`.
- `closeSunroof()` checks `WINDOW_MOVE`.
- `stopSunroof()` and `getSunroofPosition()` are scaffolded.
- Roof area constant and comparison are commented out.
- Actual `setIntProperty()` writes are commented out.

As written, `openSunroof()` will never find a supported roof area because the area comparison body is commented. Future developers must identify the correct roof/window area constant for the target vehicle and uncomment/replace the VHAL writes.

### Vendor Plugin Modules

#### plugin-property

[plugin-property](../plugins/property) is a VHAL property lab, not part of the visible Sarathee chat UI today.

Main UI: [PropertyTestFragment.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/PropertyTestFragment.java)

Capabilities:

- list all VHAL property configs
- search by property name or property ID
- inspect access/type/group/status/area
- read a selected property
- write typed values
- subscribe and unsubscribe to property events
- show event logs in the fragment

HAL abstraction:

- [HalClient.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalClient.java)
- [HalUtils.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalUtils.java)
- [AidlClient.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/AidlClient.java)
- [HidlClient.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HidlClient.java)
- [HalClientCallback.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalClientCallback.java)
- [HalAreaConfig.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalAreaConfig.java), [HalPropConfig.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalPropConfig.java), [HalPropValue.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalPropValue.java), [HalPropError.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalPropError.java), [HalSubscribeOptions.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalSubscribeOptions.java), and [HalSubscriptionClient.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalSubscriptionClient.java)

`HalUtils.getClient()` tries AIDL first, then HIDL. This makes the plugin useful across newer and older AAOS stacks.

Support classes:

- [AllianceFragmentBase.java](../plugins/base/src/main/java/com/alliance/car/kitchensink/base/AllianceFragmentBase.java) is the base contract all plugin fragments inherit from.
- [AllianceKitchenSinkHelper.java](../plugins/base/src/main/java/com/alliance/car/kitchensink/base/AllianceKitchenSinkHelper.java) is the currently empty helper interface kept for compatibility with the kitchen-sink plugin architecture.
- [PropertyInfo.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/PropertyInfo.java) wraps a HAL config for display/search and resolves human-readable property names.
- [PropertyUtil.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/PropertyUtil.java) uses reflection over platform/vendor constants to convert IDs, statuses, groups, types, access modes, and areas into names.
- [TestProperty.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/TestProperty.java) names sample vendor extension properties used when platform/vendor reflection cannot identify a property.

#### plugin-vucs

[plugin-vucs](../plugins/vucs) is a JNI VUC server tester.

Main Java UI: [VucsTestFragment.java](../plugins/vucs/src/main/java/com/alliance/car/kitchensink/vhal/vucs/VucsTestFragment.java)

JNI bridge: [VucsTestJni.java](../plugins/vucs/src/main/java/com/alliance/car/kitchensink/vhal/vucs/VucsTestJni.java)

Native source: [VucsTestJni.cpp](../plugins/vucs/src/main/jni/VucsTestJni.cpp)

Capabilities:

- register callback ID
- unregister callback ID
- send message ID plus hex payload
- receive native callback messages into the Java UI

### SEPolicy

[sepolicy/ai_vhal_test_app.te](../sepolicy/ai_vhal_test_app.te) and [sepolicy/seapp_contexts](../sepolicy/seapp_contexts) are vendor snippets for VHAL/VUC access.

Important mismatch: `seapp_contexts` currently names `com.alliance.vhal.ai.test`, not `com.renault.edge.reno`. If this app is integrated into a system image under the current package name, policy must be reviewed and aligned.

## Spotify And Music Integration

The Spotify code is isolated in [spotify-module](../spotify-module). App integration starts in `MainActivity.onCreate()`:

```java
SpotifyConfig spotifyConfig = new SpotifyConfig.Builder()
    .setClientId(BuildConfig.SPOTIFY_CLIENT_ID)
    .setRedirectUri(BuildConfig.SPOTIFY_REDIRECT_URI)
    .setAccessToken(BuildConfig.SPOTIFY_ACCESS_TOKEN)
    .build();
spotifyController = new SpotifyRemoteController(this, spotifyConfig);
spotifyMediaBrowserPlayer = new SpotifyMediaBrowserPlayer(this);
```

Lifecycle:

- `onResume()`: `spotifyController.connect()`
- `onPause()`: `spotifyController.disconnect()`
- `onNewIntent()`: handle auth redirect
- `onActivityResult()`: handle Spotify auth result

Playback method: `trySpotifyPlayOrLaunch(String query)`.

Fallback ladder:

1. Check Spotify is installed.
2. Try Spotify App Remote SDK through [SpotifyRemoteController.java](../spotify-module/src/main/java/com/spotify/integration/SpotifyRemoteController.java).
3. If connected and token exists, use Spotify Web API search for tracks/artists/albums/playlists.
4. Try Automotive MediaBrowser through [SpotifyMediaBrowserPlayer.java](../spotify-module/src/main/java/com/spotify/integration/SpotifyMediaBrowserPlayer.java).
5. Try intent deep links/search intents through [SpotifyIntentBuilder.java](../spotify-module/src/main/java/com/spotify/integration/SpotifyIntentBuilder.java).
6. Launch Spotify directly.
7. Fall back to generic `CATEGORY_APP_MUSIC`.

Query parsing helpers in `SpotifyIntentBuilder` extract:

- song
- artist
- album
- playlist
- genre/mood

When changing Spotify behavior, keep App Remote, Automotive MediaBrowser, and intent fallback paths working independently. AAOS builds often support one path but not the others.

## Navigation And Maps

Maps routing starts when the classifier returns `LAUNCH_MAP`.

`sendMapIntent(String userQuery)` first prompts the local LLM:

```text
Extract the destination place from the command.
If there is NO place mentioned, return EXACTLY: NO_LOCATION
Return ONLY the place name or NO_LOCATION.
```

The raw model output is cleaned by [MapDestinationExtractor.java](./src/main/java/com/renault/edge/reno/MapDestinationExtractor.java), which:

- strips model special tokens
- accepts `NO_LOCATION` as null
- removes labels like `Destination:`
- handles echoed commands
- rejects junk

If model extraction fails, regex heuristics detect:

- `navigate to ...`
- `route me to ...`
- `guide me to ...`
- `take me to ...`
- `show route to ...`
- `directions to/for ...`
- `how to reach ...`

Final intent:

- navigation-like query: `google.navigation:q=<destination>`
- general location lookup: `https://www.google.com/maps/search/?api=1&query=<destination>`

Target package is `com.google.android.apps.maps`.

## Quiz Launch Flow

[QuizTriggerDetector.java](./src/main/java/com/renault/edge/reno/QuizTriggerDetector.java) triggers when the user says words matching:

```text
bored | quiz | ignite
```

Flow:

```text
shouldOfferQuiz
  -> promptForQuiz
  -> speak "Would you like to play a quiz?"
  -> start confirmation voice capture
  -> yes opens package com.renault.ignite.ivi
  -> no cancels
```

Quiz launch method: `sendIgniteQuizIntent()`.

If the package is missing, the app shows a "No quiz app found" chat message.

## UI, Theme, Splash, And Personalization

### Main Screen

Current active layout: [content_main.xml](./src/main/res/layout/content_main.xml).

Visible parts:

- Top bar with Sarathee logo/title/subtitle.
- Center Lottie state indicator:
  - idle: [lottie_idle.json](./src/main/assets/lottie_idle.json)
  - speaking: [lottie_speaking.json](./src/main/assets/lottie_speaking.json)
  - thinking: [lottie_thinking.json](./src/main/assets/lottie_thinking.json)
- Wi-Fi status icon.
- Personalization/settings icon.
- Scrollable chat container.
- Large mic button with pulse views.

Chat bubbles:

- AI bubble: [bubble_ai.xml](./src/main/res/layout/bubble_ai.xml), background [ai_bubble.xml](./src/main/res/drawable/ai_bubble.xml)
- user bubble: [bubble_user.xml](./src/main/res/layout/bubble_user.xml), background [user_bubble.xml](./src/main/res/drawable/user_bubble.xml)

There is no active typed input in the current active layout. If a developer wants typed chat, add an input bar to `content_main.xml` and call:

```java
addUserMessage(text);
executor.execute(() -> askUserQuestion(text));
```

### Theme System

[ThemeManager.java](./src/main/java/com/renault/edge/reno/ThemeManager.java) is a singleton observer:

- stores current primary color
- persists it in `theme_prefs`
- notifies `ThemeChangeListener`s

[BaseActivity.java](./src/main/java/com/renault/edge/reno/BaseActivity.java) registers activities as theme listeners and applies theme changes to the view tree.

[ThemeUtils.java](./src/main/java/com/renault/edge/reno/ThemeUtils.java) recursively applies color based on view type and `android:tag` values:

| Tag | Behavior |
| --- | --- |
| `themed` | primary color for text/image tint |
| `themed_surface` | dark surface background blended with primary |
| `themed_bar` | top/header surface color |
| `themed_contrast` | white/black contrast for text/image |
| `themed_outline` | update only drawable stroke color |

### Personalization

Dialog layout: [dialog_personalization.xml](./src/main/res/layout/dialog_personalization.xml)

Stored in `assistant_personalization` preferences:

- `user_name`
- `assistant_personality`
- `assistant_theme_id`
- `onboarding_completed`

Personalities:

| User label | Internal ID | Prompt behavior |
| --- | --- | --- |
| Warm | `friendly` | natural, supportive, easy to understand |
| Focused | `professional` | polished, direct, concise |
| Playful | `quirky` | lightly witty but still useful |

Themes:

| Theme label | Internal ID | Color source |
| --- | --- | --- |
| Ocean Blue | `ocean_blue` | `ThemeManager.PALETTE_OCEAN` |
| Midnight | `midnight` | `ThemeManager.PALETTE_NIGHT` |
| Glacier | `glacier` | `ThemeManager.PALETTE_CYAN` |

The personalization instructions are prepended to every LLM prompt by `personalizeAssistantPrompt(String prompt)`.

### First-Launch Onboarding

If no personalization exists, `maybeStartFirstLaunchOnboarding()` shows a 3-step setup:

1. Name
2. Conversation style
3. Theme

The same dialog XML is reused, but `showOnboardingStep()` changes titles/subtitles, section visibility, buttons, and voice prompts. Voice capture is attempted; if it fails, manual input/tap fallback is shown.

## Assets And Data Files

Main AI/data assets:

| Asset | Purpose | Approx size |
| --- | --- | --- |
| [minilm.onnx](./src/main/assets/minilm.onnx) | local embedding model | about 86 MB |
| [tokenizer/vocab.txt](./src/main/assets/tokenizer/vocab.txt) | WordPiece vocab | about 228 KB |
| [vecdb/chunks.json](./src/main/assets/vecdb/chunks.json) | manual text chunks | about 692 KB |
| [vecdb/vectors.npy](./src/main/assets/vecdb/vectors.npy) | manual embeddings | about 4.3 MB |
| [intent_chunks.json](./src/main/assets/intent_chunks.json) | domain/intent examples | about 20 KB |

Main visual/audio-adjacent assets:

- Lottie status animations in [src/main/assets](./src/main/assets).
- Main logo and UI images in [src/main/res/drawable](./src/main/res/drawable).
- Launcher icons in [src/main/res/mipmap-*](./src/main/res).
- Splash and transition animations in [src/main/res/anim](./src/main/res/anim).
- The legacy overflow menu in [menu_main.xml](./src/main/res/menu/menu_main.xml). It defines a settings item but is not part of the current `content_main.xml`-driven screen.

Local generation model:

- Not committed in `app/src/main/assets`.
- Expected on target as `gemma3-1b-it-int4.task`.
- Copied into app-private storage by `LlmRunner`.

Resource/config files:

- [colors.xml](./src/main/res/values/colors.xml) contains a small legacy palette used by older layouts/themes. Most runtime theme color changes are still applied programmatically by `ThemeUtils`.
- [ic_launcher_sarathee_background.xml](./src/main/res/values/ic_launcher_sarathee_background.xml), [ic_sarathee_launcher_background.xml](./src/main/res/values/ic_sarathee_launcher_background.xml), and [ic_upload_background.xml](./src/main/res/values/ic_upload_background.xml) define adaptive-icon background colors for launcher/upload icon variants.
- [dimens.xml](./src/main/res/values/dimens.xml), [values-land/dimens.xml](./src/main/res/values-land/dimens.xml), [values-w600dp/dimens.xml](./src/main/res/values-w600dp/dimens.xml), and [values-w1240dp/dimens.xml](./src/main/res/values-w1240dp/dimens.xml) are the responsive dimension hooks.
- [strings.xml](./src/main/res/values/strings.xml) contains `app_name`, splash text, and some default fragment/template strings that are not central to the current assistant UI.
- [themes.xml](./src/main/res/values/themes.xml), [values-night/themes.xml](./src/main/res/values-night/themes.xml), and [values-v23/themes.xml](./src/main/res/values-v23/themes.xml) define the Material no-action-bar base theme plus `Theme.Splash` and the translucent activity style.
- [backup_rules.xml](./src/main/res/xml/backup_rules.xml) and [data_extraction_rules.xml](./src/main/res/xml/data_extraction_rules.xml) are sample/default backup configs. If production personalization, tokens, VINs, or user data are stored locally, explicitly include or exclude them here.
- [src/main/settings_icon.png](./src/main/settings_icon.png) is a loose image outside `res/drawable`; it appears to be legacy/orphaned and should be moved or deleted during a resource cleanup if confirmed unused.

## Configuration, Secrets, And Backend Endpoints

Build-time config:

- [gradle.properties](../gradle.properties) currently defines `SARVAM_API_KEY`, `spotifyClientId`, `spotifyRedirectUri`, and optional `spotifyAccessToken`.
- [app/build.gradle.kts](./build.gradle.kts) reads those and emits `BuildConfig` fields.
- Spotify manifest placeholders are derived from `spotifyRedirectUri`.

Hardcoded runtime config:

- [OnlineLlm.java](./src/main/java/com/renault/edge/reno/OnlineLlm.java) contains online backend URLs, API keys, demo user ID, VIN, and model code.
- [SarvamSpeechService.java](./src/main/java/com/renault/edge/reno/SarvamSpeechService.java) contains Sarvam API paths and model names, but reads the API key from `BuildConfig`.

Production recommendations:

1. Do not keep real API keys in committed `gradle.properties` or Java constants.
2. Move secrets to CI-provided Gradle properties, encrypted config, or a backend proxy.
3. Rotate any keys that have already been committed.
4. Externalize VIN/user/model-code if they should vary by vehicle.
5. Keep debug/test defaults separate from release builds.

## Tests And Verification

Unit tests live under [src/test/java/com/renault/edge/reno](./src/test/java/com/renault/edge/reno).

Current useful tests:

| Test file | Coverage |
| --- | --- |
| [AssistantTtsChunkerTest.java](./src/test/java/com/renault/edge/reno/AssistantTtsChunkerTest.java) | sentence chunking, decimals, abbreviations, comma splitting |
| [MapDestinationExtractorTest.java](./src/test/java/com/renault/edge/reno/MapDestinationExtractorTest.java) | model-output cleanup and regex fallback |
| [OfflineSpeechSupportTest.java](./src/test/java/com/renault/edge/reno/OfflineSpeechSupportTest.java) | English speech resource availability logic |
| [OnlineLlmTest.java](./src/test/java/com/renault/edge/reno/OnlineLlmTest.java) | request payloads, headers, plain text streaming, SSE parsing |
| [SarvamSpeechServiceTest.java](./src/test/java/com/renault/edge/reno/SarvamSpeechServiceTest.java) | Sarvam JSON parsing and audio payload decoding |
| [VoiceAutoStopDetectorTest.java](./src/test/java/com/renault/edge/reno/VoiceAutoStopDetectorTest.java) | voice silence auto-stop decisions |
| [ExampleUnitTest.java](./src/test/java/com/renault/edge/reno/ExampleUnitTest.java) | default generated sanity test only |
| [ExampleInstrumentedTest.java](./src/androidTest/java/com/renault/edge/reno/ExampleInstrumentedTest.java) | package-name instrumentation smoke test |

Run:

```bash
./gradlew :app:testDebugUnitTest
```

Build:

```bash
./gradlew :app:assembleDebug
```

Manual smoke test checklist:

1. Launch app and verify splash transitions to main screen.
2. Verify Wi-Fi icon changes with network state.
3. Tap mic, speak English, confirm transcript appears.
4. Ask a general question online.
5. Turn network off and ask a simple question offline.
6. Ask a manual-style query such as "what does engine warning light mean".
7. Try "navigate to airport".
8. Try "play jazz music".
9. Try "set temperature to 22".
10. Verify confirmation-gated actions ask before executing.
11. Watch logcat for `RenoRouter`, `UnifiedClassifier`, `RetrieverVector`, and `Performance`.

## How To Modify Common Features

### Add A New Voice Intent

1. Add domain examples or a new domain in [intent_chunks.json](./src/main/assets/intent_chunks.json).
2. Add a leaf intent if the domain needs specific actions.
3. Pick a unique `action` string.
4. Set `requiresConfirmation` and `confirmation` if it affects vehicle state.
5. Add the action to `MainActivity.askUserQuestion()` switch.
6. Implement the action in `executeAction()` or a helper.
7. Add regression tests if the behavior is pure Java.
8. Smoke test on device and inspect `UnifiedClassifier` logs.

### Tune Existing Intent Accuracy

Use these levers in [intent_chunks.json](./src/main/assets/intent_chunks.json):

- Add positive examples for phrases that should route to the intent.
- Add negative examples for phrases that look similar but should not route there.
- Add `boostTokens` for decisive words.
- Add `penaltyTokens` for confusing words.
- Raise threshold to reduce false positives.
- Lower threshold to reduce misses.

Keep changes small and test representative phrases. Semantic routing can shift in surprising ways when examples overlap.

### Add A New Vehicle Property Action

1. Confirm the target property ID and area IDs on the vehicle using `plugin-property` or log probes.
2. Add classifier examples and action string.
3. Require confirmation unless it is read-only or harmless.
4. Implement a helper that:
   - checks `carPropertyManager != null`
   - checks `getCarPropertyConfig(propId) != null`
   - chooses a valid area ID
   - catches `SecurityException`
   - catches generic exceptions
   - reports user-friendly chat/TTS output
5. Add a safety fallback when the property is unavailable.

### Update Manual Knowledge

The repo contains final RAG assets, not the indexing pipeline. To update the manual:

1. Chunk the new manual externally.
2. Embed chunks with the same MiniLM model family.
3. Write replacement [chunks.json](./src/main/assets/vecdb/chunks.json).
4. Write replacement [vectors.npy](./src/main/assets/vecdb/vectors.npy) as float32 2D `[num_chunks, 384]`.
5. Keep chunk count and vector rows aligned.
6. Rebuild APK.
7. Test retrieval logs from `RetrieverVector`.

### Change The Online Backend

Edit [OnlineLlm.java](./src/main/java/com/renault/edge/reno/OnlineLlm.java):

1. Change URL resolution.
2. Change auth headers.
3. Change payload builder.
4. Change stream parser.
5. Preserve `LlmEngine.generateResponseAsync` behavior:
   - emit chunks with `done=false`
   - emit final callback with `done=true`
   - support `cancelGeneration`
6. Update [OnlineLlmTest.java](./src/test/java/com/renault/edge/reno/OnlineLlmTest.java).

### Re-Enable Sarvam TTS

In `runStreamingPrompt()`:

```java
final boolean shouldStreamSarvamTts = true;
final boolean shouldStreamOfflineTts = false;
```

Then test:

- translation latency
- chunk ordering
- cancellation
- temp audio file cleanup
- behavior when network drops mid-response

### Add Typed Chat

The active layout has no input bar. Add input UI to [content_main.xml](./src/main/res/layout/content_main.xml) and wire:

```java
String text = input.getText().toString().trim();
if (!text.isEmpty()) {
    addUserMessage(text);
    executor.execute(() -> askUserQuestion(text));
}
```

Do not wire it only in [activity_main.xml](./src/main/res/layout/activity_main.xml) unless you also change `MainActivity.setContentView()`.

### Change Theme Options

1. Add a palette constant to [ThemeManager.java](./src/main/java/com/renault/edge/reno/ThemeManager.java).
2. Add theme ID/title/color mapping in `MainActivity`.
3. Update [dialog_personalization.xml](./src/main/res/layout/dialog_personalization.xml) if adding a new visual card.
4. Update onboarding theme preview order.

### Change Spotify Behavior

Most app-level behavior is in `trySpotifyPlayOrLaunch()`. Reusable module behavior is in:

- [SpotifyRemoteController.java](../spotify-module/src/main/java/com/spotify/integration/SpotifyRemoteController.java)
- [SpotifyMediaBrowserPlayer.java](../spotify-module/src/main/java/com/spotify/integration/SpotifyMediaBrowserPlayer.java)
- [SpotifyIntentBuilder.java](../spotify-module/src/main/java/com/spotify/integration/SpotifyIntentBuilder.java)

When adding parsing support for a new phrase, start in `SpotifyIntentBuilder`. When changing fallback order, update `MainActivity`.

## Scalability And Production Hardening

Recommended next work:

1. Split `MainActivity` into focused controllers.
2. Move secrets and backend URLs out of source code.
3. Add timeout-based online/local fallback, not only exception fallback.
4. Add classifier regression tests with phrase fixtures.
5. Add retrieval quality tests with known manual questions and expected chunk IDs.
6. Add instrumentation tests for mic, permissions, and first-launch onboarding.
7. Make VHAL area selection dynamic instead of hardcoded.
8. Finish or remove sunroof actions.
9. Decide whether plugin modules are product features or developer-only tools.
10. Align SEPolicy package names with current package.
11. Create an in-repo manual indexing pipeline or document the external one.
12. Make local model filename and endpoint config environment-dependent.
13. Reduce direct work inside `MainActivity` executor by giving each subsystem its own lifecycle.

## Troubleshooting Playbook

### Model Missing

Symptoms:

- chat says model file not found
- logs from `Reno` or `LlmRunner` mention `.task`

Fix:

```bash
adb shell mkdir -p /data/local/tmp/llm
adb push gemma3-1b-it-int4.task /data/local/tmp/llm/
adb shell am force-stop com.renault.edge.reno
adb shell am start -n com.renault.edge.reno/.SplashActivity
```

Check logs:

```bash
adb logcat -s Reno
```

### Classifier Not Ready

Symptoms:

- "Still initializing, please try again in a moment."
- `unifiedClassifier` or retriever is null/not initialized.

Check:

```bash
adb logcat -s UnifiedClassifier RetrieverVector RenoRouter
```

Common causes:

- MiniLM asset failed to load.
- ONNX Runtime failed on target.
- `intent_chunks.json` malformed.

### No Voice Recognition

Symptoms:

- offline speech unavailable message
- no transcript appears

Check:

- `RECORD_AUDIO` permission.
- `SpeechRecognizer.isRecognitionAvailable`.
- Android on-device English resources.
- Network once, so Android can download recognition resources on newer versions.

Relevant files:

- [OfflineSpeechSupport.java](./src/main/java/com/renault/edge/reno/OfflineSpeechSupport.java)
- `MainActivity.prepareOfflineSpeechModelIfNeeded`
- `MainActivity.verifyOfflineSpeechSupportAndStart`

### VHAL Permission Denied

Symptoms:

- `SecurityException` when reading/writing car properties.
- car property config returns null.

Check:

- Running as privileged/system app.
- Manifest permissions.
- `sharedUserId` behavior for your build variant.
- Target image exposes the property.
- SEPolicy/domain alignment.

Use `plugin-property` to inspect supported property IDs and area IDs.

### Spotify Does Not Play

Check:

1. Spotify package installed.
2. Spotify client ID and redirect URI in [gradle.properties](../gradle.properties).
3. Redirect URI matches Spotify dashboard.
4. App signature/fingerprint configured in Spotify dashboard.
5. App Remote connection logs from `SpotifyRemote`.
6. MediaBrowser fallback logs from `SpotifyMediaBrowser`.

### Maps Opens Without Destination

Check:

- local LLM initialized, because destination extraction uses `llmRunner`.
- `MapDestinationExtractor` fallback patterns cover the phrase.
- Google Maps package exists.

If local LLM is unavailable, improve `extractDestinationHeuristically()` to cover more command shapes.

## Known Gaps And Handoff Risks

These are concrete current-code risks:

1. `MainActivity` is too large and owns too many subsystems.
2. Normal mic path uses Android `SpeechRecognizer`; Sarvam STT path exists but is not primary.
3. Generated-answer TTS uses Android offline TTS; Sarvam TTS is disabled by constants.
4. Online manual RAG does not inject retrieved manual chunks in `routeRag()`.
5. `activity_main.xml` and upload FAB are not used by `MainActivity`.
6. No active typed-chat input exists in the current screen.
7. Sunroof actions are scaffolded but non-operational.
8. Cloud endpoints/API keys and demo VIN/user/model-code are hardcoded.
9. Real secrets appear to be present in Gradle/source history and should be rotated.
10. HVAC area IDs are hardcoded.
11. The app assumes privileged AAOS permissions for full vehicle behavior.
12. SEPolicy package name does not match the current app package.
13. Manual indexing pipeline is not included.
14. Plugin fragments are compiled but not reachable from the current chat UI.
15. Debug manifest removes `sharedUserId`, so debug and system builds may behave differently.
16. `RetrieverVector` is created once before classifier setup and then recreated on the executor before classifier initialization; this works, but it is startup-expensive and should be cleaned up during a refactor.
17. Existing docs such as [README.md](../README.md) and [PIPELINE_OVERVIEW.md](./PIPELINE_OVERVIEW.md) are useful but contain older assumptions in places. Keep this handoff file synchronized first when behavior changes.
18. Backup/data-extraction XML files are default templates. Review them before storing sensitive personalization, tokens, user IDs, or vehicle identifiers locally.

## Important File Reference

### Main App Java

| File | Role |
| --- | --- |
| [MainActivity.java](./src/main/java/com/renault/edge/reno/MainActivity.java) | main orchestrator for UI, voice, routing, AI, VHAL, Spotify |
| [SplashActivity.java](./src/main/java/com/renault/edge/reno/SplashActivity.java) | splash screen and launch transition |
| [BaseActivity.java](./src/main/java/com/renault/edge/reno/BaseActivity.java) | theme-aware base activity |
| [ThemeManager.java](./src/main/java/com/renault/edge/reno/ThemeManager.java) | theme singleton and persistence |
| [ThemeUtils.java](./src/main/java/com/renault/edge/reno/ThemeUtils.java) | recursive view theming |
| [LlmEngine.java](./src/main/java/com/renault/edge/reno/LlmEngine.java) | common generation interface |
| [LlmRunner.java](./src/main/java/com/renault/edge/reno/LlmRunner.java) | local MediaPipe LLM |
| [OnlineLlm.java](./src/main/java/com/renault/edge/reno/OnlineLlm.java) | online general/service LLM client |
| [RetrieverVector.java](./src/main/java/com/renault/edge/reno/RetrieverVector.java) | MiniLM embeddings and manual retrieval |
| [UnifiedIntentClassifier.java](./src/main/java/com/renault/edge/reno/UnifiedIntentClassifier.java) | semantic router |
| [WordPieceTokenizer.java](./src/main/java/com/renault/edge/reno/WordPieceTokenizer.java) | tokenizer for MiniLM |
| [NumpyParser.java](./src/main/java/com/renault/edge/reno/NumpyParser.java) | `.npy` vector parser |
| [AssetUtils.java](./src/main/java/com/renault/edge/reno/AssetUtils.java) | asset loading helpers |
| [MapDestinationExtractor.java](./src/main/java/com/renault/edge/reno/MapDestinationExtractor.java) | destination cleanup and regex fallback |
| [QuizTriggerDetector.java](./src/main/java/com/renault/edge/reno/QuizTriggerDetector.java) | quiz trigger detection |
| [VoiceRecorder.java](./src/main/java/com/renault/edge/reno/VoiceRecorder.java) | legacy WAV recorder for Sarvam path |
| [VoiceAutoStopDetector.java](./src/main/java/com/renault/edge/reno/VoiceAutoStopDetector.java) | silence auto-stop for recorder |
| [SarvamSpeechService.java](./src/main/java/com/renault/edge/reno/SarvamSpeechService.java) | Sarvam STT/translate/TTS client |
| [AudioReplyPlayer.java](./src/main/java/com/renault/edge/reno/AudioReplyPlayer.java) | MediaPlayer-backed audio-file playback |
| [OfflineAssistantTtsPlayer.java](./src/main/java/com/renault/edge/reno/OfflineAssistantTtsPlayer.java) | Android TextToSpeech queue |
| [AssistantTtsChunker.java](./src/main/java/com/renault/edge/reno/AssistantTtsChunker.java) | streaming text-to-speech chunker |
| [OfflineSpeechSupport.java](./src/main/java/com/renault/edge/reno/OfflineSpeechSupport.java) | speech recognizer language availability |

### Main App XML And Assets

| File | Role |
| --- | --- |
| [AndroidManifest.xml](./src/main/AndroidManifest.xml) | app permissions, activities, package queries |
| [build.gradle.kts](./build.gradle.kts) | app build, dependencies, BuildConfig fields |
| [proguard-rules.pro](./proguard-rules.pro) | release shrinker rules placeholder; no custom rules today |
| [content_main.xml](./src/main/res/layout/content_main.xml) | current main screen |
| [activity_main.xml](./src/main/res/layout/activity_main.xml) | legacy/unused shell with upload FAB |
| [activity_splash.xml](./src/main/res/layout/activity_splash.xml) | splash layout |
| [dialog_personalization.xml](./src/main/res/layout/dialog_personalization.xml) | settings/onboarding dialog |
| [bubble_ai.xml](./src/main/res/layout/bubble_ai.xml) | AI chat bubble |
| [bubble_user.xml](./src/main/res/layout/bubble_user.xml) | user chat bubble |
| [intent_chunks.json](./src/main/assets/intent_chunks.json) | classifier training/config data |
| [vecdb/chunks.json](./src/main/assets/vecdb/chunks.json) | manual text chunks |
| [vecdb/vectors.npy](./src/main/assets/vecdb/vectors.npy) | manual embedding matrix |
| [colors.xml](./src/main/res/values/colors.xml) | legacy/static colors |
| [dimens.xml](./src/main/res/values/dimens.xml) | base dimension resources |
| [strings.xml](./src/main/res/values/strings.xml) | app name, splash text, legacy/template strings |
| [themes.xml](./src/main/res/values/themes.xml) | base app, splash, and translucent themes |
| [backup_rules.xml](./src/main/res/xml/backup_rules.xml) | default full-backup rules |
| [data_extraction_rules.xml](./src/main/res/xml/data_extraction_rules.xml) | default Android 12+ backup/transfer rules |

### Spotify Module

| File | Role |
| --- | --- |
| [SpotifyConfig.java](../spotify-module/src/main/java/com/spotify/integration/SpotifyConfig.java) | client ID, redirect URI, access token config |
| [SpotifyRemoteController.java](../spotify-module/src/main/java/com/spotify/integration/SpotifyRemoteController.java) | App Remote, auth, Web API search, playback |
| [SpotifyMediaBrowserPlayer.java](../spotify-module/src/main/java/com/spotify/integration/SpotifyMediaBrowserPlayer.java) | Automotive MediaBrowser playback |
| [SpotifyIntentBuilder.java](../spotify-module/src/main/java/com/spotify/integration/SpotifyIntentBuilder.java) | intent fallback and query parsing |
| [spotify-module/README.md](../spotify-module/README.md) | standalone module usage guide |

### Vendor Plugins And Policy

| File | Role |
| --- | --- |
| [AllianceFragmentBase.java](../plugins/base/src/main/java/com/alliance/car/kitchensink/base/AllianceFragmentBase.java) | base fragment contract for plugin modules |
| [AllianceKitchenSinkHelper.java](../plugins/base/src/main/java/com/alliance/car/kitchensink/base/AllianceKitchenSinkHelper.java) | compatibility helper interface for plugin fragments |
| [PropertyTestFragment.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/PropertyTestFragment.java) | VHAL property diagnostics UI |
| [PropertyInfo.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/PropertyInfo.java) | display/search wrapper for HAL property configs |
| [PropertyUtil.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/PropertyUtil.java) | property/status/type/group/access/area name resolver |
| [TestProperty.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/TestProperty.java) | sample vendor property name resolver |
| [HalClient.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalClient.java) | common VHAL client abstraction |
| [HalClientCallback.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalClientCallback.java) | event/error callback contract for subscriptions and set failures |
| [AidlClient.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/AidlClient.java) | AIDL VHAL implementation |
| [HidlClient.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HidlClient.java) | HIDL VHAL implementation |
| [HalUtils.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalUtils.java) | client selection and primitive/list conversion helpers |
| [HalPropValue.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalPropValue.java) | common property-value wrapper for AIDL/HIDL values |
| [HalSubscribeOptions.java](../plugins/property/src/main/java/com/alliance/car/kitchensink/vhal/property/hal/HalSubscribeOptions.java) | common subscription-options wrapper |
| [VucsTestFragment.java](../plugins/vucs/src/main/java/com/alliance/car/kitchensink/vhal/vucs/VucsTestFragment.java) | VUC test UI |
| [VucsTestJni.java](../plugins/vucs/src/main/java/com/alliance/car/kitchensink/vhal/vucs/VucsTestJni.java) | Java JNI bridge |
| [VucsTestJni.cpp](../plugins/vucs/src/main/jni/VucsTestJni.cpp) | native VUC bridge |
| [plugins/property/src/main/Android.bp](../plugins/property/src/main/Android.bp) | Soong build file for property plugin platform builds |
| [plugins/vucs/src/main/jni/Android.bp_](../plugins/vucs/src/main/jni/Android.bp_) | native VUC JNI Soong build template |
| [ai_vhal_test_app.te](../sepolicy/ai_vhal_test_app.te) | SELinux domain rules |
| [seapp_contexts](../sepolicy/seapp_contexts) | app-to-domain mapping snippet |
