package lk.argus.api.auth;

import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

/** The signed-in principal: Spring's User plus the fields Argus needs. */
public class AuthUser extends User {

    private final String displayName;
    private final Role role;

    public AuthUser(String username, String passwordHash, String displayName, Role role, boolean enabled) {
        super(username, passwordHash, enabled, true, true, true, List.<GrantedAuthority>of(new SimpleGrantedAuthority(role.authority())));
        this.displayName = displayName;
        this.role = role;
    }

    public String displayName() { return displayName; }

    public Role role() { return role; }

    /** How this person is named on records they sign, such as an approved report. */
    public String signature() { return displayName + " (" + getUsername() + ")"; }
}
