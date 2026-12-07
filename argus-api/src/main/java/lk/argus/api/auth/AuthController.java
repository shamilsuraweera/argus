package lk.argus.api.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import lk.argus.api.audit.AuditLog;
import lk.argus.api.web.ApiException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record Me(String username, String displayName, Role role) {}

    private final AuthenticationManager authentication;
    private final LoginThrottle throttle;
    private final AuditLog events;
    private final UserRepository users;
    private final UserService userService;
    private final HttpSessionSecurityContextRepository contexts = new HttpSessionSecurityContextRepository();

    public AuthController(AuthenticationManager authentication, LoginThrottle throttle, AuditLog events,
                          UserRepository users, UserService userService) {
        this.authentication = authentication;
        this.throttle = throttle;
        this.events = events;
        this.users = users;
        this.userService = userService;
    }

    /** Body: {"username": "...", "password": "..."}. Sets the session cookie. */
    @PostMapping("/login")
    public Me login(@RequestBody Map<String, String> body, HttpServletRequest req, HttpServletResponse res) {
        String username = body.getOrDefault("username", "");
        String password = body.getOrDefault("password", "");
        long locked = throttle.lockedForSeconds(username);
        if (locked > 0) {
            events.record(username, "LOGIN_LOCKED", "USER", username, null);
            throw new ApiException(429, "Too many failed attempts. Try again in " + ((locked + 59) / 60) + " minute(s).");
        }
        Authentication auth;
        try {
            auth = authentication.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username.trim().toLowerCase(), password));
        } catch (AuthenticationException e) {
            throttle.failed(username);
            events.record(username, "LOGIN_FAIL", "USER", username, null);
            throw new ApiException(401, "Invalid username or password."); // same answer for unknown, wrong password and disabled
        }
        throttle.succeeded(username);
        if (req.getSession(false) != null) req.changeSessionId(); // a new id at sign-in defeats session fixation
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, req, res);
        AuthUser user = (AuthUser) auth.getPrincipal();
        users.touchLogin(user.getUsername());
        events.record(user.getUsername(), "LOGIN_OK", "USER", user.getUsername(), null);
        return me(user);
    }

    @GetMapping("/me")
    public Me me() { return me(CurrentUser.require()); }

    /** Body: {"current": "...", "next": "..."}. */
    @PostMapping("/password")
    public Map<String, String> changePassword(@RequestBody Map<String, String> body) {
        userService.changeOwnPassword(CurrentUser.require().getUsername(), body.get("current"), body.get("next"));
        return Map.of("status", "changed");
    }

    private static Me me(AuthUser u) { return new Me(u.getUsername(), u.displayName(), u.role()); }
}
