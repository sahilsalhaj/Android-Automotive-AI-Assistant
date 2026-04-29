package com.renault.edge.reno;
import android.media.AudioAttributes;
import android.media.MediaDataSource;
import android.media.MediaPlayer;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Queue;

public final class AudioReplyPlayer {

    private static final String TAG = "AudioReplyPlayer";

    public interface PlaybackListener {
        void onPlaybackCompleted();

        void onPlaybackError(Exception exception);
    }

    private MediaPlayer mediaPlayer;
    private byte[] currentAudioData;
    private final Queue<PlaybackRequest> playbackQueue = new ArrayDeque<>();
    private PlaybackRequest currentRequest;
    private Runnable queueDrainedListener;

    public synchronized void play(File audioFile, PlaybackListener listener) {
        playbackQueue.clear();
        stopCurrentPlayback();
        startPlayback(new PlaybackRequest(audioFile, listener));
    }

    public synchronized void enqueue(File audioFile, PlaybackListener listener) {
        PlaybackRequest request = new PlaybackRequest(audioFile, listener);
        if (mediaPlayer != null || currentRequest != null) {
            playbackQueue.add(request);
            Log.i(TAG, "Queued playback for " + audioFile.getAbsolutePath() +
                    " queueSize=" + playbackQueue.size());
            return;
        }
        startPlayback(request);
    }

    private void startPlayback(PlaybackRequest request) {
        currentRequest = request;
        try {
            // Read audio bytes into memory so MediaPlayer doesn't need
            // file access via mediaserver (avoids SELinux system_app_data_file denial)
            currentAudioData = Files.readAllBytes(request.audioFile.toPath());
            Log.i(TAG, "Loaded audio data: " + currentAudioData.length +
                    " bytes from " + request.audioFile.getName());

            mediaPlayer = new MediaPlayer();
            mediaPlayer.setAudioAttributes(
                    new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build());
            final byte[] audioData = currentAudioData;
            mediaPlayer.setDataSource(new MediaDataSource() {
                @Override
                public int readAt(long position, byte[] buffer, int offset, int size) {
                    int remaining = (int) (audioData.length - position);
                    if (remaining <= 0) return -1;
                    int toRead = Math.min(remaining, size);
                    System.arraycopy(audioData, (int) position, buffer, offset, toRead);
                    return toRead;
                }

                @Override
                public long getSize() {
                    return audioData.length;
                }

                @Override
                public void close() {
                }
            });
            mediaPlayer.setOnPreparedListener(player -> {
                Log.i(TAG, "Starting playback for " + request.audioFile.getAbsolutePath());
                player.start();
            });
            mediaPlayer.setOnCompletionListener(player -> {
                Log.i(TAG, "Playback completed");
                PlaybackRequest completedRequest;
                synchronized (AudioReplyPlayer.this) {
                    completedRequest = currentRequest;
                    stopCurrentPlayback();
                }
                if (completedRequest != null && completedRequest.listener != null) {
                    completedRequest.listener.onPlaybackCompleted();
                }
                playNextQueued();
            });
            mediaPlayer.setOnErrorListener((player, what, extra) -> {
                Log.e(TAG, "Playback failed. what=" + what + " extra=" + extra);
                PlaybackRequest failedRequest;
                synchronized (AudioReplyPlayer.this) {
                    failedRequest = currentRequest;
                    stopCurrentPlayback();
                }
                if (failedRequest != null && failedRequest.listener != null) {
                    failedRequest.listener.onPlaybackError(
                            new IllegalStateException("MediaPlayer error what=" + what + " extra=" + extra));
                }
                playNextQueued();
                return true;
            });
            mediaPlayer.prepareAsync();
        } catch (IOException e) {
            stopCurrentPlayback();
            if (request.listener != null) {
                request.listener.onPlaybackError(e);
            }
            playNextQueued();
        }
    }

    public synchronized void stop() {
        playbackQueue.clear();
        queueDrainedListener = null;
        stopCurrentPlayback();
    }

    public void runWhenQueueDrained(Runnable listener) {
        if (listener == null) {
            synchronized (this) {
                queueDrainedListener = null;
            }
            return;
        }

        boolean runImmediately;
        synchronized (this) {
            runImmediately = mediaPlayer == null && currentRequest == null && playbackQueue.isEmpty();
            if (!runImmediately) {
                queueDrainedListener = listener;
            }
        }

        if (runImmediately) {
            listener.run();
        }
    }

    private void playNextQueued() {
        PlaybackRequest nextRequest;
        Runnable drainedListener = null;
        synchronized (this) {
            if (mediaPlayer != null || currentRequest != null) {
                return;
            }
            nextRequest = playbackQueue.poll();
            if (nextRequest == null) {
                drainedListener = queueDrainedListener;
                queueDrainedListener = null;
            }
        }

        if (nextRequest != null) {
            startPlayback(nextRequest);
            return;
        }

        if (drainedListener != null) {
            drainedListener.run();
        }
    }

    private void stopCurrentPlayback() {
        currentAudioData = null;
        currentRequest = null;

        if (mediaPlayer == null) {
            return;
        }

        try {
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.stop();
            }
        } catch (IllegalStateException e) {
            Log.w(TAG, "MediaPlayer was not ready to stop", e);
        }

        try {
            mediaPlayer.reset();
        } catch (IllegalStateException e) {
            Log.w(TAG, "MediaPlayer was not ready to reset", e);
        }

        mediaPlayer.release();
        mediaPlayer = null;
    }

    private static final class PlaybackRequest {
        final File audioFile;
        final PlaybackListener listener;

        PlaybackRequest(File audioFile, PlaybackListener listener) {
            this.audioFile = audioFile;
            this.listener = listener;
        }
    }
}
