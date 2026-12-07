package lk.argus.api.auth;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import lk.argus.api.audit.AuditLog;
import lk.argus.api.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** User administration and the password rules. Also creates the first admin when the table is empty. */
@Service
public class UserService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    static final int MIN_PASSWORD = 12;
    private static final Pattern USERNAME = Pattern.compile("[a-z0-9._-]{3,40}");

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final SecurityProperties props;
    private final AuditLog events;

    public UserService(UserRepository users, PasswordEncoder encoder, SecurityProperties props, AuditLog events) {
        this.users = users;
        this.encoder = encoder;
        this.props = props;
        this.events = events;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.count() > 0) return;
        String password = props.adminPassword();
        boolean generated = password == null || password.isBlank();
        if (generated) password = randomSecret(18);
        checkPassword("admin", password);
        users.create("admin", "Administrator", encoder.encode(password), Role.ADMIN);
        events.record("system", "USER_CREATED", "USER", "admin", Map.of("role", "ADMIN", "note", "first administrator"));
        if (generated) log.warn("Created the first administrator. Sign in as 'admin' with password: {}  (shown once; set ARGUS_ADMIN_PASSWORD to choose your own)", password);
        else log.info("Created the first administrator 'admin' with the password from ARGUS_ADMIN_PASSWORD");
    }

    public List<UserAccount> list() { return users.list(); }

    @Transactional
    public UserAccount create(String actor, String username, String displayName, Role role, String password) {
        String name = UserRepository.normalize(username);
        if (!USERNAME.matcher(name).matches()) throw new IllegalArgumentException("username must be 3 to 40 characters: letters, digits, dot, dash or underscore");
        if (displayName == null || displayName.isBlank() || displayName.length() > 100) throw new IllegalArgumentException("display name is required (up to 100 characters)");
        if (role == null) throw new IllegalArgumentException("role is required");
        checkPassword(name, password);
        try {
            UUID id = users.create(name, displayName.trim(), encoder.encode(password), role);
            events.record(actor, "USER_CREATED", "USER", name, Map.of("role", role.name()));
            return users.find(id).orElseThrow();
        } catch (DuplicateKeyException e) {
            throw new ApiException(409, "That username is already taken.");
        }
    }

    /** Any of the fields may be null to leave it unchanged. */
    @Transactional
    public UserAccount update(String actor, UUID id, String displayName, Role role, Boolean enabled, String newPassword) {
        UserAccount u = users.find(id).orElseThrow(() -> new ApiException(404, "No user with id " + id));
        Role newRole = role == null ? u.role() : role;
        boolean newEnabled = enabled == null ? u.enabled() : enabled;
        String newName = displayName == null ? u.displayName() : displayName.trim();
        if (newName.isEmpty() || newName.length() > 100) throw new IllegalArgumentException("display name is required (up to 100 characters)");
        boolean losesAdmin = u.role() == Role.ADMIN && u.enabled() && !(newRole == Role.ADMIN && newEnabled);
        if (losesAdmin && u.username().equals(actor)) throw new ApiException(409, "You cannot demote or disable your own account.");
        if (losesAdmin && users.enabledAdmins() <= 1) throw new ApiException(409, "At least one enabled administrator is required.");
        if (newPassword != null) checkPassword(u.username(), newPassword);

        users.update(id, newName, newRole, newEnabled);
        if (newPassword != null) users.setPassword(u.username(), encoder.encode(newPassword));
        var detail = new LinkedHashMap<String, Object>();
        detail.put("role", newRole.name());
        detail.put("enabled", newEnabled);
        if (!newName.equals(u.displayName())) detail.put("displayNameChanged", true);
        if (newPassword != null) detail.put("passwordReset", true);
        events.record(actor, "USER_UPDATED", "USER", u.username(), detail);
        return users.find(id).orElseThrow();
    }

    /** A signed-in user changing their own password. */
    @Transactional
    public void changeOwnPassword(String username, String current, String next) {
        AuthUser u = users.findPrincipal(username).orElseThrow(() -> new ApiException(404, "Unknown user"));
        if (current == null || !encoder.matches(current, u.getPassword())) throw new ApiException(403, "Your current password is not correct.");
        checkPassword(username, next);
        users.setPassword(username, encoder.encode(next));
        events.record(username, "PASSWORD_CHANGED", "USER", username, null);
    }

    static void checkPassword(String username, String password) {
        if (password == null || password.length() < MIN_PASSWORD) throw new IllegalArgumentException("password must be at least " + MIN_PASSWORD + " characters");
        if (password.length() > 72) throw new IllegalArgumentException("password must be at most 72 characters");
        if (password.toLowerCase().contains(username.toLowerCase())) throw new IllegalArgumentException("password must not contain the username");
    }

    private static String randomSecret(int length) {
        String alphabet = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) sb.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
        return sb.toString();
    }

    static String newIngestKey() { return randomSecret(40); }
}
