package com.renault.edge.reno;

import android.content.Context;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.text.Normalizer;
import java.util.*;

/**
 * Improved version of your WordPieceTokenizer.
 * SAME FILE NAME. SAME CLASS NAME.
 *
 * Key upgrades:
 * - Unicode normalize + remove accents
 * - Pre-tokenize: split punctuation (hyphens, slashes, periods, commas, etc.)
 * - Greedy WordPiece longest-match (same algorithm, just more stable)
 * - Much lower UNK rate → MUCH better embeddings → better RAG.
 *
 * This stays light enough for Android and your SLM.
 */
public class WordPieceTokenizer {

    private Map<String, Integer> vocab = new HashMap<>();
    private int unkId = 100;
    private int clsId = 101;
    private int sepId = 102;

    public WordPieceTokenizer(Context ctx, String vocabAssetPath) {
        loadVocab(ctx, vocabAssetPath);
    }

    private void loadVocab(Context ctx, String filename) {
        try {
            BufferedReader br = new BufferedReader(
                    new InputStreamReader(ctx.getAssets().open(filename))
            );

            String line;
            int index = 0;
            while ((line = br.readLine()) != null) {
                String token = line.trim();
                vocab.put(token, index++);
            }
            br.close();

            if (vocab.containsKey("[UNK]")) unkId = vocab.get("[UNK]");
            if (vocab.containsKey("[CLS]")) clsId = vocab.get("[CLS]");
            if (vocab.containsKey("[SEP]")) sepId = vocab.get("[SEP]");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** MAIN ENTRY: tokenize string → long[] token IDs */
    public long[] tokenize(String text) {

        if (text == null) text = "";

        // --- Step 1: Normalize + strip accents ---
        text = stripAccents(text);

        // --- Step 2: Lowercase ---
        text = text.toLowerCase(Locale.ROOT).trim();

        // --- Step 3: Pre-tokenize: split punctuation into separate tokens ---
        List<String> pt = pretokenize(text);

        // --- Step 4: WordPiece each token ---
        List<Long> ids = new ArrayList<>();
        ids.add((long) clsId);

        for (String tok : pt) {
            ids.addAll(wordpiece(tok));
        }

        ids.add((long) sepId);

        long[] arr = new long[ids.size()];
        for (int i = 0; i < ids.size(); i++) arr[i] = ids.get(i);

        return arr;
    }

    /** Normalize → remove accents */
    private String stripAccents(String s) {
        String norm = Normalizer.normalize(s, Normalizer.Form.NFKD);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < norm.length(); i++) {
            char c = norm.charAt(i);
            if (Character.getType(c) != Character.NON_SPACING_MARK) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Pre-tokenizer: split punctuation, keep them as standalone tokens */
    private List<String> pretokenize(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        for (char c : text.toCharArray()) {

            if (Character.isWhitespace(c)) {
                if (current.length() > 0) {
                    out.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }

            if (Character.isLetterOrDigit(c) || c == '_') {
                current.append(c);
            } else {
                // flush current word
                if (current.length() > 0) {
                    out.add(current.toString());
                    current.setLength(0);
                }
                // punctuation/hyphen/slash are separate tokens
                out.add(String.valueOf(c));
            }
        }

        if (current.length() > 0) out.add(current.toString());
        return out;
    }

    /** Greedy WordPiece longest-match */
    private List<Long> wordpiece(String token) {

        List<Long> out = new ArrayList<>();

        // Direct hit
        if (vocab.containsKey(token)) {
            out.add((long) vocab.get(token));
            return out;
        }

        int start = 0;
        boolean bad = false;

        while (start < token.length()) {
            int end = token.length();
            String sub = null;

            while (start < end) {
                String piece = token.substring(start, end);
                if (start > 0) piece = "##" + piece;

                if (vocab.containsKey(piece)) {
                    sub = piece;
                    break;
                }
                end -= 1;
            }

            if (sub == null) {
                bad = true;
                break;
            }

            out.add((long) vocab.get(sub));
            start = end;
        }

        if (bad) {
            out.clear();
            out.add((long) unkId);
        }

        return out;
    }
}
