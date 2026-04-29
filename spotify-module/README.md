# Spotify Integration Module — Standalone

A self-contained Android library module that provides full Spotify playback control
via the **Spotify App Remote SDK**, **Spotify Auth SDK**, and **Android MediaBrowser API**.

Drop this module into any Android project to get Spotify integration without
any dependency on the original Reno codebase.

## Module Contents

```
spotify-module/
├── build.gradle.kts                    # Library module build config
├── consumer-rules.pro                  # ProGuard rules for consumers
├── proguard-rules.pro                  # ProGuard rules
├── libs/
│   ├── spotify-app-remote-release-0.8.0.aar   # Spotify App Remote SDK
│   ├── spotify-auth-release-2.1.0.aar         # Spotify Auth SDK
│   └── gson-2.11.0.jar                        # JSON lib (SDK dependency)
└── src/main/
    ├── AndroidManifest.xml             # Permissions, queries, auth activity
    └── java/com/spotify/integration/
        ├── SpotifyConfig.java          # Configuration (client ID, redirect URI)
        ├── SpotifyRemoteController.java # Full SDK: connect, auth, search, play
        ├── SpotifyIntentBuilder.java    # Intent fallbacks + query parsing
        └── SpotifyMediaBrowserPlayer.java # MediaBrowser API (Automotive)
```

## Quick Integration (4 Steps)

### Step 1: Copy the module

Copy the entire `spotify-module/` folder into your project root.

### Step 2: Register in settings.gradle.kts

```kotlin
include(":spotify-module")
```

### Step 3: Add dependency in your app's build.gradle.kts

```kotlin
dependencies {
    implementation(project(":spotify-module"))
}
```

Also add the Spotify maven repo to your `settings.gradle.kts` (already in the module's local AARs,
but needed if you later switch to remote dependencies):

```kotlin
dependencyResolutionManagement {
    repositories {
        // ... existing repos ...
        maven { url = uri("https://maven.spotify.com") }
    }
}
```

### Step 4: Configure in your Application/Activity

```java
// 1. Create config
SpotifyConfig config = new SpotifyConfig.Builder()
    .setClientId("YOUR_SPOTIFY_CLIENT_ID")           // From Spotify Developer Dashboard
    .setRedirectUri("https://your.redirect.uri")      // Must match Dashboard setting
    .setAccessToken("")                                // Optional: pre-configured token
    .build();

// 2. Initialize controller
SpotifyRemoteController spotify = new SpotifyRemoteController(this, config);

// 3. Connect (in onResume or when needed)
spotify.connect();

// 4. Play music
spotify.playSearch("Kesariya");
spotify.playArtist("Arijit Singh");
spotify.playAlbum("Divide");
spotify.playGenre("bollywood");

// 5. Playback controls
spotify.pause();
spotify.resume();
spotify.skipNext();
spotify.skipPrevious();

// 6. Now playing
String nowPlaying = spotify.getNowPlayingDisplay(); // "Kesariya by Arijit Singh"

// 7. Disconnect (in onPause/onDestroy)
spotify.disconnect();
```

## Manifest Placeholders

If you're using Spotify Auth (OAuth login), add these manifest placeholders
in your app's `build.gradle.kts`:

```kotlin
android {
    defaultConfig {
        manifestPlaceholders["redirectSchemeName"] = "https"
        manifestPlaceholders["redirectHostName"] = "your.redirect.uri"
    }
}
```

## Activity Lifecycle Integration

```java
public class YourActivity extends AppCompatActivity {

    private SpotifyRemoteController spotify;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SpotifyConfig config = new SpotifyConfig.Builder()
            .setClientId("YOUR_CLIENT_ID")
            .setRedirectUri("https://your.redirect.uri")
            .build();
        spotify = new SpotifyRemoteController(this, config);
        spotify.logDiagnostics();  // Print SDK diagnostics to logcat
    }

    @Override
    protected void onResume() {
        super.onResume();
        spotify.connect();
    }

    @Override
    protected void onPause() {
        super.onPause();
        spotify.disconnect();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        spotify.handleNewIntent(intent);  // Handle auth redirect
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == SpotifyRemoteController.AUTH_REQUEST_CODE) {
            spotify.handleAuthResponse(resultCode, data);
        }
    }
}
```

## Using Intent Fallbacks

When the SDK connection is unavailable, use intent-based playback:

```java
import com.spotify.integration.SpotifyIntentBuilder;

// Build intents (multiple strategies, try in order)
List<Intent> intents = SpotifyIntentBuilder.buildSongIntents("Kesariya");
for (Intent intent : intents) {
    if (intent.resolveActivity(getPackageManager()) != null) {
        startActivity(intent);
        break;
    }
}

// Artist, album, playlist, genre intents
SpotifyIntentBuilder.buildArtistIntents("Arijit Singh");
SpotifyIntentBuilder.buildAlbumIntents("Divide");
SpotifyIntentBuilder.buildPlaylistIntents("Road Trip");
SpotifyIntentBuilder.buildGenreIntents("bollywood");

// Parse voice queries
String song = SpotifyIntentBuilder.extractSongFromQuery("play Kesariya on Spotify");
String artist = SpotifyIntentBuilder.extractArtistFromQuery("play songs by Arijit Singh");
String genre = SpotifyIntentBuilder.extractGenreFromQuery("play some jazz");
```

## Using MediaBrowser API (Automotive)

For Spotify Automotive which doesn't support App Remote SDK:

```java
import com.spotify.integration.SpotifyMediaBrowserPlayer;

SpotifyMediaBrowserPlayer player = new SpotifyMediaBrowserPlayer(this);
boolean success = player.playFromSearch("Kesariya", "com.spotify.music", 5000);

// Get now playing info from any active media session
SpotifyMediaBrowserPlayer.NowPlayingInfo info = player.getNowPlaying();
if (info != null) {
    Log.d("TAG", "Now playing: " + info.toDisplayString());
}
```

## Spotify Developer Dashboard Setup

1. Go to https://developer.spotify.com/dashboard
2. Create an app or select existing one
3. Add your **Android package name** and **SHA-256 fingerprint**
4. Set the **Redirect URI** (must match your `SpotifyConfig`)
5. Copy the **Client ID** into your `SpotifyConfig`

Get your SHA-256 fingerprint:
```bash
keytool -list -v -keystore your-keystore.jks -alias your-alias
```

## Classes Reference

| Class | Purpose |
|-------|---------|
| `SpotifyConfig` | Holds client ID, redirect URI, optional pre-configured token |
| `SpotifyRemoteController` | Full SDK: IPC connection, auth, Web API search, playback control |
| `SpotifyIntentBuilder` | Intent fallbacks for when SDK is unavailable + voice query parsing |
| `SpotifyMediaBrowserPlayer` | MediaBrowser API for Spotify Automotive + now-playing info |

## Requirements

- **minSdk:** 26
- **Spotify app** installed on the device (any variant: music, lite, car)
- **Spotify Premium** account (required for App Remote SDK playback)
- **Internet** permission (for Web API search)
