package com.renault.edge.reno;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Splash screen with lightweight ripple animations.
 *
 * Optimisations over the previous version:
 * - Ripple loops use {@code ObjectAnimator.INFINITE} repeat instead of recursive
 *   {@code postDelayed()}, eliminating per-cycle object allocation & GC pressure.
 * - Hardware layers enabled on ripple views for GPU-composited alpha/scale.
 * - Dead pre-API-30 code paths removed (minSdk is 30).
 * - Unused animation resources deleted (splash_bounce, splash_ripple_effect,
 *   splash_window_background).
 */
public class SplashActivity extends Activity {

    private static final int SPLASH_DURATION_MS = 3000; // 2 seconds

    // Keep references so we can cancel on finish()
    private AnimatorSet rippleAnimator1;
    private AnimatorSet rippleAnimator2;
    private AnimatorSet rippleAnimator3;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        hideSystemBars();

        ImageView splashLogo   = findViewById(R.id.splash_logo);
        TextView  splashText   = findViewById(R.id.splash_text);
        TextView  splashSubtitle = findViewById(R.id.splash_subtitle);
        ImageView rippleLayer1 = findViewById(R.id.ripple_layer_1);
        ImageView rippleLayer2 = findViewById(R.id.ripple_layer_2);
        ImageView rippleLayer3 = findViewById(R.id.ripple_layer_3);

        // Hardware layers → GPU-composited alpha & scale (no software redraw per frame)
        enableHardwareLayer(rippleLayer1);
        enableHardwareLayer(rippleLayer2);
        enableHardwareLayer(rippleLayer3);

        // Kick off looping ripple animators (no recursive postDelayed)
        rippleAnimator1 = buildRippleAnimator(rippleLayer1, 0,   800,  1.0f, 1.3f);
        rippleAnimator2 = buildRippleAnimator(rippleLayer2, 200, 1000, 1.0f, 1.35f);
        rippleAnimator3 = buildRippleAnimator(rippleLayer3, 400, 1200, 1.0f, 1.4f);
        rippleAnimator1.start();
        rippleAnimator2.start();
        rippleAnimator3.start();

        // Logo fade-in + scale from XML
        Animation fadeIn = AnimationUtils.loadAnimation(this, R.anim.splash_fade_in);
        splashLogo.startAnimation(fadeIn);

        // Text fade-in (staggered)
        splashText.animate().alpha(1.0f).setDuration(800).setStartDelay(400).start();
        splashSubtitle.animate().alpha(1.0f).setDuration(800).setStartDelay(600).start();

        // Navigate after splash
        splashLogo.postDelayed(this::navigateToMain, SPLASH_DURATION_MS);
    }

    // ─── Ripple animation (non-recursive, INFINITE repeat) ───────────────────

    /**
     * Builds an infinitely-looping ripple {@link AnimatorSet} for a single layer.
     * Uses {@code RESTART} repeat mode so scale & alpha cycle smoothly without
     * allocating new Animator objects per loop.
     */
    private static AnimatorSet buildRippleAnimator(View layer, long startDelay,
                                                   long duration, float fromScale,
                                                   float toScale) {
        layer.setScaleX(fromScale);
        layer.setScaleY(fromScale);
        layer.setAlpha(0f);

        ObjectAnimator scaleX = ObjectAnimator.ofFloat(layer, View.SCALE_X, fromScale, toScale);
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(layer, View.SCALE_Y, fromScale, toScale);
        // Alpha: ramp up for first half, ramp down for second half.
        // A keyframe approach avoids needing two separate animators.
        ObjectAnimator alpha = ObjectAnimator.ofFloat(layer, View.ALPHA, 0f, 0.6f, 0f);

        for (ObjectAnimator a : new ObjectAnimator[]{scaleX, scaleY, alpha}) {
            a.setDuration(duration);
            a.setRepeatCount(ObjectAnimator.INFINITE);
            a.setRepeatMode(ObjectAnimator.RESTART);
        }

        AnimatorSet set = new AnimatorSet();
        set.playTogether(scaleX, scaleY, alpha);
        set.setStartDelay(startDelay);
        set.setInterpolator(new AccelerateDecelerateInterpolator());
        return set;
    }

    // ─── Navigation ──────────────────────────────────────────────────────────

    private void navigateToMain() {
        if (isFinishing()) return;
        startActivity(new Intent(this, MainActivity.class));
        overridePendingTransition(R.anim.slide_in_up, 0);
        finish();
    }

    // ─── Immersive mode (minSdk 30, no legacy path needed) ───────────────────

    private void hideSystemBars() {
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        WindowInsetsController ctrl = getWindow().getInsetsController();
        if (ctrl != null) {
            ctrl.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
            ctrl.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    protected void onDestroy() {
        // Cancel running animators to prevent leaks / stale callbacks
        cancelIfRunning(rippleAnimator1);
        cancelIfRunning(rippleAnimator2);
        cancelIfRunning(rippleAnimator3);
        super.onDestroy();
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private static void enableHardwareLayer(View v) {
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
    }

    private static void cancelIfRunning(AnimatorSet set) {
        if (set != null && set.isRunning()) set.cancel();
    }
}
