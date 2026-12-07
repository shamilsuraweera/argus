package lk.argus.api.web;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lk.argus.api.auth.CurrentUser;
import lk.argus.api.auth.Role;
import lk.argus.api.auth.UserAccount;
import lk.argus.api.auth.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** User administration. The security rules restrict every path here to administrators. */
@RestController
@RequestMapping("/api/users")
public class UserController {

    public record NewUser(String username, String displayName, String role, String password) {}

    public record UserChange(String displayName, String role, Boolean enabled, String password) {}

    private final UserService users;

    public UserController(UserService users) { this.users = users; }

    @GetMapping
    public List<UserAccount> list() { return users.list(); }

    @PostMapping
    public UserAccount create(@RequestBody NewUser u) {
        return users.create(CurrentUser.username(), u.username(), u.displayName(), role(u.role()), u.password());
    }

    @PatchMapping("/{id}")
    public UserAccount update(@PathVariable UUID id, @RequestBody UserChange c) {
        return users.update(CurrentUser.username(), id, c.displayName(), c.role() == null ? null : role(c.role()), c.enabled(), c.password());
    }

    private static Role role(String name) {
        try {
            return Role.valueOf(name == null ? "" : name.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("role must be one of " + List.of(Role.values()));
        }
    }
}
