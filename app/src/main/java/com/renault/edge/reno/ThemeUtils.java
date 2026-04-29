package com.renault.edge.reno;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.widget.Toolbar;
import androidx.cardview.widget.CardView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

/**
 * ThemeUtils — Recursive View-tree Theming Engine
 *
 * Supported tag values (set via android:tag="…" in XML):
 *   - "themed"          → TextView / ImageView opt-in (primary color text/tint)
 *   - "themed_surface"  → Any ViewGroup — dark surface background (20% primary + 80% black)
 *   - "themed_bar"      → Any ViewGroup — primary color background (uniform header strip)
 *   - "themed_contrast" → TextView / ImageView — contrast (white/black) text or icon tint
 *
 * Supported types (untagged):
 *   MaterialToolbar / Toolbar  → background + title color
 *   FloatingActionButton       → background tint + icon tint
 *   MaterialCardView / CardView→ card background
 *   Button                     → background tint + text color
 *   ImageButton                → background tint
 */
public final class ThemeUtils {

    /** Opt-in tag: TextView gets primary text color; ImageView gets primary image tint. */
    public static final String TAG_THEMED          = "themed";
    /** Surface tag: ViewGroup background → dark variant of primary (20% primary + 80% black). */
    public static final String TAG_THEMED_SURFACE  = "themed_surface";
    /** Bar tag: ViewGroup background → primary color (same as Toolbar, uniform header). */
    public static final String TAG_THEMED_BAR      = "themed_bar";
    /** Contrast tag: text / icon color → auto-computed white or black for max readability. */
    public static final String TAG_THEMED_CONTRAST = "themed_contrast";
    /**
     * Outline tag: updates only the stroke of a {@link GradientDrawable} background
     * to the primary color. Use on chat bubbles (ai_bubble.xml) so the border
     * tracks the active theme without touching text or fill color.
     */
    public static final String TAG_THEMED_OUTLINE  = "themed_outline";

    // Prevent instantiation
    private ThemeUtils() {}

    // ─── Public API ───────────────────────────────────────────────────────────

    /**
     * Recursively traverses every child of {@code root} and applies the given
     * {@code primaryColor} to whichever properties are relevant for that View type.
     *
     * Must be called on the <strong>main thread</strong> (views are not thread-safe).
     *
     * @param root  The root View / ViewGroup to start traversal from.
     *              Passing {@code null} is a no-op.
     * @param color The ARGB primary color to apply.
     */
    public static void applyTheme(View root, int color) {
        if (root == null) return;

        // Apply to the root itself first
        applyToSingleView(root, color);

        // Then recurse into children if it is a container
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyTheme(group.getChildAt(i), color);   // ← recursive call
            }
        }
    }

    // ─── Per-View property updater ────────────────────────────────────────────

    /**
     * Applies the theme color to a single View based on its runtime type.
     * The {@code instanceof} chain is ordered from most-specific to least-specific
     * so subclasses (e.g. MaterialToolbar extends Toolbar) are caught first.
     */
    private static void applyToSingleView(View view, int color) {
        // Pre-compute reusable values
        final ColorStateList primaryTint  = ColorStateList.valueOf(color);
        final int           contrastColor = getContrastColor(color);
        final ColorStateList contrastTint = ColorStateList.valueOf(contrastColor);
        final int           cardBg        = blendColors(color, Color.BLACK, 0.82f);
        // Dark surface: 12% primary blended into a dark base (#0F131E) instead of
        // pure black. Keeps the background visibly tinted without being too dark.
        final int           darkBase      = Color.parseColor("#0F131E");
        final int           surfaceBg     = blendColors(color, darkBase, 0.12f);

        // ── 1. Tag-based priority rules ──────────────────────────────────────
        // These execute BEFORE type checks so they work on any View subclass
        // (including unrecognized ViewGroups like ConstraintLayout, CoordinatorLayout).
        Object tag = view.getTag();

        if (TAG_THEMED_SURFACE.equals(tag)) {
            // Root containers (ConstraintLayout, CoordinatorLayout, etc.)
            view.setBackgroundColor(surfaceBg);
            return;
        }
        if (TAG_THEMED_BAR.equals(tag)) {
            // Header strips — same surface color as chatContainer for seamless look
            view.setBackgroundColor(surfaceBg);
            return;
        }
        if (TAG_THEMED_CONTRAST.equals(tag)) {
            // Items sitting ON a primary-colored bar → auto-contrast text/icon
            if (view instanceof ImageView) {      // catches ImageButton too
                ((ImageView) view).setImageTintList(contrastTint);
            } else if (view instanceof TextView) {
                ((TextView) view).setTextColor(contrastColor);
            }
            return;
        }

        if (TAG_THEMED_OUTLINE.equals(tag)) {
            // Update only the stroke of a GradientDrawable background (e.g. AI chat bubble).
            // mutate() gives this view its own Drawable copy so other views are unaffected.
            Drawable bg = view.getBackground();
            if (bg instanceof GradientDrawable) {
                GradientDrawable gd = (GradientDrawable) bg.mutate();
                float density = view.getContext().getResources().getDisplayMetrics().density;
                gd.setStroke(Math.round(1.5f * density), color);
            }
            return;
        }

        // ── 2. Type-based handling (untagged widgets) ────────────────────────

        if (view instanceof MaterialToolbar) {
            MaterialToolbar toolbar = (MaterialToolbar) view;
            toolbar.setBackgroundColor(color);
            toolbar.setTitleTextColor(contrastColor);
            toolbar.setSubtitleTextColor(contrastColor);

        } else if (view instanceof Toolbar) {
            Toolbar toolbar = (Toolbar) view;
            toolbar.setBackgroundColor(color);
            toolbar.setTitleTextColor(contrastColor);

        } else if (view instanceof FloatingActionButton) {
            FloatingActionButton fab = (FloatingActionButton) view;
            fab.setBackgroundTintList(primaryTint);
            fab.setImageTintList(contrastTint);

        } else if (view instanceof MaterialCardView) {
            ((MaterialCardView) view).setCardBackgroundColor(cardBg);

        } else if (view instanceof CardView) {
            ((CardView) view).setCardBackgroundColor(cardBg);

        } else if (view instanceof Button) {
            Button button = (Button) view;
            button.setBackgroundTintList(primaryTint);
            button.setTextColor(contrastColor);

        } else if (view instanceof ImageButton) {
            // Solid-background image buttons (e.g. voice button with oval bg)
            view.setBackgroundTintList(primaryTint);

        } else if (view instanceof ImageView) {
            if (isThemed(view)) {
                ((ImageView) view).setImageTintList(primaryTint);
            }

        } else if (view instanceof TextView) {
            if (isThemed(view)) {
                ((TextView) view).setTextColor(color);
            }
        }
        // Untagged, unrecognized ViewGroups pass through — their children
        // are processed by the recursive caller in applyTheme().
    }

    // ─── Color math utilities ─────────────────────────────────────────────────

    /**
     * Returns {@link Color#WHITE} or {@link Color#BLACK} depending on which offers
     * better contrast against {@code backgroundColor} (W3C luminance formula).
     */
    public static int getContrastColor(int backgroundColor) {
        double luminance = (0.299 * Color.red(backgroundColor)
                + 0.587 * Color.green(backgroundColor)
                + 0.114 * Color.blue(backgroundColor)) / 255.0;
        return luminance > 0.5 ? Color.BLACK : Color.WHITE;
    }

    /**
     * Linearly blends two ARGB colors.
     *
     * @param colorA First color.
     * @param colorB Second color.
     * @param ratio  Weight of colorA in [0.0, 1.0].
     *               1.0 = pure colorA, 0.0 = pure colorB.
     * @return Blended ARGB color.
     */
    public static int blendColors(int colorA, int colorB, float ratio) {
        float inv = 1f - ratio;
        int r = (int) (Color.red(colorA)   * ratio + Color.red(colorB)   * inv);
        int g = (int) (Color.green(colorA) * ratio + Color.green(colorB) * inv);
        int b = (int) (Color.blue(colorA)  * ratio + Color.blue(colorB)  * inv);
        return Color.rgb(r, g, b);
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    /** Returns true when the View carries the opt-in "themed" tag. */
    private static boolean isThemed(View view) {
        Object tag = view.getTag();
        return TAG_THEMED.equals(tag);
    }
}
