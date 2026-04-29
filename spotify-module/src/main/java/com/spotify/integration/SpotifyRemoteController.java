package com.spotify.integration;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.spotify.android.appremote.api.ConnectionParams;
import com.spotify.android.appremote.api.Connector;
import com.spotify.android.appremote.api.SpotifyAppRemote;
import com.spotify.protocol.client.Subscription;
import com.spotify.protocol.types.PlayerState;
import com.spotify.protocol.types.Track;

import com.spotify.sdk.android.auth.AuthorizationClient;
import com.spotify.sdk.android.auth.AuthorizationRequest;
import com.spotify.sdk.android.auth.AuthorizationResponse;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Full Spotify App Remote SDK controller.
 *
 * Connects to the Spotify app on the device via IPC and controls playback
 * directly — music plays through Spotify in the background while your app stays
 * in the foreground. No app-switching needed.
 *
 * Usage:
 * <pre>
 *   SpotifyConfig config = new SpotifyConfig.Builder()
 *       .setClientId("your_client_id")
 *       .setRedirectUri("https://your.redirect.uri")
 *       .build();
 *   SpotifyRemoteController controller = new SpotifyRemoteController(context, config);
 *   controller.connect();
 * </pre>
 */
public class SpotifyRemoteController {

    private static final String TAG = "SpotifyRemote";
    private static final String PREFS_NAME = "spotify_prefs";
    private static final String KEY_ACCESS_TOKEN = "access_token";
    private static final String KEY_TOKEN_EXPIRY = "token_expiry";

    public static final int AUTH_REQUEST_CODE = 1337;

    private static final String[] AUTH_SCOPES = {
            "streaming",
            "app-remote-control",
            "user-read-playback-state",
            "user-modify-playback-state"
    };

    // Supported Spotify package variants
    private static final String[] SPOTIFY_PACKAGES = {
            "com.spotify.music",
            "com.spotify.lite",
            "com.spotify.music.car"
    };

    private final Context context;
    private final SpotifyConfig config;
    private final SharedPreferences prefs;
    private final OkHttpClient httpClient;

    private SpotifyAppRemote spotifyAppRemote;
    private volatile boolean isConnecting = false;

    private volatile String accessToken;
    private volatile long tokenExpiry;
    private volatile boolean authAttempted = false;

    private Subscription<PlayerState> playerStateSubscription;
    private volatile PlayerState lastPlayerState;
    private SpotifyPlaybackListener playbackListener;

    public interface SpotifyPlaybackListener {
        void onTrackChanged(String trackName, String artistName, String albumName, String trackUri);
        void onPlaybackStateChanged(boolean isPaused, long positionMs);
        void onConnectionChanged(boolean connected);
    }

    public SpotifyRemoteController(Context context, SpotifyConfig config) {
        this.context = context.getApplicationContext();
        this.config = config;
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build();

        this.accessToken = prefs.getString(KEY_ACCESS_TOKEN, null);
        this.tokenExpiry = prefs.getLong(KEY_TOKEN_EXPIRY, 0);
        if (accessToken != null && System.currentTimeMillis() > tokenExpiry) {
            accessToken = null;
        }

        if (accessToken == null) {
            String preConfigured = config.getAccessToken();
            if (preConfigured != null && preConfigured.length() > 50) {
                accessToken = preConfigured;
                tokenExpiry = System.currentTimeMillis() + (3600 * 1000L);
                authAttempted = true;
                Log.i(TAG, "Using pre-configured access token from config");
            }
        } else {
            authAttempted = true;
        }
    }

    public boolean isConfigured() {
        return config.isConfigured();
    }

    /**
     * Check if any variant of the Spotify app is installed.
     */
    public boolean isSpotifyInstalled() {
        PackageManager pm = context.getPackageManager();
        for (String pkg : SPOTIFY_PACKAGES) {
            try {
                pm.getPackageInfo(pkg, 0);
                return true;
            } catch (PackageManager.NameNotFoundException ignored) {}
        }
        return false;
    }

    /**
     * Get the installed Spotify package name.
     */
    private String getInstalledSpotifyPackage() {
        PackageManager pm = context.getPackageManager();
        for (String pkg : SPOTIFY_PACKAGES) {
            try {
                pm.getPackageInfo(pkg, 0);
                return pkg;
            } catch (PackageManager.NameNotFoundException ignored) {}
        }
        return "com.spotify.music"; // Default fallback
    }

    /**
     * Wake up the Spotify app by sending a "ping" broadcast.
     * Helps avoid CouldNotFindSpotifyApp if the app is in a stopped state.
     */
    private void prepareSpotifyApp() {
        String pkg = getInstalledSpotifyPackage();
        Log.d(TAG, "Preparing Spotify app: " + pkg);

        Intent intent = new Intent("com.spotify.music.active");
        intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        intent.setPackage(pkg);
        context.sendBroadcast(intent);

        try {
            Intent serviceIntent = new Intent("android.media.browse.MediaBrowserService");
            serviceIntent.setPackage(pkg);
            context.getPackageManager().queryIntentServices(serviceIntent, 0);
        } catch (Exception ignored) {}
    }

    public void logDiagnostics() {
        Log.i(TAG, "╔══════════════════════════════════════════════════════════");
        Log.i(TAG, "║ SPOTIFY SDK DIAGNOSTICS");
        Log.i(TAG, "╠══════════════════════════════════════════════════════════");
        Log.i(TAG, "║ Client ID:   " + config.getClientId());
        Log.i(TAG, "║ Redirect URI: " + config.getRedirectUri());
        Log.i(TAG, "║ App Package:  " + context.getPackageName());

        try {
            PackageInfo pkgInfo = context.getPackageManager().getPackageInfo(
                    context.getPackageName(), PackageManager.GET_SIGNATURES);
            if (pkgInfo.signatures != null && pkgInfo.signatures.length > 0) {
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
                byte[] digest = md.digest(pkgInfo.signatures[0].toByteArray());
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < digest.length; i++) {
                    if (i > 0) sb.append(":");
                    sb.append(String.format("%02X", digest[i]));
                }
                Log.i(TAG, "║ SHA-1:        " + sb.toString());
            }
        } catch (Exception e) {
            Log.w(TAG, "║ SHA-1:        Could not read (" + e.getMessage() + ")");
        }

        if (isSpotifyInstalled()) {
            String pkg = getInstalledSpotifyPackage();
            try {
                PackageInfo spotifyInfo = context.getPackageManager().getPackageInfo(pkg, 0);
                Log.i(TAG, "║ Spotify App:  INSTALLED (" + pkg + " v" + spotifyInfo.versionName + ")");
            } catch (Exception e) {
                Log.i(TAG, "║ Spotify App:  INSTALLED (" + pkg + ")");
            }
        } else {
            Log.w(TAG, "║ Spotify App:  NOT INSTALLED");
        }

        Log.i(TAG, "║ Has Token:    " + hasValidToken());
        Log.i(TAG, "╚══════════════════════════════════════════════════════════");
    }

    private volatile String lastConnectionError;

    public boolean isConnected() {
        return spotifyAppRemote != null && spotifyAppRemote.isConnected();
    }

    public String getLastConnectionError() {
        return lastConnectionError;
    }

    public void connect() {
        connectInternal(false);
    }

    public void connectWithAuth() {
        connectInternal(true);
    }

    public boolean connectBlocking(long timeoutMs) {
        if (isConnected()) return true;
        if (!isConfigured()) {
            lastConnectionError = "Spotify SDK not configured";
            return false;
        }

        if (!isSpotifyInstalled()) {
            lastConnectionError = "Spotify app is not installed";
            Log.w(TAG, lastConnectionError);
            return false;
        }

        prepareSpotifyApp();

        Log.i(TAG, "Blocking connect attempt (silent, timeout=" + timeoutMs + "ms)...");
        if (connectBlockingInternal(false, timeoutMs)) {
            return true;
        }

        Log.i(TAG, "Silent connect failed, retrying with auth UI...");
        if (connectBlockingInternal(true, timeoutMs)) {
            return true;
        }

        Log.w(TAG, "Blocking connect exhausted — Spotify unavailable. Last error: " + lastConnectionError);
        return false;
    }

    private boolean connectBlockingInternal(boolean showAuth, long timeoutMs) {
        if (isConnected()) return true;
        if (isConnecting) {
            try { Thread.sleep(Math.min(timeoutMs, 3000)); } catch (InterruptedException ignored) {}
            return isConnected();
        }

        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean success = new AtomicBoolean(false);

        isConnecting = true;
        ConnectionParams connectionParams = new ConnectionParams.Builder(config.getClientId())
                .setRedirectUri(config.getRedirectUri())
                .showAuthView(showAuth)
                .build();

        Handler mainHandler = new Handler(Looper.getMainLooper());
        mainHandler.post(() -> {
            try {
                SpotifyAppRemote.connect(context, connectionParams, new Connector.ConnectionListener() {
                    @Override
                    public void onConnected(SpotifyAppRemote remote) {
                        isConnecting = false;
                        spotifyAppRemote = remote;
                        lastConnectionError = null;
                        Log.i(TAG, "Connected to Spotify App Remote");
                        subscribeToPlayerState();
                        if (playbackListener != null) {
                            playbackListener.onConnectionChanged(true);
                        }
                        success.set(true);
                        latch.countDown();
                    }

                    @Override
                    public void onFailure(Throwable error) {
                        isConnecting = false;
                        spotifyAppRemote = null;
                        String errMsg = error.getMessage();
                        if (errMsg == null || errMsg.isEmpty()) {
                            errMsg = error.getClass().getSimpleName();
                        }
                        lastConnectionError = errMsg;
                        Log.w(TAG, "Spotify App Remote connection failed: " + errMsg);
                        if (playbackListener != null) {
                            playbackListener.onConnectionChanged(false);
                        }
                        success.set(false);
                        latch.countDown();
                    }
                });
            } catch (Exception e) {
                isConnecting = false;
                lastConnectionError = "Exception during connect: " + e.getMessage();
                Log.e(TAG, "SpotifyAppRemote.connect() threw exception", e);
                success.set(false);
                latch.countDown();
            }
        });

        try {
            boolean completed = latch.await(timeoutMs, TimeUnit.MILLISECONDS);
            if (!completed && !success.get()) {
                isConnecting = false;
                if (lastConnectionError == null) {
                    lastConnectionError = "Connection timed out";
                }
            }
        } catch (InterruptedException e) {
            Log.w(TAG, "Blocking connect interrupted");
        }
        return success.get();
    }

    private void connectInternal(boolean showAuth) {
        if (!isConfigured() || !isSpotifyInstalled()) return;
        if (isConnected() || isConnecting) return;

        prepareSpotifyApp();
        isConnecting = true;
        Log.i(TAG, "Connecting to Spotify App Remote (authView=" + showAuth + ")...");

        ConnectionParams connectionParams = new ConnectionParams.Builder(config.getClientId())
                .setRedirectUri(config.getRedirectUri())
                .showAuthView(showAuth)
                .build();

        SpotifyAppRemote.connect(context, connectionParams, new Connector.ConnectionListener() {
            @Override
            public void onConnected(SpotifyAppRemote remote) {
                isConnecting = false;
                spotifyAppRemote = remote;
                lastConnectionError = null;
                Log.i(TAG, "Connected to Spotify App Remote");
                subscribeToPlayerState();
                if (playbackListener != null) {
                    playbackListener.onConnectionChanged(true);
                }
            }

            @Override
            public void onFailure(Throwable error) {
                isConnecting = false;
                spotifyAppRemote = null;
                String errMsg = error.getMessage();
                if (errMsg == null || errMsg.isEmpty()) {
                    errMsg = error.getClass().getSimpleName();
                    if (error.getCause() != null) {
                        errMsg += " -> " + error.getCause().getClass().getSimpleName()
                                + ": " + error.getCause().getMessage();
                    }
                }
                lastConnectionError = errMsg;
                Log.w(TAG, "Spotify App Remote connection failed: " + errMsg);
                Log.w(TAG, "   Exception class: " + error.getClass().getName(), error);
                if (playbackListener != null) {
                    playbackListener.onConnectionChanged(false);
                }
            }
        });
    }

    public void disconnect() {
        if (playerStateSubscription != null) {
            playerStateSubscription.cancel();
            playerStateSubscription = null;
        }
        if (spotifyAppRemote != null) {
            SpotifyAppRemote.disconnect(spotifyAppRemote);
            spotifyAppRemote = null;
            Log.i(TAG, "Disconnected from Spotify App Remote");
        }
    }

    public void setPlaybackListener(SpotifyPlaybackListener listener) {
        this.playbackListener = listener;
    }

    public boolean hasValidToken() {
        return accessToken != null && System.currentTimeMillis() < tokenExpiry;
    }

    public String getAccessToken() {
        if (accessToken != null && System.currentTimeMillis() > tokenExpiry) {
            accessToken = null;
        }
        return accessToken;
    }

    public void setAccessToken(String token, int expiresIn) {
        if (token == null || token.isEmpty()) return;
        this.accessToken = token;
        this.tokenExpiry = System.currentTimeMillis() + (expiresIn * 1000L) - 60000L;
        this.authAttempted = true;
        prefs.edit()
                .putString(KEY_ACCESS_TOKEN, token)
                .putLong(KEY_TOKEN_EXPIRY, tokenExpiry)
                .apply();
        Log.i(TAG, "Access token pre-configured");
    }

    public boolean requestAuth(Activity activity) {
        if (!isConfigured() || hasValidToken() || authAttempted) return false;
        authAttempted = true;

        AuthorizationRequest request = new AuthorizationRequest.Builder(
                config.getClientId(),
                AuthorizationResponse.Type.TOKEN,
                config.getRedirectUri())
                .setScopes(AUTH_SCOPES)
                .setShowDialog(false)
                .build();

        Log.i(TAG, "Requesting Spotify auth token...");
        AuthorizationClient.openLoginActivity(activity, AUTH_REQUEST_CODE, request);
        return true;
    }

    public boolean handleAuthResponse(int resultCode, Intent data) {
        AuthorizationResponse response = AuthorizationClient.getResponse(resultCode, data);
        if (response == null) return false;

        switch (response.getType()) {
            case TOKEN:
                accessToken = response.getAccessToken();
                int expiresIn = response.getExpiresIn();
                tokenExpiry = System.currentTimeMillis() + (expiresIn * 1000L) - 60000L;
                prefs.edit()
                        .putString(KEY_ACCESS_TOKEN, accessToken)
                        .putLong(KEY_TOKEN_EXPIRY, tokenExpiry)
                        .apply();
                Log.i(TAG, "Spotify auth token obtained");
                return true;
            case ERROR:
                Log.e(TAG, "Spotify auth error: " + response.getError());
                return false;
            default:
                return false;
        }
    }

    public boolean handleNewIntent(Intent intent) {
        if (intent == null || intent.getData() == null) return false;
        Uri uri = intent.getData();
        String redirectUri = config.getRedirectUri();
        if (redirectUri == null || !uri.toString().startsWith(redirectUri)) return false;

        AuthorizationResponse response = AuthorizationResponse.fromUri(uri);
        if (response.getType() == AuthorizationResponse.Type.TOKEN) {
            accessToken = response.getAccessToken();
            int expiresIn = response.getExpiresIn();
            tokenExpiry = System.currentTimeMillis() + (expiresIn * 1000L) - 60000L;
            prefs.edit()
                    .putString(KEY_ACCESS_TOKEN, accessToken)
                    .putLong(KEY_TOKEN_EXPIRY, tokenExpiry)
                    .apply();
            Log.i(TAG, "Spotify token via redirect");
            return true;
        }
        return false;
    }

    // =============================================
    //  PLAYBACK CONTROLS
    // =============================================

    public boolean playSearch(String term) {
        if (term == null || term.trim().isEmpty() || !isConnected()) return false;
        String cleanTerm = term.trim();
        if (hasValidToken()) {
            String trackUri = searchTrackUri(cleanTerm);
            if (trackUri != null) return playUri(trackUri);
        }
        return playUri("spotify:search:" + cleanTerm);
    }

    public boolean playArtist(String artist) {
        if (artist == null || artist.trim().isEmpty() || !isConnected()) return false;
        if (hasValidToken()) {
            String artistUri = searchUri(artist, "artist");
            if (artistUri != null) return playUri(artistUri);
        }
        return playUri("spotify:search:" + artist);
    }

    public boolean playAlbum(String album) {
        if (album == null || album.trim().isEmpty() || !isConnected()) return false;
        if (hasValidToken()) {
            String albumUri = searchUri(album, "album");
            if (albumUri != null) return playUri(albumUri);
        }
        return playUri("spotify:search:" + album);
    }

    public boolean playPlaylist(String playlist) {
        if (playlist == null || playlist.trim().isEmpty() || !isConnected()) return false;
        if (hasValidToken()) {
            String playlistUri = searchUri(playlist, "playlist");
            if (playlistUri != null) return playUri(playlistUri);
        }
        return playUri("spotify:search:" + playlist);
    }

    public boolean playGenre(String genre) {
        if (genre == null || genre.trim().isEmpty() || !isConnected()) return false;
        if (hasValidToken()) {
            String playlistUri = searchUri(genre + " music", "playlist");
            if (playlistUri != null) return playUri(playlistUri);
        }
        return playUri("spotify:search:" + genre);
    }

    public boolean playUri(String spotifyUri) {
        if (spotifyUri == null || spotifyUri.isEmpty() || !isConnected()) return false;
        try {
            AtomicBoolean success = new AtomicBoolean(false);
            CountDownLatch latch = new CountDownLatch(1);
            spotifyAppRemote.getPlayerApi().play(spotifyUri)
                    .setResultCallback(empty -> {
                        Log.i(TAG, "Playing: " + spotifyUri);
                        success.set(true);
                        latch.countDown();
                    })
                    .setErrorCallback(error -> {
                        Log.w(TAG, "Play failed: " + error.getMessage());
                        success.set(false);
                        latch.countDown();
                    });
            latch.await(3, TimeUnit.SECONDS);
            return success.get();
        } catch (Exception e) {
            return false;
        }
    }

    public boolean queue(String spotifyUri) {
        if (spotifyUri == null || spotifyUri.isEmpty() || !isConnected()) return false;
        try {
            AtomicBoolean success = new AtomicBoolean(false);
            CountDownLatch latch = new CountDownLatch(1);
            spotifyAppRemote.getPlayerApi().queue(spotifyUri)
                    .setResultCallback(empty -> {
                        Log.i(TAG, "Queued: " + spotifyUri);
                        success.set(true);
                        latch.countDown();
                    })
                    .setErrorCallback(error -> {
                        success.set(false);
                        latch.countDown();
                    });
            latch.await(3, TimeUnit.SECONDS);
            return success.get();
        } catch (Exception e) {
            return false;
        }
    }

    public boolean pause() {
        if (!isConnected()) return false;
        try {
            spotifyAppRemote.getPlayerApi().pause();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean resume() {
        if (!isConnected()) return false;
        try {
            spotifyAppRemote.getPlayerApi().resume();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean skipNext() {
        if (!isConnected()) return false;
        try {
            spotifyAppRemote.getPlayerApi().skipNext();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean skipPrevious() {
        if (!isConnected()) return false;
        try {
            spotifyAppRemote.getPlayerApi().skipPrevious();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean seekTo(long positionMs) {
        if (!isConnected()) return false;
        try {
            spotifyAppRemote.getPlayerApi().seekTo(positionMs);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean setShuffle(boolean enabled) {
        if (!isConnected()) return false;
        try {
            spotifyAppRemote.getPlayerApi().setShuffle(enabled);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean setRepeat(int mode) {
        if (!isConnected()) return false;
        try {
            spotifyAppRemote.getPlayerApi().setRepeat(mode);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // =============================================
    //  PLAYER STATE & NOW PLAYING
    // =============================================

    public PlayerState getPlayerState() {
        if (!isConnected()) return null;
        try {
            AtomicReference<PlayerState> ref = new AtomicReference<>(null);
            CountDownLatch latch = new CountDownLatch(1);
            spotifyAppRemote.getPlayerApi().getPlayerState()
                    .setResultCallback(state -> {
                        ref.set(state);
                        latch.countDown();
                    })
                    .setErrorCallback(error -> latch.countDown());
            latch.await(3, TimeUnit.SECONDS);
            return ref.get();
        } catch (Exception e) {
            return null;
        }
    }

    public PlayerState getLastPlayerState() {
        return lastPlayerState;
    }

    public String getNowPlayingDisplay() {
        PlayerState state = lastPlayerState != null ? lastPlayerState : getPlayerState();
        if (state == null || state.track == null) return null;
        Track track = state.track;
        String display = track.name;
        if (track.artist != null && track.artist.name != null && !track.artist.name.isEmpty()) {
            display += " by " + track.artist.name;
        }
        return display;
    }

    public boolean isPlaying() {
        return lastPlayerState != null && !lastPlayerState.isPaused;
    }

    private void subscribeToPlayerState() {
        if (!isConnected()) return;
        try {
            playerStateSubscription = (Subscription<PlayerState>)
                    spotifyAppRemote.getPlayerApi()
                    .subscribeToPlayerState()
                    .setEventCallback(playerState -> {
                        lastPlayerState = playerState;
                        if (playbackListener != null && playerState.track != null) {
                            Track track = playerState.track;
                            playbackListener.onTrackChanged(
                                    track.name,
                                    track.artist != null ? track.artist.name : "",
                                    track.album != null ? track.album.name : "",
                                    track.uri);
                            playbackListener.onPlaybackStateChanged(
                                    playerState.isPaused,
                                    playerState.playbackPosition);
                        }
                    });
        } catch (Exception ignored) {}
    }

    // =============================================
    //  SPOTIFY WEB API SEARCH
    // =============================================

    public String searchTrackUri(String query) {
        return searchUri(query, "track");
    }

    public String searchUri(String query, String type) {
        if (query == null || query.isEmpty() || !hasValidToken()) return null;
        try {
            String encoded = URLEncoder.encode(query, "UTF-8");
            String url = "https://api.spotify.com/v1/search?q=" + encoded
                    + "&type=" + type + "&limit=1&market=IN";
            Request request = new Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer " + accessToken)
                    .build();
            try (Response response = httpClient.newCall(request).execute()) {
                if (response.code() == 401) {
                    accessToken = null;
                    authAttempted = false;
                    prefs.edit().remove(KEY_ACCESS_TOKEN).remove(KEY_TOKEN_EXPIRY).apply();
                    return null;
                }
                if (!response.isSuccessful() || response.body() == null) return null;
                JSONObject json = new JSONObject(response.body().string());
                JSONObject results = json.optJSONObject(type + "s");
                if (results == null) return null;
                JSONArray items = results.optJSONArray("items");
                if (items == null || items.length() == 0) return null;
                return items.getJSONObject(0).optString("uri", null);
            }
        } catch (Exception e) {
            return null;
        }
    }

    public SearchResult searchTrack(String query) {
        if (query == null || query.isEmpty() || !hasValidToken()) return null;
        try {
            String encoded = URLEncoder.encode(query, "UTF-8");
            String url = "https://api.spotify.com/v1/search?q=" + encoded
                    + "&type=track&limit=1&market=IN";
            Request request = new Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer " + accessToken)
                    .build();
            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body() == null) return null;
                JSONObject json = new JSONObject(response.body().string());
                JSONArray items = json.getJSONObject("tracks").optJSONArray("items");
                if (items == null || items.length() == 0) return null;
                JSONObject track = items.getJSONObject(0);
                String name = track.optString("name", "");
                String uri = track.optString("uri", "");
                JSONArray artists = track.optJSONArray("artists");
                String artist = (artists != null && artists.length() > 0)
                        ? artists.getJSONObject(0).optString("name", "") : "";
                JSONObject album = track.optJSONObject("album");
                String albumName = (album != null) ? album.optString("name", "") : "";
                return new SearchResult(name, artist, albumName, uri);
            }
        } catch (Exception e) {
            return null;
        }
    }

    public static class SearchResult {
        public final String name;
        public final String artist;
        public final String albumName;
        public final String uri;

        public SearchResult(String name, String artist, String albumName, String uri) {
            this.name = name;
            this.artist = artist;
            this.albumName = albumName;
            this.uri = uri;
        }

        public String toDisplayString() {
            return artist != null && !artist.isEmpty() ? name + " by " + artist : name;
        }
    }

    // =============================================
    //  COMBINED SEARCH + PLAY (convenience)
    // =============================================

    public String searchPlayAndDescribe(String term) {
        if (term == null || term.trim().isEmpty() || !isConnected()) return null;
        String cleanTerm = term.trim();
        if (hasValidToken()) {
            SearchResult result = searchTrack(cleanTerm);
            if (result != null && result.uri != null && playUri(result.uri)) {
                return result.toDisplayString();
            }
        }
        if (playUri("spotify:search:" + cleanTerm)) return cleanTerm;
        return null;
    }

    public String playArtistAndDescribe(String artist) {
        if (artist == null || artist.trim().isEmpty() || !isConnected()) return null;
        if (hasValidToken()) {
            String artistUri = searchUri(artist, "artist");
            if (artistUri != null && playUri(artistUri)) return artist;
        }
        if (playUri("spotify:search:" + artist)) return artist;
        return null;
    }

    public String playAlbumAndDescribe(String album) {
        if (album == null || album.trim().isEmpty() || !isConnected()) return null;
        if (hasValidToken()) {
            String albumUri = searchUri(album, "album");
            if (albumUri != null && playUri(albumUri)) return album;
        }
        if (playUri("spotify:search:" + album)) return album;
        return null;
    }

    public String playPlaylistAndDescribe(String playlist) {
        if (playlist == null || playlist.trim().isEmpty() || !isConnected()) return null;
        if (hasValidToken()) {
            String plUri = searchUri(playlist, "playlist");
            if (plUri != null && playUri(plUri)) return playlist;
        }
        if (playUri("spotify:search:" + playlist)) return playlist;
        return null;
    }
}
