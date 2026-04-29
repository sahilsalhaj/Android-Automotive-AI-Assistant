package com.renault.edge.reno;

import static androidx.core.content.ContextCompat.getSystemService;

import com.google.mediapipe.tasks.genai.llminference.LlmInference;
import com.google.mediapipe.tasks.genai.llminference.LlmInference.Backend;
import com.google.mediapipe.tasks.genai.llminference.LlmInference.LlmInferenceOptions;
// *** REQUIRED FOR SAMPLING PARAMETERS ***
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession;
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession.LlmInferenceSessionOptions;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Log;
import java.io.File;
import com.google.mediapipe.tasks.genai.llminference.ProgressListener;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

public class LlmRunner implements LlmEngine{

    private static final String TAG = "Reno";

    private static String MODEL_SOURCE_PATH = "";
    // Model filename in app's private directory  
    private static final String MODEL_FILENAME = "gemma3-1b-it-int4.task"; //int4 quantized model
    //private static final String MODEL_FILENAME = "gemma-4-E2B-it-web.task";

    
    // SharedPreferences key for persisting model cache location
    private static final String PREFS_NAME = "llm_model_prefs";
    private static final String KEY_CACHED_MODEL_PATH = "cached_model_path";
    private static final String KEY_CACHED_MODEL_SIZE = "cached_model_size";

    // Retry configuration for first-time model loading
    private static final int MAX_INIT_RETRIES = 5;
    private static final long INITIAL_RETRY_DELAY_MS = 3000;  // 3 seconds
    private static final long MAX_RETRY_DELAY_MS = 30000;     // 30 seconds
    // Minimum valid model file size (100 KB) — a real .task file is hundreds of MB
    private static final long MIN_MODEL_FILE_SIZE = 100 * 1024;
    
    // Cache timeout: 30 days in milliseconds
    private static final long CACHE_VALIDITY_MS = 30L * 24L * 60L * 60L * 1000L;

    private LlmInference llmInference = null;
    private LlmInferenceSession llmInferenceSession = null;
    private final Context context;
    private volatile boolean generationCancelled = false;

    // Status reporting
    public interface InitStatusListener {
        void onStatusUpdate(String message);
    }

    private InitStatusListener statusListener;

    private final java.util.concurrent.ExecutorService executor =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    
    // Track if initialization is already in progress
    private volatile boolean initInProgress = false;
    private volatile boolean initialized = false;


    public LlmRunner(Context context) {
        this.context = context;
    }
    
    /**
     * Check if LLM has been successfully initialized
     */
    public boolean isInitialized() {
        return initialized;
    }
    
    /**
     * Check if initialization is currently in progress
     */
    public boolean isInitInProgress() {
        return initInProgress;
    }

    public void setInitStatusListener(InitStatusListener listener) {
        this.statusListener = listener;
    }

    private void reportStatus(String msg) {
        Log.i(TAG, msg);
        if (statusListener != null) {
            statusListener.onStatusUpdate(msg);
        }
    }

    /**
     * Initializes the LLM engine and creates the inference session.
     * Includes retry logic for first-time boot when the model file may still be
     * copying to the SD card / /data/local/tmp.
     * Prioritizes app-private cached model over source paths.
     * MUST be called on a background thread.
     */
    public boolean initializeLlm(String llm_path) {
        // Prevent concurrent init attempts
        if (initInProgress) {
            Log.w(TAG, "LLM initialization already in progress, skipping duplicate init");
            return initialized;
        }
        
        initInProgress = true;
        
        try {
            MODEL_SOURCE_PATH = llm_path;
            Log.i(TAG, "Starting LLM initialization... source=" + MODEL_SOURCE_PATH);

            // STEP 1: Check if model is already cached and valid
            File cachedModel = new File(context.getFilesDir(), MODEL_FILENAME);
            if (isCachedModelValid(cachedModel)) {
                Log.i(TAG, "Using cached model: " + cachedModel.getAbsolutePath());
                return createLlmSession(cachedModel.getAbsolutePath());
            }

            // STEP 2: Try to find and use source model with retries
            String modelPath = null;
            long retryDelay = INITIAL_RETRY_DELAY_MS;

            for (int attempt = 1; attempt <= MAX_INIT_RETRIES; attempt++) {
                // Check if source .task file exists and is valid
                ModelFileStatus sourceStatus = checkModelFile(MODEL_SOURCE_PATH);

                if (sourceStatus == ModelFileStatus.NOT_FOUND) {
                    // If this is the last attempt, check cached model again or fail
                    if (attempt >= MAX_INIT_RETRIES) {
                        reportStatus("❌ Model file (.task) not found at: " + MODEL_SOURCE_PATH +
                                "\n\nTo use the offline Gemma model, please push it via:\n" +
                                "  adb push gemma3-1b-it-int4.task /data/local/tmp/llm/\n\n" +
                                "The file must be a valid MediaPipe .task model file.");
                        return false;
                    }
                    
                    reportStatus("⏳ Model file not found at " + MODEL_SOURCE_PATH +
                            ". Retrying in " + (retryDelay / 1000) + "s... " +
                            "(attempt " + attempt + "/" + MAX_INIT_RETRIES + ")");
                    try {
                        Thread.sleep(retryDelay);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                    retryDelay = Math.min(retryDelay * 2, MAX_RETRY_DELAY_MS);
                    continue;
                }

                if (sourceStatus == ModelFileStatus.COPY_IN_PROGRESS) {
                    if (attempt < MAX_INIT_RETRIES) {
                        reportStatus("⏳ Model file appears to still be copying " +
                                "(file size is changing). Waiting " + (retryDelay / 1000) + "s... " +
                                "(attempt " + attempt + "/" + MAX_INIT_RETRIES + ")");
                        try {
                            Thread.sleep(retryDelay);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return false;
                        }
                        retryDelay = Math.min(retryDelay * 2, MAX_RETRY_DELAY_MS);
                        continue;
                    } else {
                        reportStatus("❌ Model file is still being copied after " +
                                MAX_INIT_RETRIES + " attempts. Please wait for the copy to finish " +
                                "and restart the app.");
                        return false;
                    }
                }

                if (sourceStatus == ModelFileStatus.TOO_SMALL) {
                    reportStatus("❌ Model file at " + MODEL_SOURCE_PATH +
                            " is too small to be a valid .task model. " +
                            "Expected size: hundreds of MB. " +
                            "Please ensure the complete file has been copied.");
                    return false;
                }

                if (sourceStatus == ModelFileStatus.NOT_READABLE) {
                    reportStatus("❌ Model file at " + MODEL_SOURCE_PATH +
                            " exists but cannot be read. Check file permissions.");
                    return false;
                }

                // File is valid → proceed to copy/use
                modelPath = getOrCopyModel();
                if (modelPath != null) {
                    break;
                }

                // Copy failed, retry
                if (attempt < MAX_INIT_RETRIES) {
                    reportStatus("⏳ Model copy failed. Retrying in " + (retryDelay / 1000) + "s...");
                    try {
                        Thread.sleep(retryDelay);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                    retryDelay = Math.min(retryDelay * 2, MAX_RETRY_DELAY_MS);
                }
            }

            if (modelPath == null) {
                reportStatus("❌ Failed to prepare model file after " + MAX_INIT_RETRIES + " attempts.");
                return false;
            }

            return createLlmSession(modelPath);
            
        } finally {
            initInProgress = false;
        }
    }
    
    /**
     * Helper method to create LLM session from a model path
     */
    private boolean createLlmSession(String modelPath) {
        Log.i(TAG, "Using model: " + modelPath);

        try {
            // --- PART 1: Initialize the Engine (LlmInference) ---
            LlmInferenceOptions.Builder engineOptionsBuilder = LlmInferenceOptions.builder()
                    .setModelPath(modelPath)
                    .setPreferredBackend(Backend.CPU);

            llmInference = LlmInference.createFromOptions(context, engineOptionsBuilder.build());

            // --- PART 2: Create the Session (LlmInferenceSession) ---
            LlmInferenceSessionOptions.Builder sessionOptionsBuilder = LlmInferenceSessionOptions.builder()
                    .setTopK(50)
                    .setTemperature(0.1f);

            llmInferenceSession = LlmInferenceSession.createFromOptions(
                    llmInference,
                    sessionOptionsBuilder.build()
            );

            reportStatus("✅ LLM Initialized successfully.");
            initialized = true;
            return true;

        } catch (Exception e) {
            Log.e(TAG, "Critical Error initializing LLM: " + e.getMessage(), e);
            llmInference = null;
            llmInferenceSession = null;
            initialized = false;
            return false;
        }
    }
    
    /**
     * Check if cached model is valid and ready to use
     */
    private boolean isCachedModelValid(File cachedModelFile) {
        if (!cachedModelFile.exists()) {
            return false;
        }
        
        if (!cachedModelFile.canRead()) {
            Log.w(TAG, "Cached model exists but is not readable");
            return false;
        }
        
        long cachedSize = cachedModelFile.length();
        if (cachedSize < MIN_MODEL_FILE_SIZE) {
            Log.w(TAG, "Cached model file is too small: " + cachedSize + " bytes");
            return false;
        }
        
        // Verify integrity using SharedPreferences
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long savedSize = prefs.getLong(KEY_CACHED_MODEL_SIZE, -1);
        
        if (savedSize == cachedSize) {
            Log.i(TAG, "Cached model verified (size match: " + (cachedSize / (1024 * 1024)) + " MB)");
            return true;
        }
        
        Log.w(TAG, "Cached model size mismatch (saved=" + savedSize + ", actual=" + cachedSize + ")");
        return false;
    }

    // =============================================
    //  MODEL FILE VALIDATION
    // =============================================

    private enum ModelFileStatus {
        OK,
        NOT_FOUND,
        TOO_SMALL,
        COPY_IN_PROGRESS,
        NOT_READABLE
    }

    /**
     * Check if a model file is valid and fully copied.
     * Detects copy-in-progress by sampling file size twice with a gap.
     */
    private ModelFileStatus checkModelFile(String path) {
        if (path == null || path.isEmpty()) {
            return ModelFileStatus.NOT_FOUND;
        }

        File file = new File(path);

        if (!file.exists()) {
            return ModelFileStatus.NOT_FOUND;
        }

        if (!file.canRead()) {
            return ModelFileStatus.NOT_READABLE;
        }

        long size1 = file.length();

        if (size1 < MIN_MODEL_FILE_SIZE) {
            return ModelFileStatus.TOO_SMALL;
        }

        // Check if file is still being written (size changes within 2 seconds)
        try {
            Thread.sleep(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        long size2 = file.length();

        if (size2 != size1) {
            Log.w(TAG, "Model file size changed: " + size1 + " → " + size2 + " (still copying?)");
            return ModelFileStatus.COPY_IN_PROGRESS;
        }

        return ModelFileStatus.OK;
    }

    /**
     * Generates a response using the LlmInferenceSession.
     * MUST be run on a background thread.
     */
    // Inside LlmRunner.java
    public synchronized String generateResponse(String prompt) {
        if (llmInference == null) {
            return "Error: LLM not initialized.";
        }

        try {
            // ✅ Match async behavior exactly
            resetSession();

            // Send prompt
            llmInferenceSession.addQueryChunk(prompt);

            // Blocking generation
            String response = llmInferenceSession.generateResponse();

            return response;

        } catch (Exception e) {
            Log.e(TAG, "generateResponse failed: " + e.getMessage(), e);
            return "Error: " + e.getMessage();
        }
    }


    public void resetSession() {
        if (llmInference != null) {
            LlmInferenceSession.LlmInferenceSessionOptions opts =
                    LlmInferenceSession.LlmInferenceSessionOptions.builder()
                            .setTopK(50)
                            .setTemperature(0.1f)
                            .build();

            llmInferenceSession = LlmInferenceSession.createFromOptions(llmInference, opts);
        }
    }


    @Override
    public void generateResponseAsync(String prompt, ProgressListener<String> listener)
    {
        generationCancelled = false;  // Reset flag for new generation

        executor.execute(() -> {
            // Retry loop to handle "Previous invocation still processing" after cancellation
            int maxRetries = 3;
            for (int attempt = 1; attempt <= maxRetries; attempt++) {
                try {
                    resetSession();

                    // Send prompt
                    llmInferenceSession.addQueryChunk(prompt);

                    // Stream output with cancellation check
                    llmInferenceSession.generateResponseAsync(new ProgressListener<String>() {
                        @Override
                        public void run(String partialResult, boolean done) {
                            if (generationCancelled) {
                                // Swallow remaining tokens
                                return;
                            }
                            listener.run(partialResult, done);
                        }
                    });
                    return;  // Success, exit retry loop

                } catch (Exception e) {
                    String msg = e.getMessage() != null ? e.getMessage() : "";
                    if (msg.contains("Previous invocation still processing") && attempt < maxRetries) {
                        Log.w(TAG, "Session busy after cancel, retrying in 1s... (attempt " + attempt + ")");
                        try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                    } else {
                        Log.e(TAG, "generateResponseAsync failed: " + msg);
                        // Notify listener that generation failed so UI doesn't hang
                        listener.run("", true);
                        return;
                    }
                }
            }
        });
    }

    /**
     * Cancel in-progress generation.
     * Sets a flag so remaining tokens are swallowed, then resets the session
     * so the next query starts fresh.
     */
    @Override
    public void cancelGeneration() {
        if (generationCancelled) return;  // Already cancelled
        generationCancelled = true;
        Log.i(TAG, "⏹️ Generation cancelled by user");

        // Reset the session on the executor thread to abort token generation
        executor.execute(() -> {
            try {
                resetSession();
                Log.d(TAG, "Session reset after cancellation");
            } catch (Exception e) {
                Log.w(TAG, "Reset after cancel failed: " + e.getMessage());
            }
        });
    }






    /**
     * Clean up both the session and the engine.
     */
    @Override
    public void cleanup() {
        if (llmInferenceSession != null) {
            llmInferenceSession.close();
            llmInferenceSession = null;
        }
        if (llmInference != null) {
            llmInference.close();
            llmInference = null;
        }
        Log.i(TAG, "LLM resources cleaned up.");
    }
    
    /**
     * Gets the model from app's private directory, copying from source if needed.
     * Native MediaPipe code requires proper file context (app_data_file vs shell_data_file).
     *
     * Improved logic:
     *  - If already in private dir AND size matches source → use it (no re-copy)
     *  - If size mismatch → re-copy (source was updated)
     *  - If not in private dir → copy from source
     *  - Validates integrity after copy
     *  - Saves model metadata to SharedPreferences for future cache validation
     */
    private String getOrCopyModel() {
        // Target path in app's private files directory
        File privateModelFile = new File(context.getFilesDir(), MODEL_FILENAME);
        File sourceFile = new File(MODEL_SOURCE_PATH);
        
        // Check source exists
        if (!sourceFile.exists()) {
            Log.e(TAG, "Source model not found at: " + MODEL_SOURCE_PATH);
            reportStatus("❌ Model file not found.\n\n" +
                    "Please push the model file:\n" +
                    "  adb push gemma3-1b-it-int4.task /data/local/tmp/llm/\n\n" +
                    "Then restart the app.");
            return null;
        }

        if (!sourceFile.canRead()) {
            Log.e(TAG, "Source model not readable: " + MODEL_SOURCE_PATH);
            reportStatus("❌ Cannot read model file. Check permissions.");
            return null;
        }

        long sourceSize = sourceFile.length();

        // If already exists in private dir, check if it matches source size
        if (privateModelFile.exists() && privateModelFile.canRead()) {
            long privateSize = privateModelFile.length();
            
            if (privateSize == sourceSize && privateSize >= MIN_MODEL_FILE_SIZE) {
                Log.i(TAG, "Model already exists in private dir (size matches): " +
                        privateModelFile.getAbsolutePath() +
                        " (" + (privateSize / (1024 * 1024)) + " MB)");
                saveCacheMetadata(privateSize);
                return privateModelFile.getAbsolutePath();
            }
            
            // Size mismatch — source was probably updated, need to re-copy
            if (privateSize != sourceSize) {
                Log.w(TAG, "Model size mismatch: private=" + privateSize +
                        " source=" + sourceSize + ". Re-copying...");
                reportStatus("📦 Model file updated. Re-copying to app storage...");
                // Delete the old copy
                if (!privateModelFile.delete()) {
                    Log.w(TAG, "Failed to delete old model copy");
                }
            }
        }

        // Need to copy
        reportStatus("📦 Copying model (" + (sourceSize / (1024 * 1024)) + " MB) " +
                "to app storage. This may take a moment...");

        try {
            copyFile(sourceFile, privateModelFile);

            // Validate copy integrity (size check)
            long copiedSize = privateModelFile.length();
            if (copiedSize != sourceSize) {
                Log.e(TAG, "Copy integrity check failed: source=" + sourceSize +
                        " copied=" + copiedSize);
                privateModelFile.delete();
                reportStatus("❌ Model copy failed (incomplete). Please try again.");
                return null;
            }

            // Save cache metadata
            saveCacheMetadata(copiedSize);

            Log.i(TAG, "Model copied successfully to: " + privateModelFile.getAbsolutePath() +
                    " (" + (copiedSize / (1024 * 1024)) + " MB)");
            return privateModelFile.getAbsolutePath();

        } catch (IOException e) {
            Log.e(TAG, "Failed to copy model: " + e.getMessage(), e);
            // Clean up partial copy
            if (privateModelFile.exists()) {
                privateModelFile.delete();
            }
            reportStatus("❌ Failed to copy model: " + e.getMessage());
            return null;
        }
    }
    
    /**
     * Save model cache metadata to SharedPreferences
     */
    private void saveCacheMetadata(long modelSize) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            SharedPreferences.Editor editor = prefs.edit();
            editor.putLong(KEY_CACHED_MODEL_SIZE, modelSize);
            editor.putLong(KEY_CACHED_MODEL_PATH, System.currentTimeMillis());
            editor.apply();
            Log.d(TAG, "Cache metadata saved: size=" + modelSize);
        } catch (Exception e) {
            Log.w(TAG, "Failed to save cache metadata: " + e.getMessage());
        }
    }
    
    /**
     * Copies a file from source to destination.
     */
    private void copyFile(File source, File dest) throws IOException {
        try (InputStream in = new FileInputStream(source);
             OutputStream out = new FileOutputStream(dest)) {
            byte[] buffer = new byte[8192];
            int length;
            long total = 0;
            long fileSize = source.length();
            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
                total += length;
                if (total % (50 * 1024 * 1024) == 0) { // Log every 50MB
                    Log.i(TAG, "Copying model: " + (total / (1024 * 1024)) + "MB / " + (fileSize / (1024 * 1024)) + "MB");
                }
            }
        }
    }
}