package lk.argus.api.auth;

/** Ordered from least to most privileged: each role can do everything the ones before it can. */
public enum Role {
    VIEWER, ANALYST, MANAGER, ADMIN;

    public String authority() { return "ROLE_" + name(); }

    public boolean atLeast(Role other) { return compareTo(other) >= 0; }
}
