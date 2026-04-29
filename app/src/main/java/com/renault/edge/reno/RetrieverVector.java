package com.renault.edge.reno;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.LongBuffer;
import java.util.*;

import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.OnnxTensor;

public class RetrieverVector {

    private static final String TAG = "RetrieverVector";

    // Simple chunk holder, moved here from old Retriever.java
    public static class Chunk {
        public final String id;
        public final String text;
        public final float combinedScore;
        public final String sourceFilename;
        public final int seq;

        // Constructor used when loading DB (no score yet)
        public Chunk(String id, String text, String sourceFilename, int seq) {
            this(id, text, sourceFilename, seq, 0f);
        }

        // Constructor used when returning scored results
        public Chunk(String id, String text, String sourceFilename, int seq, float combinedScore) {
            this.id = id;
            this.text = text;
            this.sourceFilename = sourceFilename;
            this.seq = seq;
            this.combinedScore = combinedScore;
        }
    }

    private OrtEnvironment env;
    private OrtSession session;
    private WordPieceTokenizer tokenizer;

    private float[][] vecDB;          // [N, D]
    private List<Chunk> chunksDB;     // list of chunks with text

    private static final String MODEL_FILE = "minilm.onnx";
    private static final String VOCAB_FILE = "tokenizer/vocab.txt";
    private static final String VEC_FILE = "vecdb/vectors.npy";
    private static final String CHUNK_FILE = "vecdb/chunks.json";

    // retrieval hyperparameters
    private static final int DENSE_CANDIDATES = 12;
    private static final int RETURN_TOPK = 4;
    private static final float DENSE_WEIGHT = 0.35f;
    private static final float LEX_WEIGHT = 0.45f;

    // stopwords for lexical scoring
    private static final Set<String> STOPWORDS = new HashSet<>(Arrays.asList(
            "the","a","an","is","are","to","of","and","or","in","on","at","for",
            "this","that","these","those","with","by","as","it","be","from",
            "your","you","we","our","but","if","while","not"
    ));

    // generic contradiction pairs
    private static final Map<String,String> CONTRADICTIONS = new HashMap<>();
    static {
        CONTRADICTIONS.put("front", "rear");
        CONTRADICTIONS.put("rear", "front");
        CONTRADICTIONS.put("left", "right");
        CONTRADICTIONS.put("right", "left");
        CONTRADICTIONS.put("up", "down");
        CONTRADICTIONS.put("down", "up");
        CONTRADICTIONS.put("open", "close");
        CONTRADICTIONS.put("close", "open");
        CONTRADICTIONS.put("increase", "decrease");
        CONTRADICTIONS.put("decrease", "increase");
    }

    public RetrieverVector(Context ctx) {
        try {
            env = OrtEnvironment.getEnvironment();
            session = env.createSession(AssetUtils.loadBytes(ctx, MODEL_FILE));
            tokenizer = new WordPieceTokenizer(ctx, VOCAB_FILE);

            loadVectorDB(ctx);

            Log.i(TAG, "Vector retriever initialized. chunks=" + chunksDB.size());
        } catch (Exception e) {
            Log.e(TAG, "Initialization failed: " + e.getMessage(), e);
        }
    }

    /** LOAD vectors.npy + chunks.json **/
    private void loadVectorDB(Context ctx) throws Exception {
        chunksDB = new ArrayList<>();
        String jsonStr = AssetUtils.loadString(ctx, CHUNK_FILE);
        JSONArray arr = new JSONArray(jsonStr);

        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.getJSONObject(i);

            String id = obj.getString("id");
            String text = obj.getString("text");
            String filename = obj.optString("source", "manual");
            int seq = obj.optInt("seq", i);
            chunksDB.add(new Chunk(id, text, filename, seq));
        }

        vecDB = NumpyParser.parseFloat2D(AssetUtils.loadBytes(ctx, VEC_FILE));
        if (vecDB == null) throw new Exception("vecDB is null after loading.");

        for (int i = 0; i < vecDB.length; i++) normalizeInplace(vecDB[i]);

        if (chunksDB.size() != vecDB.length) {
            Log.w(TAG, "chunks.json length != vectors.npy rows");
        }

        Log.i(TAG, "Loaded vecDB: " + vecDB.length + " vectors");
    }

    /** Embed text → normalized D-dim vector **/
    public float[] embed(String text) {
        try {
            long[] inputIds = tokenizer.tokenize(text);
            int seqLen = inputIds.length;

            long[] mask = new long[seqLen];
            long[] types = new long[seqLen];
            Arrays.fill(mask, 1);
            Arrays.fill(types, 0);

            try (OnnxTensor inputIdsTensor =
                         OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds), new long[]{1, seqLen});
                 OnnxTensor attentionMaskTensor =
                         OnnxTensor.createTensor(env, LongBuffer.wrap(mask), new long[]{1, seqLen});
                 OnnxTensor tokenTypeTensor =
                         OnnxTensor.createTensor(env, LongBuffer.wrap(types), new long[]{1, seqLen})) {

                Map<String, OnnxTensor> inputs = new HashMap<>();
                inputs.put("input_ids", inputIdsTensor);
                inputs.put("attention_mask", attentionMaskTensor);
                inputs.put("token_type_ids", tokenTypeTensor);

                try (OrtSession.Result out = session.run(inputs)) {
                    Object val = out.get(0).getValue();

                    if (!(val instanceof float[][][])) {
                        Log.e(TAG, "embed(): unexpected output type: " + val.getClass());
                        return null;
                    }

                    float[][] tokens = ((float[][][]) val)[0];
                    int hidden = tokens[0].length;

                    float[] pooled = new float[hidden];
                    for (float[] tok : tokens) {
                        for (int j = 0; j < hidden; j++) pooled[j] += tok[j];
                    }
                    for (int j = 0; j < hidden; j++) pooled[j] /= tokens.length;

                    normalizeInplace(pooled);
                    return pooled;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "embed() failed: " + e.getMessage(), e);
            return null;
        }
    }

    private void normalizeInplace(float[] v) {
        double sum = 0;
        for (float x : v) sum += x * x;
        double norm = Math.sqrt(sum) + 1e-12;
        for (int i = 0; i < v.length; i++) v[i] = (float) (v[i] / norm);
    }

    private float cosine(float[] a, float[] b) {
        float dot = 0;
        for (int i = 0; i < a.length; i++) dot += a[i] * b[i];
        return dot;
    }



    /** Lexical score with simple weighting + contradiction penalty */
    private float lexicalScore(String query, String chunk) {
        if (query == null || chunk == null) return 0f;

        String[] qTokens = query.toLowerCase().split("\\W+");
        String[] cTokens = chunk.toLowerCase().split("\\W+");

        Set<String> qset = new HashSet<>();
        Set<String> cset = new HashSet<>();

        for (String t : qTokens) if (!t.isEmpty() && !STOPWORDS.contains(t)) qset.add(t);
        for (String t : cTokens) if (!t.isEmpty() && !STOPWORDS.contains(t)) cset.add(t);

        if (qset.isEmpty()) return 0f;

        float score = 0f;
        for (String t : qset) {
            if (cset.contains(t)) {
                score += (1f + (1f / (0.5f + t.length())));
            }
        }

        score /= Math.max(1, qset.size());

        for (String t : qset) {
            String opp = CONTRADICTIONS.get(t);
            if (opp != null && cset.contains(opp)) {
                score *= 0.35f;
            }
        }

        return score;
    }

    /** Main retrieval pipeline **/
    public List<Chunk> retrieve(String query, int k) {
        float[] qvec = embed(query);
        return retrieve(query, qvec, k);
    }

    /** Main retrieval pipeline with caller-provided embedding */
    public List<Chunk> retrieve(String query, float[] queryEmbedding, int k) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "--------------------------------------------------");
            Log.d(TAG, "RAG QUERY = " + query);
            Log.d(TAG, "DB size    = " + vecDB.length);
            Log.d(TAG, "--------------------------------------------------");
        }

        float[] qvec = queryEmbedding;
        if (qvec == null) {
            Log.e(TAG, "❌ retrieve() queryEmbedding is NULL!");
            return Collections.emptyList();
        }

        int requestedK = k > 0 ? k : RETURN_TOPK;

        class Scored {
            int idx;
            float dense;
            float lex;
            float combined;
            Scored(int i,float d){ idx=i; dense=d; }
        }

        int denseCandidateLimit = Math.min(DENSE_CANDIDATES, vecDB.length);
        if (denseCandidateLimit == 0) return Collections.emptyList();

        PriorityQueue<Scored> denseTop = new PriorityQueue<>(
                denseCandidateLimit,
                Comparator.comparingDouble(s -> s.dense)
        );

        for (int i = 0; i < vecDB.length; i++) {
            Scored scored = new Scored(i, cosine(qvec, vecDB[i]));
            if (denseTop.size() < denseCandidateLimit) {
                denseTop.offer(scored);
            } else if (denseTop.peek() != null && scored.dense > denseTop.peek().dense) {
                denseTop.poll();
                denseTop.offer(scored);
            }
        }

        List<Scored> top = new ArrayList<>(denseTop);
        top.sort((a, b) -> Float.compare(b.dense, a.dense));

        for (Scored s : top) {
            String txt = chunksDB.get(s.idx).text;
            s.lex = lexicalScore(query, txt);
            s.combined = DENSE_WEIGHT * s.dense + LEX_WEIGHT * s.lex;
        }

        top.sort((a, b) -> Float.compare(b.combined, a.combined));

        int retK = Math.min(requestedK, top.size());
        List<Chunk> out = new ArrayList<>(retK);

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "---- FINAL TOP " + retK + " RESULTS ----------------------------");
        }

        for (int i = 0; i < retK; i++) {
            Scored s = top.get(i);
            Chunk c = chunksDB.get(s.idx);

            if (BuildConfig.DEBUG) {
                Log.d(TAG,
                        "#" + i +
                                " | idx=" + s.idx +
                                " | seq=" + c.seq +
                                " | dense=" + s.dense +
                                " | lex=" + s.lex +
                                " | combined=" + s.combined +
                                "\nTEXT:\n" + c.text +
                                "\n----------------------------------------------------------------");
            }
            out.add(new Chunk(
                    c.id,
                    c.text,
                    c.sourceFilename,
                    c.seq,
                    s.combined
            ));
        }

        return out;
    }
}
