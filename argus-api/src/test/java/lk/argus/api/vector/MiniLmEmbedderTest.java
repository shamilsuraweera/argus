package lk.argus.api.vector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MiniLmEmbedderTest {

    private static double cosine(float[] a, float[] b) {
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) { dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]; }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    @Test
    void producesVectorsOfTheExpectedSizeAndRanksRelatedTextHigher() {
        MiniLmEmbedder embedder = new MiniLmEmbedder();
        float[] query = embedder.embed("several accounts share the same device");
        float[] related = embedder.embed("Three accounts logged in from one device, a possible mule network.");
        float[] unrelated = embedder.embed("The cafeteria serves pasta on Fridays.");

        assertEquals(Embedder.DIMENSIONS, query.length);
        assertTrue(cosine(query, related) > cosine(query, unrelated) + 0.15);
    }

    @Test
    void literalFormatsVectorForOracle() {
        assertEquals("[0.5,-1.0,2.25]", Embedder.literal(new float[] {0.5f, -1f, 2.25f}));
    }
}
