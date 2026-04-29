package com.spotify.integration;

import android.app.SearchManager;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds Spotify-specific intents for playback.
 * Provides multiple fallback strategies for different Spotify variants
 * (consumer, Automotive, Lite).
 *
 * Usage:
 * <pre>
 *   List&lt;Intent&gt; intents = SpotifyIntentBuilder.buildSongIntents("Kesariya");
 *   for (Intent intent : intents) {
 *       if (intent.resolveActivity(pm) != null) {
 *           startActivity(intent);
 *           break;
 *       }
 *   }
 * </pre>
 */
public final class SpotifyIntentBuilder {

    private SpotifyIntentBuilder() {} // Utility class

    // ==========================================
    //  Known genres and moods for genre detection
    // ==========================================
    private static final String[] KNOWN_GENRES = {
            "pop", "rock", "jazz", "classical", "hip hop", "hip-hop", "rap", "r&b", "rnb",
            "bollywood", "indie", "country", "reggae", "electronic", "edm", "house", "techno",
            "metal", "punk", "folk", "blues", "soul", "gospel", "latin", "salsa", "kpop", "k-pop",
            "carnatic", "hindustani", "devotional", "ghazal", "sufi", "lofi", "lo-fi",
            "ambient", "chill", "workout", "focus", "romantic", "party", "sad", "happy",
            "motivational", "meditation", "sleep", "study", "driving", "dance",
            "old bollywood", "retro", "english", "hindi", "tamil", "telugu", "kannada",
            "punjabi", "marathi", "gujarati", "bengali"
    };

    /**
     * Build Spotify-specific intents for playing a song search.
     * Ordered by most-to-least compatible with Spotify Automotive.
     */
    public static List<Intent> buildSongIntents(String song) {
        List<Intent> intents = new ArrayList<>();

        // Strategy 1 (BEST for Automotive): MEDIA_PLAY_FROM_SEARCH with package only
        Intent searchPlay = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
        searchPlay.putExtra(SearchManager.QUERY, song);
        searchPlay.putExtra("query", song);
        searchPlay.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
        searchPlay.setPackage("com.spotify.music");
        searchPlay.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intents.add(searchPlay);

        // Strategy 2: Same but with audio focus type
        Intent searchPlayAudio = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
        searchPlayAudio.putExtra(SearchManager.QUERY, song);
        searchPlayAudio.putExtra("query", song);
        searchPlayAudio.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE);
        searchPlayAudio.setPackage("com.spotify.music");
        searchPlayAudio.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intents.add(searchPlayAudio);

        // Strategy 3: Explicit ComponentName (consumer Spotify, not Automotive)
        Intent mediaSearch = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
        mediaSearch.putExtra(SearchManager.QUERY, song);
        mediaSearch.setComponent(new ComponentName("com.spotify.music",
                "com.spotify.music.MainActivity"));
        mediaSearch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intents.add(mediaSearch);

        // Strategy 4: spotify: URI scheme
        Intent spotifyUri = new Intent(Intent.ACTION_VIEW);
        spotifyUri.setData(Uri.parse("spotify:search:" + Uri.encode(song)));
        spotifyUri.setPackage("com.spotify.music");
        spotifyUri.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intents.add(spotifyUri);

        // Strategy 5: HTTPS open.spotify.com
        Intent spotifyWeb = new Intent(Intent.ACTION_VIEW);
        spotifyWeb.setData(Uri.parse("https://open.spotify.com/search/" + Uri.encode(song)));
        spotifyWeb.setPackage("com.spotify.music");
        spotifyWeb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intents.add(spotifyWeb);

        return intents;
    }

    /**
     * Build Spotify search intents for a specific artist.
     */
    public static List<Intent> buildArtistIntents(String artist) {
        return buildSearchIntents("artist:" + artist, artist);
    }

    /**
     * Build Spotify search intents for a specific album.
     */
    public static List<Intent> buildAlbumIntents(String album) {
        return buildSearchIntents("album:" + album, album);
    }

    /**
     * Build Spotify search intents for a playlist.
     */
    public static List<Intent> buildPlaylistIntents(String playlist) {
        return buildSearchIntents(playlist, playlist);
    }

    /**
     * Build Spotify search intents for a genre / mood.
     */
    public static List<Intent> buildGenreIntents(String genre) {
        return buildSearchIntents(genre, genre);
    }

    /**
     * Check if a given package name is a Spotify variant.
     */
    public static boolean isSpotifyPackage(String packageName) {
        return packageName != null && packageName.contains("spotify");
    }

    /**
     * Core Spotify search intent builder.
     * Tries: MEDIA_PLAY_FROM_SEARCH -> spotify: URI -> explicit component -> open.spotify.com
     *
     * @param spotifyQuery query in Spotify search syntax (e.g. "artist:Ed Sheeran")
     * @param humanQuery   human-readable fallback search term
     */
    private static List<Intent> buildSearchIntents(String spotifyQuery, String humanQuery) {
        List<Intent> intents = new ArrayList<>();

        // Strategy A (BEST): MEDIA_PLAY_FROM_SEARCH with package only (Automotive)
        Intent searchPlay = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
        searchPlay.putExtra(SearchManager.QUERY, humanQuery);
        searchPlay.putExtra("query", humanQuery);
        searchPlay.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
        searchPlay.setPackage("com.spotify.music");
        searchPlay.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intents.add(searchPlay);

        // Strategy B: spotify: URI scheme (most direct for consumer Spotify)
        Intent spotifyUri = new Intent(Intent.ACTION_VIEW);
        spotifyUri.setData(Uri.parse("spotify:search:" + Uri.encode(spotifyQuery)));
        spotifyUri.setPackage("com.spotify.music");
        spotifyUri.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intents.add(spotifyUri);

        // Strategy C: MEDIA_PLAY_FROM_SEARCH with explicit component (consumer Spotify)
        Intent mediaSearch = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
        mediaSearch.putExtra(SearchManager.QUERY, humanQuery);
        mediaSearch.setComponent(new ComponentName("com.spotify.music",
                "com.spotify.music.MainActivity"));
        mediaSearch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intents.add(mediaSearch);

        // Strategy D: open.spotify.com web search
        Intent spotifyWeb = new Intent(Intent.ACTION_VIEW);
        spotifyWeb.setData(Uri.parse("https://open.spotify.com/search/" + Uri.encode(humanQuery)));
        spotifyWeb.setPackage("com.spotify.music");
        spotifyWeb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intents.add(spotifyWeb);

        return intents;
    }

    // ==========================================
    //  QUERY PARSING HELPERS
    // ==========================================

    /**
     * Extract a song name from a play query.
     * Examples:
     *   "play Kesariya"              -> "Kesariya"
     *   "play Shape of You by Ed"    -> "Shape of You by Ed"
     *   "play songs by Ed Sheeran"   -> null  (route to extractArtist)
     *   "play some jazz"             -> null  (route to extractGenre)
     */
    public static String extractSongFromQuery(String query) {
        if (query == null) return null;
        String q = query.trim();
        if (q.isEmpty()) return null;

        String lower = q.toLowerCase(Locale.ROOT);

        // Skip artist queries
        if (lower.matches(".*\\bsongs?\\s+by\\b.*") ||
                lower.matches(".*\\bmusic\\s+by\\b.*") ||
                lower.matches(".*\\btracks?\\s+by\\b.*") ||
                lower.matches(".*\\bsomething\\s+by\\b.*") ||
                lower.matches(".*\\bplay\\s+(?:some\\s+)?(?:music|songs?)\\s+by\\b.*")) {
            return null;
        }

        // Skip album queries
        if (lower.contains(" album") || lower.startsWith("album ") || lower.contains("play album ")) {
            return null;
        }

        // Skip playlist queries
        if (lower.contains("playlist") || lower.contains(" mix") || lower.contains("my playlist")) {
            return null;
        }

        // Skip genre queries
        if (lower.matches("play\\s+some\\s+\\w.*") || lower.matches("play\\s+\\w+\\s+music\\s*")) {
            String afterPlay = lower.replaceFirst("^play\\s+(some\\s+)?", "").trim();
            for (String genre : KNOWN_GENRES) {
                if (afterPlay.equals(genre) || afterPlay.startsWith(genre + " ")) {
                    return null;
                }
            }
        }

        String[] triggers = {"play song ", "play music ", "put on song ", "play ", "put on ", "start "};
        for (String trigger : triggers) {
            int idx = lower.indexOf(trigger);
            if (idx >= 0) {
                String candidate = q.substring(idx + trigger.length()).trim();
                candidate = candidate
                        .replaceAll("(?i)\\b(?:on|from|in|via|using)\\s+(spotify|youtube\\s+music|music app|apple music|amazon music)\\b", "")
                        .replaceAll("(?i)\\b(?:on|from|in)\\s+(local|storage|phone|device|hard\\s*disk|sd\\s*card)\\b", "")
                        .replaceAll("(?i)\\s+please\\s*$", "")
                        .replaceAll("[.?!,;:]+$", "")
                        .trim();
                if (candidate.length() > 1) {
                    return candidate;
                }
            }
        }
        return null;
    }

    /**
     * Extract artist name from a query.
     * Examples:
     *   "play songs by Arijit Singh"  -> "Arijit Singh"
     *   "play Arijit Singh songs"     -> "Arijit Singh"
     */
    public static String extractArtistFromQuery(String query) {
        if (query == null) return null;
        String q = query.trim();
        String lower = q.toLowerCase(Locale.ROOT);

        if (lower.matches(".*\\bplay\\s+some\\s+songs?\\b.*")
                || lower.matches(".*\\bplay\\s+some\\s+music\\b.*")
                || lower.matches(".*\\bplay\\s+music\\b.*")) {
            return null;
        }

        // Pattern: "play ... by <artist>"
        java.util.regex.Matcher byMatcher = java.util.regex.Pattern
                .compile("(?i)\\bby\\s+(.+?)(?:\\s+on\\s+\\w+|\\s*[.?!,;:]*)$")
                .matcher(q);
        if (byMatcher.find()) {
            String artist = byMatcher.group(1).trim();
            if (artist.length() > 1) {
                String cleaned = cleanTerm(artist);
                if (!isInvalidArtistCandidate(cleaned)) {
                    return cleaned;
                }
            }
        }

        // Pattern: "play <artist> songs/music/tracks"
        java.util.regex.Matcher suffixMatcher = java.util.regex.Pattern
                .compile("(?i)(?:play|hear|listen to)\\s+(.+?)\\s+(?:songs?|music|tracks?)\\s*(?:please\\s*)?$")
                .matcher(q);
        if (suffixMatcher.find()) {
            String candidate = suffixMatcher.group(1).trim();
            if (!isGenre(candidate.toLowerCase(Locale.ROOT))) {
                String cleaned = cleanTerm(candidate);
                if (!isInvalidArtistCandidate(cleaned)) {
                    return cleaned;
                }
            }
        }

        // Pattern: "I want to hear <artist>"
        java.util.regex.Matcher hearMatcher = java.util.regex.Pattern
                .compile("(?i)(?:i want to hear|let me hear|play some)\\s+(.+?)(?:\\s*[.?!,;:]*)$")
                .matcher(q);
        if (hearMatcher.find()) {
            String candidate = hearMatcher.group(1).trim();
            if (!isGenre(candidate.toLowerCase(Locale.ROOT)) && candidate.length() > 1) {
                String cleaned = cleanTerm(candidate);
                if (!isInvalidArtistCandidate(cleaned)) {
                    return cleaned;
                }
            }
        }

        return null;
    }

    /**
     * Extract album name from a query.
     * Examples:
     *   "play album Divide"           -> "Divide"
     *   "play the Lover album"        -> "Lover"
     */
    public static String extractAlbumFromQuery(String query) {
        if (query == null) return null;
        String q = query.trim();

        java.util.regex.Matcher prefixMatcher = java.util.regex.Pattern
                .compile("(?i)(?:play|put on|start)\\s+(?:the\\s+)?album\\s+(.+?)(?:\\s*[.?!,;:]*)$")
                .matcher(q);
        if (prefixMatcher.find()) {
            return cleanTerm(prefixMatcher.group(1));
        }

        java.util.regex.Matcher suffixMatcher = java.util.regex.Pattern
                .compile("(?i)(?:play|put on|start)\\s+(?:the\\s+)?(.+?)\\s+album(?:\\s*[.?!,;:]*)$")
                .matcher(q);
        if (suffixMatcher.find()) {
            return cleanTerm(suffixMatcher.group(1));
        }

        return null;
    }

    /**
     * Extract playlist name from a query.
     * Examples:
     *   "play playlist road trip"     -> "road trip"
     *   "play my driving playlist"    -> "driving"
     */
    public static String extractPlaylistFromQuery(String query) {
        if (query == null) return null;
        String q = query.trim();

        java.util.regex.Matcher prefixMatcher = java.util.regex.Pattern
                .compile("(?i)(?:play|start|put on)\\s+(?:my\\s+|the\\s+)?playlist\\s+(.+?)(?:\\s*[.?!,;:]*)$")
                .matcher(q);
        if (prefixMatcher.find()) {
            return cleanTerm(prefixMatcher.group(1));
        }

        java.util.regex.Matcher myMatcher = java.util.regex.Pattern
                .compile("(?i)(?:play|start|put on)\\s+my\\s+(.+?)\\s+playlist(?:\\s*[.?!,;:]*)$")
                .matcher(q);
        if (myMatcher.find()) {
            return cleanTerm(myMatcher.group(1));
        }

        java.util.regex.Matcher suffixMatcher = java.util.regex.Pattern
                .compile("(?i)(?:play|start|put on)\\s+(?:the\\s+)?(.+?)\\s+(?:playlist|mix)(?:\\s*[.?!,;:]*)$")
                .matcher(q);
        if (suffixMatcher.find()) {
            return cleanTerm(suffixMatcher.group(1));
        }

        return null;
    }

    /**
     * Extract genre or mood from a query.
     * Examples:
     *   "play some jazz"              -> "jazz"
     *   "play bollywood music"        -> "bollywood"
     */
    public static String extractGenreFromQuery(String query) {
        if (query == null) return null;
        String lower = query.toLowerCase(Locale.ROOT).trim();

        String[] sorted = KNOWN_GENRES.clone();
        java.util.Arrays.sort(sorted, (a, b) -> b.length() - a.length());

        for (String genre : sorted) {
            if (lower.contains(genre)) {
                return genre;
            }
        }

        java.util.regex.Matcher someMatcher = java.util.regex.Pattern
                .compile("(?i)(?:play|put on)\\s+some\\s+(.+?)(?:\\s+(?:music|songs?))?(?:\\s*[.?!,;:]*)$")
                .matcher(query.trim());
        if (someMatcher.find()) {
            String candidate = someMatcher.group(1).trim();
            if (candidate.length() > 1 && !candidate.equalsIgnoreCase("music")) {
                return cleanTerm(candidate);
            }
        }

        return null;
    }

    // ==========================================
    //  Internal helpers
    // ==========================================

    private static boolean isGenre(String term) {
        for (String g : KNOWN_GENRES) {
            if (term.equals(g) || term.contains(g)) return true;
        }
        return false;
    }

    private static boolean isInvalidArtistCandidate(String term) {
        if (term == null) return true;
        String t = term.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return true;
        return t.equals("some") || t.equals("song") || t.equals("songs")
                || t.equals("music") || t.equals("playlist") || t.equals("album")
                || t.equals("anything") || t.equals("something")
                || t.equals("any song") || t.equals("any songs") || t.equals("any music");
    }

    private static String cleanTerm(String term) {
        if (term == null) return null;
        return term
                .replaceAll("(?i)\\s+please\\s*$", "")
                .replaceAll("[.?!,;:]+$", "")
                .trim();
    }
}
