package lk.argus.api.persistence;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param approximate    use the vector indexes (approximate nearest neighbours); false scans every row for exact results
 * @param targetAccuracy percent of the true nearest neighbours an indexed query should return, 50 to 99
 */
@ConfigurationProperties("argus.vector")
public record VectorProperties(boolean approximate, int targetAccuracy) {
    public VectorProperties {
        if (targetAccuracy < 50 || targetAccuracy > 99) throw new IllegalArgumentException("argus.vector.target-accuracy must be between 50 and 99");
    }
}
