package lk.argus.api.scoring;

import java.math.BigDecimal;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("argus.scoring")
public record ScoringProperties(
        BigDecimal highAmountThreshold,
        int velocityWindowSeconds,
        int velocityMaxTransactions,
        Set<String> highRiskCountries) {}
