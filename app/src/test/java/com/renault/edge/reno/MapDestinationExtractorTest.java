package com.renault.edge.reno;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class MapDestinationExtractorTest {

    @Test
    public void normalizeExtractedDestination_rejectsSpecialTokenOnlyOutput() {
        String raw = "<unused29><pad><unused7><unused43><mask><bos><unused4>";

        assertNull(MapDestinationExtractor.normalizeExtractedDestination(raw));
    }

    @Test
    public void normalizeExtractedDestination_keepsRealDestinationAfterSpecialTokens() {
        String raw = "<bos><unused4>Destination: MG Road<eos>";

        assertEquals("MG Road", MapDestinationExtractor.normalizeExtractedDestination(raw));
    }

    @Test
    public void normalizeExtractedDestination_extractsDestinationFromEchoedCommand() {
        String raw = "Command: navigate to airport.";

        assertEquals("airport", MapDestinationExtractor.normalizeExtractedDestination(raw));
    }

    @Test
    public void normalizeExtractedDestination_handlesNoLocation() {
        assertNull(MapDestinationExtractor.normalizeExtractedDestination("NO_LOCATION"));
    }

    @Test
    public void extractDestinationHeuristically_rejectsSpecialTokenJunk() {
        assertNull(MapDestinationExtractor.extractDestinationHeuristically(
                "navigate to <unused29><pad><mask>"));
    }

    @Test
    public void extractDestinationHeuristically_handlesNavigationCommand() {
        assertEquals("Whitefield", MapDestinationExtractor.extractDestinationHeuristically(
                "take me to Whitefield."));
    }
}
