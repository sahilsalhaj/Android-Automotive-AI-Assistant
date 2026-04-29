package com.renault.edge.reno;

final class VoiceAutoStopDetector {

    private static final long CALIBRATION_MS = 500L;
    private static final long MIN_RECORDING_MS = 1_200L;
    private static final long END_SILENCE_MS = 1_500L;
    private static final int SPEECH_PEAK_THRESHOLD = 1_150;
    private static final int SILENCE_PEAK_FLOOR = 1_100;
    private static final int SILENCE_PEAK_CEILING = 1_450;

    private boolean heardSpeech;
    private int strongestSpeechPeak;
    private long quietAfterSpeechMs;
    private long lastElapsedMs;

    Decision update(int peakAmplitude, long elapsedMs) {
        long deltaMs = Math.max(0L, elapsedMs - lastElapsedMs);
        lastElapsedMs = elapsedMs;

        if (!heardSpeech && elapsedMs >= CALIBRATION_MS && peakAmplitude >= SPEECH_PEAK_THRESHOLD) {
            heardSpeech = true;
            strongestSpeechPeak = Math.max(strongestSpeechPeak, peakAmplitude);
            quietAfterSpeechMs = 0L;
            return new Decision(false, true, silencePeakThreshold(), quietAfterSpeechMs);
        }

        if (!heardSpeech || elapsedMs < MIN_RECORDING_MS) {
            return new Decision(false, heardSpeech, silencePeakThreshold(), quietAfterSpeechMs);
        }

        int silenceThreshold = silencePeakThreshold();
        if (peakAmplitude > silenceThreshold) {
            strongestSpeechPeak = Math.max(strongestSpeechPeak, peakAmplitude);
            quietAfterSpeechMs = 0L;
        } else {
            quietAfterSpeechMs += deltaMs;
        }

        return new Decision(
                quietAfterSpeechMs >= END_SILENCE_MS,
                true,
                silenceThreshold,
                quietAfterSpeechMs
        );
    }

    private int silencePeakThreshold() {
        if (strongestSpeechPeak <= 0) {
            return SILENCE_PEAK_FLOOR;
        }
        // Keep the silence threshold high enough that steady cabin noise
        // does not block auto-stop after the user has finished speaking.
        int dynamicThreshold = (int) (strongestSpeechPeak * 0.80f);
        return Math.min(SILENCE_PEAK_CEILING, Math.max(SILENCE_PEAK_FLOOR, dynamicThreshold));
    }

    static final class Decision {
        final boolean shouldStop;
        final boolean heardSpeech;
        final int silencePeakThreshold;
        final long quietAfterSpeechMs;

        Decision(boolean shouldStop,
                 boolean heardSpeech,
                 int silencePeakThreshold,
                 long quietAfterSpeechMs) {
            this.shouldStop = shouldStop;
            this.heardSpeech = heardSpeech;
            this.silencePeakThreshold = silencePeakThreshold;
            this.quietAfterSpeechMs = quietAfterSpeechMs;
        }
    }
}
