package lk.argus.api.auth;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lk.argus.api.persistence.Ids;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {

    private static final String COLS = "id, username, display_name, password_hash, role, enabled, created_at, last_login_at";

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** Principal with its password hash, for sign-in. */
    public Optional<AuthUser> findPrincipal(String username) {
        return jdbc.sql("SELECT " + COLS + " FROM app_users WHERE username = :u").param("u", normalize(username))
                .query((rs, n) -> new AuthUser(rs.getString("username"), rs.getString("password_hash"), rs.getString("display_name"),
                        Role.valueOf(rs.getString("role")), rs.getInt("enabled") == 1)).optional();
    }

    public Optional<UserAccount> find(UUID id) {
        return jdbc.sql("SELECT " + COLS + " FROM app_users WHERE id = :id").param("id", Ids.toBytes(id)).query(this::map).optional();
    }

    public List<UserAccount> list() {
        return jdbc.sql("SELECT " + COLS + " FROM app_users ORDER BY username").query(this::map).list();
    }

    public long count() { return jdbc.sql("SELECT COUNT(*) FROM app_users").query(Long.class).single(); }

    public long enabledAdmins() {
        return jdbc.sql("SELECT COUNT(*) FROM app_users WHERE role = 'ADMIN' AND enabled = 1").query(Long.class).single();
    }

    /** Throws DuplicateKeyException if the username is taken. */
    public UUID create(String username, String displayName, String passwordHash, Role role) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO app_users (id, username, display_name, password_hash, role) VALUES (:id, :u, :d, :p, :r)")
                .param("id", Ids.toBytes(id)).param("u", normalize(username)).param("d", displayName).param("p", passwordHash)
                .param("r", role.name()).update();
        return id;
    }

    public void update(UUID id, String displayName, Role role, boolean enabled) {
        jdbc.sql("UPDATE app_users SET display_name = :d, role = :r, enabled = :e WHERE id = :id")
                .param("d", displayName).param("r", role.name()).param("e", enabled ? 1 : 0).param("id", Ids.toBytes(id)).update();
    }

    public void setPassword(String username, String passwordHash) {
        jdbc.sql("UPDATE app_users SET password_hash = :p, password_changed_at = SYSTIMESTAMP WHERE username = :u")
                .param("p", passwordHash).param("u", normalize(username)).update();
    }

    public void touchLogin(String username) {
        jdbc.sql("UPDATE app_users SET last_login_at = SYSTIMESTAMP WHERE username = :u").param("u", normalize(username)).update();
    }

    static String normalize(String username) { return username == null ? "" : username.trim().toLowerCase(); }

    private UserAccount map(ResultSet rs, int n) throws SQLException {
        OffsetDateTime last = rs.getObject("last_login_at", OffsetDateTime.class);
        return new UserAccount(Ids.fromBytes(rs.getBytes("id")), rs.getString("username"), rs.getString("display_name"),
                Role.valueOf(rs.getString("role")), rs.getInt("enabled") == 1,
                rs.getObject("created_at", OffsetDateTime.class).toInstant(), last == null ? null : last.toInstant());
    }
}
