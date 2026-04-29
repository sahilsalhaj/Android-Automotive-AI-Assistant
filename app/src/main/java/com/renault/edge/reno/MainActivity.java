package com.renault.edge.reno;

import android.Manifest;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.car.Car;
import android.car.VehiclePropertyIds;
import android.car.hardware.CarPropertyConfig;
import android.car.hardware.CarPropertyValue;
import android.car.hardware.property.CarPropertyManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.mediapipe.tasks.genai.llminference.ProgressListener;
import com.spotify.integration.SpotifyConfig;
import com.spotify.integration.SpotifyIntentBuilder;
import com.spotify.integration.SpotifyMediaBrowserPlayer;
import com.spotify.integration.SpotifyRemoteController;

import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.SpeechRecognizer;
import android.speech.ModelDownloadListener;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.noties.markwon.Markwon;

public class MainActivity extends BaseActivity {

    private static final int REQUEST_PERMISSIONS_CODE = 200;
    private static final String TAG = "Reno";
    private static final String ROUTER_TAG = "RenoRouter";
    private static final String VOICE_TAG = "RenoVoice";
    private static final String PERSONALIZATION_PREFS = "assistant_personalization";
    private static final String PREF_USER_NAME = "user_name";
    private static final String PREF_ASSISTANT_PERSONALITY = "assistant_personality";
    private static final String PREF_ASSISTANT_THEME_ID = "assistant_theme_id";
    private static final String PREF_ONBOARDING_COMPLETED = "onboarding_completed";
    private static final String PERSONALITY_QUIRKY = "quirky";
    private static final String PERSONALITY_PROFESSIONAL = "professional";
    private static final String PERSONALITY_FRIENDLY = "friendly";
    private static final String THEME_ID_OCEAN = "ocean_blue";
    private static final String THEME_ID_MIDNIGHT = "midnight";
    private static final String THEME_ID_GLACIER = "glacier";
    private static final String FOLLOW_UP_ROUTE_NONE = "NONE";
    private static final String FOLLOW_UP_ROUTE_SERVICE_RSA = "SERVICE_RSA";
    private static final boolean SHOW_PERSONALIZATION_UI = true;
    private static final int ONBOARDING_MAX_VOICE_ATTEMPTS = 2;
    private static final long ONBOARDING_THEME_PREVIEW_GAP_MS = 1000L;
    private static final long ONBOARDING_THEME_SELECTION_DELAY_MS = 420L;
    private static final long OFFLINE_COMPLETE_SILENCE_MS = 1200L;
    private static final long OFFLINE_POSSIBLY_COMPLETE_SILENCE_MS = 700L;
    private static final long OFFLINE_MINIMUM_SPEECH_MS = 600L;
// ===============================
// HVAC AREA DEFINITIONS (VERIFIED)
// ===============================
    private static final int HVAC_AREA_DRIVER = 68;
    private static final int HVAC_AREA_PASSENGER = 49;
    private static final float HVAC_TEMP_MIN_C = 16.0f;
    private static final float HVAC_TEMP_MAX_C = 26.0f;
    private static final float TEMP_QUERY_MIN_C = 10.0f;
    private static final float TEMP_QUERY_MAX_C = 35.0f;
    private static final String IGNITE_QUIZ_PACKAGE = "com.renault.ignite.ivi";

    private static String llm_path = "/data/local/tmp/llm/gemma3-1b-it-int4.task";
    //private static String llm_path = "/data/local/tmp/llm/gemma-4-E2B-it-web.task";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicLong sarvamOutputTurnCounter = new AtomicLong(0);
    private final Object assistantAudioFilesLock = new Object();
    private final List<File> activeAssistantAudioFiles = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private LlmRunner llmRunner;
    private Runnable thinkingRunnable;
    private RetrieverVector retrieverVector;
    private OnlineLlm onlineLlm;
    private OnlineLlm serviceOnlineLlm;
    // Car API for VHAL control
    private CarPropertyManager carPropertyManager;
    private ImageButton voiceBtn;
    private View voicePulseInner;
    private View voicePulseOuter;
    private AnimatorSet voicePulseAnimator;
    private LinearLayout chatContainer;
    private ScrollView chatScroll;
    private TextView aiStreamingBubble;
    private VoiceRecorder voiceRecorder;
    private SarvamSpeechService sarvamSpeechService;
    private AudioReplyPlayer audioReplyPlayer;
    private OfflineAssistantTtsPlayer offlineAssistantTtsPlayer;
    private Markwon markwon;
    private ImageView wifiStatusIcon;
    private com.airbnb.lottie.LottieAnimationView idleStateImage;
    private com.airbnb.lottie.LottieAnimationView speakingStateImage;
    private com.airbnb.lottie.LottieAnimationView thinkingStateImage;
    private ImageButton personalizationButton;
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;
    private Car car;
    private boolean isWaitingForFirstToken = false;
    // Unified intent classifier (embedding-based, replaces IntentClassifier + SmartActionDetector)
    private UnifiedIntentClassifier unifiedClassifier;
    // Pending action confirmation state
    private UnifiedIntentClassifier.IntentResult pendingAction = null;
    private boolean isWaitingForConfirmation = false;
    // Spotify playback controller
    private SpotifyRemoteController spotifyController;
    // MediaBrowser-based Spotify player (for Spotify Automotive / AAOS)
    private SpotifyMediaBrowserPlayer spotifyMediaBrowserPlayer;
    // Active generation tracking (for cancellation)
    private volatile LlmEngine activeGeneratingEngine = null;
    private volatile boolean generationCancelled = false;
    private volatile String replyLanguageCode = SarvamSpeechService.ENGLISH_LANGUAGE_CODE;
    private volatile boolean sarvamPipelineCancelled = false;
    private volatile boolean isOfflineMode = false;
    private AlertDialog offlineModeDialog = null;
    private android.speech.SpeechRecognizer offlineSpeechRecognizer;
    private volatile boolean offlineSpeechModelReady = false;
    private volatile boolean offlineSpeechDownloadRequested = false;
    private volatile boolean isOfflineListening = false;
    /** Tracks the AI "Listening…" bubble so offline partial results can update it in-place. */
    private TextView offlineListeningBubbleText = null;
    private View offlineListeningBubbleView = null;
    // ===============================
    //  LIFECYCLE
    // ===============================
    // ===============================
    //  RAG USER CHAT PROMPT
    // ===============================
    private boolean isWaitingForQuizConfirmation = false;
    private String personalizedUserName = "";
    private String assistantPersonality = PERSONALITY_FRIENDLY;
    private String assistantThemeId = THEME_ID_OCEAN;
    private String activeFollowUpRoute = FOLLOW_UP_ROUTE_NONE;
    private boolean pendingAudioPermissionRequest = false;
    private boolean onboardingLaunchEvaluated = false;
    private AlertDialog onboardingDialog;
    private View onboardingDialogView;
    private MaterialCardView onboardingRootCard;
    private MaterialCardView onboardingNameSectionCard;
    private MaterialCardView onboardingPersonalitySectionCard;
    private MaterialCardView onboardingAppearanceSectionCard;
    private TextInputEditText onboardingNameInput;
    private MaterialButtonToggleGroup onboardingPersonalityGroup;
    private TextView onboardingPersonalityDescription;
    private TextView onboardingVoiceStatus;
    private View onboardingVoiceStatusRow;
    private MaterialButton onboardingRetryVoiceButton;
    private MaterialButton onboardingCancelButton;
    private MaterialButton onboardingPrimaryButton;
    private TextView onboardingFooter;
    private MaterialCardView onboardingThemeOceanCard;
    private MaterialCardView onboardingThemeNightCard;
    private MaterialCardView onboardingThemeGlacierCard;
    private OnboardingStep onboardingStep;
    private boolean onboardingThemePreviewRunning = false;
    private boolean onboardingWaitingForVoiceResult = false;
    private int onboardingVoiceAttemptCount = 0;
    private Runnable onboardingAutoAdvanceRunnable;
    private boolean initialWelcomeShown = false;

    private enum OnboardingStep {
        NAME,
        STYLE,
        THEME
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.content_main);

        // Initialize topbar elements
        wifiStatusIcon = findViewById(R.id.wifiStatusIcon);
        idleStateImage = findViewById(R.id.idleStateImage);
        speakingStateImage = findViewById(R.id.speakingStateImage);
        thinkingStateImage = findViewById(R.id.thinkingStateImage);

        // Load persisted theme color from SharedPreferences
        ThemeManager.getInstance().init(this);
        // Reapply the current theme to the view tree without persisting a
        // "saved" selection on every cold start. Otherwise first-launch
        // onboarding gets skipped because the default theme looks persisted.
        reapplyCurrentTheme();

        personalizationButton = findViewById(R.id.personalizationButton);
        connectivityManager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        final StorageManager storageManager = (StorageManager) getSystemService(Context.STORAGE_SERVICE);
        loadAssistantPersonalization();

        if (personalizationButton != null) {
            personalizationButton.setOnClickListener(v -> {
                if (SHOW_PERSONALIZATION_UI) {
                    showPersonalizationDialog();
                }
            });
        }
        updatePersonalizationUiVisibility();

        // Move heavy file-system scanning off the UI thread so the first frame
        // renders immediately while the LLM model path is resolved in background.
        executor.execute(() -> {
            List<StorageVolume> volumes = storageManager.getStorageVolumes();
            for (StorageVolume volume : volumes) {
                File root = volume.getDirectory();
                if (root != null && root.exists()
                        && Environment.MEDIA_MOUNTED.equals(volume.getState())) {
                    printAllFiles(root, 0);
                }
            }
            ensureLlmPath();
        });

        // initial state
        updateNetworkDot(isInternetAvailable());
        isOfflineMode = !isInternetAvailable();

        // live updates (Automotive-safe)
        networkCallback = new ConnectivityManager.NetworkCallback() {

            @Override
            public void onAvailable(Network network) {
                Log.d(TAG, "[NET] Internet AVAILABLE");
                isOfflineMode = false;
                dismissOfflineModeDialog();
                updateNetworkDot(true);
                prepareOfflineSpeechModelIfNeeded(false);
            }

            @Override
            public void onLost(Network network) {
                Log.d(TAG, "[NET] Internet LOST");
                isOfflineMode = true;
                showOfflineModePopup();
                updateNetworkDot(false);
            }
        };

        connectivityManager.registerDefaultNetworkCallback(networkCallback);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getWindow().setBackgroundBlurRadius(50);
        }


        retrieverVector = new RetrieverVector(this);
        markwon = Markwon.create(this);

        // Initialize unified intent classifier on background thread
        // (pre-computes embeddings for all 280+ example phrases)
        unifiedClassifier = new UnifiedIntentClassifier(this, retrieverVector);
        executor.execute(() -> {
            retrieverVector = new RetrieverVector(this);
            markwon = Markwon.create(this);
            unifiedClassifier.init();
            Log.i(TAG, "UnifiedIntentClassifier ready");
        });

        voiceBtn = findViewById(R.id.voice_button);
        voicePulseInner = findViewById(R.id.voicePulseInner);
        voicePulseOuter = findViewById(R.id.voicePulseOuter);


        chatContainer = findViewById(R.id.chatContainer);
        chatScroll = findViewById(R.id.chatScroll);
        aiStreamingBubble = null;

        setUiEnabled(true);

        initializeVoiceStack();
        requestPermissions();
        prepareOfflineSpeechModelIfNeeded(false);

        onlineLlm = OnlineLlm.forGeneralAssistant();
        serviceOnlineLlm = OnlineLlm.forServiceSupport();

        // Initialize Spotify integration
        SpotifyConfig spotifyConfig = new SpotifyConfig.Builder().setClientId(BuildConfig.SPOTIFY_CLIENT_ID).setRedirectUri(BuildConfig.SPOTIFY_REDIRECT_URI).setAccessToken(BuildConfig.SPOTIFY_ACCESS_TOKEN).build();
        spotifyController = new SpotifyRemoteController(this, spotifyConfig);
        spotifyController.logDiagnostics();
        spotifyMediaBrowserPlayer = new SpotifyMediaBrowserPlayer(this);

        // Initialize Car API and register property callbacks
        car = Car.createCar(this);

        carPropertyManager = (CarPropertyManager) car.getCarManager(Car.PROPERTY_SERVICE);

// ===============================
// HVAC_TEMPERATURE_SET detection test (READ-ONLY)
// ===============================
        try {
            int propId = VehiclePropertyIds.HVAC_TEMPERATURE_SET;

            CarPropertyConfig<?> tempConfig = carPropertyManager.getCarPropertyConfig(propId);

            if (tempConfig == null) {
                Log.e(TAG, "HVAC_TEMPERATURE_SET NOT supported (config is null)");
            } else {
                Log.d(TAG, "HVAC_TEMPERATURE_SET supported");
                Log.d(TAG, "AreaIds: " + java.util.Arrays.toString(tempConfig.getAreaIds()));

                for (int areaId : tempConfig.getAreaIds()) {
                    try {
                        float temp = carPropertyManager.getFloatProperty(propId, areaId);
                        Log.d(TAG, "HVAC_TEMPERATURE_SET areaId=" + areaId + " value=" + temp);
                    } catch (Exception e) {
                        Log.e(TAG, "Failed to read temp for areaId=" + areaId, e);
                    }
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "HVAC_TEMPERATURE_SET detection failed", e);
        }

        CarPropertyManager.CarPropertyEventCallback callback = new CarPropertyManager.CarPropertyEventCallback() {

            @Override
            public void onChangeEvent(CarPropertyValue carPropertyValue) {
                int propId = carPropertyValue.getPropertyId();

                if (propId == android.car.VehiclePropertyIds.PERF_VEHICLE_SPEED) {
                    float speed = (float) carPropertyValue.getValue();
                    //Log.d(TAG, "Speed changed: " + speed);
                }

                // HVAC_AC_ON property callback
                if (propId == android.car.VehiclePropertyIds.HVAC_AC_ON) {
                    boolean acOn = (boolean) carPropertyValue.getValue();
                    Log.d(TAG, "HVAC_AC_ON changed: " + acOn + " (areaId: " + carPropertyValue.getAreaId() + ")");
                }
            }

            @Override
            public void onErrorEvent(int propId, int zone) {
                Log.e(TAG, "Error for prop: " + propId + ", zone: " + zone);
            }

            @Override
            public void onErrorEvent(int propertyId, int areaId, int errorCode) {
                Log.e(TAG, "Error for prop: " + propertyId + ", areaId: " + areaId + ", errorCode: " + errorCode);
            }
        };


        // Register callback for HVAC_AC_ON property - check if property is available first
        try {
            int hvacAcOnId = android.car.VehiclePropertyIds.HVAC_AC_ON;
            android.car.hardware.CarPropertyConfig<?> config = carPropertyManager.getCarPropertyConfig(hvacAcOnId);

            if (config != null) {
                Log.d(TAG, "HVAC_AC_ON property found! AreaIds: " + config.getAreaIds().length);
                for (int areaId : config.getAreaIds()) {
                    Log.d(TAG, "  AreaId: 0x" + Integer.toHexString(areaId));
                }

                boolean registered = carPropertyManager.registerCallback(callback, hvacAcOnId, CarPropertyManager.SENSOR_RATE_ONCHANGE);

                if (registered) {
                    Log.d(TAG, "Successfully registered callback for HVAC_AC_ON");
                } else {
                    Log.e(TAG, "registerCallback returned false for HVAC_AC_ON - check permissions");
                }
            } else {
                Log.e(TAG, "HVAC_AC_ON property is not available on this vehicle");
            }
        } catch (SecurityException se) {
            Log.e(TAG, "Permission denied for HVAC_AC_ON: " + se.getMessage());
        } catch (Exception e) {
            Log.e(TAG, "Failed to register callback for HVAC_AC_ON: " + e.getMessage(), e);
        }

        // Register callback for PERF_VEHICLE_SPEED property
        try {
            int speedId = android.car.VehiclePropertyIds.PERF_VEHICLE_SPEED;
            android.car.hardware.CarPropertyConfig<?> speedConfig = carPropertyManager.getCarPropertyConfig(speedId);

            if (speedConfig != null) {
                Log.d(TAG, "PERF_VEHICLE_SPEED property found!");

                boolean registered = carPropertyManager.registerCallback(callback, speedId, CarPropertyManager.SENSOR_RATE_ONCHANGE);

                if (registered) {
                    Log.d(TAG, "Successfully registered callback for PERF_VEHICLE_SPEED");
                } else {
                    Log.e(TAG, "registerCallback returned false for PERF_VEHICLE_SPEED - check permissions");
                }
            } else {
                Log.e(TAG, "PERF_VEHICLE_SPEED property is not available on this vehicle");
            }
        } catch (SecurityException se) {
            Log.e(TAG, "Permission denied for PERF_VEHICLE_SPEED: " + se.getMessage());
        } catch (Exception e) {
            Log.e(TAG, "Failed to register callback for PERF_VEHICLE_SPEED: " + e.getMessage(), e);
        }

    }

    private void printAllFiles(File dir, int depth) {
        if (dir == null || !dir.exists()) return;

        File[] files;

        try {
            files = dir.listFiles();
        } catch (Exception e) {
            Log.e(TAG, "Permission denied: " + dir.getAbsolutePath());
            return;
        }

        if (files == null) {
            Log.e(TAG, "listFiles returned NULL: " + dir.getAbsolutePath());
            return;
        }

        for (File file : files) {

            String indent = new String(new char[depth]).replace("\0", "  ");

            Log.d(TAG, indent + file.getAbsolutePath());

            if (file.isDirectory()) {
                //printAllFiles(file, depth + 1);
            } else if (file.isFile() && file.getName().endsWith(".task")) {
                // Validate the file is a real model (not just any .task file)
                if (file.length() > 100 * 1024) {  // at least 100 KB
                    llm_path = file.getAbsolutePath();
                    Log.i(TAG, "LLM .task file found: " + llm_path + " (size: " + (file.length() / (1024 * 1024)) + " MB)");
                } else {
                    Log.w(TAG, "Skipping small .task file: " + file.getAbsolutePath() + " (size: " + file.length() + " bytes)");
                }
            }
        }
    }

    /**
     * Improved LLM path discovery with better error handling and SELinux awareness.
     * Priority order:
     * 1. Explicitly specified path
     * 2. Mounted storage volumes (app-accessible)
     * 3. Default /data/local/tmp location
     * 4. Recursive search with depth limit
     */
    private void ensureLlmPath() {
        // If printAllFiles already found a valid .task file, use it
        File currentPath = new File(llm_path);
        if (currentPath.exists() && currentPath.length() > 100 * 1024) {
            Log.i(TAG, "LLM path confirmed: " + llm_path);
            return;
        }

        // Try the default path first (most reliable)
        String defaultPath = "/data/local/tmp/llm/gemma3-1b-it-int4.task";
        //String defaultPath= "/data/local/tmp/llm/gemma-4-E2B-it-web.task";

        File defaultFile = new File(defaultPath);
        
        if (tryAccessFile(defaultFile)) {
            llm_path = defaultPath;
            Log.i(TAG, "Using default LLM path: " + llm_path);
            return;
        }

        // Search for any .task file in /data/local/tmp (with permission handling)
        File tmpDir = new File("/data/local/tmp");
        if (tmpDir.exists() && tmpDir.isDirectory()) {
            try {
                searchForTaskFiles(tmpDir, 0);
                if (new File(llm_path).exists()) {
                    Log.i(TAG, "Found .task file: " + llm_path);
                    return;
                }
            } catch (SecurityException se) {
                Log.w(TAG, "SELinux/permission denied accessing /data/local/tmp: " + se.getMessage());
            } catch (Exception e) {
                Log.w(TAG, "Error searching /data/local/tmp: " + e.getMessage());
            }
        }

        // If still not found, log warning but don't fail
        currentPath = new File(llm_path);
        if (!currentPath.exists()) {
            Log.w(TAG, "⚠️ No .task model file found. " +
                    "Offline mode will not work until model is pushed via adb.\n" +
                    "Expected at: " + defaultPath + "\n" +
                    "Or push to any mounted storage volume root.");
        }
    }
    
    /**
     * Try to access a file safely, handling permission errors gracefully
     */
    private boolean tryAccessFile(File file) {
        try {
            return file.exists() && file.canRead() && file.length() > 100 * 1024;
        } catch (SecurityException e) {
            Log.d(TAG, "Access denied for " + file.getAbsolutePath() + ": " + e.getMessage());
            return false;
        } catch (Exception e) {
            Log.d(TAG, "Cannot access " + file.getAbsolutePath() + ": " + e.getMessage());
            return false;
        }
    }

    private void searchForTaskFiles(File dir, int depth) {
        if (dir == null || !dir.exists() || depth > 3) return;

        try {
            File[] files = dir.listFiles();
            if (files == null) return;

            for (File file : files) {
                if (file.isFile() && file.getName().endsWith(".task") && file.length() > 100 * 1024) {
                    llm_path = file.getAbsolutePath();
                    Log.i(TAG, "Found .task file in /data/local/tmp: " + llm_path);
                    return;
                } else if (file.isDirectory()) {
                    searchForTaskFiles(file, depth + 1);
                }
            }
        } catch (SecurityException e) {
            Log.w(TAG, "SELinux denied directory access: " + dir.getAbsolutePath());
        } catch (Exception e) {
            Log.w(TAG, "Cannot search: " + dir.getAbsolutePath() + " - " + e.getMessage());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        voiceBtn.setOnClickListener(v -> onVoiceButtonPressed());

        // Connect to Spotify App Remote (IPC, no app switch)
        if (spotifyController != null) {
            spotifyController.connect();
        }
    }

    private void sendIgniteQuizIntent() {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage(IGNITE_QUIZ_PACKAGE);
            if (intent == null) {
                intent = new Intent(Intent.ACTION_MAIN);
                intent.addCategory(Intent.CATEGORY_LAUNCHER);
                intent.setPackage(IGNITE_QUIZ_PACKAGE);
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            startActivity(intent);

        } catch (Exception e) {
            Log.e(TAG, "Failed to open Ignite quiz app", e);
            addAiMessage("❌ No quiz app found.");
        }
    }


    @Override
    protected void onPause() {
        super.onPause();
        if (spotifyController != null) {
            spotifyController.disconnect();
        }
    }


    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (spotifyController != null) {
            spotifyController.handleNewIntent(intent);
        }
    }

    // ===============================
    //  PERMISSIONS & INIT
    // ===============================

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == SpotifyRemoteController.AUTH_REQUEST_CODE && spotifyController != null) {
            spotifyController.handleAuthResponse(resultCode, data);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (connectivityManager != null && networkCallback != null) {
            connectivityManager.unregisterNetworkCallback(networkCallback);
        }

        // Clean up offline speech recognizer
        destroyOfflineSpeechRecognizer();
        offlineListeningBubbleText = null;
        offlineListeningBubbleView = null;
        // Dismiss offline popup if showing
        if (offlineModeDialog != null) {
            try { offlineModeDialog.dismiss(); } catch (Exception ignored) {}
            offlineModeDialog = null;
        }
        if (onboardingDialog != null) {
            try { onboardingDialog.dismiss(); } catch (Exception ignored) {}
            onboardingDialog = null;
        }
        cancelOnboardingAutoAdvance();
        mainHandler.removeCallbacksAndMessages(null);

        if (voiceRecorder != null) {
            voiceRecorder.release();
        }
        if (audioReplyPlayer != null) {
            audioReplyPlayer.stop();
        }
        if (offlineAssistantTtsPlayer != null) {
            offlineAssistantTtsPlayer.shutdown();
        }
        if (sarvamSpeechService != null) {
            sarvamSpeechService.cancelAll();
        }
        deleteAllAssistantAudioFiles();
        if (llmRunner != null) llmRunner.cleanup();
        if (onlineLlm != null) onlineLlm.cleanup();
        if (serviceOnlineLlm != null) serviceOnlineLlm.cleanup();
        if (car != null) {
            car.disconnect();
        }
        if (spotifyController != null) {
            spotifyController.disconnect();
        }

        executor.shutdown();
    }

    private void setUiEnabled(boolean enabled) {
        voiceBtn.setEnabled(enabled);
    }

    private void initializeVoiceStack() {
        sarvamSpeechService = new SarvamSpeechService(this);
        voiceRecorder = new VoiceRecorder(this);
        audioReplyPlayer = new AudioReplyPlayer();
        offlineAssistantTtsPlayer = new OfflineAssistantTtsPlayer(this);
        updateVoiceButtonRecordingState(false);
    }

    private void initializeLlmRunner(String llm_path) {
        Log.e(TAG, "initializeLlmRunner++");
        
        // Allow retry if initialization failed but not currently in progress
        if (llmRunner != null) {
            if (llmRunner.isInitialized()) {
                Log.d(TAG, "LLM already initialized successfully");
                return;
            } else if (llmRunner.isInitInProgress()) {
                Log.d(TAG, "LLM initialization already in progress, skipping duplicate init");
                return;
            }
        }

        llmRunner = new LlmRunner(this);

        // Set up status listener so user gets real-time updates during init
        llmRunner.setInitStatusListener(message -> {
            // Log status updates but don't show them in chat — keep UI clean
            Log.d(TAG, "[LLM Init] " + message);
        });

        Log.e(TAG, "initializeLlmRunner++ 1");
        executor.execute(() -> {
            try {
                boolean success = llmRunner.initializeLlm(llm_path);
                runOnUiThread(() -> {
                    if (success) {
                        setUiEnabled(true);
                        clearFollowUpRoute();
                        if (onlineLlm != null) {
                            onlineLlm.resetGeneralAssistantSession();
                        }
                        maybeShowInitialWelcome();
                    } else {
                        // Provide user-friendly error message
                        File taskFile = new File(llm_path);
                        if (!taskFile.exists()) {
                            addAiMessage("❌ **Model file not found!**\n\n" + 
                                    "The Gemma model (.task file) was not found at:\n" + 
                                    "`" + llm_path + "`\n\n" + 
                                    "**To fix this:**\n" + 
                                    "1. Connect via ADB\n" + 
                                    "2. Create directory: `adb shell mkdir -p /data/local/tmp/llm`\n" +
                                    "3. Push model: `adb push gemma3-1b-it-int4.task /data/local/tmp/llm/`\n" + 
                                    "4. Restart the app\n\n" + 
                                    "Online mode is still available if internet is connected.");
                        } else if (taskFile.length() < 100 * 1024) {
                            addAiMessage("❌ **Model file is corrupted or incomplete!**\n\n" + 
                                    "The file at `" + llm_path + "` is too small (" + (taskFile.length() / 1024) + " KB).\n" +
                                    "A valid model should be hundreds of MB.\n\n" + 
                                    "Please re-push the complete model file.");
                        } else {
                            addAiMessage("❌ **Model failed to load.** Check logs for details.\n" + 
                                    "Online mode is still available if internet is connected.\n\n" +
                                    "Tap the mic to try voice commands anyway.");
                        }
                        // Enable UI for online-only mode
                        setUiEnabled(true);
                    }
                });
            } catch (UnsatisfiedLinkError e) {
                Log.e(TAG, "Native library not found: " + e.getMessage());
                runOnUiThread(() -> {
                    addAiMessage("⚠️ **LLM native library not available.**\n" + 
                            "VHAL callbacks still active.\n" + 
                            "Online mode is available if internet is connected.");
                    setUiEnabled(true);
                });
            } catch (Exception e) {
                Log.e(TAG, "LLM initialization error: " + e.getMessage(), e);
                runOnUiThread(() -> {
                    addAiMessage("⚠️ **LLM failed to initialize.**\n" + 
                            "VHAL callbacks still active.\n" + 
                            "Online mode is available if internet is connected.");
                    setUiEnabled(true);
                });
            }
        });
    }
    
    /**
     * Allow user to manually retry LLM initialization from UI
     */
    public void retryLlmInitialization() {
        Log.i(TAG, "User initiated LLM re-initialization");
        if (llmRunner != null && !llmRunner.isInitInProgress()) {
            llmRunner = null;  // Force fresh initialization
            initializeLlmRunner(llm_path);
        } else {
            Log.w(TAG, "Cannot retry: LLM already initializing or null runner");
        }
    }

    private void requestPermissions() {
        List<String> perms = new ArrayList<>();
        Log.e(TAG, "requestPermissions++");
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.RECORD_AUDIO);
            Log.e(TAG, "requestPermissions++ 1");
        }

        if (!perms.isEmpty()) {
            pendingAudioPermissionRequest = true;
            ActivityCompat.requestPermissions(this, perms.toArray(new String[0]), REQUEST_PERMISSIONS_CODE);
            Log.e(TAG, "requestPermissions++ 2");
        } else {
            pendingAudioPermissionRequest = false;
            Log.e(TAG, "requestPermissions++ 3");
            maybeShowInitialWelcome();
            initializeLlmRunner(llm_path);
            maybeStartFirstLaunchOnboarding();
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, @NonNull String[] p, @NonNull int[] g) {
        super.onRequestPermissionsResult(req, p, g);
        if (req == REQUEST_PERMISSIONS_CODE) {
            pendingAudioPermissionRequest = false;
            for (int x : g) {
                if (x != PackageManager.PERMISSION_GRANTED) {
                    Snackbar.make(findViewById(android.R.id.content), "Permissions denied.", Snackbar.LENGTH_LONG).show();
                    maybeStartFirstLaunchOnboarding();
                    return;
                }
            }
            Log.e(TAG, "requestPermissions++ 4");
            maybeShowInitialWelcome();
            initializeLlmRunner(llm_path);
            maybeStartFirstLaunchOnboarding();
        }
    }

    private void onVoiceButtonPressed() {
        // ── OFFLINE PATH (completely independent of VoiceRecorder / Sarvam) ──
        if (!isInternetAvailable()) {
            // Toggle: if already listening offline, cancel
            if (isOfflineListening) {
                Log.i(VOICE_TAG, "Voice button tapped while offline listening. Cancelling.");
                cancelOfflineVoiceCapture();
                return;
            }
            // Stop any in-progress generation / audio playback (skip Sarvam cleanup)
            stopOfflineGenerationAndAudio();
            Log.i(VOICE_TAG, "[Offline] No internet — using Android offline SpeechRecognizer");
            startOfflineVoiceCapture();
            return;
        }

        // ── ONLINE PATH (uses VoiceRecorder → Sarvam cloud STT pipeline) ──
        if (voiceRecorder == null) {
            addAiMessage("⚠️ Voice recording is not ready yet.");
            return;
        }

        // Handle stopping an active recording
        if (voiceRecorder.isRecording()) {
            Log.i(VOICE_TAG, "Voice button tapped while recording. Finishing capture.");
            playRecordingBeep(false);
            voiceRecorder.stop();
            return;
        }
        // In case the offline listener was still alive (e.g. network just came back)
        if (isOfflineListening) {
            cancelOfflineVoiceCapture();
        }

        stopSpeakingAndGeneration();
        startOfflineVoiceCapture();
    }

    /**
     * Lightweight cleanup for offline mode.
     * Stops LLM generation and audio playback WITHOUT touching Sarvam cloud services
     * or the online VoiceRecorder — none of those are relevant offline.
     */
    private void stopOfflineGenerationAndAudio() {
        sarvamPipelineCancelled = true;
        sarvamOutputTurnCounter.incrementAndGet();
        updateVoiceButtonRecordingState(false);

        // Cancel offline speech recognizer if still active
        if (isOfflineListening) {
            cancelOfflineVoiceCapture();
        }

        if (audioReplyPlayer != null) {
            audioReplyPlayer.stop();
        }
        if (offlineAssistantTtsPlayer != null) {
            offlineAssistantTtsPlayer.stop();
        }

        deleteAllAssistantAudioFiles();
        pauseSpotifyPlayback();

        // Cancel LLM generation
        generationCancelled = true;
        LlmEngine engine = activeGeneratingEngine;
        if (engine != null) {
            Log.i(TAG, "⏹️ Cancelling active LLM generation (offline)");
            engine.cancelGeneration();
            activeGeneratingEngine = null;
        }
    }

    private void startVoiceCapture() {
        sarvamPipelineCancelled = false;
        updateVoiceButtonRecordingState(true);
        playRecordingBeep(true);

        voiceRecorder.start(new VoiceRecorder.Callback() {
            @Override
            public void onRecordingStarted(File outputFile) {
                Log.i(VOICE_TAG, "Recorder armed. file=" + outputFile.getAbsolutePath());
            }

            @Override
            public void onSpeechStarted() {
                Log.i(VOICE_TAG, "Voice recording active.");
            }

            @Override
            public void onRecordingFinished(File outputFile, String mimeType) {
                updateVoiceButtonRecordingState(false);
                executor.execute(() -> handleRecordedVoiceInput(outputFile, mimeType));
            }

            @Override
            public void onRecordingCancelled() {
                updateVoiceButtonRecordingState(false);
            }

            @Override
            public void onRecordingError(String message, Exception exception) {
                updateVoiceButtonRecordingState(false);
                Log.e(VOICE_TAG, message, exception);
                if (isOnboardingActive() && onboardingWaitingForVoiceResult) {
                    runOnUiThread(() -> handleOnboardingVoiceFailure("I couldn't start listening."));
                    return;
                }
                runOnUiThread(() -> addAiMessage("⚠️ " + message));
            }
        });
    }

    private void startVoiceCaptureForCurrentMode() {
        startOfflineVoiceCapture();
    }

    // ===============================
    //  OFFLINE VOICE CAPTURE
    //  Bypasses Sarvam cloud STT — uses Android's built-in SpeechRecognizer
    //  so that voice input works without internet. English only.
    // ===============================

    /**
     * Start offline voice capture using Android's built-in SpeechRecognizer.
     * This is COMPLETELY INDEPENDENT of VoiceRecorder / Sarvam cloud STT.
     * Google's SpeechRecognizer handles audio capture, silence detection, and
     * speech-to-text entirely on its own — we just receive text back.
     * Must be called on the main (UI) thread.
     */
    private void startOfflineVoiceCapture() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Log.w(VOICE_TAG, "[Offline] SpeechRecognizer not available on this device");
            addAiMessage("⚠️ Offline speech recognition is not available on this device.");
            return;
        }

        destroyOfflineSpeechRecognizer();

        try {
            offlineSpeechRecognizer = createPreferredOfflineSpeechRecognizer();
        } catch (Exception e) {
            Log.e(VOICE_TAG, "[Offline] Failed to create SpeechRecognizer", e);
            addAiMessage("⚠️ Offline speech recognition could not be started.");
            return;
        }

        offlineSpeechRecognizer.setRecognitionListener(new RecognitionListener() {

            @Override public void onReadyForSpeech(Bundle params) {
                Log.i(VOICE_TAG, "[Offline] SpeechRecognizer ready for speech");
            }

            @Override public void onBeginningOfSpeech() {
                Log.i(VOICE_TAG, "[Offline] User started speaking");
                // Keep the listening animation active while the user is talking.
                runOnUiThread(() -> setTopBarState(STATE_THINKING));
            }

            @Override
            public void onRmsChanged(float rmsdB) {
                // Optionally could drive mic animation intensity — no-op for now
            }

            @Override public void onBufferReceived(byte[] buffer) { /* no-op */ }

            @Override
            public void onEndOfSpeech() {
                Log.i(VOICE_TAG, "[Offline] User stopped speaking — waiting for recognition result");
                isOfflineListening = false;
                runOnUiThread(() -> {
                    updateVoiceButtonRecordingState(false);
                    playRecordingBeep(false);
                    // Show thinking state while recognizer processes the audio
                    setTopBarState(STATE_THINKING);
                    if (isOnboardingActive() && onboardingWaitingForVoiceResult) {
                        updateOnboardingVoiceStatus("Got it. Processing what I heard...", false);
                    }
                });
            }

            @Override
            public void onError(int error) {
                // Error 5 = ERROR_CLIENT: fired when we call cancel()/stopListening().
                // Expected after user-initiated cancellation — suppress it.
                if (error == SpeechRecognizer.ERROR_CLIENT) {
                    Log.d(VOICE_TAG, "[Offline] SpeechRecognizer client error (expected after cancel) — ignoring");
                    return;
                }

                isOfflineListening = false;
                destroyOfflineSpeechRecognizer();
                String errorMsg;
                switch (error) {
                    case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
                    case 13 /* ERROR_LANGUAGE_UNAVAILABLE */:
                        errorMsg = "Offline English speech isn't ready yet. Reconnect once so I can prepare it.";
                        prepareOfflineSpeechModelIfNeeded(false);
                        break;
                    case SpeechRecognizer.ERROR_NO_MATCH:
                        errorMsg = "I couldn't understand that. Please try again.";
                        break;
                    case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                        errorMsg = "I didn't hear anything. Please tap the mic and speak.";
                        break;
                    case SpeechRecognizer.ERROR_NETWORK:
                    case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                        errorMsg = "Offline speech recognition isn't ready yet. Reconnect once so I can finish the English speech setup.";
                        prepareOfflineSpeechModelIfNeeded(false);
                        break;
                    case SpeechRecognizer.ERROR_AUDIO:
                        errorMsg = "Could not capture audio. Please check microphone permissions.";
                        break;
                    default:
                        errorMsg = "Could not recognize speech (error " + error + "). Please try again.";
                        break;
                }
                Log.w(VOICE_TAG, "[Offline] SpeechRecognizer error: " + error);
                if (isOnboardingActive() && onboardingWaitingForVoiceResult) {
                    runOnUiThread(() -> handleOnboardingVoiceFailure(errorMsg));
                    return;
                }
                runOnUiThread(() -> {
                    updateVoiceButtonRecordingState(false);
                    setTopBarState(STATE_IDLE);
                    removeOfflineListeningBubble();
                    addAiMessage("⚠️ " + errorMsg);
                });
            }

            @Override
            public void onResults(Bundle results) {
                isOfflineListening = false;
                destroyOfflineSpeechRecognizer();
                runOnUiThread(() -> {
                    updateVoiceButtonRecordingState(false);
                    // Remove the "Listening…" / partial-results bubble
                    removeOfflineListeningBubble();
                });

                ArrayList<String> matches = results.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches == null || matches.isEmpty() || matches.get(0).trim().isEmpty()) {
                    Log.w(VOICE_TAG, "[Offline] No recognition results");
                    if (isOnboardingActive() && onboardingWaitingForVoiceResult) {
                        runOnUiThread(() -> handleOnboardingVoiceFailure("I couldn't understand that."));
                        return;
                    }
                    runOnUiThread(() -> {
                        setTopBarState(STATE_IDLE);
                        addAiMessage("⚠️ I couldn't understand that. Please try again.");
                    });
                    return;
                }

                String transcript = matches.get(0).trim();
                Log.i(VOICE_TAG, "[Offline] Recognized: \"" + transcript + "\"");

                // Force English in offline mode
                replyLanguageCode = SarvamSpeechService.ENGLISH_LANGUAGE_CODE;

                if (consumeOnboardingTranscriptIfNeeded(transcript)) {
                    return;
                }

                // Display what the user said
                runOnUiThread(() -> addUserMessage(transcript));

                generationCancelled = false;
                // Route to Gemma (local) — the normal routing pipeline handles offline engine selection
                executor.execute(() -> askUserQuestion(transcript));
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
                // Update the listening bubble in real-time so the user sees what they're saying
                ArrayList<String> partial = partialResults.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION);
                if (partial != null && !partial.isEmpty()) {
                    String partialText = partial.get(0).trim();
                    if (!partialText.isEmpty()) {
                        Log.d(VOICE_TAG, "[Offline] Partial: \"" + partialText + "\"");
                        runOnUiThread(() -> {
                            if (isOnboardingActive() && onboardingWaitingForVoiceResult) {
                                updateOnboardingVoiceStatus("Hearing: " + partialText, false);
                                return;
                            }
                            if (offlineListeningBubbleText != null) {
                                offlineListeningBubbleText.setText("🎙️ " + partialText);
                                scrollToBottom();
                            }
                        });
                    }
                }
            }

            @Override public void onEvent(int eventType, Bundle params) { /* no-op */ }
        });

        Intent recognizerIntent = buildVoiceRecognizerIntent(!isInternetAvailable());
        if (isInternetAvailable()) {
            startOfflineListening(recognizerIntent);
        } else {
            verifyOfflineSpeechSupportAndStart(recognizerIntent);
        }
    }

    private SpeechRecognizer createPreferredOfflineSpeechRecognizer() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            Log.i(VOICE_TAG, "[Offline] Using createOnDeviceSpeechRecognizer");
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
        }

        Log.i(VOICE_TAG, "[Offline] Falling back to standard createSpeechRecognizer");
        return SpeechRecognizer.createSpeechRecognizer(this);
    }

    private Intent buildVoiceRecognizerIntent(boolean preferOffline) {
        Intent recognizerIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,
                OfflineSpeechSupport.ENGLISH_LANGUAGE_TAG);
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline);
        recognizerIntent.putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                OFFLINE_COMPLETE_SILENCE_MS);
        recognizerIntent.putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                OFFLINE_POSSIBLY_COMPLETE_SILENCE_MS);
        recognizerIntent.putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                OFFLINE_MINIMUM_SPEECH_MS);
        return recognizerIntent;
    }

    private void verifyOfflineSpeechSupportAndStart(Intent recognizerIntent) {
        if (offlineSpeechRecognizer == null) {
            handleOfflineSpeechUnavailable("Offline speech recognition could not be started.");
            return;
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            startOfflineListening(recognizerIntent);
            return;
        }

        offlineSpeechRecognizer.checkRecognitionSupport(
                recognizerIntent,
                getMainExecutor(),
                new RecognitionSupportCallback() {
                    @Override
                    public void onSupportResult(RecognitionSupport support) {
                        OfflineSpeechSupport.Availability availability =
                                OfflineSpeechSupport.resolveAvailability(
                                        support.getInstalledOnDeviceLanguages(),
                                        support.getSupportedOnDeviceLanguages(),
                                        support.getPendingOnDeviceLanguages()
                                );
                        offlineSpeechModelReady =
                                availability == OfflineSpeechSupport.Availability.READY;
                        if (availability == OfflineSpeechSupport.Availability.READY
                                || availability == OfflineSpeechSupport.Availability.TRY_START) {
                            startOfflineListening(recognizerIntent);
                            return;
                        }
                        if (availability == OfflineSpeechSupport.Availability.DOWNLOADABLE) {
                            handleOfflineSpeechUnavailable(
                                    "Offline English speech isn't ready yet. Reconnect once so I can download the speech resources."
                            );
                            return;
                        }
                        if (availability == OfflineSpeechSupport.Availability.PENDING) {
                            handleOfflineSpeechUnavailable(
                                    "Offline English speech is still being prepared. Reconnect once to finish the download, then try again."
                            );
                            return;
                        }
                        handleOfflineSpeechUnavailable(
                                "Offline English speech isn't available on this device yet."
                        );
                    }

                    @Override
                    public void onError(int error) {
                        Log.w(VOICE_TAG,
                                "[Offline] checkRecognitionSupport failed, trying recognizer anyway. error=" + error);
                        startOfflineListening(recognizerIntent);
                    }
                });
    }

    private void startOfflineListening(Intent recognizerIntent) {
        if (offlineSpeechRecognizer == null) {
            handleOfflineSpeechUnavailable("Offline speech recognition could not be started.");
            return;
        }

        sarvamPipelineCancelled = false;
        isOfflineListening = true;
        updateVoiceButtonRecordingState(true);
        playRecordingBeep(true);

        runOnUiThread(() -> {
            setTopBarState(STATE_THINKING);
            removeOfflineListeningBubble();
            if (isOnboardingActive() && onboardingWaitingForVoiceResult) {
                updateOnboardingVoiceStatus("Listening offline...", false);
                return;
            }
            View bubble = getLayoutInflater().inflate(R.layout.bubble_ai, chatContainer, false);
            offlineListeningBubbleText = bubble.findViewById(R.id.ai_text);
            offlineListeningBubbleText.setText("Listening offline...");
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(5, 20, 5, 20);
            params.gravity = Gravity.START;
            bubble.setLayoutParams(params);
            chatContainer.addView(bubble);
            offlineListeningBubbleView = bubble;
            scrollToBottom();
        });

        try {
            offlineSpeechRecognizer.startListening(recognizerIntent);
            Log.i(VOICE_TAG, "[Offline] SpeechRecognizer started listening (English offline)");
        } catch (Exception e) {
            Log.e(VOICE_TAG, "[Offline] Failed to startListening", e);
            handleOfflineSpeechUnavailable("Offline speech recognition could not be started.");
        }
    }

    private void handleOfflineSpeechUnavailable(String message) {
        isOfflineListening = false;
        destroyOfflineSpeechRecognizer();
        if (isOnboardingActive() && onboardingWaitingForVoiceResult) {
            runOnUiThread(() -> handleOnboardingVoiceFailure(message));
            return;
        }
        runOnUiThread(() -> {
            updateVoiceButtonRecordingState(false);
            setTopBarState(STATE_IDLE);
            removeOfflineListeningBubble();
            addAiMessage("⚠️ " + message);
        });
    }

    /**
     * Remove the offline "Listening…" / partial-results bubble from the chat.
     * Must be called on the UI thread.
     */
    private void removeOfflineListeningBubble() {
        if (offlineListeningBubbleView != null) {
            chatContainer.removeView(offlineListeningBubbleView);
            offlineListeningBubbleView = null;
            offlineListeningBubbleText = null;
        }
    }

    private void prepareOfflineSpeechModelIfNeeded(boolean userInitiated) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        if (!isInternetAvailable() || !SpeechRecognizer.isRecognitionAvailable(this)) {
            return;
        }
        if (offlineSpeechModelReady || offlineSpeechDownloadRequested) {
            return;
        }

        final SpeechRecognizer recognizer;
        try {
            recognizer = createPreferredOfflineSpeechRecognizer();
        } catch (Exception e) {
            Log.w(VOICE_TAG, "[Offline] Unable to create recognizer for model preparation", e);
            return;
        }

        Intent recognizerIntent = buildVoiceRecognizerIntent(true);
        recognizer.checkRecognitionSupport(
                recognizerIntent,
                getMainExecutor(),
                new RecognitionSupportCallback() {
                    @Override
                    public void onSupportResult(RecognitionSupport support) {
                        OfflineSpeechSupport.Availability availability =
                                OfflineSpeechSupport.resolveAvailability(
                                        support.getInstalledOnDeviceLanguages(),
                                        support.getSupportedOnDeviceLanguages(),
                                        support.getPendingOnDeviceLanguages()
                                );
                        if (availability == OfflineSpeechSupport.Availability.READY
                                || availability == OfflineSpeechSupport.Availability.TRY_START) {
                            offlineSpeechModelReady = true;
                            offlineSpeechDownloadRequested = false;
                            destroySpeechRecognizerSafely(recognizer);
                            return;
                        }

                        if (availability == OfflineSpeechSupport.Availability.DOWNLOADABLE) {
                            offlineSpeechDownloadRequested = true;
                            requestOfflineSpeechModelDownload(recognizer, recognizerIntent, userInitiated);
                            return;
                        }

                        if (availability == OfflineSpeechSupport.Availability.PENDING) {
                            offlineSpeechModelReady = false;
                            offlineSpeechDownloadRequested = true;
                            destroySpeechRecognizerSafely(recognizer);
                            return;
                        }

                        offlineSpeechModelReady = false;
                        offlineSpeechDownloadRequested = false;
                        destroySpeechRecognizerSafely(recognizer);
                    }

                    @Override
                    public void onError(int error) {
                        Log.w(VOICE_TAG,
                                "[Offline] checkRecognitionSupport failed during preparation. error=" + error);
                        destroySpeechRecognizerSafely(recognizer);
                    }
                });
    }

    private void requestOfflineSpeechModelDownload(
            SpeechRecognizer recognizer,
            Intent recognizerIntent,
            boolean userInitiated
    ) {
        if (!isInternetAvailable()) {
            offlineSpeechDownloadRequested = false;
            destroySpeechRecognizerSafely(recognizer);
            if (userInitiated) {
                addAiMessage("⚠️ Offline English speech isn't ready yet. Reconnect once so I can download it.");
            }
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            recognizer.triggerModelDownload(
                    recognizerIntent,
                    getMainExecutor(),
                    new ModelDownloadListener() {
                        @Override
                        public void onProgress(int completedPercent) {
                            Log.i(VOICE_TAG, "[Offline] Speech model download progress=" + completedPercent + "%");
                        }

                        @Override
                        public void onSuccess() {
                            Log.i(VOICE_TAG, "[Offline] English speech model ready");
                            offlineSpeechModelReady = true;
                            offlineSpeechDownloadRequested = false;
                            destroySpeechRecognizerSafely(recognizer);
                        }

                        @Override
                        public void onScheduled() {
                            Log.i(VOICE_TAG, "[Offline] English speech model download scheduled");
                            offlineSpeechModelReady = false;
                            offlineSpeechDownloadRequested = true;
                            destroySpeechRecognizerSafely(recognizer);
                        }

                        @Override
                        public void onError(int error) {
                            Log.w(VOICE_TAG, "[Offline] English speech model download failed. error=" + error);
                            offlineSpeechModelReady = false;
                            offlineSpeechDownloadRequested = false;
                            destroySpeechRecognizerSafely(recognizer);
                        }
                    });
            return;
        }

        recognizer.triggerModelDownload(recognizerIntent);
        Log.i(VOICE_TAG, "[Offline] English speech model download requested");
        offlineSpeechModelReady = false;
        offlineSpeechDownloadRequested = true;
        destroySpeechRecognizerSafely(recognizer);
    }

    private void destroySpeechRecognizerSafely(SpeechRecognizer recognizer) {
        if (recognizer == null) {
            return;
        }
        try {
            recognizer.destroy();
        } catch (Exception ignored) {
        }
    }

    private void destroyOfflineSpeechRecognizer() {
        SpeechRecognizer recognizer = offlineSpeechRecognizer;
        offlineSpeechRecognizer = null;
        destroySpeechRecognizerSafely(recognizer);
    }

    /**
     * Cancel an active offline voice capture session.
     * Cleans up the SpeechRecognizer, UI state, and the listening bubble.
     */
    private void cancelOfflineVoiceCapture() {
        isOfflineListening = false;
        SpeechRecognizer recognizer = offlineSpeechRecognizer;
        offlineSpeechRecognizer = null;
        if (recognizer != null) {
            try {
                recognizer.stopListening();
                recognizer.cancel();
            } catch (Exception e) {
                Log.w(VOICE_TAG, "[Offline] Error cancelling SpeechRecognizer", e);
            } finally {
                destroySpeechRecognizerSafely(recognizer);
            }
        }
        updateVoiceButtonRecordingState(false);
        playRecordingBeep(false);
        setTopBarState(STATE_IDLE);
        runOnUiThread(this::removeOfflineListeningBubble);
    }

    private void handleRecordedVoiceInput(File audioFile, String mimeType) {
        long startedAt = SystemClock.elapsedRealtime();
        try {
            // OFFLINE GUARD: If internet dropped during recording, Sarvam cloud STT will fail.
            // Tell the user to tap mic again — the offline recognizer will be used next time.
            if (!isInternetAvailable()) {
                Log.w(VOICE_TAG, "[Offline] Internet lost after recording. Cannot call Sarvam STT.");
                runOnUiThread(() -> addAiMessage("📡 You went offline during recording.\n\nPlease tap the mic again — I'll use offline speech recognition (English only)."));
                return;
            }

            Log.i(VOICE_TAG, "Submitting recorded audio to Sarvam STT. file=" + audioFile.getAbsolutePath() + " mimeType=" + mimeType);

            SarvamSpeechService.SpeechToTextResult result = sarvamSpeechService.transcribeRecordedSpeech(audioFile, mimeType);

            if (sarvamPipelineCancelled) {
                Log.i(VOICE_TAG, "Voice pipeline cancelled after STT response");
                return;
            }

            String transcript = result.transcript == null ? "" : result.transcript.trim();
            if (transcript.isEmpty()) {
                if (consumeOnboardingTranscriptIfNeeded("")) {
                    return;
                }
                runOnUiThread(() -> addAiMessage("⚠️ I couldn't understand that. Please try again."));
                return;
            }

            String detectedLanguageCode = SarvamSpeechService.normalizeLanguageCode(result.languageCode);
            replyLanguageCode = SarvamSpeechService.resolveReplyLanguageCode(transcript, result.languageCode);
            long elapsedMs = SystemClock.elapsedRealtime() - startedAt;
            Log.i(VOICE_TAG, "Sarvam STT completed in " + elapsedMs + "ms. requestId=" + result.requestId + " detectedLanguage=" + detectedLanguageCode + " replyLanguage=" + replyLanguageCode + " transcript=" + transcript);

            if (consumeOnboardingTranscriptIfNeeded(transcript)) {
                return;
            }

            runOnUiThread(() -> {
                addUserMessage(transcript);
            });

            generationCancelled = false;
            askUserQuestion(transcript);
        } catch (Exception e) {
            if (sarvamPipelineCancelled) {
                Log.i(VOICE_TAG, "Voice input handling cancelled");
                return;
            }
            Log.e(VOICE_TAG, "Failed to process recorded speech", e);
            if (isOnboardingActive() && onboardingWaitingForVoiceResult) {
                runOnUiThread(() -> handleOnboardingVoiceFailure("I couldn't process that response."));
                return;
            }
            runOnUiThread(() -> addAiMessage("⚠️ I couldn't process the recorded audio. Please try again."));
        } finally {
            deleteAssistantAudioFile(audioFile);
        }
    }

    private void handleQuizConfirmationResponse(String response) {
        String r = normalizeConfirmationResponse(response);
        boolean isYes = isAffirmativeConfirmation(r);
        boolean isNo = isNegativeConfirmation(r);

        isWaitingForQuizConfirmation = false;

        if (isYes) {
            Log.d(TAG, "[Quiz] User confirmed Ignite quiz launch.");
            runOnUiThread(() -> {
                addAiMessage("Opening quiz.");
                sendIgniteQuizIntent();
            });
            speakActionMessage("Opening quiz.");
        } else if (isNo) {
            Log.d(TAG, "[Quiz] User declined Ignite quiz launch.");
            runOnUiThread(() -> addAiMessage("Alright, maybe later."));
            speakActionMessage("Alright, maybe later.");
        } else {
            Log.d(TAG, "[Quiz] Ambiguous quiz confirmation response, treating as no.");
            runOnUiThread(() -> addAiMessage("I'll take that as a no for now."));
            speakActionMessage("I'll take that as a no for now.");
        }
    }

    private String normalizeConfirmationResponse(String response) {
        return response == null ? "" : response.toLowerCase(Locale.ROOT).trim().replaceAll("[.,!?]+", "").trim();
    }

    private boolean isAffirmativeConfirmation(String r) {
        return r.equals("yes") || r.equals("yeah") || r.equals("yep") || r.equals("sure") || r.equals("ok") || r.equals("okay") || r.equals("do it") || r.equals("go ahead") || r.equals("please") || r.equals("y") || r.startsWith("yes") || r.startsWith("sure") || r.startsWith("go ahead") || r.startsWith("please do") || r.contains("yes") || r.contains("yeah") || r.contains("yep") || r.contains("sure") || r.contains("okay") || r.contains("go ahead") ||
                // Hindi / multilingual equivalents
                r.contains("\u0939\u093e\u0902") ||       // haan
                r.contains("\u0939\u093e\u0901") ||       // haan
                r.contains("\u0939\u093e") ||              // haa
                r.contains("\u091c\u0940") ||              // ji
                r.contains("\u091c\u0940 \u0939\u093e\u0902") ||  // ji haan
                r.contains("\u0905\u091a\u094d\u091b\u093e");     // accha
    }

    private boolean isNegativeConfirmation(String r) {
        return r.equals("no") || r.equals("nah") || r.equals("nope") || r.equals("cancel") || r.equals("never mind") || r.equals("skip") || r.equals("n") || r.startsWith("no") || r.startsWith("don't") || r.startsWith("cancel") || r.contains("\u0928\u0939\u0940\u0902") ||       // nahin
                r.contains("\u0928\u093e");                      // na
    }

    private void updateVoiceButtonRecordingState(boolean isRecording) {
        runOnUiThread(() -> {
            voiceBtn.setActivated(isRecording);
            voiceBtn.setAlpha(1.0f);
            voiceBtn.clearColorFilter();
            if (isRecording) {
                startVoicePulseAnimation();
                showListeningWave(true);  // Show listening wave
            } else {
                stopVoicePulseAnimation();
                showListeningWave(false);  // Hide listening wave
            }
        });
    }

    private void startVoicePulseAnimation() {
        if (voicePulseAnimator != null && voicePulseAnimator.isStarted()) {
            return;
        }

        preparePulseView(voicePulseInner);
        preparePulseView(voicePulseOuter);

        AnimatorSet innerPulse = createPulseAnimator(voicePulseInner, 0);
        AnimatorSet outerPulse = createPulseAnimator(voicePulseOuter, 450);

        voicePulseAnimator = new AnimatorSet();
        voicePulseAnimator.playTogether(innerPulse, outerPulse);
        voicePulseAnimator.start();
    }

    private void stopVoicePulseAnimation() {
        if (voicePulseAnimator != null) {
            voicePulseAnimator.cancel();
            voicePulseAnimator = null;
        }
        resetPulseView(voicePulseInner);
        resetPulseView(voicePulseOuter);
    }

    private void preparePulseView(View pulseView) {
        if (pulseView == null) {
            return;
        }
        pulseView.setVisibility(View.VISIBLE);
        pulseView.setAlpha(0f);
        pulseView.setScaleX(0.82f);
        pulseView.setScaleY(0.82f);
    }

    private AnimatorSet createPulseAnimator(View pulseView, long startDelayMs) {
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(pulseView, View.SCALE_X, 0.82f, 1.14f);
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(pulseView, View.SCALE_Y, 0.82f, 1.14f);
        ObjectAnimator alpha = ObjectAnimator.ofFloat(pulseView, View.ALPHA, 0.55f, 0f);

        for (ObjectAnimator animator : new ObjectAnimator[]{scaleX, scaleY, alpha}) {
            animator.setDuration(1400L);
            animator.setRepeatCount(ObjectAnimator.INFINITE);
            animator.setRepeatMode(ObjectAnimator.RESTART);
        }

        AnimatorSet pulseSet = new AnimatorSet();
        pulseSet.setStartDelay(startDelayMs);
        pulseSet.playTogether(scaleX, scaleY, alpha);
        return pulseSet;
    }

    private void resetPulseView(View pulseView) {
        if (pulseView == null) {
            return;
        }
        pulseView.animate().cancel();
        pulseView.setAlpha(0f);
        pulseView.setScaleX(0.82f);
        pulseView.setScaleY(0.82f);
        pulseView.setVisibility(View.INVISIBLE);
    }

    private void updatePersonalizationUiVisibility() {
        if (personalizationButton == null) {
            return;
        }
        personalizationButton.setVisibility(SHOW_PERSONALIZATION_UI ? View.VISIBLE : View.GONE);
        personalizationButton.setEnabled(SHOW_PERSONALIZATION_UI);
        personalizationButton.setClickable(SHOW_PERSONALIZATION_UI);
    }

    private void playRecordingBeep(boolean starting) {
        try {
            ToneGenerator toneGen = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80);
            if (starting) {
                toneGen.startTone(ToneGenerator.TONE_PROP_BEEP, 150);
            } else {
                toneGen.startTone(ToneGenerator.TONE_PROP_ACK, 150);
            }
            // Release after tone finishes
            voiceBtn.postDelayed(toneGen::release, 300);
        } catch (RuntimeException e) {
            Log.w(VOICE_TAG, "Failed to play recording beep", e);
        }
    }

    /**
     * Speak a short action/status message in the last detected user language.
     * Strips emojis/markdown so TTS receives clean text.
     */
    private void speakActionMessage(String message) {
        speakActionMessage(message, null);
    }

    private void speakActionMessage(String message, Runnable afterPlayback) {
        String clean = stripMarkdownForTts(message);
        if (clean.isEmpty()) {
            finishAssistantSpeech(afterPlayback);
            return;
        }
        speakAssistantResponseWithOfflineTts(clean, afterPlayback);
    }

    /**
     * Strip markdown formatting characters, emojis, and other non-speakable
     * tokens so that TTS reads clean, natural text.
     * Keeps the content for display (markdown looks good in chat bubbles)
     * but removes it before sending to the speech synthesiser.
     */
    private static String stripMarkdownForTts(String text) {
        if (text == null) return "";
        return text
                .replaceAll("[\\p{So}\\p{Cn}]", "")         // emojis & symbols
                .replaceAll("\\*+", "")                       // bold / italic markers (* or **)
                .replaceAll("#{1,6}\\s*", "")                 // heading markers (# ## ### …)
                .replaceAll("`{1,3}", "")                     // inline code / code fences
                .replaceAll("_\\(.*?\\)_", "")                // _(hint text)_
                .replaceAll("_", "")                          // remaining underscores
                .replaceAll("~{2}", "")                       // strikethrough ~~
                .replaceAll("\\[([^]]+)]\\([^)]+\\)", "$1")   // [link text](url) → link text
                .replaceAll("^\\s*[-*+]\\s+", "")             // list bullet prefixes
                .replaceAll("\\s{2,}", " ")                   // collapse whitespace
                .trim();
    }

    private void speakAssistantResponseWithOfflineTts(String response, Runnable afterPlayback) {
        String cleanResponse = stripMarkdownForTts(response);
        if (cleanResponse.isEmpty()) {
            finishAssistantSpeech(afterPlayback);
            return;
        }
        if (offlineAssistantTtsPlayer == null) {
            Log.w(VOICE_TAG, "Offline Android TTS is not ready");
            finishAssistantSpeech(afterPlayback);
            return;
        }

        AssistantTtsChunker chunker = new AssistantTtsChunker(true);
        List<String> speakableChunks = new ArrayList<>();
        speakableChunks.addAll(chunker.feed(cleanResponse));
        speakableChunks.addAll(chunker.flush());
        if (speakableChunks.isEmpty()) {
            finishAssistantSpeech(afterPlayback);
            return;
        }

        offlineAssistantTtsPlayer.speak(speakableChunks, true, () -> finishAssistantSpeech(afterPlayback));
    }

    private void speakAssistantChunkWithOfflineTts(String englishChunk) {
        if (englishChunk == null || englishChunk.trim().isEmpty()) {
            return;
        }
        if (offlineAssistantTtsPlayer == null) {
            return;
        }

        String cleanChunk = stripMarkdownForTts(englishChunk);
        if (cleanChunk.isEmpty()) {
            return;
        }

        List<String> speakableChunks = new ArrayList<>();
        speakableChunks.add(cleanChunk);
        offlineAssistantTtsPlayer.speak(speakableChunks, false, null);
    }

    private void speakAssistantResponseWithSarvam(String englishResponse, String targetLanguageCode) {
        speakAssistantResponseWithSarvam(englishResponse, targetLanguageCode, null);
    }

    private void speakAssistantResponseWithSarvam(String englishResponse, String targetLanguageCode, Runnable afterPlayback) {
        if (englishResponse == null || englishResponse.trim().isEmpty()) {
            Log.w(VOICE_TAG, "Skipping Sarvam playback because assistant response is empty");
            finishAssistantSpeech(afterPlayback);
            return;
        }

        // OFFLINE: skip Sarvam cloud TTS entirely — just run the callback
        if (isOfflineMode) {
            Log.d(VOICE_TAG, "[Offline] Skipping Sarvam TTS pipeline (no internet)");
            finishAssistantSpeech(afterPlayback);
            return;
        }

        final long turnId = beginSarvamOutputTurn(true);
        executor.execute(() -> {
            long startedAt = SystemClock.elapsedRealtime();
            try {
                String normalizedLanguage = SarvamSpeechService.normalizeLanguageCode(targetLanguageCode);
                Log.i(VOICE_TAG, "Starting Sarvam output pipeline. targetLanguage=" + normalizedLanguage + " responseLength=" + englishResponse.length());

                SarvamSpeechService.TranslationResult translationResult = sarvamSpeechService.translateAssistantResponse(englishResponse, normalizedLanguage);

                if (!isSarvamOutputTurnActive(turnId)) {
                    Log.i(VOICE_TAG, "Voice output cancelled after translation");
                    return;
                }

                SarvamSpeechService.SynthesizedAudio synthesizedAudio = sarvamSpeechService.synthesizeSpeech(translationResult.translatedText, normalizedLanguage);

                if (!isSarvamOutputTurnActive(turnId)) {
                    Log.i(VOICE_TAG, "Voice output cancelled after TTS generation");
                    deleteAssistantAudioFile(synthesizedAudio.audioFile);
                    return;
                }

                registerAssistantAudioFile(synthesizedAudio.audioFile);

                long elapsedMs = SystemClock.elapsedRealtime() - startedAt;
                Log.i(VOICE_TAG, "Sarvam output pipeline completed in " + elapsedMs + "ms. " + "translateRequestId=" + translationResult.requestId + " ttsRequestId=" + synthesizedAudio.requestId + " output=" + synthesizedAudio.audioFile.getAbsolutePath());

                runOnUiThread(() -> {
                    if (!isSarvamOutputTurnActive(turnId)) {
                        unregisterAssistantAudioFile(synthesizedAudio.audioFile);
                        deleteAssistantAudioFile(synthesizedAudio.audioFile);
                        return;
                    }
                    audioReplyPlayer.play(synthesizedAudio.audioFile, playbackCleanupListener(
                            synthesizedAudio.audioFile,
                            () -> finishAssistantSpeech(afterPlayback)
                    ));
                });
            } catch (Exception e) {
                if (!isSarvamOutputTurnActive(turnId)) {
                    Log.i(VOICE_TAG, "Voice output pipeline cancelled");
                    return;
                }
                Log.e(VOICE_TAG, "Failed in Sarvam output pipeline", e);
                finishAssistantSpeech(afterPlayback);
            }
        });
    }

    private void speakAssistantChunkWithSarvam(String englishChunk, String targetLanguageCode, long turnId, int chunkIndex) {
        if (englishChunk == null || englishChunk.trim().isEmpty()) {
            return;
        }

        // OFFLINE: skip Sarvam cloud TTS entirely
        if (isOfflineMode) {
            return;
        }

        // Strip markdown formatting so TTS doesn't say "star" for bold markers
        final String cleanChunk = stripMarkdownForTts(englishChunk);
        if (cleanChunk.isEmpty()) {
            return;
        }

        executor.execute(() -> {
            long startedAt = SystemClock.elapsedRealtime();
            try {
                if (!isSarvamOutputTurnActive(turnId)) {
                    return;
                }

                String normalizedLanguage = SarvamSpeechService.normalizeLanguageCode(targetLanguageCode);

                Log.i(VOICE_TAG, "Starting Sarvam streaming chunk. turnId=" + turnId + " chunkIndex=" + chunkIndex + " targetLanguage=" + normalizedLanguage + " textLength=" + cleanChunk.length());

                SarvamSpeechService.TranslationResult translationResult = sarvamSpeechService.translateAssistantResponse(cleanChunk, normalizedLanguage);

                if (!isSarvamOutputTurnActive(turnId)) {
                    Log.i(VOICE_TAG, "Streaming voice chunk cancelled after translation");
                    return;
                }

                SarvamSpeechService.SynthesizedAudio synthesizedAudio = sarvamSpeechService.synthesizeSpeech(translationResult.translatedText, normalizedLanguage);

                if (!isSarvamOutputTurnActive(turnId)) {
                    Log.i(VOICE_TAG, "Streaming voice chunk cancelled after TTS generation");
                    deleteAssistantAudioFile(synthesizedAudio.audioFile);
                    return;
                }

                registerAssistantAudioFile(synthesizedAudio.audioFile);

                long elapsedMs = SystemClock.elapsedRealtime() - startedAt;
                Log.i(VOICE_TAG, "Sarvam streaming chunk ready in " + elapsedMs + "ms. " + "turnId=" + turnId + " chunkIndex=" + chunkIndex + " translateRequestId=" + translationResult.requestId + " ttsRequestId=" + synthesizedAudio.requestId + " output=" + synthesizedAudio.audioFile.getAbsolutePath());

                runOnUiThread(() -> {
                    if (!isSarvamOutputTurnActive(turnId)) {
                        unregisterAssistantAudioFile(synthesizedAudio.audioFile);
                        deleteAssistantAudioFile(synthesizedAudio.audioFile);
                        return;
                    }
                    audioReplyPlayer.enqueue(synthesizedAudio.audioFile, playbackCleanupListener(synthesizedAudio.audioFile, null));
                });
            } catch (Exception e) {
                if (!isSarvamOutputTurnActive(turnId)) {
                    Log.i(VOICE_TAG, "Streaming voice chunk pipeline cancelled");
                    return;
                }
                Log.e(VOICE_TAG, "Failed in Sarvam streaming chunk pipeline", e);
            }
        });
    }

    private long beginSarvamOutputTurn(boolean stopCurrentPlayback) {
        sarvamPipelineCancelled = false;
        long turnId = sarvamOutputTurnCounter.incrementAndGet();
        if (stopCurrentPlayback && audioReplyPlayer != null) {
            if (sarvamSpeechService != null) {
                sarvamSpeechService.cancelAll();
            }
            runOnUiThread(() -> {
                audioReplyPlayer.stop();
                deleteAllAssistantAudioFiles();
            });
        }
        return turnId;
    }

    private boolean isSarvamOutputTurnActive(long turnId) {
        return turnId == sarvamOutputTurnCounter.get() && !sarvamPipelineCancelled && !generationCancelled;
    }

    private AudioReplyPlayer.PlaybackListener playbackCleanupListener(File audioFile) {
        return playbackCleanupListener(audioFile, null);
    }

    private AudioReplyPlayer.PlaybackListener playbackCleanupListener(File audioFile, Runnable afterPlayback) {
        return new AudioReplyPlayer.PlaybackListener() {
            @Override
            public void onPlaybackCompleted() {
                unregisterAssistantAudioFile(audioFile);
                deleteAssistantAudioFile(audioFile);
                runAfterPlayback(afterPlayback);
            }

            @Override
            public void onPlaybackError(Exception exception) {
                Log.e(VOICE_TAG, "Failed to play assistant audio", exception);
                unregisterAssistantAudioFile(audioFile);
                deleteAssistantAudioFile(audioFile);
                runAfterPlayback(afterPlayback);
            }
        };
    }

    private void finishAssistantSpeech(Runnable afterPlayback) {
        runOnUiThread(() -> {
            setTopBarState(STATE_IDLE);
            if (afterPlayback != null) {
                afterPlayback.run();
            }
        });
    }

    private void notifyOfflineSpeechQueueFinished() {
        if (offlineAssistantTtsPlayer == null) {
            finishAssistantSpeech(null);
            return;
        }
        offlineAssistantTtsPlayer.runWhenQueueDrained(() -> finishAssistantSpeech(null));
    }

    private void notifyOnlineSpeechQueueFinished() {
        if (audioReplyPlayer == null) {
            finishAssistantSpeech(null);
            return;
        }
        executor.execute(() -> runOnUiThread(() ->
                audioReplyPlayer.runWhenQueueDrained(() -> finishAssistantSpeech(null))
        ));
    }

    private void runAfterPlayback(Runnable afterPlayback) {
        if (afterPlayback == null) {
            return;
        }
        runOnUiThread(afterPlayback);
    }

    private void registerAssistantAudioFile(File file) {
        if (file == null) {
            return;
        }
        synchronized (assistantAudioFilesLock) {
            activeAssistantAudioFiles.add(file);
        }
    }

    private void unregisterAssistantAudioFile(File file) {
        if (file == null) {
            return;
        }
        synchronized (assistantAudioFilesLock) {
            activeAssistantAudioFiles.remove(file);
        }
    }

    private void deleteAllAssistantAudioFiles() {
        List<File> filesToDelete;
        synchronized (assistantAudioFilesLock) {
            filesToDelete = new ArrayList<>(activeAssistantAudioFiles);
            activeAssistantAudioFiles.clear();
        }
        for (File file : filesToDelete) {
            deleteAssistantAudioFile(file);
        }
    }

    // ===============================
    //  CHAT UI HELPERS
    // ===============================

    private void deleteAssistantAudioFile(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (!file.delete()) {
            Log.w(VOICE_TAG, "Unable to delete temporary audio file: " + file.getAbsolutePath());
        }
    }

    private void addUserMessage(String text) {
        View bubble = getLayoutInflater().inflate(R.layout.bubble_user, chatContainer, false);

        TextView tv = bubble.findViewById(R.id.user_text);
        tv.setText(text);

        // Sync stroke colour to the currently active theme
        ThemeUtils.applyTheme(bubble, ThemeManager.getInstance().getCurrentPrimaryColor());

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(5, 10, 5, 10);
        params.gravity = Gravity.END;
        bubble.setLayoutParams(params);

        chatContainer.addView(bubble);
        scrollToBottom();
    }

    private void startThinkingCycle() {
        final String[] messages = {"Understanding your request…", "Checking relevant information…", "Putting things together…", "Almost ready…"};

        thinkingRunnable = new Runnable() {
            int index = 0;
            long delay = 2000; // base delay

            @Override
            public void run() {
                if (!isWaitingForFirstToken || aiStreamingBubble == null) return;

                // Set current placeholder
                aiStreamingBubble.setText(messages[index]);

                // If this is the LAST message → stop scheduling
                if (index == messages.length - 1) {
                    return; // stays here until first token
                }

                // Move to next message
                index++;

                // Double the delay for the next one
                delay *= 2;

                aiStreamingBubble.postDelayed(this, delay);
            }
        };

        aiStreamingBubble.post(thinkingRunnable);
    }

    private void startAiStreamingBubble() {
        View bubble = getLayoutInflater().inflate(R.layout.bubble_ai, chatContainer, false);
        aiStreamingBubble = bubble.findViewById(R.id.ai_text);

        isWaitingForFirstToken = true;
        aiStreamingBubble.setText("");

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 10, 0, 10);
        params.gravity = Gravity.START;
        bubble.setLayoutParams(params);

        chatContainer.addView(bubble);
        scrollToBottom();

        // Show thinking state in top bar
        setTopBarState(STATE_THINKING);

        startThinkingCycle();
    }

    private void updateAiStreamingBubble(String chunk) {
        if (aiStreamingBubble == null) return;

        // stop thinking loop on first token
        if (isWaitingForFirstToken) {
            isWaitingForFirstToken = false;

            if (thinkingRunnable != null) {
                aiStreamingBubble.removeCallbacks(thinkingRunnable);
                thinkingRunnable = null;
            }

            aiStreamingBubble.setText("");

            // Return to idle state when AI starts responding
            setTopBarState(STATE_SPEAKING);
        }

        aiStreamingBubble.append(chunk);
        scrollToBottom();
    }

    private void addAiMessage(String text) {
        View bubble = getLayoutInflater().inflate(R.layout.bubble_ai, chatContainer, false);

        TextView aiTextView = bubble.findViewById(R.id.ai_text);
        markwon.setMarkdown(aiTextView, text);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(5, 20, 5, 20);
        params.gravity = Gravity.START;
        bubble.setLayoutParams(params);

        chatContainer.addView(bubble);
        scrollToBottom();
    }

    private void loadAssistantPersonalization() {
        SharedPreferences prefs = getSharedPreferences(PERSONALIZATION_PREFS, MODE_PRIVATE);
        personalizedUserName = prefs.getString(PREF_USER_NAME, "");
        assistantPersonality = normalizeAssistantPersonality(
                prefs.getString(PREF_ASSISTANT_PERSONALITY, PERSONALITY_FRIENDLY)
        );
        assistantThemeId = normalizeThemeId(
                prefs.getString(
                        PREF_ASSISTANT_THEME_ID,
                        themeIdForColor(ThemeManager.getInstance().getCurrentPrimaryColor())
                )
        );
    }

    private SharedPreferences getPersonalizationPrefs() {
        return getSharedPreferences(PERSONALIZATION_PREFS, MODE_PRIVATE);
    }

    private boolean hasAnySavedPersonalization() {
        SharedPreferences prefs = getPersonalizationPrefs();
        return prefs.contains(PREF_USER_NAME)
                || prefs.contains(PREF_ASSISTANT_PERSONALITY)
                || prefs.contains(PREF_ASSISTANT_THEME_ID)
                || prefs.getBoolean(PREF_ONBOARDING_COMPLETED, false)
                || ThemeManager.getInstance().hasPersistedPrimaryColor();
    }

    private boolean shouldShowFirstLaunchOnboarding() {
        return !hasAnySavedPersonalization();
    }

    private void maybeShowInitialWelcome() {
        if (initialWelcomeShown || shouldShowFirstLaunchOnboarding()) {
            return;
        }
        initialWelcomeShown = true;
        String welcomeMessage = personalizedUserName.isEmpty()
                ? "Hey, I'm your Sarathee! How can I help you today?"
                : "Hey " + personalizedUserName + ", I'm Sarathee! How can I help you today?";
        addAiMessage(welcomeMessage);
        speakAssistantResponseWithOfflineTts(welcomeMessage, null);
    }

    private void maybeStartFirstLaunchOnboarding() {
        if (onboardingLaunchEvaluated || pendingAudioPermissionRequest) {
            return;
        }
        onboardingLaunchEvaluated = true;
        if (!shouldShowFirstLaunchOnboarding()) {
            return;
        }
        mainHandler.postDelayed(this::showFirstLaunchOnboardingDialog, 280L);
    }

    private boolean hasRecordAudioPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void persistAssistantPersonalization(String userName,
                                                 String personality,
                                                 String themeId,
                                                 boolean markOnboardingComplete) {
        String normalizedName = normalizeUserName(userName);
        String normalizedPersonality = normalizeAssistantPersonality(personality);
        String normalizedThemeId = normalizeThemeId(themeId);

        personalizedUserName = normalizedName;
        assistantPersonality = normalizedPersonality;
        assistantThemeId = normalizedThemeId;

        SharedPreferences.Editor editor = getPersonalizationPrefs().edit();
        editor.putString(PREF_USER_NAME, normalizedName);
        editor.putString(PREF_ASSISTANT_PERSONALITY, normalizedPersonality);
        editor.putString(PREF_ASSISTANT_THEME_ID, normalizedThemeId);
        if (markOnboardingComplete) {
            editor.putBoolean(PREF_ONBOARDING_COMPLETED, true);
        }
        editor.apply();

        ThemeManager.getInstance().applyPrimaryColor(themeColorForId(normalizedThemeId));
    }

    private int themeColorForId(String themeId) {
        switch (normalizeThemeId(themeId)) {
            case THEME_ID_MIDNIGHT:
                return ThemeManager.PALETTE_NIGHT;
            case THEME_ID_GLACIER:
                return ThemeManager.PALETTE_CYAN;
            case THEME_ID_OCEAN:
            default:
                return ThemeManager.PALETTE_OCEAN;
        }
    }

    private String themeIdForColor(int color) {
        if (color == ThemeManager.PALETTE_NIGHT) {
            return THEME_ID_MIDNIGHT;
        }
        if (color == ThemeManager.PALETTE_CYAN) {
            return THEME_ID_GLACIER;
        }
        return THEME_ID_OCEAN;
    }

    private String themeTitleForId(String themeId) {
        switch (normalizeThemeId(themeId)) {
            case THEME_ID_MIDNIGHT:
                return "Midnight";
            case THEME_ID_GLACIER:
                return "Glacier";
            case THEME_ID_OCEAN:
            default:
                return "Ocean Blue";
        }
    }

    private String normalizeThemeId(String themeId) {
        if (THEME_ID_MIDNIGHT.equals(themeId) || THEME_ID_GLACIER.equals(themeId)) {
            return themeId;
        }
        return THEME_ID_OCEAN;
    }

    private void applyTransientThemePreview(int accentColor) {
        ThemeUtils.applyTheme(getWindow().getDecorView().getRootView(), accentColor);
        if (onboardingDialogView != null) {
            applyPersonalizationDialogTheme(onboardingDialogView, accentColor);
        }
    }

    private void showPersonalizationDialog() {
        if (!SHOW_PERSONALIZATION_UI) {
            return;
        }

        View dialogView = LayoutInflater.from(this)
                .inflate(R.layout.dialog_personalization, chatContainer, false);
        MaterialCardView rootCard = dialogView.findViewById(R.id.personalizationRootCard);
        MaterialCardView nameSectionCard = dialogView.findViewById(R.id.nameSectionCard);
        MaterialCardView personalitySectionCard = dialogView.findViewById(R.id.personalitySectionCard);
        MaterialCardView appearanceSectionCard = dialogView.findViewById(R.id.appearanceSectionCard);
        TextInputEditText nameInput = dialogView.findViewById(R.id.nameInput);
        MaterialButtonToggleGroup personalityGroup =
                dialogView.findViewById(R.id.personalityToggleGroup);
        TextView personalityDescription = dialogView.findViewById(R.id.personalityDescription);
        View voiceStatusRow = dialogView.findViewById(R.id.personalizationVoiceStatusRow);
        MaterialButton retryVoiceButton = dialogView.findViewById(R.id.personalizationRetryVoiceButton);
        MaterialCardView oceanThemeCard = dialogView.findViewById(R.id.themeOptionOcean);
        MaterialCardView nightThemeCard = dialogView.findViewById(R.id.themeOptionNight);
        MaterialCardView cyanThemeCard = dialogView.findViewById(R.id.themeOptionCyan);
        MaterialButton cancelButton = dialogView.findViewById(R.id.personalizationCancelButton);
        MaterialButton saveButton = dialogView.findViewById(R.id.personalizationSaveButton);

        nameInput.setText(personalizedUserName);
        personalityGroup.check(buttonIdForPersonality(assistantPersonality));
        updatePersonalityDescription(personalityDescription, personalityGroup.getCheckedButtonId());
        if (voiceStatusRow != null) {
            voiceStatusRow.setVisibility(View.GONE);
        }
        if (retryVoiceButton != null) {
            retryVoiceButton.setVisibility(View.GONE);
        }

        final String[] selectedThemeId = { assistantThemeId };
        final int[] selectedThemeColor = { themeColorForId(selectedThemeId[0]) };

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(dialogView)
                .create();

        oceanThemeCard.setOnClickListener(v -> {
            selectedThemeId[0] = THEME_ID_OCEAN;
            selectedThemeColor[0] = themeColorForId(selectedThemeId[0]);
            applyPersonalizationDialogTheme(dialogView, selectedThemeColor[0]);
            animateThemeOptionSelection(oceanThemeCard);
        });
        nightThemeCard.setOnClickListener(v -> {
            selectedThemeId[0] = THEME_ID_MIDNIGHT;
            selectedThemeColor[0] = themeColorForId(selectedThemeId[0]);
            applyPersonalizationDialogTheme(dialogView, selectedThemeColor[0]);
            animateThemeOptionSelection(nightThemeCard);
        });
        cyanThemeCard.setOnClickListener(v -> {
            selectedThemeId[0] = THEME_ID_GLACIER;
            selectedThemeColor[0] = themeColorForId(selectedThemeId[0]);
            applyPersonalizationDialogTheme(dialogView, selectedThemeColor[0]);
            animateThemeOptionSelection(cyanThemeCard);
        });

        personalityGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) {
                return;
            }
            updatePersonalityDescription(personalityDescription, checkedId);
            applyPersonalizationDialogTheme(dialogView, selectedThemeColor[0]);
            View checkedButton = group.findViewById(checkedId);
            if (checkedButton != null) {
                animateThemeOptionSelection(checkedButton);
            }
        });

        dialog.setOnShowListener(ignored -> {
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
            }
            applyPersonalizationDialogTheme(dialogView, selectedThemeColor[0]);
            animatePersonalizationDialog(rootCard, nameSectionCard, personalitySectionCard, appearanceSectionCard);

            cancelButton.setOnClickListener(v -> dialog.dismiss());
            saveButton.setOnClickListener(v -> {
                String rawName = nameInput.getText() == null ? "" : nameInput.getText().toString();
                String normalizedName = normalizeUserName(rawName);
                int checkedButtonId = personalityGroup.getCheckedButtonId();
                if (checkedButtonId == View.NO_ID) {
                    checkedButtonId = R.id.personalityFriendlyButton;
                }
                persistAssistantPersonalization(
                        normalizedName,
                        personalityForButtonId(checkedButtonId),
                        selectedThemeId[0],
                        true
                );

                addAiMessage(buildPersonalizationSavedMessage());
                dialog.dismiss();
            });
        });

        dialog.show();
    }

    private void showFirstLaunchOnboardingDialog() {
        if (isFinishing() || onboardingDialog != null) {
            return;
        }

        View dialogView = LayoutInflater.from(this)
                .inflate(R.layout.dialog_personalization, chatContainer, false);
        onboardingDialogView = dialogView;
        onboardingRootCard = dialogView.findViewById(R.id.personalizationRootCard);
        onboardingNameSectionCard = dialogView.findViewById(R.id.nameSectionCard);
        onboardingPersonalitySectionCard = dialogView.findViewById(R.id.personalitySectionCard);
        onboardingAppearanceSectionCard = dialogView.findViewById(R.id.appearanceSectionCard);
        onboardingNameInput = dialogView.findViewById(R.id.nameInput);
        onboardingPersonalityGroup = dialogView.findViewById(R.id.personalityToggleGroup);
        onboardingPersonalityDescription = dialogView.findViewById(R.id.personalityDescription);
        onboardingVoiceStatusRow = dialogView.findViewById(R.id.personalizationVoiceStatusRow);
        onboardingVoiceStatus = dialogView.findViewById(R.id.personalizationVoiceStatus);
        onboardingRetryVoiceButton = dialogView.findViewById(R.id.personalizationRetryVoiceButton);
        onboardingCancelButton = dialogView.findViewById(R.id.personalizationCancelButton);
        onboardingPrimaryButton = dialogView.findViewById(R.id.personalizationSaveButton);
        onboardingFooter = dialogView.findViewById(R.id.personalizationFooter);
        onboardingThemeOceanCard = dialogView.findViewById(R.id.themeOptionOcean);
        onboardingThemeNightCard = dialogView.findViewById(R.id.themeOptionNight);
        onboardingThemeGlacierCard = dialogView.findViewById(R.id.themeOptionCyan);

        assistantThemeId = normalizeThemeId(assistantThemeId);
        onboardingNameInput.setText(personalizedUserName);
        onboardingPersonalityGroup.check(buttonIdForPersonality(assistantPersonality));
        updatePersonalityDescription(onboardingPersonalityDescription,
                onboardingPersonalityGroup.getCheckedButtonId());

        TextView titleView = dialogView.findViewById(R.id.personalizationTitle);
        TextView subtitleView = dialogView.findViewById(R.id.personalizationSubtitle);
        if (titleView != null) {
            titleView.setText("Welcome to Sarathee");
        }
        if (subtitleView != null) {
            subtitleView.setText("A quick setup so your drives feel personal from the first hello.");
        }

        if (onboardingVoiceStatusRow != null) {
            onboardingVoiceStatusRow.setVisibility(View.VISIBLE);
        }
        if (onboardingRetryVoiceButton != null) {
            onboardingRetryVoiceButton.setText("Try voice");
        }
        if (onboardingCancelButton != null) {
            onboardingCancelButton.setVisibility(View.GONE);
            onboardingCancelButton.setEnabled(false);
        }

        onboardingNameInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable editable) {
                updateOnboardingPrimaryButtonState();
            }
        });

        onboardingPersonalityGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) {
                return;
            }
            cancelOnboardingAutoAdvance();
            assistantPersonality = personalityForButtonId(checkedId);
            updatePersonalityDescription(onboardingPersonalityDescription, checkedId);
            applyPersonalizationDialogTheme(dialogView, themeColorForId(assistantThemeId));
            View checkedButton = group.findViewById(checkedId);
            if (checkedButton != null) {
                animateThemeOptionSelection(checkedButton);
            }
            updateOnboardingPrimaryButtonState();
        });

        onboardingThemeOceanCard.setOnClickListener(v -> {
            cancelOnboardingAutoAdvance();
            selectOnboardingTheme(THEME_ID_OCEAN, true);
        });
        onboardingThemeNightCard.setOnClickListener(v -> {
            cancelOnboardingAutoAdvance();
            selectOnboardingTheme(THEME_ID_MIDNIGHT, true);
        });
        onboardingThemeGlacierCard.setOnClickListener(v -> {
            cancelOnboardingAutoAdvance();
            selectOnboardingTheme(THEME_ID_GLACIER, true);
        });

        if (onboardingRetryVoiceButton != null) {
            onboardingRetryVoiceButton.setOnClickListener(v -> {
                if (!isOnboardingActive()) {
                    return;
                }
                onboardingVoiceAttemptCount = 0;
                speakOnboardingRetryPrompt();
            });
        }

        if (onboardingPrimaryButton != null) {
            onboardingPrimaryButton.setOnClickListener(v -> advanceOnboardingFromPrimaryAction());
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(dialogView)
                .setCancelable(false)
                .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnShowListener(ignored -> {
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(
                        new ColorDrawable(android.graphics.Color.TRANSPARENT)
                );
            }
            applyPersonalizationDialogTheme(dialogView, themeColorForId(assistantThemeId));
            animatePersonalizationDialog(onboardingRootCard, onboardingNameSectionCard);
            showOnboardingStep(OnboardingStep.NAME, false);
        });
        dialog.setOnDismissListener(ignored -> cleanupOnboardingDialogState());

        onboardingDialog = dialog;
        dialog.show();
    }

    private void showOnboardingStep(OnboardingStep step, boolean animate) {
        if (!isOnboardingActive()) {
            return;
        }

        cancelOnboardingAutoAdvance();
        onboardingStep = step;
        onboardingVoiceAttemptCount = 0;
        onboardingWaitingForVoiceResult = false;

        TextView titleView = onboardingDialogView.findViewById(R.id.personalizationTitle);
        TextView subtitleView = onboardingDialogView.findViewById(R.id.personalizationSubtitle);
        TextView nameTitleView = onboardingDialogView.findViewById(R.id.nameSectionTitle);
        //TextView nameSubtitleView = onboardingDialogView.findViewById(R.id.nameSectionSubtitle);
        TextView styleSubtitleView = onboardingDialogView.findViewById(R.id.personalitySectionSubtitle);
        TextView themeSubtitleView = onboardingDialogView.findViewById(R.id.appearanceSectionSubtitle);

        if (step == OnboardingStep.NAME) {
            if (titleView != null) {
                titleView.setText("Welcome to Sarathee");
            }
            if (subtitleView != null) {
                subtitleView.setText("Let me learn how to address you before we begin.");
            }
            if (nameTitleView != null) {
                nameTitleView.setText("Hey, I'm Sarathee, your personal in-car assistant. What shall I call you?");
            }
//            if (nameSubtitleView != null) {
//                nameSubtitleView.setText("I'll fill this in from voice, and you can edit it before continuing.");
//            }
            if (onboardingFooter != null) {
                onboardingFooter.setText("Step 1 of 3");
            }
            if (onboardingPrimaryButton != null) {
                onboardingPrimaryButton.setText("Next");
            }
            updateOnboardingVoiceStatus(
                    "I'll ask for your name, then listen automatically.",
                    false
            );
        } else if (step == OnboardingStep.STYLE) {
            if (titleView != null) {
                titleView.setText("Choose a conversation style");
            }
            if (subtitleView != null) {
                subtitleView.setText("Pick the tone that should shape your everyday drive.");
            }
            if (styleSubtitleView != null) {
                styleSubtitleView.setText("Say one of the styles or tap the one that fits best.");
            }
            if (onboardingFooter != null) {
                onboardingFooter.setText("Step 2 of 3");
            }
            if (onboardingPrimaryButton != null) {
                onboardingPrimaryButton.setText("Next");
            }
            updateOnboardingVoiceStatus(
                    "Say Warm, Focused, or Playful. You can also tap an option.",
                    false
            );
        } else {
            if (titleView != null) {
                titleView.setText("Pick a theme");
            }
            if (subtitleView != null) {
                subtitleView.setText("I'll preview a few looks, then you can confirm the one you want.");
            }
            if (themeSubtitleView != null) {
                themeSubtitleView.setText("Watch the live preview, then say or tap your preferred theme.");
            }
            if (onboardingFooter != null) {
                onboardingFooter.setText("Step 3 of 3");
            }
            if (onboardingPrimaryButton != null) {
                onboardingPrimaryButton.setText("Finish");
            }
            updateOnboardingVoiceStatus(
                    "Previewing themes, then I'll listen for your choice.",
                    false
            );
        }

        setSectionVisible(onboardingNameSectionCard, step == OnboardingStep.NAME, animate);
        setSectionVisible(onboardingPersonalitySectionCard, step == OnboardingStep.STYLE, animate);
        setSectionVisible(onboardingAppearanceSectionCard, step == OnboardingStep.THEME, animate);

        if (step == OnboardingStep.THEME) {
            setOnboardingThemeCardsEnabled(false);
        }

        updateOnboardingPrimaryButtonState();

        long promptDelayMs = animate ? 260L : 220L;
        mainHandler.postDelayed(() -> beginOnboardingPrompt(false), promptDelayMs);
    }

    private void setSectionVisible(View section, boolean visible, boolean animate) {
        if (section == null) {
            return;
        }
        if (visible) {
            section.setVisibility(View.VISIBLE);
            if (animate) {
                section.setAlpha(0f);
                section.setTranslationY(dpToPx(16));
                section.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(220L)
                        .start();
            } else {
                section.setAlpha(1f);
                section.setTranslationY(0f);
            }
            return;
        }

        if (!animate) {
            section.setVisibility(View.GONE);
            section.setAlpha(1f);
            section.setTranslationY(0f);
            return;
        }

        section.animate()
                .alpha(0f)
                .translationY(-dpToPx(12))
                .setDuration(160L)
                .withEndAction(() -> {
                    section.setVisibility(View.GONE);
                    section.setAlpha(1f);
                    section.setTranslationY(0f);
                })
                .start();
    }

    private void beginOnboardingPrompt(boolean fromManualRetry) {
        if (!isOnboardingActive() || onboardingWaitingForVoiceResult) {
            return;
        }

        if (fromManualRetry) {
            updateOnboardingVoiceStatus("One more try with voice.", false);
        }

        if (onboardingStep == OnboardingStep.NAME) {
            speakActionMessage(
                    "Hey, I'm Sarathee, your personal in-car assistant. What shall I call you?",
                    this::startOnboardingVoiceCapture
            );
        } else if (onboardingStep == OnboardingStep.STYLE) {
            speakActionMessage(
                    "How would you like me to sound? Warm, Focused, or Playful.",
                    this::startOnboardingVoiceCapture
            );
        } else if (onboardingStep == OnboardingStep.THEME) {
            speakActionMessage("Let's pick a theme.", this::runOnboardingThemePreviewSequence);
        }
    }

    private void runOnboardingThemePreviewSequence() {
        if (!isOnboardingStepActive(OnboardingStep.THEME) || onboardingThemePreviewRunning) {
            return;
        }

        onboardingThemePreviewRunning = true;
        setOnboardingThemeCardsEnabled(false);
        updateOnboardingPrimaryButtonState();
        previewOnboardingThemeAtIndex(0);
    }

    private void previewOnboardingThemeAtIndex(int index) {
        if (!isOnboardingStepActive(OnboardingStep.THEME)) {
            onboardingThemePreviewRunning = false;
            return;
        }

        String[] themeOrder = new String[] {
                THEME_ID_OCEAN,
                THEME_ID_MIDNIGHT,
                THEME_ID_GLACIER
        };

        if (index >= themeOrder.length) {
            onboardingThemePreviewRunning = false;
            applyTransientThemePreview(themeColorForId(assistantThemeId));
            setOnboardingThemeCardsEnabled(true);
            updateOnboardingVoiceStatus(
                    "Say Ocean Blue, Midnight, or Glacier. You can also tap a card.",
                    false
            );
            updateOnboardingPrimaryButtonState();
            mainHandler.postDelayed(this::startOnboardingVoiceCapture, ONBOARDING_THEME_PREVIEW_GAP_MS);
            return;
        }

        String previewThemeId = themeOrder[index];
        applyTransientThemePreview(themeColorForId(previewThemeId));
        animateThemeOptionSelection(themeCardForId(previewThemeId));

        speakActionMessage(themeTitleForId(previewThemeId), () ->
                mainHandler.postDelayed(
                        () -> previewOnboardingThemeAtIndex(index + 1),
                        ONBOARDING_THEME_PREVIEW_GAP_MS
                )
        );
    }

    private void startOnboardingVoiceCapture() {
        if (!isOnboardingActive() || onboardingThemePreviewRunning) {
            return;
        }
        if (!hasRecordAudioPermission()) {
            updateOnboardingVoiceStatus(buildOnboardingManualFallbackMessage(), true);
            return;
        }

        onboardingWaitingForVoiceResult = true;
        if (onboardingStep == OnboardingStep.NAME) {
            updateOnboardingVoiceStatus("Listening for your name...", false);
        } else if (onboardingStep == OnboardingStep.STYLE) {
            updateOnboardingVoiceStatus("Listening for Warm, Focused, or Playful...", false);
        } else {
            updateOnboardingVoiceStatus("Listening for Ocean Blue, Midnight, or Glacier...", false);
        }
        startVoiceCaptureForCurrentMode();
    }

    private void updateOnboardingVoiceStatus(String message, boolean showRetryButton) {
        if (onboardingVoiceStatus != null) {
            onboardingVoiceStatus.setText(message);
        }
        if (onboardingRetryVoiceButton != null) {
            onboardingRetryVoiceButton.setVisibility(showRetryButton ? View.VISIBLE : View.GONE);
        }
    }

    private void updateOnboardingPrimaryButtonState() {
        if (onboardingPrimaryButton == null || onboardingStep == null) {
            return;
        }

        boolean enabled;
        if (onboardingStep == OnboardingStep.NAME) {
            enabled = !normalizeUserName(
                    onboardingNameInput == null || onboardingNameInput.getText() == null
                            ? ""
                            : onboardingNameInput.getText().toString()
            ).isEmpty();
        } else if (onboardingStep == OnboardingStep.STYLE) {
            enabled = onboardingPersonalityGroup != null
                    && onboardingPersonalityGroup.getCheckedButtonId() != View.NO_ID;
        } else {
            enabled = !onboardingThemePreviewRunning
                    && onboardingThemeOceanCard != null
                    && onboardingThemeOceanCard.isEnabled();
        }
        onboardingPrimaryButton.setEnabled(enabled);
        onboardingPrimaryButton.setAlpha(enabled ? 1f : 0.5f);
    }

    private void advanceOnboardingFromPrimaryAction() {
        cancelOnboardingAutoAdvance();
        if (!isOnboardingActive() || onboardingStep == null) {
            return;
        }

        if (onboardingStep == OnboardingStep.NAME) {
            String chosenName = normalizeUserName(
                    onboardingNameInput == null || onboardingNameInput.getText() == null
                            ? ""
                            : onboardingNameInput.getText().toString()
            );
            if (chosenName.isEmpty()) {
                updateOnboardingPrimaryButtonState();
                return;
            }
            onboardingNameInput.setText(chosenName);
            onboardingNameInput.setSelection(chosenName.length());
            personalizedUserName = chosenName;
            showOnboardingStep(OnboardingStep.STYLE, true);
            return;
        }

        if (onboardingStep == OnboardingStep.STYLE) {
            int checkedId = onboardingPersonalityGroup == null
                    ? View.NO_ID
                    : onboardingPersonalityGroup.getCheckedButtonId();
            if (checkedId == View.NO_ID) {
                return;
            }
            assistantPersonality = personalityForButtonId(checkedId);
            showOnboardingStep(OnboardingStep.THEME, true);
            return;
        }

        completeFirstLaunchOnboarding();
    }

    private void completeFirstLaunchOnboarding() {
        if (!isOnboardingActive()) {
            return;
        }

        String chosenName = normalizeUserName(
                onboardingNameInput == null || onboardingNameInput.getText() == null
                        ? ""
                        : onboardingNameInput.getText().toString()
        );
        int checkedId = onboardingPersonalityGroup == null
                ? View.NO_ID
                : onboardingPersonalityGroup.getCheckedButtonId();
        String chosenPersonality = checkedId == View.NO_ID
                ? PERSONALITY_FRIENDLY
                : personalityForButtonId(checkedId);

        if (chosenName.isEmpty()) {
            showOnboardingStep(OnboardingStep.NAME, true);
            return;
        }

        persistAssistantPersonalization(chosenName, chosenPersonality, assistantThemeId, true);

        if (onboardingDialog != null) {
            onboardingDialog.dismiss();
        }
        String welcomeMessage = "Hey " + chosenName + ", I'm Sarathee! How can I help you today?";
        addAiMessage("Hey **" + chosenName + "**, I'm Sarathee! How can I help you today?");
        mainHandler.postDelayed(() -> speakActionMessage(welcomeMessage), 140L);
    }

    private void cleanupOnboardingDialogState() {
        cancelOnboardingAutoAdvance();
        onboardingDialog = null;
        onboardingDialogView = null;
        onboardingRootCard = null;
        onboardingNameSectionCard = null;
        onboardingPersonalitySectionCard = null;
        onboardingAppearanceSectionCard = null;
        onboardingNameInput = null;
        onboardingPersonalityGroup = null;
        onboardingPersonalityDescription = null;
        onboardingVoiceStatus = null;
        onboardingVoiceStatusRow = null;
        onboardingRetryVoiceButton = null;
        onboardingCancelButton = null;
        onboardingPrimaryButton = null;
        onboardingFooter = null;
        onboardingThemeOceanCard = null;
        onboardingThemeNightCard = null;
        onboardingThemeGlacierCard = null;
        onboardingStep = null;
        onboardingThemePreviewRunning = false;
        onboardingWaitingForVoiceResult = false;
        if (!isDestroyed()) {
            reapplyCurrentTheme();
        }
    }

    private boolean isOnboardingActive() {
        return onboardingDialog != null && onboardingDialog.isShowing() && onboardingDialogView != null;
    }

    private boolean isOnboardingStepActive(OnboardingStep step) {
        return isOnboardingActive() && onboardingStep == step;
    }

    private void selectOnboardingTheme(String themeId, boolean animateCard) {
        assistantThemeId = normalizeThemeId(themeId);
        applyTransientThemePreview(themeColorForId(assistantThemeId));
        if (animateCard) {
            animateThemeOptionSelection(themeCardForId(assistantThemeId));
        }
        updateOnboardingVoiceStatus(themeTitleForId(assistantThemeId) + " selected.", false);
        updateOnboardingPrimaryButtonState();
    }

    private void setOnboardingThemeCardsEnabled(boolean enabled) {
        for (MaterialCardView card : new MaterialCardView[] {
                onboardingThemeOceanCard,
                onboardingThemeNightCard,
                onboardingThemeGlacierCard
        }) {
            if (card == null) {
                continue;
            }
            card.setEnabled(enabled);
            card.setClickable(enabled);
            card.animate()
                    .alpha(enabled ? 1f : 0.55f)
                    .setDuration(180L)
                    .start();
        }
    }

    private MaterialCardView themeCardForId(String themeId) {
        switch (normalizeThemeId(themeId)) {
            case THEME_ID_MIDNIGHT:
                return onboardingThemeNightCard;
            case THEME_ID_GLACIER:
                return onboardingThemeGlacierCard;
            case THEME_ID_OCEAN:
            default:
                return onboardingThemeOceanCard;
        }
    }

    private void handleOnboardingVoiceFailure(String message) {
        if (!isOnboardingActive()) {
            return;
        }

        onboardingWaitingForVoiceResult = false;
        onboardingVoiceAttemptCount++;

        if (onboardingVoiceAttemptCount < ONBOARDING_MAX_VOICE_ATTEMPTS) {
            updateOnboardingVoiceStatus(message + " Trying once more.", false);
            mainHandler.postDelayed(this::speakOnboardingRetryPrompt, 320L);
            return;
        }

        updateOnboardingVoiceStatus(buildOnboardingManualFallbackMessage(), true);
    }

    private void speakOnboardingRetryPrompt() {
        if (!isOnboardingActive()) {
            return;
        }

        String retryPrompt;
        if (onboardingStep == OnboardingStep.NAME) {
            retryPrompt = "I didn't catch the name. Please say it one more time.";
        } else if (onboardingStep == OnboardingStep.STYLE) {
            retryPrompt = "Please say Warm, Focused, or Playful.";
        } else {
            retryPrompt = "Please say Ocean Blue, Midnight, or Glacier.";
        }

        speakActionMessage(retryPrompt, this::startOnboardingVoiceCapture);
    }

    private String buildOnboardingManualFallbackMessage() {
        if (!hasRecordAudioPermission()) {
            if (onboardingStep == OnboardingStep.NAME) {
                return "Microphone permission is off. Type your name to continue.";
            }
            return "Microphone permission is off. Tap an option to continue.";
        }

        if (onboardingStep == OnboardingStep.NAME) {
            return "Voice didn't land. Type your name, then tap Next.";
        }
        if (onboardingStep == OnboardingStep.STYLE) {
            return "Voice didn't land. Tap Warm, Focused, or Playful.";
        }
        return "Voice didn't land. Tap Ocean Blue, Midnight, or Glacier.";
    }

    private boolean consumeOnboardingTranscriptIfNeeded(String transcript) {
        if (!isOnboardingActive() || !onboardingWaitingForVoiceResult) {
            return false;
        }

        onboardingWaitingForVoiceResult = false;
        final String spokenText = transcript == null ? "" : transcript.trim();
        runOnUiThread(() -> {
            if (onboardingStep == OnboardingStep.NAME) {
                String extractedName = extractOnboardingName(spokenText);
                if (extractedName.isEmpty()) {
                    handleOnboardingVoiceFailure("I couldn't understand the name.");
                    return;
                }
                onboardingNameInput.setText(extractedName);
                onboardingNameInput.setSelection(extractedName.length());
                personalizedUserName = extractedName;
                updateOnboardingVoiceStatus(
                        "Captured " + extractedName + ". Edit it if needed, then tap Next.",
                        true
                );
                updateOnboardingPrimaryButtonState();
                return;
            }

            if (onboardingStep == OnboardingStep.STYLE) {
                String matchedPersonality = matchOnboardingPersonality(spokenText);
                if (matchedPersonality == null) {
                    handleOnboardingVoiceFailure("I couldn't match that to a style.");
                    return;
                }
                assistantPersonality = matchedPersonality;
                onboardingPersonalityGroup.check(buttonIdForPersonality(matchedPersonality));
                updateOnboardingVoiceStatus(
                        userFacingPersonalityLabel(matchedPersonality) + " selected.",
                        false
                );
                updateOnboardingPrimaryButtonState();
                scheduleOnboardingAutoAdvance();
                return;
            }

            String matchedThemeId = matchOnboardingTheme(spokenText);
            if (matchedThemeId == null) {
                handleOnboardingVoiceFailure("I couldn't match that to a theme.");
                return;
            }
            selectOnboardingTheme(matchedThemeId, true);
            scheduleOnboardingAutoAdvance();
        });
        return true;
    }

    private void scheduleOnboardingAutoAdvance() {
        cancelOnboardingAutoAdvance();
        onboardingAutoAdvanceRunnable = this::advanceOnboardingFromPrimaryAction;
        mainHandler.postDelayed(onboardingAutoAdvanceRunnable, ONBOARDING_THEME_SELECTION_DELAY_MS);
    }

    private void cancelOnboardingAutoAdvance() {
        if (onboardingAutoAdvanceRunnable != null) {
            mainHandler.removeCallbacks(onboardingAutoAdvanceRunnable);
            onboardingAutoAdvanceRunnable = null;
        }
    }

    private String extractOnboardingName(String transcript) {
        String normalized = normalizeUserName(transcript);
        if (normalized.isEmpty()) {
            return "";
        }

        normalized = normalized.replaceAll("(?i)^(my name is|i am|i'm|im|call me|this is|it is|it's)\\s+", "");
        normalized = normalized.replaceAll("(?i)\\b(sarathee|assistant)\\b", "");
        return normalizeUserName(normalized);
    }

    private String matchOnboardingPersonality(String transcript) {
        String lower = transcript == null ? "" : transcript.toLowerCase(Locale.US).trim();
        lower = lower.replaceAll("\\bplay\\s*full\\b", "playful");
        lower = lower.replaceAll("\\bplayfull\\b", "playful");
        if (lower.equals("play")) {
            return PERSONALITY_QUIRKY;
        }
        if (lower.contains("playful") || lower.contains("fun") || lower.contains("quirky")) {
            return PERSONALITY_QUIRKY;
        }
        if (lower.contains("focus") || lower.contains("professional") || lower.contains("direct")) {
            return PERSONALITY_PROFESSIONAL;
        }
        if (lower.contains("warm") || lower.contains("friendly") || lower.contains("gentle")) {
            return PERSONALITY_FRIENDLY;
        }
        return null;
    }

    private String matchOnboardingTheme(String transcript) {
        String lower = transcript == null ? "" : transcript.toLowerCase(Locale.US);
        if (lower.contains("midnight") || lower.contains("night")) {
            return THEME_ID_MIDNIGHT;
        }
        if (lower.contains("glacier") || lower.contains("cyan")) {
            return THEME_ID_GLACIER;
        }
        if (lower.contains("ocean") || lower.contains("blue")) {
            return THEME_ID_OCEAN;
        }
        return null;
    }

    private String buildPersonalizationSavedMessage() {
        String personalityLabel = userFacingPersonalityLabel(assistantPersonality);
        if (!personalizedUserName.isEmpty()) {
            return "Personalization updated. I'll call you **" + personalizedUserName
                    + "** and keep things **" + personalityLabel.toLowerCase(Locale.US)
                    + "** from here on.";
        }
        return "Personalization updated. I'll keep things **"
                + personalityLabel.toLowerCase(Locale.US)
                + "** from here on.";
    }

    private String userFacingPersonalityLabel(String personality) {
        switch (normalizeAssistantPersonality(personality)) {
            case PERSONALITY_QUIRKY:
                return "Playful";
            case PERSONALITY_PROFESSIONAL:
                return "Focused";
            case PERSONALITY_FRIENDLY:
            default:
                return "Warm";
        }
    }

    private void updatePersonalityDescription(TextView descriptionView, int checkedButtonId) {
        if (descriptionView == null) {
            return;
        }

        if (checkedButtonId == R.id.personalityQuirkyButton) {
            descriptionView.setText("Light, witty and still helpful.");
        } else if (checkedButtonId == R.id.personalityProfessionalButton) {
            descriptionView.setText("Direct, composed and easy to scan.");
        } else {
            descriptionView.setText("Natural, supportive and easy to follow.");
        }
    }

    private void applyPersonalizationDialogTheme(View dialogView, int accentColor) {
        if (dialogView == null) {
            return;
        }

        int rootBackground = ThemeUtils.blendColors(accentColor, Color.parseColor("#0B1220"), 0.18f);
        int sectionBackground = ThemeUtils.blendColors(accentColor, Color.parseColor("#111827"), 0.12f);
        int highlightedBackground = ThemeUtils.blendColors(accentColor, Color.parseColor("#111827"), 0.28f);
        int strongAccent = ThemeUtils.blendColors(accentColor, Color.WHITE, 0.86f);
        int softText = Color.parseColor("#B7C1D0");
        int subtleText = Color.parseColor("#90A0B6");

        MaterialCardView rootCard = dialogView.findViewById(R.id.personalizationRootCard);
        MaterialCardView nameSectionCard = dialogView.findViewById(R.id.nameSectionCard);
        MaterialCardView personalitySectionCard = dialogView.findViewById(R.id.personalitySectionCard);
        MaterialCardView appearanceSectionCard = dialogView.findViewById(R.id.appearanceSectionCard);
        TextInputLayout nameInputLayout = dialogView.findViewById(R.id.nameInputLayout);
        TextInputEditText nameInput = dialogView.findViewById(R.id.nameInput);
        MaterialButtonToggleGroup personalityGroup = dialogView.findViewById(R.id.personalityToggleGroup);
        TextView voiceStatus = dialogView.findViewById(R.id.personalizationVoiceStatus);
        MaterialButton retryVoiceButton = dialogView.findViewById(R.id.personalizationRetryVoiceButton);
        MaterialButton cancelButton = dialogView.findViewById(R.id.personalizationCancelButton);
        MaterialButton saveButton = dialogView.findViewById(R.id.personalizationSaveButton);

        if (rootCard != null) {
            rootCard.setCardBackgroundColor(rootBackground);
            rootCard.setStrokeColor(Color.argb(60, Color.red(strongAccent), Color.green(strongAccent), Color.blue(strongAccent)));
        }
        styleSettingsSectionCard(nameSectionCard, sectionBackground, strongAccent);
        styleSettingsSectionCard(personalitySectionCard, sectionBackground, strongAccent);
        styleSettingsSectionCard(appearanceSectionCard, sectionBackground, strongAccent);

        if (nameInputLayout != null) {
            nameInputLayout.setBoxBackgroundColor(Color.parseColor("#101826"));
            nameInputLayout.setBoxStrokeColor(strongAccent);
            nameInputLayout.setHintTextColor(ColorStateList.valueOf(subtleText));
            nameInputLayout.setDefaultHintTextColor(ColorStateList.valueOf(subtleText));
        }
        if (nameInput != null) {
            nameInput.setTextColor(Color.WHITE);
            nameInput.setHintTextColor(subtleText);
        }

        stylePersonalityButton(dialogView.findViewById(R.id.personalityFriendlyButton),
                personalityGroup.getCheckedButtonId() == R.id.personalityFriendlyButton,
                accentColor);
        stylePersonalityButton(dialogView.findViewById(R.id.personalityProfessionalButton),
                personalityGroup.getCheckedButtonId() == R.id.personalityProfessionalButton,
                accentColor);
        stylePersonalityButton(dialogView.findViewById(R.id.personalityQuirkyButton),
                personalityGroup.getCheckedButtonId() == R.id.personalityQuirkyButton,
                accentColor);

        styleSettingsButton(cancelButton, accentColor, false);
        styleSettingsButton(saveButton, accentColor, true);
        styleSettingsButton(retryVoiceButton, accentColor, false);

        styleThemeOption(dialogView, R.id.themeOptionOcean, R.id.themeSwatchOcean, R.id.themeBadgeOcean,
                ThemeManager.PALETTE_OCEAN, accentColor, sectionBackground, highlightedBackground, strongAccent);
        styleThemeOption(dialogView, R.id.themeOptionNight, R.id.themeSwatchNight, R.id.themeBadgeNight,
                ThemeManager.PALETTE_NIGHT, accentColor, sectionBackground, highlightedBackground, strongAccent);
        styleThemeOption(dialogView, R.id.themeOptionCyan, R.id.themeSwatchCyan, R.id.themeBadgeCyan,
                ThemeManager.PALETTE_CYAN, accentColor, sectionBackground, highlightedBackground, strongAccent);

        int[] textIds = new int[] {
                R.id.personalizationTitle,
                R.id.nameSectionTitle,
                R.id.personalitySectionTitle,
                R.id.appearanceSectionTitle
        };
        for (int textId : textIds) {
            TextView textView = dialogView.findViewById(textId);
            if (textView != null) {
                textView.setTextColor(Color.WHITE);
            }
        }

        int[] secondaryTextIds = new int[] {
                R.id.personalizationSubtitle,
                //R.id.nameSectionSubtitle,
                R.id.personalitySectionSubtitle,
                R.id.personalityDescription,
                R.id.appearanceSectionSubtitle
        };
        for (int textId : secondaryTextIds) {
            TextView textView = dialogView.findViewById(textId);
            if (textView != null) {
                textView.setTextColor(softText);
            }
        }

        TextView footer = dialogView.findViewById(R.id.personalizationFooter);
        if (footer != null) {
            footer.setTextColor(subtleText);
        }
        if (voiceStatus != null) {
            voiceStatus.setTextColor(softText);
        }
    }

    private void styleSettingsSectionCard(MaterialCardView card, int backgroundColor, int strokeColor) {
        if (card == null) {
            return;
        }
        card.setCardBackgroundColor(backgroundColor);
        card.setStrokeColor(Color.argb(44, Color.red(strokeColor), Color.green(strokeColor), Color.blue(strokeColor)));
        card.setCardElevation(8f);
    }

    private void styleSettingsButton(MaterialButton button, int accentColor, boolean primary) {
        if (button == null) {
            return;
        }

        int fillColor = primary
                ? ThemeUtils.blendColors(accentColor, Color.WHITE, 0.88f)
                : ThemeUtils.blendColors(accentColor, Color.parseColor("#0F172A"), 0.18f);
        int strokeColor = ThemeUtils.blendColors(accentColor, Color.WHITE, 0.80f);
        int textColor = primary ? ThemeUtils.getContrastColor(fillColor) : Color.WHITE;

        button.setCornerRadius(dpToPx(18));
        button.setElevation(primary ? dpToPx(8) : dpToPx(4));
        button.setStrokeWidth(primary ? 0 : dpToPx(1));
        button.setStrokeColor(ColorStateList.valueOf(Color.argb(
                primary ? 0 : 80,
                Color.red(strokeColor),
                Color.green(strokeColor),
                Color.blue(strokeColor)
        )));
        button.setBackgroundTintList(ColorStateList.valueOf(fillColor));
        button.setTextColor(textColor);
    }

    private void stylePersonalityButton(MaterialButton button, boolean isChecked, int accentColor) {
        if (button == null) {
            return;
        }

        int backgroundColor = isChecked
                ? ThemeUtils.blendColors(accentColor, Color.WHITE, 0.88f)
                : ThemeUtils.blendColors(accentColor, Color.parseColor("#0F172A"), 0.16f);
        int strokeColor = isChecked
                ? backgroundColor
                : Color.argb(60, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor));
        int textColor = isChecked ? ThemeUtils.getContrastColor(backgroundColor) : Color.WHITE;

        button.setBackgroundTintList(ColorStateList.valueOf(backgroundColor));
        button.setStrokeColor(ColorStateList.valueOf(strokeColor));
        button.setStrokeWidth(dpToPx(1));
        button.setCornerRadius(dpToPx(16));
        button.setTextColor(textColor);
        button.setElevation(isChecked ? dpToPx(5) : 0f);
    }

    private void styleThemeOption(View dialogView,
                                  int cardId,
                                  int swatchId,
                                  int badgeId,
                                  int optionColor,
                                  int selectedColor,
                                  int defaultBackground,
                                  int highlightedBackground,
                                  int strongAccent) {
        MaterialCardView card = dialogView.findViewById(cardId);
        View swatch = dialogView.findViewById(swatchId);
        TextView badge = dialogView.findViewById(badgeId);

        if (card == null || swatch == null || badge == null) {
            return;
        }

        boolean isSelected = optionColor == selectedColor;
        card.setCardBackgroundColor(isSelected ? highlightedBackground : defaultBackground);
        card.setStrokeWidth(isSelected ? dpToPx(2) : dpToPx(1));
        card.setStrokeColor(isSelected
                ? strongAccent
                : Color.argb(38, 255, 255, 255));
        card.setCardElevation(isSelected ? 10f : 5f);
        card.animate()
                .scaleX(isSelected ? 1.01f : 1f)
                .scaleY(isSelected ? 1.01f : 1f)
                .setDuration(180)
                .start();

        GradientDrawable swatchDrawable = new GradientDrawable();
        swatchDrawable.setShape(GradientDrawable.OVAL);
        swatchDrawable.setColor(optionColor);
        swatchDrawable.setStroke(dpToPx(1), Color.argb(120, 255, 255, 255));
        swatch.setBackground(swatchDrawable);

        badge.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        if (isSelected) {
            GradientDrawable badgeDrawable = new GradientDrawable();
            badgeDrawable.setCornerRadius(dpToPx(999));
            badgeDrawable.setColor(Color.argb(34, Color.red(strongAccent), Color.green(strongAccent), Color.blue(strongAccent)));
            badgeDrawable.setStroke(dpToPx(1), Color.argb(90, Color.red(strongAccent), Color.green(strongAccent), Color.blue(strongAccent)));
            badge.setBackground(badgeDrawable);
            badge.setPadding(dpToPx(10), dpToPx(6), dpToPx(10), dpToPx(6));
        } else {
            badge.setBackground(null);
        }
    }

    private void animatePersonalizationDialog(View rootCard, View... sections) {
        if (rootCard == null) {
            return;
        }

        rootCard.setAlpha(0f);
        rootCard.setTranslationY(dpToPx(20));
        rootCard.setScaleX(0.98f);
        rootCard.setScaleY(0.98f);
        rootCard.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240)
                .start();

        long delay = 50L;
        for (View section : sections) {
            if (section == null) {
                continue;
            }
            section.setAlpha(0f);
            section.setTranslationY(dpToPx(14));
            section.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(delay)
                    .setDuration(220)
                    .start();
            delay += 45L;
        }
    }

    private void animateThemeOptionSelection(View view) {
        if (view == null) {
            return;
        }
        view.animate().cancel();
        view.setScaleX(0.985f);
        view.setScaleY(0.985f);
        view.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(180)
                .start();
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private String normalizeUserName(String rawName) {
        String normalized = rawName == null ? "" : rawName.trim().replaceAll("\\s{2,}", " ");
        if (normalized.length() > 40) {
            return normalized.substring(0, 40).trim();
        }
        return normalized;
    }

    private String normalizeAssistantPersonality(String personality) {
        if (PERSONALITY_QUIRKY.equals(personality)
                || PERSONALITY_PROFESSIONAL.equals(personality)
                || PERSONALITY_FRIENDLY.equals(personality)) {
            return personality;
        }
        return PERSONALITY_FRIENDLY;
    }

    private int buttonIdForPersonality(String personality) {
        switch (normalizeAssistantPersonality(personality)) {
            case PERSONALITY_QUIRKY:
                return R.id.personalityQuirkyButton;
            case PERSONALITY_PROFESSIONAL:
                return R.id.personalityProfessionalButton;
            case PERSONALITY_FRIENDLY:
            default:
                return R.id.personalityFriendlyButton;
        }
    }

    private String personalityForButtonId(int buttonId) {
        if (buttonId == R.id.personalityQuirkyButton) {
            return PERSONALITY_QUIRKY;
        }
        if (buttonId == R.id.personalityProfessionalButton) {
            return PERSONALITY_PROFESSIONAL;
        }
        return PERSONALITY_FRIENDLY;
    }

    private String prettyPersonalityLabel(String personality) {
        switch (normalizeAssistantPersonality(personality)) {
            case PERSONALITY_QUIRKY:
                return "Quirky";
            case PERSONALITY_PROFESSIONAL:
                return "Professional";
            case PERSONALITY_FRIENDLY:
            default:
                return "Friendly";
        }
    }

    private String personalizeAssistantPrompt(String prompt) {
        StringBuilder personalization = new StringBuilder();
        personalization.append("Personalization instructions:\n");
        if (!personalizedUserName.isEmpty()) {
            personalization.append("- The user's name is ")
                    .append(personalizedUserName)
                    .append(". You may address them by name occasionally when natural, but do not overuse it.\n");
        } else {
            personalization.append("- The user's name is not set. Do not invent one.\n");
        }
        personalization.append("- Assistant personality: ")
                .append(prettyPersonalityLabel(assistantPersonality))
                .append(". ");

        switch (assistantPersonality) {
            case PERSONALITY_QUIRKY:
                personalization.append("Be playful and lightly witty while staying clear, safe, and useful.\n");
                break;
            case PERSONALITY_PROFESSIONAL:
                personalization.append("Be polished, direct, composed, and concise.\n");
                break;
            case PERSONALITY_FRIENDLY:
            default:
                personalization.append("Be warm, natural, supportive, and easy to understand.\n");
                break;
        }

        return personalization.append("\n").append(prompt).toString();
    }

    private void scrollToBottom() {
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void promptForQuiz() {
        isWaitingForQuizConfirmation = true;
        runOnUiThread(() -> addAiMessage("Would you like to play a quiz?\n\n_(Say **yes** to play or **no** to skip)_"));
        speakActionMessage("Would you like to play a quiz? Say yes or no.", this::startQuizConfirmationVoiceCapture);
    }

    private void startQuizConfirmationVoiceCapture() {
        if (!isWaitingForQuizConfirmation) {
            Log.i(VOICE_TAG, "Skipping quiz confirmation mic start; confirmation is no longer pending.");
            return;
        }

        if (!isInternetAvailable()) {
            Log.i(VOICE_TAG, "Auto-starting offline mic for quiz confirmation.");
            startOfflineVoiceCapture();
            return;
        }

        if (voiceRecorder == null) {
            addAiMessage("⚠️ Voice recording is not ready yet. Please tap the mic and say yes or no.");
            return;
        }

        if (voiceRecorder.isRecording()) {
            Log.i(VOICE_TAG, "Quiz confirmation mic start skipped because recording is already active.");
            return;
        }

        Log.i(VOICE_TAG, "Auto-starting mic for quiz confirmation.");
        startVoiceCaptureForCurrentMode();
    }

    private void askUserQuestion(String question) {
        // =============================================
        //  STEP 0: Handle pending action confirmation
        // =============================================
        if (isWaitingForConfirmation && pendingAction != null) {
            handleConfirmationResponse(question);
            return;
        }
        if (isWaitingForQuizConfirmation) {
            handleQuizConfirmationResponse(question);
            return;
        }

        if (QuizTriggerDetector.shouldOfferQuiz(question)) {
            promptForQuiz();
            return;
        }

        if (maybeRouteServiceFollowUp(question)) {
            return;
        }

        // =============================================
        //  STEP 1: Unified Intent Classification
        //  Single pass through embedding-based classifier.
        //  Replaces ALL keyword matching + SmartActionDetector + IntentClassifier.
        // =============================================
        if (BuildConfig.DEBUG) {
            Log.d(ROUTER_TAG, "User query: " + question);
        }
        if (retrieverVector == null || unifiedClassifier == null) {
            Log.w(ROUTER_TAG, "Classifier not ready yet, ignoring query");
            addAiMessage("⚠️ Still initializing, please try again in a moment.");
            return;
        }
        float[] queryEmbedding = retrieverVector.embed(question);
        if (BuildConfig.DEBUG) {
            Log.d(ROUTER_TAG, queryEmbedding != null ? "Embedding generated for query" : "Embedding generation failed for query");
        }
        UnifiedIntentClassifier.IntentResult result = unifiedClassifier.classify(question, queryEmbedding);

        Log.d(TAG, "[Router] domain=" + result.domain + " | intent=" + result.intent + " | action=" + result.action + " | confidence=" + result.confidence + " | domainConfidence=" + result.domainConfidence + " | vehicleRagConfidence=" + result.vehicleRagConfidence + " | matched='" + result.matchedExample + "'" + " | ambiguous=" + result.isAmbiguous + " | shouldTryVehicleRag=" + result.shouldTryVehicleRag);
        String qLower = question.toLowerCase(Locale.ROOT);

        boolean hvacTempIntent = "HVAC_TEMP_UP".equals(result.action) || "HVAC_TEMP_DOWN".equals(result.action) || "HVAC_TEMP_SET".equals(result.action);

        if (hvacTempIntent && queryContainsTemperatureValue(qLower)) {
            Log.d(TAG, "[HVAC] Numeric temperature detected → using exact setter");

            handleTemperatureCommand(qLower);
            return;
        }

        boolean internet = isInternetAvailable();

        // =============================================
        //  STEP 2: Route based on classified intent
        // =============================================
        switch (result.action) {

            // --- App launches (no confirmation needed) ---
            case "LAUNCH_MAP":
                clearFollowUpRoute();
                runOnUiThread(() -> sendMapIntent(question));
                runOnUiThread(() -> addAiMessage("🗺️ Opening maps."));
                speakActionMessage("Opening maps.");
                break;

            case "LAUNCH_MUSIC":
                clearFollowUpRoute();
                final String musicQuery = question;
                executor.execute(() -> trySpotifyPlayOrLaunch(musicQuery));
                break;

            case "LAUNCH_SETTINGS":
                clearFollowUpRoute();
                runOnUiThread(this::sendSettingsIntent);
                runOnUiThread(() -> addAiMessage("⚙️ Opening settings."));
                speakActionMessage("Opening settings.");
                break;

            // --- VHAL actions (with confirmation) ---
            case "HVAC_AC_ON":
            case "HVAC_AC_OFF":
            case "HVAC_TEMP_UP":
            case "HVAC_TEMP_DOWN":
            case "SUNROOF_OPEN":
            case "SUNROOF_CLOSE":
            case "FAN_INCREASE":
            case "FAN_DECREASE":
                clearFollowUpRoute();
                if (result.requiresConfirmation) {
                    pendingAction = result;
                    isWaitingForConfirmation = true;
                    runOnUiThread(() -> addAiMessage(result.confirmation + "\n\n_(Say **yes** to confirm or **no** to skip)_"));
                    speakActionMessage(result.confirmation, () -> startConfirmationVoiceCapture(result));
                } else {
                    // Direct execution (no confirmation needed)
                    runOnUiThread(() -> executeAction(result));
                }
                break;

            case "HVAC_TEMP_SET":
                clearFollowUpRoute();
                handleTemperatureCommand(qLower);
                break;

            // --- Vehicle RAG (answer from manual) ---
            case "RAG":
                clearFollowUpRoute();
                if (BuildConfig.DEBUG) {
                    Log.d(ROUTER_TAG, "Routing to manual RAG retrieval");
                }
                List<RetrieverVector.Chunk> topChunks = retrieverVector.retrieve(question, queryEmbedding, 4);
                if (result.isAmbiguous) {
                    // Ambiguous — try RAG but with disclaimer
                    List<RetrieverVector.Chunk> ambigChunks = topChunks.subList(0, Math.min(2, topChunks.size()));
                    routeRagWithDisclaimer(question, ambigChunks);
                } else {
                    List<RetrieverVector.Chunk> ragChunks = topChunks.subList(0, Math.min(2, topChunks.size()));
                    routeRag(question, ragChunks);
                }
                break;

            case "SERVICE_RSA":
                if (BuildConfig.DEBUG) {
                    Log.d(ROUTER_TAG, "Routing to RSA/service support backend");
                }
                routeServiceSupport(question, internet);
                break;

            // --- General knowledge / conversation ---
            case "GENERAL":
            default:
                // OFFLINE MODE: Force all requests through local Gemma
                if (!internet) {
                    Log.d(ROUTER_TAG, "[Offline] Forcing local Gemma for GENERAL query");
                    replyLanguageCode = SarvamSpeechService.ENGLISH_LANGUAGE_CODE;
                }
                if (!maybeRouteVehicleRagFallback(question, queryEmbedding, result) && !maybeRouteGeneralWithManualContext(question, queryEmbedding, result, internet)) {
                    routeGeneral(question, internet);
                }
                break;
        }
    }

    private void startConfirmationVoiceCapture(UnifiedIntentClassifier.IntentResult action) {
        if (!isWaitingForConfirmation || pendingAction != action) {
            Log.i(VOICE_TAG, "Skipping confirmation mic start; confirmation is no longer pending.");
            return;
        }

        if (!isInternetAvailable()) {
            Log.i(VOICE_TAG, "Auto-starting offline mic for action confirmation.");
            startOfflineVoiceCapture();
            return;
        }

        if (voiceRecorder == null) {
            addAiMessage("⚠️ Voice recording is not ready yet. Please tap the mic and say yes or no.");
            return;
        }

        if (voiceRecorder.isRecording()) {
            Log.i(VOICE_TAG, "Confirmation mic start skipped because recording is already active.");
            return;
        }

        Log.i(VOICE_TAG, "Auto-starting mic for action confirmation.");
        startVoiceCaptureForCurrentMode();
    }

    private boolean maybeRouteVehicleRagFallback(String question, float[] queryEmbedding, UnifiedIntentClassifier.IntentResult result) {
        if (!result.shouldTryVehicleRag && !result.isAmbiguous) {
            return false;
        }

        List<RetrieverVector.Chunk> fallbackChunks = retrieverVector.retrieve(question, queryEmbedding, 4);
        if (fallbackChunks.isEmpty()) {
            return false;
        }

        float topScore = fallbackChunks.get(0).combinedScore;
        boolean strongVehicleSignal = result.vehicleRagConfidence >= 0.44f && topScore >= 0.16f;
        boolean likelyVehicleQuery = result.vehicleRagConfidence >= 0.50f || topScore >= 0.22f;

        if (!strongVehicleSignal) {
            return false;
        }

        if (BuildConfig.DEBUG) {
            Log.d(ROUTER_TAG, String.format(Locale.US, "Vehicle-RAG fallback triggered: ragScore=%.3f topChunk=%.3f", result.vehicleRagConfidence, topScore));
        }

        List<RetrieverVector.Chunk> ragChunks = fallbackChunks.subList(0, Math.min(2, fallbackChunks.size()));
        if (likelyVehicleQuery && !result.isAmbiguous) {
            routeRag(question, ragChunks);
        } else {
            routeRagWithDisclaimer(question, ragChunks);
        }
        return true;
    }

    private boolean maybeRouteGeneralWithManualContext(String question, float[] queryEmbedding, UnifiedIntentClassifier.IntentResult result, boolean internet) {
        List<RetrieverVector.Chunk> chunks = retrieverVector.retrieve(question, queryEmbedding, 4);
        if (chunks.isEmpty()) {
            return false;
        }

        float topScore = chunks.get(0).combinedScore;
        boolean usefulManualContext = topScore >= 0.24f || result.vehicleRagConfidence >= 0.30f;

        if (!usefulManualContext) {
            return false;
        }

        if (BuildConfig.DEBUG) {
            Log.d(ROUTER_TAG, String.format(Locale.US, "GENERAL fallback with optional manual context: ragScore=%.3f topChunk=%.3f", result.vehicleRagConfidence, topScore));
        }

        routeGeneralWithOptionalManualContext(question, chunks.subList(0, Math.min(2, chunks.size())), internet);
        return true;
    }

    private boolean maybeRouteServiceFollowUp(String question) {
        if (!isInternetAvailable()) {
            return false;
        }
        if (!FOLLOW_UP_ROUTE_SERVICE_RSA.equals(activeFollowUpRoute)) {
            return false;
        }
        if (!isShortServiceFollowUp(question)) {
            return false;
        }

        if (BuildConfig.DEBUG) {
            Log.d(ROUTER_TAG, "Routing short follow-up to SERVICE_RSA backend without reclassification");
        }
        routeServiceSupport(question, true);
        return true;
    }

    private boolean isShortServiceFollowUp(String response) {
        if (response == null) {
            return false;
        }

        String normalized = response.toLowerCase(Locale.ROOT)
                .trim()
                .replaceAll("[.,!?]+", "")
                .replaceAll("\\s+", " ");

        if (normalized.isEmpty()) {
            return false;
        }

        switch (normalized) {
            case "yes":
            case "yeah":
            case "yep":
            case "yes please":
            case "sure":
            case "ok":
            case "okay":
            case "okay please":
            case "go ahead":
            case "please do":
            case "do it":
            case "book it":
            case "confirm":
            case "proceed":
            case "no":
            case "no thanks":
            case "not now":
            case "cancel":
            case "cancel it":
            case "skip":
            case "haan":
            case "haan ji":
            case "theek hai":
            case "kar do":
            case "nahi":
            case "mat karo":
                return true;
            default:
                return normalized.split("\\s+").length <= 3
                        && ("yes".equals(normalized)
                        || "no".equals(normalized)
                        || normalized.startsWith("yes ")
                        || normalized.startsWith("no "));
        }
    }

    private void clearFollowUpRoute() {
        activeFollowUpRoute = FOLLOW_UP_ROUTE_NONE;
    }

    private void markServiceFollowUpRoute() {
        activeFollowUpRoute = FOLLOW_UP_ROUTE_SERVICE_RSA;
    }

    // =============================================
    //  ACTION CONFIRMATION HANDLER
    // =============================================
    private void handleConfirmationResponse(String response) {
        String r = response.toLowerCase(Locale.ROOT).trim().replaceAll("[.,!?]+", "").trim();   // strip punctuation

        boolean isYes = r.equals("yes") || r.equals("yeah") || r.equals("yep") || r.equals("sure") || r.equals("ok") || r.equals("okay") || r.equals("do it") || r.equals("go ahead") || r.equals("please") || r.equals("y") || r.startsWith("yes") || r.startsWith("sure") || r.startsWith("go ahead") || r.startsWith("please do") || r.contains("yes") || r.contains("yeah") || r.contains("yep") || r.contains("sure") || r.contains("okay") || r.contains("go ahead") ||
                // Hindi / multilingual equivalents
                r.contains("\u0939\u093e\u0902") ||       // हां (haan)
                r.contains("\u0939\u093e\u0901") ||       // हाँ (haa~)
                r.contains("\u0939\u093e") ||              // हा (haa)
                r.contains("\u091c\u0940") ||              // जी (ji)
                r.contains("\u091c\u0940 \u0939\u093e\u0902") ||  // जी हां (ji haan)
                r.contains("\u0905\u091a\u094d\u091b\u093e");     // अच्छा (accha)

        boolean isNo = r.equals("no") || r.equals("nah") || r.equals("nope") || r.equals("cancel") || r.equals("never mind") || r.equals("skip") || r.equals("n") || r.startsWith("no") || r.startsWith("don't") || r.startsWith("cancel") || r.contains("\u0928\u0939\u0940\u0902") ||       // नहीं (nahin)
                r.contains("\u0928\u093e");                      // ना (na)

        UnifiedIntentClassifier.IntentResult action = pendingAction;

        // Reset confirmation state
        pendingAction = null;
        isWaitingForConfirmation = false;

        if (isYes && action != null) {
            Log.d(TAG, "[Action] User confirmed: " + action.action);
            runOnUiThread(() -> executeAction(action));
        } else if (isNo) {
            Log.d(TAG, "[Action] User declined.");
            runOnUiThread(() -> addAiMessage("Alright, no changes made. Let me know if you need anything else!"));
            speakActionMessage("Alright, no changes made. Let me know if you need anything else!");
        } else {
            // Ambiguous response — treat as "no" and process as a new question
            Log.d(TAG, "[Action] Ambiguous confirmation response, treating as new question.");
            runOnUiThread(() -> addAiMessage("I'll take that as a no for now."));
            speakActionMessage("I'll take that as a no for now.");
            // Process the response as a new question
            askUserQuestion(response);
        }
    }

    /**
     * Execute a confirmed action by calling the appropriate VHAL control method.
     * Uses string-based action names from UnifiedIntentClassifier.
     */
    private void executeAction(UnifiedIntentClassifier.IntentResult result) {
        if (BuildConfig.DEBUG) {
            Log.d(ROUTER_TAG, "Executing action: " + result.action);
        }
        switch (result.action) {
            case "HVAC_AC_ON":
                turnOnAC();
                break;
            case "HVAC_AC_OFF":
                turnOffAC();
                break;
            case "HVAC_TEMP_UP":
                // Ensure AC is on, then increase by 2°C
                try {
                    if (!isACOn()) turnOnAC();
                } catch (Exception ignored) {
                }
                float currentTemp = getCurrentTemp(HVAC_AREA_DRIVER);
                float newTemp;
                if (currentTemp <= 16.0f || currentTemp < 0) {
                    newTemp = 22.0f;
                } else {
                    newTemp = Math.min(currentTemp + 2.0f, 26.0f);
                }
                setHvacTemperature(HVAC_AREA_DRIVER, newTemp);
                addAiMessage("🌡️ Temperature increased to " + newTemp + "°C.");
                speakActionMessage("Temperature increased to " + newTemp + " degrees.");
                break;
            case "HVAC_TEMP_DOWN":
                try {
                    if (!isACOn()) turnOnAC();
                } catch (Exception ignored) {
                }
                float curTemp = getCurrentTemp(HVAC_AREA_DRIVER);
                float lowTemp;
                if (curTemp >= 26.0f || curTemp < 0) {
                    lowTemp = 22.0f;
                } else {
                    lowTemp = Math.max(curTemp - 2.0f, 16.0f);
                }
                setHvacTemperature(HVAC_AREA_DRIVER, lowTemp);
                addAiMessage("🌡️ Temperature decreased to " + lowTemp + "°C.");
                speakActionMessage("Temperature decreased to " + lowTemp + " degrees.");
                break;
            case "SUNROOF_OPEN":
                openSunroof();
                break;
            case "SUNROOF_CLOSE":
                closeSunroof();
                break;
            case "FAN_INCREASE":
                addAiMessage("💨 Increasing fan speed for better air circulation.");
                try {
                    if (carPropertyManager != null) {
                        int fanId = VehiclePropertyIds.HVAC_FAN_SPEED;
                        CarPropertyConfig<?> config = carPropertyManager.getCarPropertyConfig(fanId);
                        if (config != null && config.getAreaIds().length > 0) {
                            int areaId = config.getAreaIds()[0];
                            int currentFan = carPropertyManager.getIntProperty(fanId, areaId);
                            carPropertyManager.setIntProperty(fanId, areaId, Math.min(currentFan + 1, 7));
                            addAiMessage("✅ Fan speed increased.");
                            speakActionMessage("Fan speed increased.");
                        } else {
                            addAiMessage("⚠️ Fan speed control not available.");
                            speakActionMessage("Fan speed control not available.");
                        }
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Failed to increase fan speed: " + e.getMessage());
                    addAiMessage("⚠️ Could not adjust fan speed.");
                    speakActionMessage("Could not adjust fan speed.");
                }
                break;
            case "FAN_DECREASE":
                addAiMessage("💨 Decreasing fan speed.");
                try {
                    if (carPropertyManager != null) {
                        int fanId = VehiclePropertyIds.HVAC_FAN_SPEED;
                        CarPropertyConfig<?> config = carPropertyManager.getCarPropertyConfig(fanId);
                        if (config != null && config.getAreaIds().length > 0) {
                            int areaId = config.getAreaIds()[0];
                            int currentFan = carPropertyManager.getIntProperty(fanId, areaId);
                            carPropertyManager.setIntProperty(fanId, areaId, Math.max(currentFan - 1, 1));
                            addAiMessage("✅ Fan speed decreased.");
                            speakActionMessage("Fan speed decreased.");
                        } else {
                            addAiMessage("⚠️ Fan speed control not available.");
                            speakActionMessage("Fan speed control not available.");
                        }
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Failed to decrease fan speed: " + e.getMessage());
                    addAiMessage("⚠️ Could not adjust fan speed.");
                    speakActionMessage("Could not adjust fan speed.");
                }
                break;
            default:
                addAiMessage("⚠️ Action not supported yet.");
                break;
        }
    }

    // =============================================
    //  TEMPERATURE COMMAND HANDLER (extracted)
    // =============================================
    private void handleTemperatureCommand(String q) {
        // Ensure AC is ON
        try {
            if (!isACOn()) {
                turnOnAC();
            }
        } catch (Exception ignored) {
        }

        // Driver is DEFAULT
        boolean passenger = q.contains("passenger");

        // 1️⃣ Explicit temperature (number)
        Float requestedTemp = extractRequestedTemperature(q);

        if (requestedTemp != null && requestedTemp >= TEMP_QUERY_MIN_C && requestedTemp <= TEMP_QUERY_MAX_C) {

            float tempToSet = clampTemperature(requestedTemp);
            runOnUiThread(() -> {
                if (passenger) {
                    setHvacTemperature(HVAC_AREA_PASSENGER, tempToSet);
                    addAiMessage("🌡️ Setting passenger temperature to " + formatTemperatureForUser(tempToSet) + "°C.");
                } else {
                    setHvacTemperature(HVAC_AREA_DRIVER, tempToSet);
                    addAiMessage("🌡️ Setting temperature to " + formatTemperatureForUser(tempToSet) + "°C.");
                }
            });
            speakActionMessage(passenger ? "Setting passenger temperature to " + formatTemperatureForUser(clampTemperature(requestedTemp)) + " degrees." : "Setting temperature to " + formatTemperatureForUser(clampTemperature(requestedTemp)) + " degrees.");
            return;
        }

        // 2️⃣ Relative change (±2°C with LO/HI escape)
        boolean wantsIncrease = q.contains("increase") || q.contains("up") || q.contains("warmer");
        boolean wantsDecrease = q.contains("decrease") || q.contains("reduce") || q.contains("down") || q.contains("cooler");

        runOnUiThread(() -> {
            int area = passenger ? HVAC_AREA_PASSENGER : HVAC_AREA_DRIVER;
            float current = getCurrentTemp(area);
            float newTempVal = current;

            if (wantsIncrease) {
                if (current <= 16.0f || current < 0) {
                    newTempVal = 18.0f;
                } else {
                    newTempVal = Math.min(current + 2.0f, 26.0f);
                }
            }

            if (wantsDecrease) {
                if (current >= 26.0f || current < 0) {
                    newTempVal = 24.0f;
                } else {
                    newTempVal = Math.max(current - 2.0f, 16.0f);
                }
            }

            newTempVal = clampTemperature(newTempVal);
            setHvacTemperature(area, newTempVal);

            String spokenMsg = passenger ? "Setting passenger temperature to " + formatTemperatureForUser(newTempVal) + " degrees." : "Setting temperature to " + formatTemperatureForUser(newTempVal) + " degrees.";
            addAiMessage(passenger ? "🌡️ Setting passenger temperature to " + formatTemperatureForUser(newTempVal) + "°C." : "🌡️ Setting temperature to " + formatTemperatureForUser(newTempVal) + "°C.");
            speakActionMessage(spokenMsg);
        });
    }

    // ===============================
    //  SHARED STREAMING PIPELINE
    // ===============================

    private void runStreamingPrompt(String finalPrompt, LlmEngine engine) {

        final StringBuilder fullResponse = new StringBuilder();
        generationCancelled = false;  // Reset cancellation flag
        sarvamPipelineCancelled = false;
        final String replyLanguageForTurn = SarvamSpeechService.normalizeLanguageCode(replyLanguageCode);

        // If the requested engine is null, try to fallback
        LlmEngine activeEngine = engine;
        if (activeEngine == null) {
            // Try online first, then local
            if (isInternetAvailable() && onlineLlm != null) {
                activeEngine = onlineLlm;
                Log.d(TAG, "[Router] Primary engine null, falling back to online");
            } else if (llmRunner != null) {
                activeEngine = llmRunner;
                Log.d(TAG, "[Router] Primary engine null, falling back to local");
            } else {
                runOnUiThread(() -> addAiMessage("⚠️ No AI engine available. " + "Please ensure the model file is loaded or connect to the internet."));
                return;
            }
        }

        runOnUiThread(this::startAiStreamingBubble);

        final long startTime = System.currentTimeMillis();
        final long[] firstTokenTime = {0};
        if (activeEngine == null) {
            runOnUiThread(() -> addAiMessage("⚠️ Engine not ready yet. Just a minute while I set it up for you!"));
            return;
        }
        final LlmEngine finalEngine = activeEngine;
        activeGeneratingEngine = finalEngine;  // Track for cancellation
        final boolean shouldStreamSarvamTts = false;
        final boolean shouldStreamOfflineTts = true;
        if (shouldStreamOfflineTts && offlineAssistantTtsPlayer != null) {
            offlineAssistantTtsPlayer.stop();
        }
        final long sarvamTurnId = shouldStreamSarvamTts ? beginSarvamOutputTurn(true) : 0;
        final AssistantTtsChunker sarvamTtsChunker = shouldStreamSarvamTts ? new AssistantTtsChunker() : null;
        final AssistantTtsChunker offlineTtsChunker = shouldStreamOfflineTts ? new AssistantTtsChunker(true) : null;
        final int[] ttsChunkIndex = {0};

        try {

            finalEngine.generateResponseAsync(finalPrompt, new ProgressListener<String>() {

                @Override
                public void run(String chunk, boolean done) {

                    // Check if generation was cancelled
                    if (generationCancelled) {
                        if (!done) return;  // Swallow remaining tokens
                        // On done, finalize the partial response
                        runOnUiThread(() -> {
                            if (aiStreamingBubble != null && fullResponse.length() > 0) {
                                markwon.setMarkdown(aiStreamingBubble, fullResponse + "\n\n_⏹️ Generation stopped_");
                                scrollToBottom();
                            }
                            activeGeneratingEngine = null;
                        });
                        return;
                    }

                    if (shouldStreamSarvamTts && sarvamTtsChunker != null) {
                        for (String speakableChunk : sarvamTtsChunker.feed(chunk)) {
                            speakAssistantChunkWithSarvam(speakableChunk, replyLanguageForTurn, sarvamTurnId, ttsChunkIndex[0]++);
                        }

                        if (done) {
                            for (String speakableChunk : sarvamTtsChunker.flush()) {
                                speakAssistantChunkWithSarvam(speakableChunk, replyLanguageForTurn, sarvamTurnId, ttsChunkIndex[0]++);
                            }
                            notifyOnlineSpeechQueueFinished();
                        }
                    }

                    if (shouldStreamOfflineTts && offlineTtsChunker != null) {
                        for (String speakableChunk : offlineTtsChunker.feed(chunk)) {
                            speakAssistantChunkWithOfflineTts(speakableChunk);
                        }

                        if (done) {
                            for (String speakableChunk : offlineTtsChunker.flush()) {
                                speakAssistantChunkWithOfflineTts(speakableChunk);
                            }
                            notifyOfflineSpeechQueueFinished();
                        }
                    }

                    if (firstTokenTime[0] == 0) {
                        firstTokenTime[0] = System.currentTimeMillis();
                        long latency = firstTokenTime[0] - startTime;
                        Log.d("Performance", "First token latency: " + latency + " ms");
                    }

                    runOnUiThread(() -> {
                        updateAiStreamingBubble(chunk);

                        fullResponse.append(chunk);

                        if (done) {
                            long timeToFirstToken = firstTokenTime[0] - startTime;
                            Log.d("Performance", "Inference Time (prompt sent → first token): " + timeToFirstToken + " ms");

                            String completedResponse = fullResponse.toString();
                            markwon.setMarkdown(aiStreamingBubble, completedResponse);
                            scrollToBottom();
                            activeGeneratingEngine = null;  // Generation complete
                        }
                    });
                }
            });

        } catch (Exception e) {

            Log.e(TAG, "[Router] Engine failed, attempting fallback", e);

            // Automotive safety: if online fails, fall back to local
            if (finalEngine instanceof OnlineLlm && llmRunner != null) {
                runStreamingPrompt(finalPrompt, llmRunner);
            } else if (finalEngine instanceof LlmRunner && onlineLlm != null && isInternetAvailable()) {
                runStreamingPrompt(finalPrompt, onlineLlm);
            } else {
                runOnUiThread(() -> addAiMessage("⚠️ Assistant temporarily unavailable."));
            }
        }

    }

    private void sendMapIntent(String userQuery) {
        try {

            String prompt = "Extract the destination place from the command.\n" + "If there is NO place mentioned, return EXACTLY: NO_LOCATION\n" + "Do not add any explanation, prefix, punctuation, or extra words.\n" + "Return ONLY the place name or NO_LOCATION.\n\n" + "Command: " + userQuery + "\nPlace:";

            StringBuilder extractedBuffer = new StringBuilder();

            llmRunner.generateResponseAsync(prompt, (chunk, done) -> {
                if (chunk != null && !chunk.isEmpty()) {
                    extractedBuffer.append(chunk);
                }

                if (!done) return;

                String modelOutput = extractedBuffer.toString();
                String result = normalizeExtractedDestination(modelOutput);

                if (result == null) {
                    result = extractDestinationHeuristically(userQuery);
                }

                final String destination = result;
                Log.d(ROUTER_TAG, "[Maps] rawExtractorOutput='" + modelOutput + "'");
                Log.d(ROUTER_TAG, "[Maps] resolvedDestination='" + destination + "'");

                runOnUiThread(() -> {
                    try {

                        Intent intent;

                        // If model says no location → just open Maps
                        if (destination == null || destination.isEmpty() || destination.length() < 2) {

                            intent = new Intent(Intent.ACTION_VIEW);
                            intent.setPackage("com.google.android.apps.maps");

                        } else {
                            Uri uri = buildMapsUri(userQuery, destination);

                            intent = new Intent(Intent.ACTION_VIEW, uri);
                            intent.setPackage("com.google.android.apps.maps");
                        }

                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(intent);

                    } catch (Exception e) {
                        Log.e(TAG, "Failed to launch Maps", e);
                        addAiMessage("❌ Failed to open location.");
                    }
                });
            });

        } catch (Exception e) {
            Log.e(TAG, "SLM extraction failed", e);
            addAiMessage("❌ Failed to understand destination.");
        }
    }

    private Uri buildMapsUri(String userQuery, String destination) {
        String qLower = userQuery == null ? "" : userQuery.toLowerCase(Locale.ROOT);
        if (isNavigationQuery(qLower)) {
            return Uri.parse("google.navigation:q=" + Uri.encode(destination));
        }
        return Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(destination));
    }

    private boolean isNavigationQuery(String qLower) {
        return qLower.contains("navigate") || qLower.contains("navigation") || qLower.contains("direction") || qLower.contains("route") || qLower.contains("take me") || qLower.contains("reach");
    }

    private String normalizeExtractedDestination(String rawOutput) {
        return MapDestinationExtractor.normalizeExtractedDestination(rawOutput);
    }

    private String extractDestinationHeuristically(String userQuery) {
        return MapDestinationExtractor.extractDestinationHeuristically(userQuery);
    }


    private void sendSettingsIntent() {
        try {
            Intent intent = new Intent(android.provider.Settings.ACTION_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to open system settings", e);
            addAiMessage("❌ Failed to open Settings.");
        }
    }

    private void sendMusicIntent() {
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_APP_MUSIC);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            startActivity(intent);

        } catch (Exception e) {
            Log.e(TAG, "Failed to open music app", e);
            addAiMessage("❌ No music app found.");
        }
    }

    // ===============================
    //  SPOTIFY PLAYBACK
    // ===============================

    /**
     * Check if the user explicitly asked for Spotify by name.
     */
    private boolean isSpotifyRequested(String query) {
        if (query == null) return false;
        String q = query.toLowerCase(Locale.ROOT);
        return q.contains("spotify") || q.contains("spotfiy");
    }

    /**
     * Smart Spotify routing with 4-tier fallback (ported from AI Projects):
     * 1. Spotify App Remote SDK (in-app, no app switch)
     * 2. MediaBrowser/MediaSession (works with Spotify Automotive / AAOS)
     * 3. Intent-based deep links (MEDIA_PLAY_FROM_SEARCH, spotify: URI, etc.)
     * 4. Launch Spotify app directly
     * <p>
     * Falls back to generic music app if all Spotify paths fail.
     */
    private void trySpotifyPlayOrLaunch(String query) {
        // Parse the query for specific content type using SpotifyIntentBuilder
        String song = SpotifyIntentBuilder.extractSongFromQuery(query);
        String artist = SpotifyIntentBuilder.extractArtistFromQuery(query);
        String album = SpotifyIntentBuilder.extractAlbumFromQuery(query);
        String playlist = SpotifyIntentBuilder.extractPlaylistFromQuery(query);
        String genre = SpotifyIntentBuilder.extractGenreFromQuery(query);

        // Determine the best search term
        String term = song;
        if (term == null) term = artist;
        if (term == null) term = album;
        if (term == null) term = playlist;
        if (term == null) term = genre;

        // 0) Pre-check: Is the Spotify app even installed on this device?
        if (spotifyController != null && !spotifyController.isSpotifyInstalled()) {
            Log.w(TAG, "[Spotify] App not installed — skipping all Spotify paths");
            runOnUiThread(() -> addAiMessage("⚠️ Spotify is not installed. Playing on the best available music app instead."));
            speakActionMessage("Spotify is not installed. Playing on the best available music app instead.");
            // Fall through to generic music app
            runOnUiThread(this::sendMusicIntent);
            return;
        }

        // 1) Try Spotify App Remote SDK — plays in-app without switching to Spotify UI
        if (spotifyController != null && spotifyController.isConfigured()) {
            if (!spotifyController.isConnected()) {
                Log.i(TAG, "[Spotify] Not connected — attempting on-demand blocking connect...");
                spotifyController.connectBlocking(5000);
            }

            if (spotifyController.isConnected()) {
                // Lazily request Web API auth token on first play attempt
                if (!spotifyController.hasValidToken()) {
                    spotifyController.requestAuth(this);
                }

                String displayInfo = null;
                // Determine what to play but DON'T play yet — we'll delay first
                String playType = null;   // "song", "artist", "album", "playlist", "genre", "search"
                String playTerm = null;

                if (song != null) {
                    playType = "song";
                    playTerm = song;
                } else if (artist != null) {
                    playType = "artist";
                    playTerm = artist;
                } else if (album != null) {
                    playType = "album";
                    playTerm = album;
                } else if (playlist != null) {
                    playType = "playlist";
                    playTerm = playlist;
                } else if (genre != null) {
                    playType = "genre";
                    playTerm = genre;
                } else {
                    playType = "search";
                    playTerm = query.replaceAll("(?i)(play|on spotify|please)", "").trim();
                }

                if (playType != null && playTerm != null) {
                    // Show UI message and speak BEFORE the delay
                    final String previewTerm = playTerm;
                    runOnUiThread(() -> addAiMessage("🎵 Playing " + previewTerm + " on Spotify."));
                    speakActionMessage("Playing " + previewTerm + " on Spotify.");

                    // Wait 3 seconds so TTS can finish before music starts
                    delayBeforePlayback();

                    // Now actually play
                    switch (playType) {
                        case "song":
                            displayInfo = spotifyController.searchPlayAndDescribe(playTerm);
                            break;
                        case "artist":
                            displayInfo = spotifyController.playArtistAndDescribe(playTerm);
                            break;
                        case "album":
                            displayInfo = spotifyController.playAlbumAndDescribe(playTerm);
                            break;
                        case "playlist":
                            displayInfo = spotifyController.playPlaylistAndDescribe(playTerm);
                            break;
                        case "genre":
                            if (spotifyController.playGenre(playTerm)) {
                                displayInfo = playTerm + " music";
                            }
                            break;
                        case "search":
                            displayInfo = spotifyController.searchPlayAndDescribe(playTerm);
                            break;
                    }

                    if (displayInfo != null) {
                        return; // Already showed message above, playback started
                    }
                }
                Log.d(TAG, "[Spotify] SDK play failed, falling back to MediaBrowser...");
            } else {
                Log.d(TAG, "[Spotify] SDK unavailable (not connected), trying MediaBrowser...");
            }
        }

        // 2) Try MediaBrowser/MediaSession approach — works with Spotify Automotive
        //    The Automotive variant exposes MediaBrowserService instead of App Remote SDK.
        String searchTerm = (term != null) ? term : query.replaceAll("(?i)(play|on spotify|from spotify|please)", "").trim();
        if (searchTerm != null && searchTerm.length() > 1 && spotifyMediaBrowserPlayer != null) {
            Log.i(TAG, "[Spotify] Trying MediaBrowser playFromSearch: " + searchTerm);

            // Show UI message and speak BEFORE the delay
            final String displayTerm = searchTerm;
            runOnUiThread(() -> addAiMessage("🎵 Playing " + displayTerm + " on Spotify."));
            speakActionMessage("Playing " + displayTerm + " on Spotify.");

            // Wait 3 seconds so TTS can finish before music starts
            delayBeforePlayback();

            boolean played = spotifyMediaBrowserPlayer.playFromSearch(searchTerm, "com.spotify.music", 5000);
            if (played) {
                return; // Already showed message above
            }
            Log.d(TAG, "[Spotify] MediaBrowser playFromSearch failed, trying intents...");
        }

        // 3) Try intent-based Spotify deep links/search intents
        if (term != null && term.length() > 1) {
            final String displayTerm = term;
            runOnUiThread(() -> addAiMessage("🎵 Playing " + displayTerm + " on Spotify."));
            speakActionMessage("Playing " + displayTerm + " on Spotify.");

            // Wait 3 seconds so TTS can finish before music starts
            delayBeforePlayback();

            List<Intent> spotifyIntents = SpotifyIntentBuilder.buildSongIntents(term);
            for (Intent intent : spotifyIntents) {
                if (startIntentOnMainThread(intent)) {
                    return; // Already showed message above
                }
            }
        }

        // 4) Final fallback: launch Spotify app directly
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.spotify.music");
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            runOnUiThread(() -> addAiMessage("🎵 Opened Spotify."));
            speakActionMessage("Opened Spotify.");
            delayBeforePlayback();
            if (startIntentOnMainThread(launch)) {
                return;
            }
        }

        // All Spotify paths failed — open generic music app
        Log.w(TAG, "[Spotify] All paths exhausted — falling back to generic music app");
        runOnUiThread(this::sendMusicIntent);
        runOnUiThread(() -> addAiMessage("🎵 Opening Music."));
        speakActionMessage("Opening Music.");
    }

    /**
     * Delay before starting music playback so that TTS ("Playing X on Spotify")
     * can finish speaking before the music audio begins.
     */
    private void delayBeforePlayback() {
        try {
            Log.d(TAG, "[Spotify] Waiting 3s before starting playback...");
            Thread.sleep(3000);
        } catch (InterruptedException e) {
            Log.w(TAG, "[Spotify] Playback delay interrupted");
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Safely start an intent on the main thread. Returns true if launched without exception.
     */
    private boolean startIntentOnMainThread(Intent intent) {
        if (intent == null) return false;
        try {
            final boolean[] result = {false};
            final Object lock = new Object();
            runOnUiThread(() -> {
                try {
                    if (intent.resolveActivity(getPackageManager()) != null) {
                        startActivity(intent);
                        synchronized (lock) {
                            result[0] = true;
                            lock.notifyAll();
                        }
                    } else {
                        synchronized (lock) {
                            lock.notifyAll();
                        }
                    }
                } catch (Exception e) {
                    Log.w(TAG, "startIntentOnMainThread failed", e);
                    synchronized (lock) {
                        lock.notifyAll();
                    }
                }
            });
            synchronized (lock) {
                lock.wait(3000);
            }
            return result[0];
        } catch (Exception e) {
            Log.w(TAG, "startIntentOnMainThread error", e);
            return false;
        }
    }

    private float getCurrentTemp(int areaId) {
        try {
            return carPropertyManager.getFloatProperty(VehiclePropertyIds.HVAC_TEMPERATURE_SET, areaId);
        } catch (Exception e) {
            return -1f; // treat as LO/HI
        }
    }


    // ===============================
    //  SUNROOF CONTROL VIA VHAL
    // ===============================

    /**
     * Opens the sunroof by setting WINDOW_MOVE to a positive value.
     * The sunroof will automatically stop when fully open.
     */
    private void openSunroof() {
        try {
            if (carPropertyManager == null) {
                Log.e(TAG, "CarPropertyManager not initialized");
                addAiMessage("❌ Car service not available.");
                return;
            }

            int windowMoveId = VehiclePropertyIds.WINDOW_MOVE;
            //SDG int sunroofAreaId = VehicleAreaWindow.WINDOW_ROOF_TOP_1;

            // Check if sunroof is supported
            CarPropertyConfig<?> config = carPropertyManager.getCarPropertyConfig(windowMoveId);
            if (config == null) {
                Log.e(TAG, "WINDOW_MOVE property not available");
                addAiMessage("❌ Sunroof control not supported on this vehicle.");
                return;
            }

            // Check if ROOF_TOP_1 area is supported
            boolean areaSupported = false;
            for (int areaId : config.getAreaIds()) {
                /* SDG if (areaId == sunroofAreaId) {
                    areaSupported = true;
                    break;
                }*/
            }

            if (!areaSupported) {
                Log.e(TAG, "Sunroof area not supported. Available areas: " + java.util.Arrays.toString(config.getAreaIds()));
                addAiMessage("❌ Sunroof not available on this vehicle.");
                return;
            }

            // Set WINDOW_MOVE to positive value to open (Max speed = 1)
            //carPropertyManager.setIntProperty(windowMoveId, sunroofAreaId, 1);
            Log.d(TAG, "Sunroof opening command sent!");
            addAiMessage("☀️ Opening sunroof...");
            speakActionMessage("Opening sunroof.");

        } catch (SecurityException se) {
            Log.e(TAG, "Permission denied for sunroof control: " + se.getMessage());
            addAiMessage("❌ Permission denied for sunroof control.");
        } catch (Exception e) {
            Log.e(TAG, "Failed to open sunroof: " + e.getMessage(), e);
            addAiMessage("❌ Failed to open sunroof.");
        }
    }

    /**
     * Closes the sunroof by setting WINDOW_MOVE to a negative value.
     * The sunroof will automatically stop when fully closed.
     */
    private void closeSunroof() {
        try {
            if (carPropertyManager == null) {
                Log.e(TAG, "CarPropertyManager not initialized");
                addAiMessage("❌ Car service not available.");
                return;
            }

            int windowMoveId = VehiclePropertyIds.WINDOW_MOVE;
            //SDG int sunroofAreaId = VehicleAreaWindow.WINDOW_ROOF_TOP_1;

            // Check if sunroof is supported
            CarPropertyConfig<?> config = carPropertyManager.getCarPropertyConfig(windowMoveId);
            if (config == null) {
                Log.e(TAG, "WINDOW_MOVE property not available");
                addAiMessage("❌ Sunroof control not supported on this vehicle.");
                return;
            }

            // Set WINDOW_MOVE to negative value to close (Min speed = -1)
            //carPropertyManager.setIntProperty(windowMoveId, sunroofAreaId, -1);
            Log.d(TAG, "Sunroof closing command sent!");
            addAiMessage("🌙 Closing sunroof...");
            speakActionMessage("Closing sunroof.");

        } catch (SecurityException se) {
            Log.e(TAG, "Permission denied for sunroof control: " + se.getMessage());
            addAiMessage("❌ Permission denied for sunroof control.");
        } catch (Exception e) {
            Log.e(TAG, "Failed to close sunroof: " + e.getMessage(), e);
            addAiMessage("❌ Failed to close sunroof.");
        }
    }

    /**
     * Stops sunroof movement by setting WINDOW_MOVE to 0.
     */
    private void stopSunroof() {
        try {
            if (carPropertyManager == null) {
                return;
            }

            int windowMoveId = VehiclePropertyIds.WINDOW_MOVE;
            //SDG int sunroofAreaId = VehicleAreaWindow.WINDOW_ROOF_TOP_1;

            //SDG carPropertyManager.setIntProperty(windowMoveId, sunroofAreaId, 0);
            Log.d(TAG, "Sunroof stopped");

        } catch (Exception e) {
            Log.e(TAG, "Failed to stop sunroof: " + e.getMessage());
        }
    }

    /**
     * Gets the current sunroof position (0 = closed, Max = fully open).
     */
    private int getSunroofPosition() {
        try {
            if (carPropertyManager == null) {
                return -1;
            }

            int windowPosId = VehiclePropertyIds.WINDOW_POS;
            //SDG int sunroofAreaId = VehicleAreaWindow.WINDOW_ROOF_TOP_1;

            //SDG return carPropertyManager.getIntProperty(windowPosId, sunroofAreaId);

        } catch (Exception e) {
            Log.e(TAG, "Failed to get sunroof position: " + e.getMessage());
            return -1;
        }
        return -1;
    }

    // ===============================
    //  HVAC AC CONTROL VIA VHAL
    // ===============================

    /**
     * Turns on the AC by setting HVAC_AC_ON to true.
     */
    private void turnOnAC() {
        try {
            if (carPropertyManager == null) {
                Log.e(TAG, "CarPropertyManager not initialized");
                addAiMessage("❌ Car service not available.");
                return;
            }

            int hvacAcOnId = VehiclePropertyIds.HVAC_AC_ON;

            // Get the property config to find the correct area ID
            CarPropertyConfig<?> config = carPropertyManager.getCarPropertyConfig(hvacAcOnId);
            if (config == null) {
                Log.e(TAG, "HVAC_AC_ON property not available");
                addAiMessage("❌ AC control not supported on this vehicle.");
                return;
            }

            // Get the first available area ID for HVAC_AC_ON
            int[] areaIds = config.getAreaIds();
            if (areaIds.length == 0) {
                Log.e(TAG, "No area IDs available for HVAC_AC_ON");
                addAiMessage("❌ AC control not available.");
                return;
            }

            int areaId = areaIds[0]; // Use first available area

            // Set HVAC_AC_ON to true
            carPropertyManager.setBooleanProperty(hvacAcOnId, areaId, true);
            Log.d(TAG, "AC turned ON (areaId: " + areaId + ")");
            addAiMessage("❄️ AC turned ON.");
            speakActionMessage("AC turned ON.");

        } catch (SecurityException se) {
            Log.e(TAG, "Permission denied for AC control: " + se.getMessage());
            addAiMessage("❌ Permission denied for AC control.");
        } catch (Exception e) {
            Log.e(TAG, "Failed to turn on AC: " + e.getMessage(), e);
            addAiMessage("❌ Failed to turn on AC.");
        }
    }

    /**
     * Turns off the AC by setting HVAC_AC_ON to false.
     */
    private void turnOffAC() {
        try {
            if (carPropertyManager == null) {
                Log.e(TAG, "CarPropertyManager not initialized");
                addAiMessage("❌ Car service not available.");
                return;
            }

            int hvacAcOnId = VehiclePropertyIds.HVAC_AC_ON;

            // Get the property config to find the correct area ID
            CarPropertyConfig<?> config = carPropertyManager.getCarPropertyConfig(hvacAcOnId);
            if (config == null) {
                Log.e(TAG, "HVAC_AC_ON property not available");
                addAiMessage("❌ AC control not supported on this vehicle.");
                return;
            }

            // Get the first available area ID for HVAC_AC_ON
            int[] areaIds = config.getAreaIds();
            if (areaIds.length == 0) {
                Log.e(TAG, "No area IDs available for HVAC_AC_ON");
                addAiMessage("❌ AC control not available.");
                return;
            }

            int areaId = areaIds[0]; // Use first available area

            // Set HVAC_AC_ON to false
            carPropertyManager.setBooleanProperty(hvacAcOnId, areaId, false);
            Log.d(TAG, "AC turned OFF (areaId: " + areaId + ")");
            addAiMessage("🌡️ AC turned OFF.");
            speakActionMessage("AC turned OFF.");

        } catch (SecurityException se) {
            Log.e(TAG, "Permission denied for AC control: " + se.getMessage());
            addAiMessage("❌ Permission denied for AC control.");
        } catch (Exception e) {
            Log.e(TAG, "Failed to turn off AC: " + e.getMessage(), e);
            addAiMessage("❌ Failed to turn off AC.");
        }
    }

    /**
     * Gets the current AC state.
     */
    private boolean isACOn() {
        try {
            if (carPropertyManager == null) {
                return false;
            }

            int hvacAcOnId = VehiclePropertyIds.HVAC_AC_ON;
            CarPropertyConfig<?> config = carPropertyManager.getCarPropertyConfig(hvacAcOnId);

            if (config == null || config.getAreaIds().length == 0) {
                return false;
            }

            int areaId = config.getAreaIds()[0];
            return carPropertyManager.getBooleanProperty(hvacAcOnId, areaId);

        } catch (Exception e) {
            Log.e(TAG, "Failed to get AC state: " + e.getMessage());
            return false;
        }
    }

    // ===============================
// HVAC TEMPERATURE CONTROL
// ===============================
    private void setHvacTemperature(int areaId, float targetTemp) {
        try {
            carPropertyManager.setFloatProperty(VehiclePropertyIds.HVAC_TEMPERATURE_SET, areaId, targetTemp);

            Log.d(TAG, "HVAC TEMP SET areaId=" + areaId + " target=" + targetTemp);

        } catch (Exception e) {
            Log.e(TAG, "Failed to set HVAC temperature", e);
            addAiMessage("❌ Unable to set temperature.");
        }
    }

    private void changeDriverTemp(float delta) {
        try {
            float current = carPropertyManager.getFloatProperty(VehiclePropertyIds.HVAC_TEMPERATURE_SET, HVAC_AREA_DRIVER);
            setHvacTemperature(HVAC_AREA_DRIVER, current + delta);
        } catch (Exception e) {
            Log.e(TAG, "Failed to change driver temp", e);
        }
    }

    private void changePassengerTemp(float delta) {
        try {
            float current = carPropertyManager.getFloatProperty(VehiclePropertyIds.HVAC_TEMPERATURE_SET, HVAC_AREA_PASSENGER);
            setHvacTemperature(HVAC_AREA_PASSENGER, current + delta);
        } catch (Exception e) {
            Log.e(TAG, "Failed to change passenger temp", e);
        }
    }

    private boolean queryContainsTemperatureValue(String q) {
        Float requested = extractRequestedTemperature(q);
        return requested != null && requested >= TEMP_QUERY_MIN_C && requested <= TEMP_QUERY_MAX_C;
    }

    private Float extractRequestedTemperature(String q) {
        if (q == null || q.trim().isEmpty()) return null;

        Matcher matcher = Pattern.compile("\\b(1[0-9]|2[0-9]|3[0-5])\\b").matcher(q);
        if (!matcher.find()) return null;

        try {
            return Float.parseFloat(matcher.group(1));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private float clampTemperature(float requested) {
        return Math.max(HVAC_TEMP_MIN_C, Math.min(HVAC_TEMP_MAX_C, requested));
    }

    private String formatTemperatureForUser(float value) {
        if (Math.abs(value - Math.round(value)) < 0.001f) {
            return String.valueOf(Math.round(value));
        }
        return String.format(Locale.US, "%.1f", value);
    }


    /**
     * Stop both TTS playback AND LLM generation.
     * Also pauses any active Spotify / media playback so the mic can listen clearly.
     * Called when user taps the voice button or otherwise interrupts.
     */
    private void stopSpeakingAndGeneration() {
        sarvamPipelineCancelled = true;
        sarvamOutputTurnCounter.incrementAndGet();
        updateVoiceButtonRecordingState(false);
        if (voiceRecorder != null && voiceRecorder.isRecording()) {
            voiceRecorder.cancel();
        }

        // Cancel offline speech recognizer if active
        if (isOfflineListening) {
            cancelOfflineVoiceCapture();
        }

        if (audioReplyPlayer != null) {
            audioReplyPlayer.stop();
        }
        if (offlineAssistantTtsPlayer != null) {
            offlineAssistantTtsPlayer.stop();
        }

        // Only cancel Sarvam cloud services when online — they are not used offline
        if (!isOfflineMode && sarvamSpeechService != null) {
            sarvamSpeechService.cancelAll();
        }

        deleteAllAssistantAudioFiles();

        // Pause Spotify / media playback so the mic can listen without music interference
        pauseSpotifyPlayback();

        // Cancel LLM generation
        generationCancelled = true;
        LlmEngine engine = activeGeneratingEngine;
        if (engine != null) {
            Log.i(TAG, "⏹️ Cancelling active LLM generation");
            engine.cancelGeneration();
            activeGeneratingEngine = null;
        }
    }

    /**
     * Pause any active Spotify playback.
     * Tries SDK pause first, then falls back to MediaSession-based pause.
     */
    private void pauseSpotifyPlayback() {
        // 1) Try Spotify App Remote SDK pause
        if (spotifyController != null && spotifyController.isConnected()) {
            try {
                boolean paused = spotifyController.pause();
                if (paused) {
                    Log.i(TAG, "[Spotify] Playback paused via SDK");
                    return;
                }
            } catch (Exception e) {
                Log.w(TAG, "[Spotify] SDK pause failed: " + e.getMessage());
            }
        }

        // 2) Fallback: pause via MediaSession (works for Spotify Automotive and other players)
        try {
            android.media.session.MediaSessionManager sessionManager = (android.media.session.MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            if (sessionManager != null) {
                List<android.media.session.MediaController> controllers = sessionManager.getActiveSessions(null);
                for (android.media.session.MediaController controller : controllers) {
                    android.media.session.PlaybackState state = controller.getPlaybackState();
                    if (state != null && state.getState() == android.media.session.PlaybackState.STATE_PLAYING) {
                        controller.getTransportControls().pause();
                        Log.i(TAG, "[Media] Paused active session: " + controller.getPackageName());
                        return;
                    }
                }
            }
        } catch (SecurityException se) {
            Log.w(TAG, "[Media] Cannot access media sessions (permission denied): " + se.getMessage());
        } catch (Exception e) {
            Log.w(TAG, "[Media] MediaSession pause failed: " + e.getMessage());
        }
    }


    private boolean isInternetAvailable() {
        Network network = connectivityManager.getActiveNetwork();
        if (network == null) return false;

        NetworkCapabilities caps = connectivityManager.getNetworkCapabilities(network);

        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);

    }

    private void updateNetworkDot(boolean online) {
        updateWifiIcon(online);
    }

    private void updateWifiIcon(boolean connected) {
        runOnUiThread(() -> {
            if (wifiStatusIcon != null) {
                // Smooth fade transition
                wifiStatusIcon.animate()
                        .alpha(0.5f)
                        .setDuration(150)
                        .withEndAction(() -> {
                            if (connected) {
                                wifiStatusIcon.setImageResource(R.drawable.ic_wifi_on);
                            } else {
                                wifiStatusIcon.setImageResource(R.drawable.ic_wifi_off);
                            }
                            wifiStatusIcon.animate()
                                    .alpha(1.0f)
                                    .setDuration(150)
                                    .start();
                        })
                        .start();
            }
        });
    }

    // State constants
    private static final int STATE_IDLE = 0;
    private static final int STATE_SPEAKING = 1;
    private static final int STATE_THINKING = 2;

    /**
     * Sets the state indicator in the top bar center
     * @param state STATE_IDLE, STATE_SPEAKING, or STATE_THINKING
     */
    public void setTopBarState(int state) {
        runOnUiThread(() -> {
            if (idleStateImage == null || speakingStateImage == null || thinkingStateImage == null) {
                return;
            }

            switch (state) {
                case STATE_IDLE:
                    showLottieState(idleStateImage, speakingStateImage, thinkingStateImage);
                    break;
                case STATE_SPEAKING:
                    showLottieState(speakingStateImage, idleStateImage, thinkingStateImage);
                    break;
                case STATE_THINKING:
                    showLottieState(thinkingStateImage, idleStateImage, speakingStateImage);
                    break;
            }
        });
    }

    /**
     * Shows the target Lottie animation and hides the others with smooth transitions.
     * Uses hardware layers during fade to keep compositing on the GPU.
     */
    private void showLottieState(com.airbnb.lottie.LottieAnimationView show,
                                 com.airbnb.lottie.LottieAnimationView hide1,
                                 com.airbnb.lottie.LottieAnimationView hide2) {
        // Hide & pause others
        hideLottie(hide1);
        hideLottie(hide2);

        // Show & play target
        if (show.getVisibility() != View.VISIBLE) {
            show.setVisibility(View.VISIBLE);
            show.setAlpha(0f);
            show.animate()
                    .alpha(0.9f)
                    .setDuration(300)
                    .withLayer()          // GPU-composited fade
                    .start();
        }
        if (!show.isAnimating()) {
            show.playAnimation();
        }
    }

    private void hideLottie(com.airbnb.lottie.LottieAnimationView lottie) {
        if (lottie.getVisibility() == View.VISIBLE) {
            lottie.animate()
                    .alpha(0.0f)
                    .setDuration(200)
                    .withLayer()          // GPU-composited fade
                    .withEndAction(() -> {
                        lottie.setVisibility(View.GONE);
                        lottie.cancelAnimation();
                    })
                    .start();
        }
    }

    /**
     * Legacy method for compatibility - maps to speaking state
     */
    public void showListeningWave(boolean show) {
        if (show) {
            setTopBarState(STATE_THINKING);
        } else {
            setTopBarState(STATE_IDLE);
        }
    }

    // ===============================
    //  OFFLINE MODE POPUP
    // ===============================

    /**
     * Show popup when car enters offline mode.
     * Informs user that the car is in offline mode and will only understand English.
     */
    private void showOfflineModePopup() {
        runOnUiThread(() -> {
            // Don't show duplicate
            if (offlineModeDialog != null && offlineModeDialog.isShowing()) {
                return;
            }

            try {
                offlineModeDialog = new MaterialAlertDialogBuilder(MainActivity.this)
                        .setTitle("📡 Offline Mode")
                        .setMessage("The car is now in offline mode.\n\n"
                                + "I will only understand English until the connection is restored.\n\n"
                                + "All requests will be processed locally.")
                        .setPositiveButton("Got it", (dialog, which) -> dialog.dismiss())
                        .setCancelable(true)
                        .create();

               // ── ONLY ADDITION: apply theme after dialog is shown ──────────
                offlineModeDialog.setOnShowListener(d -> {
                    if (offlineModeDialog.getWindow() != null) {
                        int primaryColor = ThemeManager.getInstance().getCurrentPrimaryColor();
                        int surfaceBg = ThemeUtils.blendColors(
                                primaryColor,
                                android.graphics.Color.parseColor("#0F131E"),
                                0.12f);
                        float dp = getResources().getDisplayMetrics().density;

                        // Rounded background with border
                        android.graphics.drawable.GradientDrawable bg =
                                new android.graphics.drawable.GradientDrawable();
                        bg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
                        bg.setCornerRadius(16 * dp);
                        bg.setColor(surfaceBg);
                        // Add border with primary color
                        bg.setStroke(Math.round(2 * dp),
                                android.graphics.Color.argb(100,
                                        android.graphics.Color.red(primaryColor),
                                        android.graphics.Color.green(primaryColor),
                                        android.graphics.Color.blue(primaryColor)));

                        offlineModeDialog.getWindow().setBackgroundDrawable(bg);

                        // Set text color to white, increase text sizes, and make bold
                        View dialogView = offlineModeDialog.getWindow().getDecorView();
                        TextView titleView = dialogView.findViewById(android.R.id.title);
                        if (titleView != null) {
                            titleView.setTextColor(this.getColor(R.color.white));  // Pure white
                            titleView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
                            titleView.setTypeface(titleView.getTypeface(), android.graphics.Typeface.BOLD);
                        }
                        TextView messageView = dialogView.findViewById(android.R.id.message);
                        if (messageView != null) {
                            messageView.setTextColor(0xFFFFFFFF);  // Pure white
                            messageView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
                            messageView.setTypeface(messageView.getTypeface(), android.graphics.Typeface.BOLD);
                        }

                        // Themes the "Got it" button to primaryColor automatically
                        ThemeUtils.applyTheme(
                                offlineModeDialog.getWindow().getDecorView(),
                                primaryColor);
                    }
                });



                offlineModeDialog.show();
                Log.d(TAG, "[Offline] Popup shown to user");
            } catch (Exception e) {
                Log.w(TAG, "[Offline] Could not show popup: " + e.getMessage());
            }
        });
    }

    /**
     * Dismiss the offline popup when connection is restored.
     */
    private void dismissOfflineModeDialog() {
        runOnUiThread(() -> {
            if (offlineModeDialog != null && offlineModeDialog.isShowing()) {
                try {
                    offlineModeDialog.dismiss();
                } catch (Exception ignored) {}
                offlineModeDialog = null;
                addAiMessage("✅ You're back online! Full features restored.");
                Log.d(TAG, "[Offline] Popup dismissed — connection restored");
            }
        });
    }

    private void routeRag(String question, List<RetrieverVector.Chunk> chunks) {
        clearFollowUpRoute();
        boolean internet = isInternetAvailable();
        if (internet) {
            String onlinePrompt = "You are Sarathee, the in car assistant developed by Renault.\n"
                    + "Answer in a professional, concise, and direct manner.\n"
                    + "For manual or vehicle Q&A, be straight to the point.\n"
                    + "If the answer is based on the vehicle manual, start with 'As per the manual, '.\n"
                    + "If the information is unavailable, say so clearly.\n\n"
                    + "User question:\n" + question + "\n\nAnswer:";
            runStreamingPrompt(personalizeAssistantPrompt(onlinePrompt), onlineLlm);
            return;
        }

        StringBuilder contextBuilder = buildManualContext(chunks);

        String ragPrompt = "You are Sarathee, the in car assistant developed by Renault.\n" + "Answer the user's question in detail using the context provided. It has to be structured, use pointers if required\n" + "IMPORTANT: Start your answer with 'As per the manual, ' since the information comes from the vehicle manual.\n" + "If the context does not contain the answer, say clearly that the information is not available.\n\n" + "Context:\n" + contextBuilder + "\nUser question:\n" + question + "\n\nAnswer clearly and concisely:";

        runStreamingPrompt(personalizeAssistantPrompt(ragPrompt), llmRunner);
    }

    private void routeServiceSupport(String question, boolean internet) {
        if (internet) {
            markServiceFollowUpRoute();
            runStreamingPrompt(question, serviceOnlineLlm);
            return;
        }

        clearFollowUpRoute();
        String offlinePrompt = "You are Sarathee, the in car assistant developed by Renault.\n"
                + "The user is asking about roadside assistance or vehicle service support.\n"
                + "Internet is unavailable, so you cannot access live RSA or service records.\n"
                + "Say that clearly, then provide any safe general guidance you can in a concise way.\n\n"
                + "User question:\n" + question + "\n\nAnswer:";
        runStreamingPrompt(personalizeAssistantPrompt(offlinePrompt), llmRunner);
    }

    /**
     * Route to RAG but add a note that this might not be exactly what they asked for
     * (used for AMBIGUOUS classification).
     */
    private void routeRagWithDisclaimer(String question, List<RetrieverVector.Chunk> chunks) {
        clearFollowUpRoute();
        boolean internet = isInternetAvailable();
        if (internet) {
            String onlinePrompt = "You are Sarathee, the in car assistant developed by Renault.\n"
                    + "Answer in a professional, concise, and direct manner.\n"
                    + "If this is a manual or vehicle Q&A request, keep the response straight to the point.\n"
                    + "Use vehicle manual knowledge only if it is genuinely relevant.\n"
                    + "Do not force a manual-style answer if it does not fit.\n\n"
                    + "User question:\n" + question + "\n\nAnswer:";
            runStreamingPrompt(personalizeAssistantPrompt(onlinePrompt), onlineLlm);
            return;
        }

        StringBuilder contextBuilder = buildManualContext(chunks);

        String ragPrompt = "You are Sarathee, the in car assistant developed by Renault.\n" + "You are given manual excerpts retrieved by semantic search.\n" + "Use the manual excerpts if they are relevant to the user's question.\n" + "If the excerpts are relevant, prefer them and say so clearly.\n" + "If they are not relevant enough, ignore them and answer normally.\n" + "Do not force the manual into the answer if it does not fit.\n\n" + "Manual excerpts:\n" + contextBuilder + "User question:\n" + question + "\n\nAnswer:";

        // For ambiguous queries, prefer local LLM (has RAG context)
        runStreamingPrompt(personalizeAssistantPrompt(ragPrompt), llmRunner);
    }

    private void routeGeneralWithOptionalManualContext(String question, List<RetrieverVector.Chunk> chunks, boolean internet) {
        clearFollowUpRoute();
        if (internet) {
            String onlinePrompt = "You are Sarathee, the in car assistant developed by Renault.\n"
                    + "Respond in a professional and concise tone.\n"
                    + "If the question is vehicle, manual, or Q&A related, be straight to the point.\n"
                    + "If it is general chat, be helpful and concise.\n"
                    + "Use vehicle knowledge only when it is relevant.\n\n"
                    + "User question:\n" + question + "\n\nAnswer:";
            runStreamingPrompt(personalizeAssistantPrompt(onlinePrompt), onlineLlm);
        } else {
            StringBuilder contextBuilder = buildManualContext(chunks);
            String generalPrompt = "You are Sarathee, the in car assistant developed by Renault. You can help the user with various tasks like navigation, answering general queries, AC controls, vehicle info/diagnosis\n" + "Use the manual excerpts only if they are directly relevant to the user's question.\n" + "If the manual excerpts clearly answer the question, prioritise them '.\n" + "If the manual excerpts are only partially relevant or not relevant, ignore them and answer normally.\n" + "Do not claim the manual says something unless it appears in the excerpts.\n" + "Be clear, practical, and concise.\n\n" + "Optional manual excerpts:\n" + contextBuilder + "User question:\n" + question + "\n\nAnswer:";
            runStreamingPrompt(personalizeAssistantPrompt(generalPrompt), llmRunner);
        }
    }

    private void routeGeneral(String question, boolean internet) {
        clearFollowUpRoute();

        String generalPrompt = "You are Sarathee, the in car assistant developed by Renault.\n"
                + "Respond in a professional, helpful, and concise tone.\n"
                + "For general chat, be helpful and concise.\n"
                + "For vehicle or Q&A style requests, be straight to the point.\n"
                + "Be clear and practical. If you are unsure, say so honestly.\n\n"
                + "User question:\n" + question + "\n\nAnswer:";

        if (internet) {
            runStreamingPrompt(personalizeAssistantPrompt(generalPrompt), onlineLlm);
        } else {
            runStreamingPrompt(personalizeAssistantPrompt(generalPrompt), llmRunner);
        }
    }

    private StringBuilder buildManualContext(List<RetrieverVector.Chunk> chunks) {
        StringBuilder contextBuilder = new StringBuilder();
        if (chunks == null) {
            return contextBuilder;
        }

        for (RetrieverVector.Chunk c : chunks) {
            contextBuilder.append("[Manual excerpt").append(c.sourceFilename != null && !c.sourceFilename.isEmpty() ? " from " + c.sourceFilename : "").append(" | score=").append(String.format(Locale.US, "%.3f", c.combinedScore)).append("]\n").append(c.text).append("\n\n");
        }
        return contextBuilder;
    }


}
