package com.renault.edge.reno;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsetsController;

import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

/**
 * BaseActivity — Foundation for all theme-aware Activities.
 *
 * Responsibilities:
 *   1. Registers itself as a {@link ThemeManager.ThemeChangeListener} in onCreate.
 *   2. Unregisters itself in onDestroy (prevents leaks / ghost listeners).
 *   3. On {@link #onThemeChanged}, immediately updates:
 *        a. Status Bar color + icon appearance (light/dark)
 *        b. Toolbar / ActionBar background color
 *        c. Entire View hierarchy via {@link ThemeUtils#applyTheme}
 *      — all WITHOUT calling recreate() or setTheme().
 *
 * Subclass usage:
 *   public class MyActivity extends BaseActivity { … }
 *
 * To trigger a theme change from anywhere:
 *   ThemeManager.getInstance().applyPrimaryColor(ThemeManager.PALETTE_SUNSET);
 *
 * Or use the protected convenience method inside a subclass:
 *   setThemeColor(ThemeManager.PALETTE_GOLD);
 */
public abstract class BaseActivity extends AppCompatActivity
        implements ThemeManager.ThemeChangeListener {

    // ─── Lifecycle ────────────────────────────────────────────────────────────

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Register BEFORE the layout is inflated by the subclass so the first
        // applyTheme() call (if any) happens after setContentView.
        ThemeManager.getInstance().addListener(this);
    }

    @Override
    protected void onDestroy() {
        // Always unregister to avoid holding a reference to a dead Activity.
        ThemeManager.getInstance().removeListener(this);
        super.onDestroy();
    }

    // ─── ThemeChangeListener implementation ──────────────────────────────────

    /**
     * Invoked whenever {@link ThemeManager#applyPrimaryColor(int)} is called —
     * from ANY thread. We marshal back to the main thread before touching Views.
     */
    @Override
    public final void onThemeChanged(int primaryColor) {
        runOnUiThread(() -> applyThemeInternal(primaryColor));
    }

    // ─── Internal theme application ───────────────────────────────────────────

    private void applyThemeInternal(int primaryColor) {
        View root = getWindow().getDecorView().getRootView();
        ThemeUtils.applyTheme(root, primaryColor);
    }

    // ─── Status Bar ───────────────────────────────────────────────────────────

    /**
     * Updates the status bar background color and adjusts icon contrast
     * (light icons on dark backgrounds, dark icons on light backgrounds).
     *
     * Subclasses may override to skip or customize this behavior.
     */
    protected void applyStatusBarColor(int color) {
        getWindow().setStatusBarColor(color);

        // minSdk = 30 (Android R), so WindowInsetsController is always available
        WindowInsetsController ctrl = getWindow().getInsetsController();
        if (ctrl != null) {
            // W3C luminance: if background is light use dark (black) status-bar icons
            boolean needsDarkIcons = ThemeUtils.getContrastColor(color) == Color.BLACK;
            if (needsDarkIcons) {
                ctrl.setSystemBarsAppearance(
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
            } else {
                ctrl.setSystemBarsAppearance(
                        0,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
            }
        }
    }

    // ─── Toolbar / ActionBar ──────────────────────────────────────────────────

    /**
     * Updates the Toolbar (found by {@code R.id.toolbar}) and the ActionBar
     * background to the new primary color.
     *
     * Subclasses may override if the toolbar has a different id or requires
     * additional treatment.
     */
    protected void applyToolbarColor(int color) {
        int titleColor = ThemeUtils.getContrastColor(color);

        // Look for a Toolbar with the standard id used throughout the app
        View toolbarView = findViewById(R.id.toolbar);
        if (toolbarView instanceof Toolbar) {
            Toolbar toolbar = (Toolbar) toolbarView;
            toolbar.setBackgroundColor(color);
            toolbar.setTitleTextColor(titleColor);
            toolbar.setSubtitleTextColor(titleColor);
        }

        // Also update the support ActionBar so the app bar always stays in sync
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setBackgroundDrawable(new ColorDrawable(color));
        }
    }

    // ─── Convenience helpers for subclasses ──────────────────────────────────

    /**
     * Apply a new theme color and broadcast it to ALL registered listeners
     * (every open BaseActivity, etc.) instantly.
     *
     * @param color ARGB color (e.g. {@code ThemeManager.PALETTE_SUNSET} or
     *              {@code Color.parseColor("#FF5722")})
     */
    protected final void setThemeColor(int color) {
        ThemeManager.getInstance().applyPrimaryColor(color);
    }

    /**
     * Shortcut: apply the current ThemeManager color to this Activity's view tree.
     * Useful in {@code onResume} to re-sync after returning from another screen.
     */
    protected final void reapplyCurrentTheme() {
        applyThemeInternal(ThemeManager.getInstance().getCurrentPrimaryColor());
    }
}

