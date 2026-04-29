package com.renault.edge.reno;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class VoiceAutoStopDetectorTest {

    @Test
    public void update_autoStopsAfterQuietTailFollowingSoftSpeech() {
        VoiceAutoStopDetector detector = new VoiceAutoStopDetector();

        assertFalse(detector.update(400, 200).shouldStop);
        assertFalse(detector.update(1_480, 600).shouldStop);
        assertFalse(detector.update(1_420, 800).shouldStop);

        assertFalse(detector.update(650, 1_400).shouldStop);
        assertTrue(detector.update(620, 2_400).shouldStop);
    }

    @Test
    public void update_doesNotAutoStopBeforeSpeechPeakSeen() {
        VoiceAutoStopDetector detector = new VoiceAutoStopDetector();

        assertFalse(detector.update(500, 1_000).shouldStop);
        assertFalse(detector.update(450, 3_000).shouldStop);
    }

    @Test
    public void update_resetsQuietTailWhenSpeechContinues() {
        VoiceAutoStopDetector detector = new VoiceAutoStopDetector();

        detector.update(1_800, 600);
        detector.update(500, 1_200);
        detector.update(1_600, 1_600);

        assertFalse(detector.update(500, 2_200).shouldStop);
        assertTrue(detector.update(500, 3_200).shouldStop);
    }

    @Test
    public void update_allowsHigherQuietThresholdForLouderSpeech() {
        VoiceAutoStopDetector detector = new VoiceAutoStopDetector();

        detector.update(1_900, 600);
        assertFalse(detector.update(1_230, 1_400).shouldStop);
        assertTrue(detector.update(1_200, 2_400).shouldStop);
    }

    @Test
    public void update_autoStopsEvenWithModerateBackgroundNoiseAfterSpeech() {
        VoiceAutoStopDetector detector = new VoiceAutoStopDetector();

        detector.update(1_520, 600);

        assertFalse(detector.update(1_090, 1_400).shouldStop);
        assertTrue(detector.update(1_080, 2_400).shouldStop);
    }

    @Test
    public void update_ignoresModerateCabinNoiseBeforeSpeechStarts() {
        VoiceAutoStopDetector detector = new VoiceAutoStopDetector();

        assertFalse(detector.update(1_080, 600).heardSpeech);
        assertFalse(detector.update(1_120, 1_400).heardSpeech);
    }
}
