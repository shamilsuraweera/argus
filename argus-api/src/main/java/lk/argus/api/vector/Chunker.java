package lk.argus.api.vector;

import java.util.ArrayList;
import java.util.List;

/** Splits policy text into chunks of roughly {@code target} characters, keeping paragraphs together where possible. */
public final class Chunker {

    private Chunker() {}

    public static List<String> chunk(String text, int target) {
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String paragraph : text.strip().split("\\R\\s*\\R")) {
            String p = paragraph.strip().replaceAll("\\s+", " ");
            if (p.isEmpty()) continue;
            for (String piece : splitLong(p, target * 3 / 2)) {
                if (current.length() > 0 && current.length() + piece.length() + 1 > target) {
                    chunks.add(current.toString());
                    current.setLength(0);
                }
                if (current.length() > 0) current.append(' ');
                current.append(piece);
            }
        }
        if (current.length() > 0) chunks.add(current.toString());
        return chunks;
    }

    private static List<String> splitLong(String p, int max) {
        List<String> out = new ArrayList<>();
        while (p.length() > max) {
            int cut = p.lastIndexOf(' ', max);
            if (cut <= 0) cut = max;
            out.add(p.substring(0, cut));
            p = p.substring(cut).strip();
        }
        out.add(p);
        return out;
    }
}
