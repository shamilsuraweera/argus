package lk.argus.api.vector;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import lk.argus.api.persistence.VectorRepository;
import lk.argus.api.persistence.VectorRepository.PolicyHit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PolicyService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PolicyService.class);
    private static final int CHUNK_CHARS = 600;

    private final VectorRepository vectors;
    private final Embedder embedder;

    public PolicyService(VectorRepository vectors, Embedder embedder) {
        this.vectors = vectors;
        this.embedder = embedder;
    }

    @Transactional
    public UUID add(String title, String content) {
        List<String> chunks = Chunker.chunk(content, CHUNK_CHARS);
        if (chunks.isEmpty()) throw new IllegalArgumentException("content is empty");
        UUID id = vectors.createPolicy(title);
        for (int i = 0; i < chunks.size(); i++) {
            vectors.addChunk(id, i + 1, chunks.get(i), Embedder.literal(embedder.embed(chunks.get(i))));
        }
        return id;
    }

    public List<PolicyHit> search(String query, int limit) {
        return vectors.searchPolicies(Embedder.literal(embedder.embed(query)), limit);
    }

    /** Loads the sample policies in resources/policies on first start so search has something to find. */
    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (vectors.policyCount() > 0) return;
        for (Resource r : new PathMatchingResourcePatternResolver().getResources("classpath:policies/*.txt")) {
            String text = new String(r.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            String title = text.lines().findFirst().orElse(r.getFilename()).replaceFirst("^#\\s*", "");
            add(title, text.lines().skip(1).collect(java.util.stream.Collectors.joining("\n")));
            log.info("Loaded sample policy: {}", title);
        }
    }
}
