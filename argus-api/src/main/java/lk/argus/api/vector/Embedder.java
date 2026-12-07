package lk.argus.api.vector;

/** Turns text into a 384-dimension vector. Swap the implementation to move embedding into the database. */
public interface Embedder {

    int DIMENSIONS = 384;

    float[] embed(String text);

    /** Formats a vector as the text literal Oracle's TO_VECTOR accepts, e.g. "[0.1,0.2]". */
    static String literal(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }
}
