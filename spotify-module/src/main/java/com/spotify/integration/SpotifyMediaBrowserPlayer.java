package com.spotify.integration;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.support.v4.media.MediaBrowserCompat;
import android.support.v4.media.session.MediaControllerCompat;
import android.util.Log;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Controls Spotify playback via Android's MediaBrowser API and MediaSession.
 *
 * This is the preferred approach for Spotify Automotive which doesn't support
 * the Spotify App Remote SDK but exposes a MediaBrowserService.
 *
 * Also provides generic media playback controls (pause, resume, next, previous)
 * that work with any app that registers a media session.
 *
 * Usage:
 * <pre>
 *   SpotifyMediaBrowserPlayer player = new SpotifyMediaBrowserPlayer(context);
 *   player.playFromSearch("Kesariya", "com.spotify.music", 5000);
 * </pre>
 */
public class SpotifyMediaBrowserPlayer {

    private static final String TAG = "SpotifyMediaBrowser";

    private static final ComponentName SPOTIFY_BROWSER_SERVICE =
            new ComponentName("com.spotify.music",
                    "com.spotify.automotive.mediabrowserservice.AutomotiveMediaBrowserService");

    private final Context context;

    public SpotifyMediaBrowserPlayer(Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * Search and play music on Spotify using Android's MediaBrowser API.
     * This is the correct way to interact with Spotify Automotive.
     *
     * @param query       the search term (e.g., "Kesariya")
     * @param packageName target package (e.g., "com.spotify.music")
     * @param timeoutMs   max time to wait for connection + playback initiation
     * @return true if playFromSearch was dispatched successfully
     */
    public boolean playFromSearch(String query, String packageName, long timeoutMs) {
        if (query == null || query.isEmpty() || packageName == null) return false;

        Log.i(TAG, "playFromSearch: query='" + query + "' pkg=" + packageName);

        // 1. Try via existing active MediaSession (fastest)
        if (tryPlayFromSearchViaSession(query, packageName)) {
            Log.i(TAG, "playFromSearch via existing session: " + query);
            return true;
        }

        // 2. Find the MediaBrowserService component
        ComponentName browserService = findMediaBrowserService(packageName);
        if (browserService == null) {
            Log.w(TAG, "No MediaBrowserService found for " + packageName);
            return false;
        }

        // 3. Connect via MediaBrowserCompat and call playFromSearch
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean success = new AtomicBoolean(false);
        Handler mainHandler = new Handler(Looper.getMainLooper());
        final MediaBrowserCompat[] browserHolder = new MediaBrowserCompat[1];

        mainHandler.post(() -> {
            try {
                MediaBrowserCompat.ConnectionCallback callback =
                        new MediaBrowserCompat.ConnectionCallback() {
                            @Override
                            public void onConnected() {
                                try {
                                    MediaBrowserCompat br = browserHolder[0];
                                    if (br == null) {
                                        latch.countDown();
                                        return;
                                    }
                                    MediaControllerCompat controller = new MediaControllerCompat(
                                            context, br.getSessionToken());
                                    MediaControllerCompat.TransportControls controls =
                                            controller.getTransportControls();
                                    Bundle extras = new Bundle();
                                    extras.putString("query", query);
                                    extras.putString("android.intent.extra.MEDIA_FOCUS",
                                            "vnd.android.cursor.item/*");
                                    controls.playFromSearch(query, extras);
                                    Log.i(TAG, "playFromSearch dispatched via MediaBrowser");
                                    success.set(true);
                                    latch.countDown();

                                    // Delay disconnect to let the app process the command
                                    mainHandler.postDelayed(() -> {
                                        try {
                                            if (br.isConnected()) {
                                                br.disconnect();
                                            }
                                        } catch (Exception ignored) {}
                                    }, 3000);
                                } catch (Exception e) {
                                    Log.e(TAG, "playFromSearch failed after connect", e);
                                    latch.countDown();
                                }
                            }

                            @Override
                            public void onConnectionFailed() {
                                Log.w(TAG, "MediaBrowser connection failed");
                                latch.countDown();
                            }

                            @Override
                            public void onConnectionSuspended() {
                                Log.w(TAG, "MediaBrowser connection suspended");
                                latch.countDown();
                            }
                        };
                MediaBrowserCompat browser = new MediaBrowserCompat(
                        context, browserService, callback, null);
                browserHolder[0] = browser;
                browser.connect();
            } catch (Exception e) {
                Log.e(TAG, "MediaBrowserCompat.connect() failed", e);
                latch.countDown();
            }
        });

        try {
            boolean completed = latch.await(timeoutMs, TimeUnit.MILLISECONDS);
            if (!completed) {
                Log.w(TAG, "playFromSearch timed out after " + timeoutMs + "ms");
            }
        } catch (InterruptedException ignored) {}

        return success.get();
    }

    /**
     * Get info about the currently playing track from any active media session.
     */
    public NowPlayingInfo getNowPlaying() {
        try {
            List<MediaController> controllers = getActiveSessions();
            for (MediaController controller : controllers) {
                MediaMetadata meta = controller.getMetadata();
                if (meta == null) continue;

                PlaybackState state = controller.getPlaybackState();
                if (state == null) continue;

                String title = meta.getString(MediaMetadata.METADATA_KEY_TITLE);
                if (title == null) {
                    title = meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
                }
                String artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST);
                if (artist == null) {
                    artist = meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
                }
                String album = meta.getString(MediaMetadata.METADATA_KEY_ALBUM);

                if (title != null && !title.isEmpty()) {
                    boolean playing = (state.getState() == PlaybackState.STATE_PLAYING);
                    return new NowPlayingInfo(title, artist, album,
                            controller.getPackageName(), playing);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Cannot query media sessions: " + e.getMessage());
        }
        return null;
    }

    public static class NowPlayingInfo {
        public final String title;
        public final String artist;
        public final String album;
        public final String packageName;
        public final boolean isPlaying;

        public NowPlayingInfo(String title, String artist, String album,
                              String packageName, boolean isPlaying) {
            this.title = title != null ? title : "";
            this.artist = artist != null ? artist : "";
            this.album = album != null ? album : "";
            this.packageName = packageName != null ? packageName : "";
            this.isPlaying = isPlaying;
        }

        public String toDisplayString() {
            if (!artist.isEmpty()) {
                return artist + " – " + title;
            }
            return title;
        }
    }

    // =============================================
    //  Internal helpers
    // =============================================

    private boolean tryPlayFromSearchViaSession(String query, String packageName) {
        try {
            List<MediaController> controllers = getActiveSessions();
            for (MediaController controller : controllers) {
                if (packageName.equals(controller.getPackageName())) {
                    MediaController.TransportControls controls = controller.getTransportControls();
                    if (controls != null) {
                        Bundle extras = new Bundle();
                        extras.putString("query", query);
                        extras.putString("android.intent.extra.MEDIA_FOCUS",
                                "vnd.android.cursor.item/*");
                        controls.playFromSearch(query, extras);
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "playFromSearch via session failed: " + e.getMessage());
        }
        return false;
    }

    private List<MediaController> getActiveSessions() {
        MediaSessionManager sessionManager =
                (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
        if (sessionManager == null) return Collections.emptyList();

        try {
            List<MediaController> sessions = sessionManager.getActiveSessions(null);
            return sessions;
        } catch (SecurityException se) {
            Log.w(TAG, "MEDIA_CONTENT_CONTROL not granted: " + se.getMessage());
        }

        return Collections.emptyList();
    }

    private ComponentName findMediaBrowserService(String packageName) {
        String[] serviceActions = {
                "android.media.browse.MediaBrowserService",
                "android.media.MediaBrowserService"
        };
        for (String action : serviceActions) {
            try {
                Intent browserIntent = new Intent(action);
                browserIntent.setPackage(packageName);
                List<ResolveInfo> resolveInfos =
                        context.getPackageManager().queryIntentServices(browserIntent, 0);
                if (resolveInfos != null && !resolveInfos.isEmpty()) {
                    ResolveInfo info = resolveInfos.get(0);
                    return new ComponentName(info.serviceInfo.packageName, info.serviceInfo.name);
                }
            } catch (Exception e) {
                Log.w(TAG, "Error querying services for " + packageName, e);
            }
        }

        // Fallback: hardcoded Spotify Automotive service
        if ("com.spotify.music".equals(packageName)) {
            try {
                context.getPackageManager().getPackageInfo(packageName, 0);
                return SPOTIFY_BROWSER_SERVICE;
            } catch (PackageManager.NameNotFoundException ignored) {}
        }

        return null;
    }
}
