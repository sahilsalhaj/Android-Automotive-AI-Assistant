package com.renault.edge.reno;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Domain-first semantic router for chat, vehicle-manual RAG, app launches,
 * and in-vehicle controls.
 *
 * Flow:
 * 1. Broad domain classification: GENERAL / VEHICLE_RAG / SERVICE_RSA / APP / CLIMATE / FAN / SUNROOF
 * 2. Leaf intent classification only inside the winning domain
 * 3. Conservative fallback to GENERAL, with a separate signal that the caller
 *    can use to try vehicle-manual RAG before giving up
 */
public class UnifiedIntentClassifier {

    private static final String TAG = "UnifiedClassifier";
    private static final String ROUTER_TAG = "RenoRouter";
    private static final String INTENT_CHUNKS_FILE = "intent_chunks.json";

    private static final float AMBIGUITY_GAP = 0.035f;
    private static final float VEHICLE_RAG_FALLBACK_FLOOR = 0.44f;

    public static class IntentResult {
        public final String domain;
        public final String intent;
        public final String action;
        public final float confidence;
        public final float domainConfidence;
        public final float vehicleRagConfidence;
        public final String matchedExample;
        public final boolean requiresConfirmation;
        public final String confirmation;
        public final boolean isAmbiguous;
        public final boolean shouldTryVehicleRag;

        public IntentResult(String domain,
                            String intent,
                            String action,
                            float confidence,
                            float domainConfidence,
                            float vehicleRagConfidence,
                            String matchedExample,
                            boolean requiresConfirmation,
                            String confirmation,
                            boolean isAmbiguous,
                            boolean shouldTryVehicleRag) {
            this.domain = domain;
            this.intent = intent;
            this.action = action;
            this.confidence = confidence;
            this.domainConfidence = domainConfidence;
            this.vehicleRagConfidence = vehicleRagConfidence;
            this.matchedExample = matchedExample;
            this.requiresConfirmation = requiresConfirmation;
            this.confirmation = confirmation;
            this.isAmbiguous = isAmbiguous;
            this.shouldTryVehicleRag = shouldTryVehicleRag;
        }
    }

    private static class DomainChunk {
        String domain;
        String defaultAction;
        float threshold;
        String[] examples;
        String[] boostTokens;
        String[] penaltyTokens;
        List<float[]> exampleEmbeddings = new ArrayList<>();
        float[] centroid;
    }

    private static class IntentChunk {
        String domain;
        String intent;
        String action;
        boolean requiresConfirmation;
        String confirmation;
        float threshold;
        String[] examples;
        String[] negativeExamples;
        String[] boostTokens;
        String[] penaltyTokens;
        List<float[]> exampleEmbeddings = new ArrayList<>();
        List<float[]> negativeEmbeddings = new ArrayList<>();
        float[] centroid;
    }

    private static class CandidateScore {
        int index;
        String id;
        float score;
        float maxSimilarity;
        float averageTopSimilarity;
        float centroidSimilarity;
        float negativePenalty;
        int bestExampleIndex = -1;
        boolean ambiguous;
    }

    private static class RankedScores {
        CandidateScore winner;
        CandidateScore runnerUp;
        boolean ambiguous;
    }

    private final Context context;
    private final RetrieverVector retriever;

    private final List<DomainChunk> domains = new ArrayList<>();
    private final List<IntentChunk> intents = new ArrayList<>();
    private final Map<String, List<Integer>> intentIndexesByDomain = new HashMap<>();

    private boolean initialized = false;

    public UnifiedIntentClassifier(Context context, RetrieverVector retriever) {
        this.context = context;
        this.retriever = retriever;
    }

    public void init() {
        long startTime = System.currentTimeMillis();
        initialized = false;
        domains.clear();
        intents.clear();
        intentIndexesByDomain.clear();

        try {
            String json = AssetUtils.loadString(context, INTENT_CHUNKS_FILE);
            JSONObject root = new JSONObject(json);

            loadDomains(root.getJSONArray("domains"));
            loadIntents(root.getJSONArray("intents"));

            initialized = true;
            long elapsed = System.currentTimeMillis() - startTime;
            Log.i(TAG, "UnifiedIntentClassifier initialized: " +
                    domains.size() + " domains, " +
                    intents.size() + " intents in " + elapsed + "ms");
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize UnifiedIntentClassifier", e);
        }
    }

    public boolean isReady() {
        return initialized;
    }

    public IntentResult classify(String query) {
        if (!initialized) {
            return defaultGeneral("Classifier not initialized", 0f, false, false);
        }
        if (query == null || query.trim().isEmpty()) {
            return defaultGeneral("Empty query", 0f, false, false);
        }

        float[] qEmb = retriever.embed(query);
        return classify(query, qEmb);
    }

    public IntentResult classify(String query, float[] queryEmbedding) {
        if (!initialized) {
            return defaultGeneral("Classifier not initialized", 0f, false, false);
        }
        if (query == null || query.trim().isEmpty()) {
            return defaultGeneral("Empty query", 0f, false, false);
        }
        if (queryEmbedding == null) {
            return defaultGeneral("Embedding failed", 0f, false, false);
        }

        Set<String> queryTokens = tokenizeQuery(query);

        RankedScores rankedDomains = rankDomains(queryEmbedding, queryTokens);
        CandidateScore winningDomain = rankedDomains.winner;
        float vehicleRagScore = getDomainScore("VEHICLE_RAG", queryEmbedding, queryTokens);
        boolean shouldTryVehicleRag = vehicleRagScore >= VEHICLE_RAG_FALLBACK_FLOOR;

        if (winningDomain == null) {
            return defaultGeneral("No domain winner", vehicleRagScore,
                    rankedDomains.ambiguous, shouldTryVehicleRag);
        }

        DomainChunk domainChunk = domains.get(winningDomain.index);

        if (BuildConfig.DEBUG) {
            Log.d(TAG, String.format(Locale.US,
                    "Domain winner: %s score=%.3f threshold=%.3f rag=%.3f",
                    domainChunk.domain, winningDomain.score, domainChunk.threshold, vehicleRagScore));
        }

        boolean domainAmbiguous = rankedDomains.ambiguous;

        if (winningDomain.score < domainChunk.threshold) {
            return defaultGeneral("Domain below threshold",
                    vehicleRagScore,
                    domainAmbiguous,
                    shouldTryVehicleRag);
        }

        if ("GENERAL".equals(domainChunk.domain)
                || "VEHICLE_RAG".equals(domainChunk.domain)
                || "SERVICE_RSA".equals(domainChunk.domain)) {
            String action = domainChunk.defaultAction;
            boolean forceRagTry = "VEHICLE_RAG".equals(domainChunk.domain);
            return new IntentResult(
                    domainChunk.domain,
                    domainChunk.domain,
                    action,
                    winningDomain.score,
                    winningDomain.score,
                    vehicleRagScore,
                    safeExample(domainChunk.examples, winningDomain.bestExampleIndex),
                    false,
                    "",
                    domainAmbiguous,
                    forceRagTry
            );
        }

        RankedScores rankedIntents = rankIntents(domainChunk.domain, queryEmbedding, queryTokens);
        CandidateScore winningIntent = rankedIntents.winner;
        if (winningIntent == null) {
            return defaultGeneral("No intent winner",
                    vehicleRagScore,
                    domainAmbiguous,
                    shouldTryVehicleRag);
        }

        IntentChunk intentChunk = intents.get(winningIntent.index);
        boolean ambiguous = domainAmbiguous || rankedIntents.ambiguous;

        if (shouldPreferVehicleRag(queryTokens, winningIntent.score, vehicleRagScore, ambiguous)) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, String.format(Locale.US,
                        "Safety override to VEHICLE_RAG: intent=%s score=%.3f rag=%.3f",
                        intentChunk.intent, winningIntent.score, vehicleRagScore));
            }
            return new IntentResult(
                    "VEHICLE_RAG",
                    "VEHICLE_RAG",
                    "RAG",
                    vehicleRagScore,
                    winningDomain.score,
                    vehicleRagScore,
                    "vehicle-rag-safety-override",
                    false,
                    "",
                    true,
                    true
            );
        }

        if (winningIntent.score < intentChunk.threshold) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, String.format(Locale.US,
                        "Intent below threshold: %s score=%.3f threshold=%.3f",
                        intentChunk.intent, winningIntent.score, intentChunk.threshold));
            }
            return defaultGeneral("Intent below threshold",
                    vehicleRagScore,
                    ambiguous,
                    shouldTryVehicleRag);
        }

        Log.i(TAG, String.format(Locale.US,
                "CLASSIFIED: domain=%s intent=%s action=%s score=%.3f example='%s' rag=%.3f ambiguous=%s",
                domainChunk.domain,
                intentChunk.intent,
                intentChunk.action,
                winningIntent.score,
                safeExample(intentChunk.examples, winningIntent.bestExampleIndex),
                vehicleRagScore,
                ambiguous));

        return new IntentResult(
                domainChunk.domain,
                intentChunk.intent,
                intentChunk.action,
                winningIntent.score,
                winningDomain.score,
                vehicleRagScore,
                safeExample(intentChunk.examples, winningIntent.bestExampleIndex),
                intentChunk.requiresConfirmation,
                intentChunk.confirmation,
                ambiguous,
                shouldTryVehicleRag
        );
    }

    private void loadDomains(JSONArray arr) throws Exception {
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.getJSONObject(i);
            DomainChunk domain = new DomainChunk();
            domain.domain = obj.getString("domain");
            domain.defaultAction = obj.optString("defaultAction", "");
            domain.threshold = (float) obj.optDouble("threshold", 0.45);
            domain.examples = readStringArray(obj.optJSONArray("examples"));
            domain.boostTokens = readStringArray(obj.optJSONArray("boostTokens"));
            domain.penaltyTokens = readStringArray(obj.optJSONArray("penaltyTokens"));

            for (String example : domain.examples) {
                float[] emb = retriever.embed(example);
                if (emb != null) {
                    domain.exampleEmbeddings.add(emb);
                }
            }
            domain.centroid = buildCentroid(domain.exampleEmbeddings);
            domains.add(domain);
        }
    }

    private void loadIntents(JSONArray arr) throws Exception {
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.getJSONObject(i);
            IntentChunk intent = new IntentChunk();
            intent.domain = obj.getString("domain");
            intent.intent = obj.getString("intent");
            intent.action = obj.getString("action");
            intent.requiresConfirmation = obj.optBoolean("requiresConfirmation", false);
            intent.confirmation = obj.optString("confirmation", "");
            intent.threshold = (float) obj.optDouble("threshold", 0.52);
            intent.examples = readStringArray(obj.optJSONArray("examples"));
            intent.negativeExamples = readStringArray(obj.optJSONArray("negativeExamples"));
            intent.boostTokens = readStringArray(obj.optJSONArray("boostTokens"));
            intent.penaltyTokens = readStringArray(obj.optJSONArray("penaltyTokens"));

            for (String example : intent.examples) {
                float[] emb = retriever.embed(example);
                if (emb != null) {
                    intent.exampleEmbeddings.add(emb);
                }
            }
            for (String negative : intent.negativeExamples) {
                float[] emb = retriever.embed(negative);
                if (emb != null) {
                    intent.negativeEmbeddings.add(emb);
                }
            }
            intent.centroid = buildCentroid(intent.exampleEmbeddings);

            int intentIndex = intents.size();
            intents.add(intent);
            intentIndexesByDomain
                    .computeIfAbsent(intent.domain, key -> new ArrayList<>())
                    .add(intentIndex);
        }
    }

    private RankedScores rankDomains(float[] qEmb, Set<String> queryTokens) {
        List<CandidateScore> scored = new ArrayList<>();
        for (int i = 0; i < domains.size(); i++) {
            DomainChunk domain = domains.get(i);
            scored.add(scoreCandidate(
                    i,
                    domain.domain,
                    qEmb,
                    queryTokens,
                    domain.exampleEmbeddings,
                    domain.examples,
                    domain.centroid,
                    null,
                    domain.boostTokens,
                    domain.penaltyTokens,
                    true
            ));
        }
        return rankScoredCandidates(scored);
    }

    private RankedScores rankIntents(String domain, float[] qEmb, Set<String> queryTokens) {
        List<Integer> intentIndexes = intentIndexesByDomain.get(domain);
        List<CandidateScore> scored = new ArrayList<>();
        if (intentIndexes == null) {
            return new RankedScores();
        }

        for (int intentIndex : intentIndexes) {
            IntentChunk intent = intents.get(intentIndex);
            scored.add(scoreCandidate(
                    intentIndex,
                    intent.intent,
                    qEmb,
                    queryTokens,
                    intent.exampleEmbeddings,
                    intent.examples,
                    intent.centroid,
                    intent.negativeEmbeddings,
                    intent.boostTokens,
                    intent.penaltyTokens,
                    false
            ));
        }
        return rankScoredCandidates(scored);
    }
    private CandidateScore scoreCandidate(int index,
                                          String id,
                                          float[] qEmb,
                                          Set<String> queryTokens,
                                          List<float[]> positiveEmbeddings,
                                          String[] examples,
                                          float[] centroid,
                                          List<float[]> negativeEmbeddings,
                                          String[] boostTokens,
                                          String[] penaltyTokens,
                                          boolean broadDomain) {

        CandidateScore out = new CandidateScore();
        out.index = index;
        out.id = id;

        if (positiveEmbeddings == null || positiveEmbeddings.isEmpty()) {
            out.score = 0f;
            return out;
        }

        float max = -1f;

        float[] topScores = new float[]{-1f, -1f, -1f};
        int[] topIndexes = new int[]{-1, -1, -1};

        int bestExampleIndex = -1;

        for (int i = 0; i < positiveEmbeddings.size(); i++) {

            float sim = dot(qEmb, positiveEmbeddings.get(i));

            if (sim > max) {
                max = sim;
                bestExampleIndex = i;
            }

            // Maintain top-3 scores
            for (int j = 0; j < topScores.length; j++) {
                if (sim > topScores[j]) {

                    for (int k = topScores.length - 1; k > j; k--) {
                        topScores[k] = topScores[k - 1];
                        topIndexes[k] = topIndexes[k - 1];
                    }

                    topScores[j] = sim;
                    topIndexes[j] = i;
                    break;
                }
            }
        }

        out.maxSimilarity = max;
        out.averageTopSimilarity = averageValid(topScores);
        out.centroidSimilarity = centroid != null ? dot(qEmb, centroid) : max;
        out.bestExampleIndex = bestExampleIndex;
        out.negativePenalty = computeNegativePenalty(qEmb, negativeEmbeddings);

        float baseScore;

        if (broadDomain) {
            baseScore =
                    (0.42f * out.maxSimilarity) +
                            (0.26f * out.averageTopSimilarity) +
                            (0.32f * out.centroidSimilarity);
        } else {
            baseScore =
                    (0.52f * out.maxSimilarity) +
                            (0.28f * out.averageTopSimilarity) +
                            (0.20f * out.centroidSimilarity);
        }

        float lexicalSignal = lexicalSignal(queryTokens, boostTokens, penaltyTokens, broadDomain);

        out.score = baseScore - (0.10f * out.negativePenalty) + lexicalSignal;

        // -------- DEBUG LOG --------
        if (BuildConfig.DEBUG) {

            String ex1 = (topIndexes[0] >= 0 && topIndexes[0] < examples.length)
                    ? examples[topIndexes[0]] : "N/A";

            String ex2 = (topIndexes[1] >= 0 && topIndexes[1] < examples.length)
                    ? examples[topIndexes[1]] : "N/A";

            String ex3 = (topIndexes[2] >= 0 && topIndexes[2] < examples.length)
                    ? examples[topIndexes[2]] : "N/A";

            Log.d(TAG,
                    "Candidate: " + id +
                            "\n 1️⃣ " + ex1 + " | score=" + topScores[0] +
                            "\n 2️⃣ " + ex2 + " | score=" + topScores[1] +
                            "\n 3️⃣ " + ex3 + " | score=" + topScores[2] +
                            "\n Final Score = " + out.score
            );
        }

        return out;
    }
//    private CandidateScore scoreCandidate(int index,
//                                          String id,
//                                          float[] qEmb,
//                                          Set<String> queryTokens,
//                                          List<float[]> positiveEmbeddings,
//                                          float[] centroid,
//                                          List<float[]> negativeEmbeddings,
//                                          String[] boostTokens,
//                                          String[] penaltyTokens,
//                                          boolean broadDomain) {
//        CandidateScore out = new CandidateScore();
//        out.index = index;
//        out.id = id;
//
//        if (positiveEmbeddings == null || positiveEmbeddings.isEmpty()) {
//            out.score = 0f;
//            return out;
//        }
//
//        float max = -1f;
//        float[] topScores = new float[]{-1f, -1f, -1f};
//        int bestExampleIndex = -1;
//
//        for (int i = 0; i < positiveEmbeddings.size(); i++) {
//            float sim = dot(qEmb, positiveEmbeddings.get(i));
//            if (sim > max) {
//                max = sim;
//                bestExampleIndex = i;
//            }
//            insertTopScore(topScores, sim);
//        }
//
//        out.maxSimilarity = max;
//        out.averageTopSimilarity = averageValid(topScores);
//        out.centroidSimilarity = centroid != null ? dot(qEmb, centroid) : max;
//        out.bestExampleIndex = bestExampleIndex;
//        out.negativePenalty = computeNegativePenalty(qEmb, negativeEmbeddings);
//
//        float baseScore;
//        if (broadDomain) {
//            baseScore = (0.42f * out.maxSimilarity) +
//                    (0.26f * out.averageTopSimilarity) +
//                    (0.32f * out.centroidSimilarity);
//        } else {
//            baseScore = (0.52f * out.maxSimilarity) +
//                    (0.28f * out.averageTopSimilarity) +
//                    (0.20f * out.centroidSimilarity);
//        }
//
//        float lexicalSignal = lexicalSignal(queryTokens, boostTokens, penaltyTokens, broadDomain);
//        out.score = baseScore - (0.10f * out.negativePenalty) + lexicalSignal;
//        return out;
//    }

    private RankedScores rankScoredCandidates(List<CandidateScore> scored) {
        RankedScores ranked = new RankedScores();
        if (scored.isEmpty()) {
            return ranked;
        }

        scored.sort((a, b) -> {
            int scoreCmp = Float.compare(b.score, a.score);
            if (scoreCmp != 0) return scoreCmp;
            int maxCmp = Float.compare(b.maxSimilarity, a.maxSimilarity);
            if (maxCmp != 0) return maxCmp;
            return a.id.compareTo(b.id);
        });

        ranked.winner = scored.get(0);
        if (scored.size() > 1) {
            ranked.runnerUp = scored.get(1);
            ranked.ambiguous = (ranked.winner.score - ranked.runnerUp.score) < AMBIGUITY_GAP;
        }
        return ranked;
    }

    private float getDomainScore(String domainId, float[] qEmb, Set<String> queryTokens) {
        for (int i = 0; i < domains.size(); i++) {
            DomainChunk chunk = domains.get(i);
            if (domainId.equals(chunk.domain)) {
                return scoreCandidate(
                        i,
                        chunk.domain,
                        qEmb,
                        queryTokens,
                        chunk.exampleEmbeddings,
                        chunk.examples,
                        chunk.centroid,
                        null,
                        chunk.boostTokens,
                        chunk.penaltyTokens,
                        true
                ).score;
            }
        }
        return 0f;
    }

    private IntentResult defaultGeneral(String reason,
                                        float vehicleRagConfidence,
                                        boolean ambiguous,
                                        boolean shouldTryVehicleRag) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Defaulting to GENERAL: " + reason +
                    " rag=" + vehicleRagConfidence +
                    " ambiguous=" + ambiguous);
            Log.d(ROUTER_TAG, "Routing to GENERAL due to: " + reason);
        }
        return new IntentResult(
                "GENERAL",
                "GENERAL",
                "GENERAL",
                0f,
                0f,
                vehicleRagConfidence,
                reason,
                false,
                "",
                ambiguous,
                shouldTryVehicleRag
        );
    }

    private float[] buildCentroid(List<float[]> embeddings) {
        if (embeddings == null || embeddings.isEmpty()) {
            return null;
        }

        int dim = embeddings.get(0).length;
        float[] centroid = new float[dim];
        for (float[] emb : embeddings) {
            for (int i = 0; i < dim; i++) {
                centroid[i] += emb[i];
            }
        }
        for (int i = 0; i < dim; i++) {
            centroid[i] /= embeddings.size();
        }
        normalizeInPlace(centroid);
        return centroid;
    }

    private void normalizeInPlace(float[] vector) {
        float sum = 0f;
        for (float value : vector) {
            sum += value * value;
        }
        float norm = (float) Math.sqrt(sum) + 1e-12f;
        for (int i = 0; i < vector.length; i++) {
            vector[i] /= norm;
        }
    }

    private float computeNegativePenalty(float[] qEmb, List<float[]> negativeEmbeddings) {
        if (negativeEmbeddings == null || negativeEmbeddings.isEmpty()) {
            return 0f;
        }

        float max = 0f;
        for (float[] emb : negativeEmbeddings) {
            max = Math.max(max, dot(qEmb, emb));
        }
        return max;
    }

    private void insertTopScore(float[] topScores, float value) {
        for (int i = 0; i < topScores.length; i++) {
            if (value > topScores[i]) {
                for (int j = topScores.length - 1; j > i; j--) {
                    topScores[j] = topScores[j - 1];
                }
                topScores[i] = value;
                return;
            }
        }
    }

    private float averageValid(float[] values) {
        float sum = 0f;
        int count = 0;
        for (float value : values) {
            if (value >= 0f) {
                sum += value;
                count++;
            }
        }
        return count == 0 ? 0f : sum / count;
    }

    private float dot(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) {
            return 0f;
        }
        float sum = 0f;
        for (int i = 0; i < a.length; i++) {
            sum += a[i] * b[i];
        }
        return sum;
    }

    private String[] readStringArray(JSONArray arr) throws Exception {
        if (arr == null || arr.length() == 0) {
            return new String[0];
        }

        String[] out = new String[arr.length()];
        for (int i = 0; i < arr.length(); i++) {
            out[i] = arr.getString(i);
        }
        return out;
    }

    private Set<String> tokenizeQuery(String query) {
        Set<String> out = new HashSet<>();
        if (query == null) {
            return out;
        }
        String[] parts = query.toLowerCase(Locale.US).split("\\W+");
        for (String part : parts) {
            if (!part.isEmpty()) {
                out.add(part);
            }
        }
        return out;
    }

    private float lexicalSignal(Set<String> queryTokens,
                                String[] boostTokens,
                                String[] penaltyTokens,
                                boolean broadDomain) {
        float boost = 0f;
        float penalty = 0f;

        if (boostTokens != null) {
            for (String token : boostTokens) {
                if (queryTokens.contains(token.toLowerCase(Locale.US))) {
                    boost += broadDomain ? 0.020f : 0.030f;
                }
            }
        }

        if (penaltyTokens != null) {
            for (String token : penaltyTokens) {
                if (queryTokens.contains(token.toLowerCase(Locale.US))) {
                    penalty += broadDomain ? 0.015f : 0.022f;
                }
            }
        }

        float maxBoost = broadDomain ? 0.08f : 0.12f;
        float maxPenalty = broadDomain ? 0.05f : 0.08f;
        return Math.min(boost, maxBoost) - Math.min(penalty, maxPenalty);
    }

    private boolean shouldPreferVehicleRag(Set<String> queryTokens,
                                           float winningIntentScore,
                                           float vehicleRagScore,
                                           boolean ambiguous) {
        if (vehicleRagScore < 0.52f) {
            return false;
        }

        boolean hasVehicleSpecificSignal =
                queryTokens.contains("engine") ||
                queryTokens.contains("warning") ||
                queryTokens.contains("dashboard") ||
                queryTokens.contains("service") ||
                queryTokens.contains("coolant") ||
                queryTokens.contains("oil") ||
                queryTokens.contains("battery") ||
                queryTokens.contains("brake") ||
                queryTokens.contains("tire") ||
                queryTokens.contains("tyre") ||
                queryTokens.contains("pressure") ||
                queryTokens.contains("manual") ||
                queryTokens.contains("carplay") ||
                queryTokens.contains("android") ||
                queryTokens.contains("bluetooth") ||
                queryTokens.contains("sensor") ||
                queryTokens.contains("camera") ||
                queryTokens.contains("obd");

        if (!hasVehicleSpecificSignal) {
            return false;
        }

        return ambiguous || vehicleRagScore >= (winningIntentScore - 0.03f);
    }

    private String safeExample(String[] examples, int index) {
        if (examples == null || examples.length == 0 || index < 0 || index >= examples.length) {
            return "";
        }
        return examples[index];
    }
}
