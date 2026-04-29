package com.renault.edge.reno;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * ThemeManager — Singleton + Observer Pattern
 *
 * Holds the current primaryColor and dispatches live theme-change events
 * to every registered ThemeChangeListener WITHOUT restarting any Activity.
 *
 * The selected theme is persisted to SharedPreferences so it survives
 * app restarts. Call {@link #init(Context)} once (e.g. in Application or
 * the launcher Activity's onCreate) before any theme operations.
 *
 * Usage:
 *   ThemeManager.getInstance().init(context);
 *   ThemeManager.getInstance().applyPrimaryColor(ThemeManager.PALETTE_SUNSET);
 */
public final class ThemeManager {

    // ─── Persistence keys ────────────────────────────────────────────────────

    private static final String PREFS_NAME       = "theme_prefs";
    private static final String KEY_PRIMARY_COLOR = "primary_color";

    // ─── Predefined Palettes ─────────────────────────────────────────────────

    /** Ocean Blue  – cool, calm dashboard */
    public static final int PALETTE_OCEAN  = Color.parseColor("#1565C0");
    /** Sunset Orange – warm, energetic feel */
    public static final int PALETTE_SUNSET = Color.parseColor("#E64A19");
    /** Forest Green – nature-inspired, restful */
    public static final int PALETTE_FOREST = Color.parseColor("#2E7D32");
    /** Night Purple – sporty / night mode */
    public static final int PALETTE_NIGHT  = Color.parseColor("#6200EE");
    /** Gold / Amber – premium, Renault heritage */
    public static final int PALETTE_GOLD   = Color.parseColor("#F9A825");
    /** Renault Yellow – brand identity color */
    public static final int PALETTE_RENAULT = Color.parseColor("#EFCC00");
    /** Cyan / Sky Blue – fresh, modern */
    public static final int PALETTE_CYAN    = Color.parseColor("#00BCD4");

    // ─── Observer interface ───────────────────────────────────────────────────

    /**
     * Implement this interface in any component that wants live color updates.
     */
    public interface ThemeChangeListener {
        /**
         * Fired on the calling thread of {@link #applyPrimaryColor(int)}.
         * Implementations that touch Views must switch to the main thread themselves
         * (BaseActivity does this for you via runOnUiThread).
         *
         * @param primaryColor the new ARGB primary color
         */
        void onThemeChanged(int primaryColor);
    }

    // ─── Singleton (double-checked locking) ──────────────────────────────────

    private static volatile ThemeManager sInstance;

    private ThemeManager() { /* no public constructor */ }

    public static ThemeManager getInstance() {
        if (sInstance == null) {
            synchronized (ThemeManager.class) {
                if (sInstance == null) {
                    sInstance = new ThemeManager();
                }
            }
        }
        return sInstance;
    }

    // ─── State ───────────────────────────────────────────────────────────────

    /** Thread-safe list; safe to iterate while elements are added/removed. */
    private final List<ThemeChangeListener> mListeners = new CopyOnWriteArrayList<>();

    private volatile int mCurrentPrimaryColor = PALETTE_OCEAN; // default palette

    /** Reference to SharedPreferences for persisting the selected theme. */
    private SharedPreferences mPrefs;

    /** Flag to ensure init is only applied once. */
    private volatile boolean mInitialized;

    // ─── Initialization ──────────────────────────────────────────────────────

    /**
     * Initialise the ThemeManager with a Context so it can read/write the
     * persisted theme color from SharedPreferences. Safe to call multiple
     * times — only the first call takes effect.
     *
     * @param context any Context (Application context will be derived)
     */
    public void init(Context context) {
        if (mInitialized) return;
        synchronized (this) {
            if (mInitialized) return;
            mPrefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            mCurrentPrimaryColor = mPrefs.getInt(KEY_PRIMARY_COLOR, PALETTE_OCEAN);
            mInitialized = true;
        }
    }

    /** Returns the currently active primary color. */
    public int getCurrentPrimaryColor() {
        return mCurrentPrimaryColor;
    }

    /** Returns true when a theme color was explicitly saved before. */
    public boolean hasPersistedPrimaryColor() {
        return mPrefs != null && mPrefs.contains(KEY_PRIMARY_COLOR);
    }

    // ─── Listener management ─────────────────────────────────────────────────

    /**
     * Register a listener. Safe to call from any thread. Duplicate registrations
     * are silently ignored.
     */
    public void addListener(ThemeChangeListener listener) {
        if (listener != null && !mListeners.contains(listener)) {
            mListeners.add(listener);
        }
    }

    /**
     * Unregister a previously registered listener. Safe to call from any thread,
     * including inside an {@link ThemeChangeListener#onThemeChanged} callback.
     */
    public void removeListener(ThemeChangeListener listener) {
        mListeners.remove(listener);
    }

    // ─── Theme change dispatch ────────────────────────────────────────────────

    /**
     * Apply a new primary color, persist it to SharedPreferences, and
     * immediately notify ALL registered listeners.
     * Call this from any thread (e.g. a background settings screen).
     *
     * @param color ARGB color integer (e.g. {@code Color.parseColor("#1565C0")})
     */
    public void applyPrimaryColor(int color) {
        mCurrentPrimaryColor = color;
        persistColor(color);
        notifyListeners(color);
    }

    // ─── Persistence helpers ─────────────────────────────────────────────────

    /** Write the color to SharedPreferences asynchronously (apply). */
    private void persistColor(int color) {
        if (mPrefs != null) {
            mPrefs.edit().putInt(KEY_PRIMARY_COLOR, color).apply();
        }
    }

    private void notifyListeners(int color) {
        // CopyOnWriteArrayList snapshot → safe even if a listener calls removeListener()
        for (ThemeChangeListener listener : mListeners) {
            listener.onThemeChanged(color);
        }
    }
}
