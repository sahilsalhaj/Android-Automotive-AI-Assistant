# Reno Edge AI

Reno Edge AI is an Android Automotive OS (AAOS) assistant built for Renault-style in-vehicle deployments. It combines:

- on-device semantic search over a packaged vehicle manual
- an on-device MediaPipe LLM runtime for offline generation and structured extraction
- a cloud streaming LLM client for richer general responses when the car is online
- direct Android Car / VHAL integrations for HVAC and other vehicle-adjacent actions
- vendor-style VHAL diagnostics plugins for low-level property and VUC server testing

This README describes the code that is actually in this repository today. It is intentionally implementation-first: it documents the current architecture, scoring logic, data assets, runtime flow, extension points, and the gaps that still need to be closed.

## Table of Contents

1. [Key Features](#key-features)
2. [What This Repository Contains](#what-this-repository-contains)
3. [High-Level Architecture](#high-level-architecture)
4. [Repository Layout](#repository-layout)
5. [Prerequisites](#prerequisites)
6. [Startup and Initialization Flow](#startup-and-initialization-flow)
7. [End-to-End Request Flow](#end-to-end-request-flow)
8. [AI Stack and Algorithms](#ai-stack-and-algorithms)
9. [Vehicle and Platform Integration](#vehicle-and-platform-integration)
10. [Packaged Assets and Data](#packaged-assets-and-data)
11. [Build, Packaging, and Deployment](#build-packaging-and-deployment)
12. [How to Extend and Configure the System](#how-to-extend-and-configure-the-system)
13. [Observability, Logging, and Debugging](#observability-logging-and-debugging)
14. [Known Gaps, Limitations, and TODO](#known-gaps-limitations-and-todo)
15. [FAQ](#faq)
16. [Dependencies](#dependencies)
17. [Permissions](#permissions)
18. [Testing Status](#testing-status)
19. [Supplemental Product-Brief Notes](#supplemental-product-brief-notes)

## Key Features

| Feature | Description |
| --- | --- |
| On-device LLM | MediaPipe `tasks-genai` runtime with a `.task` model, typically `gemma3-1b-it-int4.task` (Gemma 3 1B-IT INT4) |
| Online LLM fallback | `OnlineLlm` streams richer general responses whenever connectivity is available |
| Manual RAG retrieval | Local dense MiniLM retrieval plus lexical re-ranking over the packaged vehicle manual index |
| Semantic intent routing | Domain-first, embedding-based classifier with thresholds, lexical boosts, negative examples, and ambiguity handling |
| VHAL integration | Direct `CarPropertyManager` writes for HVAC and fan controls, with sunroof intent scaffolding already present |
| Voice-first UX | Typed and spoken ingress, foreground hands-free listening, natural-language confirmations, and spoken response playback |
| App launcher | Navigation, music, and settings intents routed from semantic intent classification |
| Developer-oriented packaging | Privileged AAOS assumptions, vendor plugin modules, SEPolicy snippets, and signed builds for bring-up workflows |

## What This Repository Contains

At runtime, the main app is a chat-style assistant implemented in [`app/src/main/java/com/renault/edge/reno`](app/src/main/java/com/renault/edge/reno). It accepts typed or spoken queries, embeds the query once, classifies the intent, optionally retrieves manual context, and then routes to one of these execution paths:

- direct app launch (`Maps`, `Music`, `Settings`)
- direct vehicle control through `CarPropertyManager`
- manual-grounded RAG with the local LLM
- general conversation with the cloud LLM when internet is available
- general conversation with the local LLM when offline
- local destination extraction for navigation commands

The repository also includes two platform-facing plugin modules:

- `plugin-property`: a VHAL inspection and mutation UI that can browse, read, write, and subscribe to vehicle properties over either AIDL or HIDL
- `plugin-vucs`: a JNI-backed test UI for registering VUC callbacks and sending raw VUC messages

These plugin libraries are built into the project, but the current Reno chat UI does not expose navigation into their fragments. This makes the repo more than a chatbot application: it is also a vehicle integration sandbox for privileged AAOS development.

## High-Level Architecture

```mermaid
flowchart TD
    A[User input\nText or speech] --> B[MainActivity]
    B --> C[RetrieverVector.embed(query)]
    C --> D[UnifiedIntentClassifier]

    D -->|GENERAL| E[General prompt builder]
    D -->|RAG| F[RetrieverVector.retrieve]
    D -->|APP actions| G[Maps / Music / Settings intents]
    D -->|Vehicle actions| H[CarPropertyManager / VHAL]

    F --> I[Manual context builder]
    I --> J[LlmRunner\nMediaPipe local LLM]

    E -->|online| K[OnlineLlm\nstreaming HTTPS client]
    E -->|offline| J

    G --> L[AAOS / Android intents]
    H --> M[HVAC / fan / sunroof hooks]

    B --> N[TextToSpeech streaming playback]
    B --> O[SpeechRecognizer]
    B --> P[ConnectivityManager]
```

### Core runtime components

| Component | Responsibility | Main files |
| --- | --- | --- |
| Chat orchestrator | Owns UI, speech, routing, streaming, TTS, network state, and VHAL calls | `MainActivity.java` |
| Embedding + retrieval | Generates MiniLM embeddings and retrieves manual chunks | `RetrieverVector.java`, `WordPieceTokenizer.java`, `NumpyParser.java`, `AssetUtils.java` |
| Intent router | Domain-first semantic classifier with thresholds, ambiguity handling, and vehicle-RAG safety overrides | `UnifiedIntentClassifier.java`, `intent_chunks.json` |
| Local LLM engine | Loads MediaPipe `.task` model, resets sessions, streams tokens, supports cancellation | `LlmRunner.java`, `LlmEngine.java` |
| Cloud LLM engine | Sends prompts to a remote HTTPS endpoint and streams raw bytes back into UI | `OnlineLlm.java` |
| Speech I/O | Direct voice input and spoken output inside the activity | `MainActivity.java` |
| Vendor diagnostics | VHAL property browser and VUC server JNI bridge | `plugins/property`, `plugins/vucs` |

## Repository Layout

```text
.
|-- app/
|   |-- src/main/java/com/renault/edge/reno/
|   |   |-- MainActivity.java
|   |   |-- UnifiedIntentClassifier.java
|   |   |-- RetrieverVector.java
|   |   |-- LlmRunner.java
|   |   |-- OnlineLlm.java
|   |-- src/main/assets/
|   |   |-- minilm.onnx
|   |   |-- intent_chunks.json
|   |   |-- tokenizer/vocab.txt
|   |   `-- vecdb/{chunks.json,vectors.npy}
|   `-- src/main/res/
|-- plugins/
|   |-- base/
|   |-- property/
|   `-- vucs/
|-- sepolicy/
|-- build.gradle.kts
|-- settings.gradle.kts
`-- gradle/libs.versions.toml
```

### Important modules

| Module | Type | Notes |
| --- | --- | --- |
| `:app` | Android application | Main Reno assistant app |
| `:plugin-base` | Android library | Base fragment abstraction for vendor-style plugins |
| `:plugin-property` | Android library | VHAL property UI with AIDL/HIDL abstraction layer |
| `:plugin-vucs` | Android library | JNI-based VUC server message tester |

### Build-system reality

The project supports two build worlds at once:

- Gradle/AGP for normal Android Studio development
- Soong/Android.mk style vendor integration under `plugins/*/src/main/Android.bp`, `Android.mk_`, and `jni/Android.bp_`

That split is a strong signal that this repo targets privileged AAOS platform environments, not only consumer app installs.

## Prerequisites

| Requirement | Details |
| --- | --- |
| Android Studio | Ladybug-era Android Studio or newer is the expected workflow |
| Java | Java 11 bytecode target |
| Compile / target SDK | Android API 36 |
| Minimum SDK | Android API 30 |
| Supported ABIs | `arm64-v8a`, `x86_64` |
| Runtime target | Android Automotive emulator or a real AAOS head unit |
| Privilege model | Intended to run as a privileged/system-style app with car permissions |
| Local model file | A MediaPipe-compatible `.task` model, typically `gemma3-1b-it-int4.task` |
| Model placement | Either at the root of a mounted storage volume that AAOS exposes, or under `/data/local/tmp/llm/` |
| Signing expectation | The repo is already configured with a checked-in keystore for repeatable internal installation |

## Startup and Initialization Flow

`MainActivity.onCreate()` is the runtime entry point. Its startup sequence is:

1. Inflate `ActivityMainBinding`, then set `content_main.xml` as the actual activity content.
2. Scan mounted storage volumes for top-level `.task` files, then run fallback path discovery through `ensureLlmPath()`.
3. Register a `ConnectivityManager.NetworkCallback` and update the online/offline dot.
4. Create the vector retriever (`RetrieverVector`), which immediately loads:
   - `minilm.onnx`
   - `tokenizer/vocab.txt`
   - `vecdb/chunks.json`
   - `vecdb/vectors.npy`
5. Create `Markwon` and asynchronously initialize `UnifiedIntentClassifier`, which pre-embeds all domain and intent examples.
6. Bind the chat UI views and disable input until the engine setup path runs.
7. Initialize speech recognition and TTS.
8. Request `RECORD_AUDIO` if needed, which may immediately trigger local LLM initialization when permission is already granted.
9. Instantiate `OnlineLlm`.
10. Create a `Car` connection and obtain `CarPropertyManager`.
11. Inspect vehicle property support and register callbacks for:
   - `VehiclePropertyIds.HVAC_TEMPERATURE_SET`
   - `VehiclePropertyIds.HVAC_AC_ON`
   - `VehiclePropertyIds.PERF_VEHICLE_SPEED`

### Local model discovery

The local LLM is not packaged in the APK. The code looks for `gemma3-1b-it-int4.task` by:

- checking only the top level of mounted storage volumes for `.task` files
- checking `/data/local/tmp/llm/gemma3-1b-it-int4.task`
- recursively searching `/data/local/tmp` up to depth 3

In practice this means the model can auto-load from a mounted external storage volume, such as a USB device, if Android exposes that device through `StorageManager`, the volume is mounted, and the `.task` file is placed at the volume root. Otherwise, the developer fallback is to push the model manually into `/data/local/tmp/llm/` or another discoverable path under `/data/local/tmp`.

Once found, `LlmRunner` copies the model into the app private files directory before creating the MediaPipe runtime. This is important: the code is explicitly working around platform file-context / readability issues that can occur when MediaPipe tries to mmap a file left under shell-owned paths.

### Local LLM initialization safeguards

`LlmRunner.initializeLlm()` contains several production-minded checks:

- up to 5 init attempts
- exponential retry delay from 3 seconds to 30 seconds
- "copy in progress" detection by sampling file size twice
- minimum file size validation (`100 KB` floor to reject obviously incomplete copies)
- private-storage copy with integrity check
- fresh `LlmInferenceSession` creation per query to avoid stale session state

## End-to-End Request Flow

### User ingress

The assistant accepts two query sources:

- typed input from the bottom chat bar
- speech input through Android `SpeechRecognizer`

Both paths call the same method: `askUserQuestion(String question)`.

### Routing sequence

Every user query follows this pipeline:

1. If Reno is waiting for a safety confirmation, parse the reply as yes/no and either execute or cancel the pending action. Ambiguous replies are treated as "no for now" and then re-routed as a fresh question.
2. Generate one embedding for the raw query with `RetrieverVector.embed(query)`.
3. Pass the query text plus that embedding into `UnifiedIntentClassifier.classify(query, embedding)`.
4. Based on the returned `IntentResult`, route to:
   - app launch
   - vehicle control
   - exact temperature setter
   - manual RAG
   - general response
   - general response augmented with manual context
   - vehicle-RAG fallback if the classifier thinks the query may still be a manual question

### Runtime routing matrix

| Query family | Trigger | Engine / subsystem | Output path |
| --- | --- | --- | --- |
| General chat | `GENERAL` | `OnlineLlm` if online, `LlmRunner` if offline | streamed chat + spoken TTS |
| Manual / vehicle handbook question | `RAG` | `RetrieverVector` + `LlmRunner` | grounded answer from retrieved chunks |
| Vehicle-manual fallback | `GENERAL` or ambiguous result + strong vehicle-manual score | `RetrieverVector` + `LlmRunner` | manual answer, sometimes with a disclaimer if the signal is borderline |
| General query with helpful manual context | `GENERAL` + useful manual chunk score | retrieved chunks + general prompt | cloud or local generation with optional manual excerpts |
| Navigation | `LAUNCH_MAP` | local `LlmRunner` extractor + regex fallback | Google Maps intent |
| Music | `LAUNCH_MUSIC` | Android intent | category music launch |
| Settings | `LAUNCH_SETTINGS` | Android intent | system settings |
| HVAC AC on/off | `HVAC_AC_ON`, `HVAC_AC_OFF` | `CarPropertyManager` | boolean property write |
| HVAC temperature | `HVAC_TEMP_UP`, `HVAC_TEMP_DOWN`, `HVAC_TEMP_SET` | `CarPropertyManager` | float property write |
| Fan speed | `FAN_INCREASE`, `FAN_DECREASE` | `CarPropertyManager` | int property write |
| Sunroof | `SUNROOF_OPEN`, `SUNROOF_CLOSE` | partially stubbed VHAL path | intent routing exists, but functionality still needs to be added to make it operational |

### Streaming response lifecycle

`runStreamingPrompt()` is the shared response path for both local and cloud engines:

- creates a temporary AI bubble
- shows progressively slower "thinking" placeholder messages until first token arrives
- streams chunks into the bubble
- tracks first-token latency
- feeds partial text into TTS in sentence-sized segments
- supports user interruption through `stopSpeakingAndGeneration()`
- renders final markdown with Markwon when generation completes

If the chosen engine throws synchronously during generation startup, the code attempts an engine swap:

- online failure -> try local
- local failure -> try online if internet exists

This is best-effort fallback, not a full timeout-orchestrated multi-engine policy manager.

## AI Stack and Algorithms

### 1. Semantic embedding layer

The repository ships a local ONNX MiniLM encoder:

- model file: `app/src/main/assets/minilm.onnx`
- size: about `87 MB`
- tokenizer vocab: `30,522` tokens
- embedding dimension: `384`

`RetrieverVector.embed()`:

1. tokenizes text with `WordPieceTokenizer`
2. creates ONNX tensors for `input_ids`, `attention_mask`, and `token_type_ids`
3. runs the ONNX session
4. mean-pools token embeddings
5. L2-normalizes the final vector

`WordPieceTokenizer` is not a placeholder tokenizer. It explicitly:

- strips accents with Unicode normalization
- lowercases input
- pre-tokenizes punctuation into separate tokens
- uses greedy longest-match WordPiece splitting
- falls back to `[UNK]` if segmentation fails

### 2. Unified intent classifier

The assistant does not use hardcoded keyword routing as its primary decision mechanism. It uses a domain-first embedding classifier driven by `intent_chunks.json`.

Two-stage classifier flow:

```text
user query
  -> MiniLM embedding
  -> score broad domains
  -> choose winning domain
  -> score leaf intents inside that domain
  -> return action, confidence, ambiguity, and confirmation metadata
```

Current training inventory:

- `6` broad domains
- `12` leaf intents
- `306` positive example utterances
- `48` negative example utterances

Current domains:

| Domain | Threshold | Purpose |
| --- | ---: | --- |
| `VEHICLE_RAG` | `0.40` | Manual / handbook / dashboard / vehicle help |
| `GENERAL` | `0.40` | Open-ended conversation and general knowledge |
| `APP` | `0.37` | Maps, music, settings launches |
| `CLIMATE` | `0.40` | AC and temperature |
| `FAN` | `0.50` | Blower / fan speed |
| `SUNROOF` | `0.52` | Sunroof open / close |

Current leaf intents:

| Domain | Intent | Action | Threshold | Confirmation |
| --- | --- | --- | ---: | --- |
| `APP` | `APP_MAP` | `LAUNCH_MAP` | `0.30` | no |
| `APP` | `APP_MUSIC` | `LAUNCH_MUSIC` | `0.49` | no |
| `APP` | `APP_SETTINGS` | `LAUNCH_SETTINGS` | `0.51` | no |
| `CLIMATE` | `AC_ON` | `HVAC_AC_ON` | `0.53` | yes |
| `CLIMATE` | `AC_OFF` | `HVAC_AC_OFF` | `0.53` | yes |
| `CLIMATE` | `TEMP_INCREASE` | `HVAC_TEMP_UP` | `0.50` | yes |
| `CLIMATE` | `TEMP_DECREASE` | `HVAC_TEMP_DOWN` | `0.50` | yes |
| `CLIMATE` | `TEMP_SET` | `HVAC_TEMP_SET` | `0.52` | no |
| `SUNROOF` | `SUNROOF_OPEN` | `SUNROOF_OPEN` | `0.54` | yes |
| `SUNROOF` | `SUNROOF_CLOSE` | `SUNROOF_CLOSE` | `0.54` | yes |
| `FAN` | `FAN_UP` | `FAN_INCREASE` | `0.53` | yes |
| `FAN` | `FAN_DOWN` | `FAN_DECREASE` | `0.53` | yes |

#### Classifier scoring formula

For each candidate, the classifier computes:

- max similarity to any example
- average of the top 3 example similarities
- similarity to the centroid of that candidate's example embeddings
- maximum similarity to negative examples
- lexical boosts and penalties from token lists

Actual formulas from code:

```text
domain_score =
    0.42 * max_similarity +
    0.26 * avg_top3_similarity +
    0.32 * centroid_similarity -
    0.10 * negative_penalty +
    lexical_signal

intent_score =
    0.52 * max_similarity +
    0.28 * avg_top3_similarity +
    0.20 * centroid_similarity -
    0.10 * negative_penalty +
    lexical_signal
```

Lexical signal is also weighted and capped:

- domain boost: `+0.020` per matching boost token, capped at `0.08`
- domain penalty: `-0.015` per matching penalty token, capped at `0.05`
- intent boost: `+0.030` per matching boost token, capped at `0.12`
- intent penalty: `-0.022` per matching penalty token, capped at `0.08`

Ambiguity handling:

- top candidate vs runner-up gap `< 0.035` -> ambiguous
- ambiguous queries may fall into disclaimer RAG or manual-augmented general answering

Vehicle-manual safety override:

- if `VEHICLE_RAG` score is high enough and the query contains vehicle-specific signals such as `engine`, `warning`, `coolant`, `battery`, `manual`, `sensor`, or `camera`, the classifier can override a normal control/app intent and force a manual route instead

Intent-definition source of truth:

- domains, leaf intents, examples, negative examples, thresholds, boost tokens, penalty tokens, and confirmation strings are defined in `app/src/main/assets/intent_chunks.json`
- there is no model retraining step for classifier changes; `UnifiedIntentClassifier` re-embeds the JSON examples at startup

Important architecture decision in the app: a query is embedded once and then reused for both intent classification and manual retrieval.

Important terminology clarification:

- the repo has two embedding-driven semantic subsystems:
  - semantic intent classification over domain and intent examples
  - manual retrieval over handbook chunks
- only the handbook retrieval path is RAG
- the classifier is similarity search over intent/domain examples, not a second RAG pipeline

### 3. Retrieval-augmented generation (Manual RAG)

The manual retriever is fully local and uses a dual-signal strategy: dense vector retrieval narrows the search space, then lexical scoring re-ranks those dense candidates.

Core retrieval components:

| Component | File | Role |
| --- | --- | --- |
| MiniLM encoder | `app/src/main/assets/minilm.onnx` | query and chunk embeddings |
| WordPiece vocabulary | `app/src/main/assets/tokenizer/vocab.txt` | tokenization for MiniLM input |
| Vector database | `app/src/main/assets/vecdb/vectors.npy` | precomputed normalized chunk vectors |
| Chunk metadata store | `app/src/main/assets/vecdb/chunks.json` | manual text and chunk metadata |

Packaged manual index:

- `2910` text chunks
- `2910 x 384` float32 vector matrix
- average chunk length about `180` characters

Retrieval pipeline:

1. embed user query locally
2. compute cosine similarity to every manual vector
3. keep the top `12` dense candidates
4. rescore those candidates lexically
5. sort by combined score
6. return top `k` chunks, where the runtime usually asks for `4` and injects the best `2`

Current retrieval constants:

```text
DENSE_CANDIDATES = 12
RETURN_TOPK      = 4
DENSE_WEIGHT     = 0.35
LEX_WEIGHT       = 0.45
```

Combined scoring conceptually follows:

```text
combined_score = 0.35 * dense_score + 0.45 * lexical_score + contradiction_adjustment
```

Lexical scoring details:

- stopword filtering
- token overlap reward
- extra weight for shorter, more specific matches
- contradiction penalty for pairs like:
  - `front` vs `rear`
  - `left` vs `right`
  - `open` vs `close`
  - `increase` vs `decrease`

If a contradiction is found between query tokens and a chunk, the lexical score is multiplied by `0.35`.

RAG prompt behavior:

- strict manual answers are generated locally
- the prompt instructs Reno to start with `As per the manual,`
- if context is not enough, the model is told to say that clearly

### 4. Local generation engine

The offline generator is implemented in `LlmRunner` using MediaPipe `tasks-genai`.

Current local generation configuration:

- model file expected: `gemma3-1b-it-int4.task` (or any other .task file, update the model name in project)
- backend: `CPU`
- `topK = 50`
- `temperature = 0.1`

Implementation details worth knowing:

- a fresh `LlmInferenceSession` is created for each query
- cancellation resets the session asynchronously
- async generation retries up to 3 times if MediaPipe reports "Previous invocation still processing"

### 5. Cloud generation engine

The online generator is intentionally thin:

- transport: `OkHttp`
- request body: JSON with `user`, `prompt`, and `max_tokens`
- max tokens: `300`
- read timeout: infinite (`0`) for streaming
- cancellation: `Call.cancel()`


Connectivity is tracked via `ConnectivityManager.NetworkCallback`, and the main UI keeps an online/offline status indicator in sync with that callback. General chat uses that signal to prefer cloud generation when available and fall back to local generation otherwise.

### 6. Navigation extraction

Navigation is not just a direct string handoff to Maps.

`sendMapIntent()` first prompts the local LLM:

- extract only the destination
- return exact place name
- or return `NO_LOCATION`

If the model output is noisy or empty, Reno falls back to regex heuristics that recognize patterns like:

- `navigate to ...`
- `take me to ...`
- `guide me to ...`
- `show route to ...`
- `how to reach ...`

Then it launches:

- `google.navigation:q=<destination>` for route-like queries
- Google Maps search URL for broader location lookups

### 7. Speech input and output

Speech input:

- Android `SpeechRecognizer`
- free-form language model
- audio permission requested at runtime
- foreground-oriented continuous listening behavior with automatic restart after results and recoverable errors

Speech output:

- Android `TextToSpeech`
- locale: `Locale.US`
- speech rate: `1.05`
- pitch: `1.0`

The TTS path is more sophisticated than a naive "speak full answer at the end" approach. Reno:

- cleans markdown and punctuation for speech
- expands common contractions
- injects pause markers
- humanizes prosody around emphasis phrases
- streams sentence-sized segments while text is still generating

This improves perceived latency because the driver hears early content before the full answer is finished.

#### Foreground hands-free listening

| App state | Mic behavior |
| --- | --- |
| Foreground / active | speech recognizer is kept in a continuous-listening loop |
| TTS currently speaking | mic is paused to avoid self-capture and typically resumes after a short post-TTS delay |
| Backgrounded or paused | listening is stopped |
| Destroyed | recognizer is stopped, cancelled, and released |

Auto-restart behavior is intentionally tolerant of common recognizer failures:

| Recognizer condition | Typical restart behavior |
| --- | --- |
| speech timeout / no match | short restart delay |
| recognizer busy | longer restart delay |
| client-side transient errors | medium restart delay |
| normal result received | restart after a delay that gives TTS a chance to begin |

The voice button remains available as a manual fallback even though the foreground flow is designed to be hands-free.

Supplemental timing notes call out these representative delays:

- after TTS completion: about `400 ms`
- after a normal speech result: about `2000 ms`
- after `ERROR_NO_MATCH` or `ERROR_SPEECH_TIMEOUT`: about `300 ms`
- after `ERROR_RECOGNIZER_BUSY`: about `1000 ms`

Representative recognizer error mapping from the supplemental notes:

| Error code | Handling |
| --- | --- |
| `ERROR_NO_MATCH` | quick restart |
| `ERROR_SPEECH_TIMEOUT` | quick restart |
| `ERROR_RECOGNIZER_BUSY` | slower restart |
| `ERROR_CLIENT` | medium restart |
| other errors | conservative delayed restart |

#### TTS pipeline

The speech-output pipeline can be thought of as:

```text
raw LLM output
  -> cleanForTTS
  -> addNaturalPauses
  -> humanizeProsody
  -> prepareForSpeech
  -> speakWithPauses
```

Representative stages:

| Stage | Responsibility |
| --- | --- |
| `cleanForTTS` | strips markdown and presentation artifacts, normalizes text for speech |
| `addNaturalPauses` | inserts pause markers around punctuation and clause boundaries |
| `humanizeProsody` | adds extra pauses around emphasis phrases such as examples or important notes |
| `prepareForSpeech` | injects breath-style separators for more natural pacing |
| `speakWithPauses` | breaks the text into speakable chunks and applies silent pauses between them |

Pause markers from the supplemental design notes map to these approximate durations:

| Marker | Duration |
| --- | ---: |
| `<breath>` | `120 ms` |
| `<pausehalf>` | `150 ms` |
| `<pause1>` | `350 ms` |
| `<pause2>` | `600 ms` |

Streaming TTS does not wait for the full answer to finish. The buffer is typically flushed when:

- a sentence-ending delimiter arrives
- a paragraph break arrives
- the buffered text exceeds roughly `160` characters

#### Confirmation flow for vehicle actions

Vehicle-control actions are confirmation-gated. The flow is:

1. Reno detects that the action requires confirmation.
2. The confirmation prompt is shown in the chat UI and spoken with TTS.
3. Reno listens for a natural-language yes/no answer.
4. The pending action is either executed, cancelled, or treated as ambiguous.

Representative confirmation phrases from the supplemental notes include:

| Confirms | Declines |
| --- | --- |
| `yes`, `yeah`, `sure`, `okay`, `please`, `go ahead`, `do it`, `proceed` | `no`, `nah`, `nope`, `cancel`, `skip`, `stop`, `not now`, `forget it` |
| `of course`, `absolutely`, `definitely`, `sounds good`, `let's do it` | `never mind`, `leave it`, `no thanks`, `changed my mind`, `maybe later` |

If a reply is ambiguous, the system takes the safety-first path: it does not execute the vehicle action, emits a decline-style acknowledgement, and then can continue by treating the utterance as a fresh user query.

## Vehicle and Platform Integration

### Platform assumptions

This app is not designed as an ordinary Play Store app. The manifest and build make that clear:

- `android:sharedUserId="android.uid.system"`
- `coreApp="true"`
- uses Android Car shared library (`useLibrary("android.car")`)
- requests privileged car permissions such as:
  - `android.car.permission.CONTROL_CAR_CLIMATE`
  - `android.car.permission.CAR_HVAC`
  - `android.car.permission.CAR_POWERTRAIN`
  - `android.car.permission.CONTROL_CAR_WINDOWS`
  - `android.car.permission.CAR_INFO`

The code should be treated as a privileged AAOS system app or internal vehicle build artifact.

### Direct vehicle control in the main app

#### HVAC

The app directly uses `CarPropertyManager` for:

- `VehiclePropertyIds.HVAC_AC_ON`
- `VehiclePropertyIds.HVAC_TEMPERATURE_SET`
- `VehiclePropertyIds.HVAC_FAN_SPEED`

Representative action mapping:

| Example utterance | Action family | Vehicle path |
| --- | --- | --- |
| `turn on the AC` | AC on | `HVAC_AC_ON = true` |
| `turn off the AC` | AC off | `HVAC_AC_ON = false` |
| `set temperature to 22` | exact temperature set | `HVAC_TEMPERATURE_SET` |
| `make it warmer` | relative temperature increase | `HVAC_TEMPERATURE_SET += 2 C` |
| `make it cooler` | relative temperature decrease | `HVAC_TEMPERATURE_SET -= 2 C` |
| `increase fan speed` | fan increase | `HVAC_FAN_SPEED += 1` |
| `reduce fan speed` | fan decrease | `HVAC_FAN_SPEED -= 1` |

Temperature constants in code:

- driver area: `68`
- passenger area: `49`
- clamp range: `16.0 C` to `26.0 C`
- spoken numeric acceptance window: `10` to `35`, then clamp to HVAC range

Behavior:

- exact numbers trigger the exact setter
- relative phrases such as `warmer`, `cooler`, `increase`, `decrease` move by `2 C`
- if AC is off, temp changes try to turn AC on first

#### Fan

Fan changes use `VehiclePropertyIds.HVAC_FAN_SPEED` and clamp the first discovered area to a range of `1..7`.

#### Sunroof

Sunroof support is partially scaffolded:

- checks `VehiclePropertyIds.WINDOW_MOVE`
- inspects supported area IDs
- has open / close / stop / position methods
- semantic intents already recognize utterances such as `open the sunroof` and `close the sunroof`

But the actual `setIntProperty()` write calls are commented out and the roof area constant resolution is also commented. So sunroof control is not complete in the current repository state.

In practice, the current implementation is stricter than a normal partial stub: the area-support check never succeeds because the roof-area comparison itself is commented out, so sunroof actions currently bottom out as unavailable even before a write would occur.

### Bundled vendor diagnostics plugins

#### `plugin-property`

This module is a reusable VHAL property lab.

Key capabilities:

- enumerate all property configs
- search by property name or property ID
- inspect access, type, area, status, group
- read current property values
- write typed values
- subscribe / unsubscribe to change events

Supported property types in the UI:

- boolean
- int32
- float
- int64
- int32 vector
- float vector
- int64 vector
- string
- bytes

Architecture:

- `HalClient` abstracts the transport
- `HalUtils.getClient()` tries `AidlClient` first, then `HidlClient`
- both clients are wrapped into common `HalPropConfig`, `HalPropValue`, `HalPropError`, and subscription abstractions

This lets the same UI work across modern AIDL VHAL stacks and older HIDL-based stacks.

#### `plugin-vucs`

This module is a JNI-backed VUC server tester.

It supports:

- registering a callback ID
- unregistering a callback ID
- sending raw hex payloads by message ID
- receiving native callback messages back into Java UI

Native side:

- shared library name: `libvucstestjni`
- JNI file: `VucsTestJni.cpp`
- backend dependency: `libavucsipc_proxy`

### SEPolicy snippets

The `sepolicy/` directory contains permissive vendor snippets for a privileged VHAL test app domain:

- `ai_vhal_test_app.te`
- `seapp_contexts`

Important note: the package name in `seapp_contexts` is `com.alliance.vhal.ai.test`, not `com.renault.edge.reno`. That suggests these policy files come from a related vendor test harness lineage rather than being fully aligned with the current Reno package name.

## Packaged Assets and Data

### Main app assets

| Asset | Purpose | Approx size |
| --- | --- | ---: |
| `minilm.onnx` | local semantic embedding model | `87 MB` |
| `tokenizer/vocab.txt` | MiniLM tokenizer vocab | `227 KB` |
| `vecdb/vectors.npy` | manual chunk embeddings | `4.3 MB` |
| `vecdb/chunks.json` | manual text chunks | `690 KB` |
| `intent_chunks.json` | domain and intent training data | `18 KB` |

### Important implementation detail

The repository does **not** ship the local generation `.task` model. The app expects developers to provide it externally, either by placing it on a mounted storage volume that the app can discover automatically at the volume root, or by pushing it manually onto the target device.

## Build, Packaging, and Deployment

### Toolchain

- Android Gradle Plugin: `8.13.1`
- Gradle wrapper: `8.13`
- Java target: `11`
- compile SDK: `36`
- target SDK: `36`
- min SDK: `30`

### Main dependencies

- `com.google.mediapipe:tasks-genai`
- `com.microsoft.onnxruntime:onnxruntime-android`
- `com.squareup.okhttp3:okhttp`
- `io.noties.markwon:core`
- `com.tom-roush:pdfbox-android`
- AndroidX AppCompat / Material / Navigation / ConstraintLayout

### Supported ABIs

The app explicitly includes:

- `arm64-v8a`
- `x86_64`

### Clone the repository

```bash
git clone <repo-url> Reno_dev
cd Reno_dev
```

### Provision the local model

The local LLM will not initialize until the `.task` model exists on device. There are two supported code-driven discovery paths:

1. Put the `.task` file at the root of a mounted storage volume that Android exposes through `StorageManager`.
2. Push it manually to `/data/local/tmp/llm/`, which is the default path the app checks first.

For the manual path, the code itself recommends:

```bash
adb shell mkdir -p /data/local/tmp/llm
adb push gemma3-1b-it-int4.task /data/local/tmp/llm/
```

On first launch `LlmRunner` copies the model into app-private storage before MediaPipe initialization. That one-time copy is expected and can add noticeable startup time.

### Local build

```bash
./gradlew :app:assembleDebug
```

### Install and launch

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.renault.edge.reno/.MainActivity
```

### Verify bring-up

```bash
adb logcat -s Reno RenoRouter UnifiedClassifier TTS_DEBUG Performance OnlineLlm RetrieverVector
```

Bring-up is healthy when you see classifier initialization, model discovery, and local or cloud generation logs rather than repeated model-not-found or MediaPipe init failures.

### Signing

This app is signed. Both debug and release variants are configured to use the checked-in `default.keystore` with Android debug-style credentials. That is convenient for internal bring-up and repeatable installation, but it is not appropriate for production release signing.

## How to Extend and Configure the System

### Add a new intent or action

The classifier is data-driven. Most intent work starts in `app/src/main/assets/intent_chunks.json`, not in Java code.

For a new action:

1. Add or update the broad domain entry in `intent_chunks.json`.
2. Add a leaf intent with:
   - examples
   - negative examples
   - boost tokens
   - penalty tokens
   - threshold
   - confirmation behavior
3. Rebuild so `UnifiedIntentClassifier.init()` re-embeds the new examples.
4. Add routing in `MainActivity.askUserQuestion()` if the action needs a new execution path.
5. Add execution logic in `executeAction()` or a dedicated helper.

Representative intent shape:

```json
{
  "domain": "PARKING",
  "intent": "PARKING_BRAKE_ON",
  "action": "PARKING_BRAKE_ON",
  "requiresConfirmation": true,
  "confirmation": "Engage the parking brake?",
  "threshold": 0.52,
  "examples": ["engage parking brake", "set the parking brake"],
  "boostTokens": ["parking", "brake", "handbrake"],
  "penaltyTokens": ["music", "map"]
}
```

The embedding model itself is frozen. Adding or changing examples updates routing behavior because the example set is re-embedded at startup; it does not require retraining a classifier model.

### Change the local LLM model

The runtime expects a MediaPipe `.task` model. In practice you can either:

1. replace `gemma3-1b-it-int4.task` at the discovered device path, or
2. update the path-handling assumptions in `LlmRunner.java` if you want a different canonical filename or discovery rule

Any replacement model must still be compatible with the MediaPipe generation stack used by `LlmRunner`.

### Update the manual knowledge base

The current repo only contains the final embedded assets. There is no in-repo indexing pipeline script.

To refresh handbook knowledge accurately, you need an external preprocessing flow that:

1. chunks the source manual text
2. embeds each chunk with the same MiniLM encoder
3. writes a replacement `vecdb/chunks.json`
4. writes a replacement `vecdb/vectors.npy`

There is a `pdfbox-android` dependency and an unused upload-oriented shell in resources, but no working runtime ingestion pipeline in the checked-in app.

### Swap the cloud backend

`OnlineLlm.java` is the only file that knows about the remote generation endpoint. To migrate to a new backend:

1. update the request URL and auth strategy
2. update the request schema
3. update the stream parser if the server no longer emits raw text bytes
4. keep the `LlmEngine` contract stable so `MainActivity` does not need major changes

## Observability, Logging, and Debugging

### Useful log tags

| Tag | What it tells you |
| --- | --- |
| `Reno` | main app lifecycle, VHAL actions, model path discovery |
| `RenoRouter` | classifier decisions and navigation extraction |
| `UnifiedClassifier` | candidate scores, thresholds, fallback reasons |
| `RetrieverVector` | RAG retrieval traces and top chunks |
| `OnlineLlm` | cloud streaming lifecycle and cancellation |
| `Performance` | first-token latency |
| `TTS_DEBUG` | cleaned TTS segments |

### Good places to inspect behavior

- classifier training data: `app/src/main/assets/intent_chunks.json`
- manual retrieval assets: `app/src/main/assets/vecdb/*`
- routing and action execution: `MainActivity.askUserQuestion()` and `executeAction()`
- cloud integration: `OnlineLlm.java`
- local model bring-up issues: `LlmRunner.initializeLlm()`

### Useful `adb` commands

```bash
adb logcat -s Reno RenoRouter UnifiedClassifier TTS_DEBUG Performance OnlineLlm RetrieverVector
adb logcat -s Performance
adb logcat -c
adb shell am start -n com.renault.edge.reno/.MainActivity
```

## Known Gaps, Limitations, and TODO

Operational limitations that developers should keep in mind:

| Area | Limitation |
| --- | --- |
| Sunroof | the intent layer exists, but actual operational support still needs to be added |
| Cloud backend | endpoint and auth strategy are hardcoded in `OnlineLlm.java` |
| Local model size | externally provisioned `.task` model is large enough that first-copy and init are noticeable |
| Speech recognition | recognizer quality depends on the AAOS image or emulator speech stack |
| Privilege model | shared UID and car permissions imply system-image style deployment rather than ordinary store distribution |
| Continuous mic | restart timing can need tuning on unstable emulator images |

This section is intentionally concrete. These are not generic roadmap ideas; they are gaps visible in the current codebase.

- Finish sunroof control. The `SUNROOF_OPEN` and `SUNROOF_CLOSE` intents are present, but the actual `WINDOW_MOVE` writes and roof-area selection are still commented out.
- Externalize the cloud endpoint and API key. `OnlineLlm.java` hardcodes both.
- Add a real online fallback policy. Current fallback is exception-based, not a robust timeout / degraded-network orchestration layer.
- Replace the checked-in default keystore with real environment-specific signing.
- Wire or remove the upload / PDF ingestion path. `pdfbox-android`, external storage permissions, and `activity_main.xml` suggest a planned feature, but there is no functional upload flow in `MainActivity`.
- Clean up the activity layout path. `ActivityMainBinding` is inflated, but the activity sets `content_main.xml` directly rather than using `binding.getRoot()`, which makes `activity_main.xml` look legacy or partially disconnected.
- Add tests for:
  - classifier threshold regression
  - retrieval ranking quality
  - local/cloud cancellation behavior
  - Maps destination extraction
  - HVAC action routing
- Decide whether the vendor plugin modules are runtime product features or development-only tooling, and document that policy in code and packaging.

## FAQ

### Q: The app says the model file is missing. What should I do?

Push the `.task` model manually:

```bash
adb shell mkdir -p /data/local/tmp/llm
adb push gemma3-1b-it-int4.task /data/local/tmp/llm/
```

Then relaunch the app and allow time for the first private-storage copy.

### Q: Can this run without a full VHAL-capable AAOS environment?

Core chat, embedding, retrieval, and LLM paths can still be exercised, but direct vehicle-property actions depend on a runtime that exposes the relevant car services and permissions.

### Q: How do I add more manual knowledge?

Replace `app/src/main/assets/vecdb/chunks.json` and `app/src/main/assets/vecdb/vectors.npy` with a freshly chunked and embedded manual index that uses the same embedding model family.

### Q: The microphone restarts too aggressively. Where do I tune that?

The restart behavior lives in `MainActivity.java` around the speech recognizer lifecycle and post-TTS restart scheduling.

### Q: How do I change confirmation phrases?

The yes/no phrase handling lives in `MainActivity.java`. Update those phrase lists together so confirmation behavior stays balanced and safety-first.

### Q: Does the project only work in English?

The shipped embedding and local-generation stack is English-centric, but the semantic-routing approach can still be extended with multilingual examples if the underlying ASR and retrieval assets are updated accordingly.

## Dependencies

Representative dependencies called out in the supplemental material are:

| Library | Version | Purpose |
| --- | --- | --- |
| MediaPipe `tasks-genai` | `0.10.29` | local LLM inference |
| ONNX Runtime Android | `1.17.0` | MiniLM embedding inference |
| OkHttp | `4.12.0` | streaming cloud transport |
| Markwon | `4.6.2` | markdown rendering |
| PdfBox Android | `2.0.27.0` | PDF-related utilities |
| AndroidX Car App | `1.7.0-beta03` | automotive compatibility layer |
| Material Components | `1.13.0` | UI components |

## Permissions

Key permissions and platform capabilities described across the project documentation include:

| Permission / capability | Purpose |
| --- | --- |
| `RECORD_AUDIO` | spoken input via `SpeechRecognizer` |
| `INTERNET` | cloud LLM access |
| `ACCESS_NETWORK_STATE` | online/offline routing decisions |
| `android.car.permission.CONTROL_CAR_CLIMATE` / `CAR_HVAC` | HVAC and climate actions |
| `android.car.permission.CONTROL_CAR_WINDOWS` | window or sunroof related actions |
| `android.car.permission.CAR_INFO` / `CAR_POWERTRAIN` | vehicle-info access in privileged deployments |
| `external-storage style access` | locating externally provided model files on mounted storage when available |
