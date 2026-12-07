package lk.argus.api.auth;

import java.time.Instant;
import java.util.UUID;

/** A user as shown to clients: never carries the password hash. */
public record UserAccount(UUID id, String username, String displayName, Role role, boolean enabled,
                          Instant createdAt, Instant lastLoginAt) {}
