package lk.argus.api.auth;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** The signed-in person for the current request, if any. */
public final class CurrentUser {

    private CurrentUser() {}

    public static Optional<AuthUser> get() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getPrincipal() instanceof AuthUser u ? Optional.of(u) : Optional.empty();
    }

    public static AuthUser require() {
        return get().orElseThrow(() -> new IllegalStateException("No signed-in user"));
    }

    public static String username() {
        return get().map(AuthUser::getUsername).orElse(null);
    }
}
