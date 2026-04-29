package com.renault.edge.reno;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OfflineSpeechSupportTest {

    @Test
    public void matchesEnglish_acceptsCommonEnglishTags() {
        assertTrue(OfflineSpeechSupport.matchesEnglish("en"));
        assertTrue(OfflineSpeechSupport.matchesEnglish("en-US"));
        assertTrue(OfflineSpeechSupport.matchesEnglish("en_US"));
        assertTrue(OfflineSpeechSupport.matchesEnglish("en-IN"));
        assertFalse(OfflineSpeechSupport.matchesEnglish("hi-IN"));
    }

    @Test
    public void resolveAvailability_prefersInstalledThenDownloadableThenPending() {
        assertEquals(
                OfflineSpeechSupport.Availability.READY,
                OfflineSpeechSupport.resolveAvailability(
                        Arrays.asList("en-US"),
                        Arrays.asList("en-US"),
                        Collections.emptyList()
                )
        );

        assertEquals(
                OfflineSpeechSupport.Availability.DOWNLOADABLE,
                OfflineSpeechSupport.resolveAvailability(
                        Collections.emptyList(),
                        Arrays.asList("en-US"),
                        Collections.emptyList()
                )
        );

        assertEquals(
                OfflineSpeechSupport.Availability.PENDING,
                OfflineSpeechSupport.resolveAvailability(
                        Collections.emptyList(),
                        Collections.emptyList(),
                        Arrays.asList("en-US")
                )
        );
    }

    @Test
    public void resolveAvailability_allEmptyFallsBackToTryStart() {
        assertEquals(
                OfflineSpeechSupport.Availability.TRY_START,
                OfflineSpeechSupport.resolveAvailability(
                        Collections.emptyList(),
                        Collections.emptyList(),
                        Collections.emptyList()
                )
        );
    }

    @Test
    public void resolveAvailability_nonEnglishIsUnavailable() {
        assertEquals(
                OfflineSpeechSupport.Availability.UNAVAILABLE,
                OfflineSpeechSupport.resolveAvailability(
                        Arrays.asList("hi-IN"),
                        Arrays.asList("fr-FR"),
                        Arrays.asList("de-DE")
                )
        );
    }
}
