package lk.argus.api.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A session holds the role the person had when they signed in. Re-reading the account on each request means a
 * disabled user is signed out and a changed role takes effect immediately, instead of at the next login.
 */
class FreshUserFilter extends OncePerRequestFilter {

    private final UserRepository users;

    FreshUserFilter(UserRepository users) { this.users = users; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof AuthUser session) {
            Optional<AuthUser> now = users.findPrincipal(session.getUsername());
            if (now.isEmpty() || !now.get().isEnabled()) {
                SecurityContextHolder.clearContext();
                HttpSession s = req.getSession(false);
                if (s != null) s.invalidate();
            } else if (now.get().role() != session.role() || !now.get().displayName().equals(session.displayName())) {
                SecurityContextHolder.getContext().setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(now.get(), null, now.get().getAuthorities()));
            }
        }
        chain.doFilter(req, res);
    }
}
