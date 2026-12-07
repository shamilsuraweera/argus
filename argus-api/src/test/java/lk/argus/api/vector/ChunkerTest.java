package lk.argus.api.vector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ChunkerTest {

    @Test
    void keepsShortParagraphsTogetherUpToTargetSize() {
        List<String> chunks = Chunker.chunk("First paragraph.\n\nSecond paragraph.\n\nThird paragraph.", 100);
        assertEquals(List.of("First paragraph. Second paragraph. Third paragraph."), chunks);
    }

    @Test
    void startsNewChunkWhenTargetExceeded() {
        String p = "word ".repeat(30).strip(); // 149 chars
        List<String> chunks = Chunker.chunk(p + "\n\n" + p, 200);
        assertEquals(2, chunks.size());
    }

    @Test
    void splitsOversizedParagraphAtWordBoundaries() {
        String longText = "alpha ".repeat(400).strip();
        List<String> chunks = Chunker.chunk(longText, 300);
        assertTrue(chunks.size() > 1);
        assertTrue(chunks.stream().allMatch(c -> c.length() <= 450 && !c.startsWith("lpha") && !c.endsWith("alph")));
    }

    @Test
    void emptyTextGivesNoChunks() {
        assertTrue(Chunker.chunk("  \n\n ", 100).isEmpty());
    }
}
