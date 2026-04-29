package com.spotify.integration;

/**
 * Configuration for the Spotify integration module.
 * Must be provided by the host application before using any Spotify features.
 *
 * Usage:
 * <pre>
 *   SpotifyConfig config = new SpotifyConfig.Builder()
 *       .setClientId("your_spotify_client_id")
 *       .setRedirectUri("https://your.redirect.uri")
 *       .build();
 * </pre>
 */
public final class SpotifyConfig {

    private final String clientId;
    private final String redirectUri;
    private final String accessToken;

    private SpotifyConfig(Builder builder) {
        this.clientId = builder.clientId;
        this.redirectUri = builder.redirectUri;
        this.accessToken = builder.accessToken;
    }

    public String getClientId() {
        return clientId;
    }

    public String getRedirectUri() {
        return redirectUri;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public boolean isConfigured() {
        return clientId != null && !clientId.isEmpty()
                && redirectUri != null && !redirectUri.isEmpty();
    }

    public static class Builder {
        private String clientId = "";
        private String redirectUri = "";
        private String accessToken = "";

        public Builder setClientId(String clientId) {
            this.clientId = clientId != null ? clientId : "";
            return this;
        }

        public Builder setRedirectUri(String redirectUri) {
            this.redirectUri = redirectUri != null ? redirectUri : "";
            return this;
        }

        public Builder setAccessToken(String accessToken) {
            this.accessToken = accessToken != null ? accessToken : "";
            return this;
        }

        public SpotifyConfig build() {
            return new SpotifyConfig(this);
        }
    }
}
