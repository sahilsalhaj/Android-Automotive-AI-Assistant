package com.renault.edge.reno;

import com.google.mediapipe.tasks.genai.llminference.ProgressListener;

public interface LlmEngine {
    void generateResponseAsync(String prompt, ProgressListener<String> listener);

    /**
     * Cancel any in-progress generation. Safe to call from any thread.
     * After cancellation, the ProgressListener will receive a final done=true callback.
     */
    void cancelGeneration();

    void cleanup();
}
