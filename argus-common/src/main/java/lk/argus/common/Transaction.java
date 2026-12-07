package lk.argus.common;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A single money movement observed by Argus. */
public record Transaction(
        UUID id,
        String accountId,
        String counterpartyId,
        BigDecimal amount,
        String currency,
        String country,
        String deviceId,
        Instant timestamp) {

    public Transaction {
        if (accountId == null || accountId.isBlank()) throw new IllegalArgumentException("accountId is required");
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("amount must be positive");
        if (currency == null || currency.length() != 3) throw new IllegalArgumentException("currency must be a 3-letter code");
        if (country != null && country.length() != 2) throw new IllegalArgumentException("country must be a 2-letter code");
        id = id == null ? UUID.randomUUID() : id;
        timestamp = timestamp == null ? Instant.now() : timestamp;
    }
}
