package com.renault.edge.reno;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class AssistantTtsChunkerTest {

    @Test
    public void feed_emitsCompleteSentencesAcrossTokenFragments() {
        AssistantTtsChunker chunker = new AssistantTtsChunker();

        assertTrue(chunker.feed("Hello the").isEmpty());
        assertEquals(list("Hello there."), chunker.feed("re. This").subList(0, 1));

        List<String> remaining = chunker.feed(" is live!");
        assertEquals(1, remaining.size());
        assertEquals("This is live!", remaining.get(0));
    }

    @Test
    public void feed_preservesOrderingForMultipleSentencesInOneChunk() {
        AssistantTtsChunker chunker = new AssistantTtsChunker();

        List<String> chunks = chunker.feed("One. Two? Three!");

        assertEquals(list("One.", "Two?", "Three!"), chunks);
    }

    @Test
    public void feed_doesNotSplitDecimalNumbers() {
        AssistantTtsChunker chunker = new AssistantTtsChunker();

        List<String> chunks = chunker.feed("Set it to 22.5 degrees. Done.");

        assertEquals(list("Set it to 22.5 degrees.", "Done."), chunks);
    }

    @Test
    public void feed_doesNotSplitKnownAbbreviations() {
        AssistantTtsChunker chunker = new AssistantTtsChunker();

        List<String> chunks = chunker.feed("Dr. Singh recommends checking it. It is safe.");

        assertEquals(list("Dr. Singh recommends checking it.", "It is safe."), chunks);
    }

    @Test
    public void flush_emitsTrailingTextWithoutPunctuation() {
        AssistantTtsChunker chunker = new AssistantTtsChunker();

        assertTrue(chunker.feed("No punctuation yet").isEmpty());

        assertEquals(list("No punctuation yet"), chunker.flush());
    }

    @Test
    public void feed_handlesNewlinesAndIndicDanda() {
        AssistantTtsChunker chunker = new AssistantTtsChunker();

        List<String> chunks = chunker.feed("First line\nSecond line\u0964 Third line.");

        assertEquals(list("First line", "Second line\u0964", "Third line."), chunks);
    }

    @Test
    public void feed_offlineModeSplitsAtCommasWithoutChangingDefaultBehavior() {
        AssistantTtsChunker defaultChunker = new AssistantTtsChunker();
        AssistantTtsChunker offlineChunker = new AssistantTtsChunker(true);

        assertEquals(list("Hello, driver."), defaultChunker.feed("Hello, driver."));
        assertEquals(list("Hello,", "driver."), offlineChunker.feed("Hello, driver."));
    }

    private static List<String> list(String... values) {
        return java.util.Arrays.asList(values);
    }
}
