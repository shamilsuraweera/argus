package lk.argus.api.auth;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lk.argus.api.web.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class UserServiceTest {

    private final UserRepository repo = mock(UserRepository.class);
    private final lk.argus.api.audit.AuditLog events = mock(lk.argus.api.audit.AuditLog.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final UserService svc = new UserService(repo, encoder, new SecurityProperties("", ""), events);

    private UserAccount user(UUID id, String name, Role role, boolean enabled) {
        return new UserAccount(id, name, "Name", role, enabled, Instant.now(), null);
    }

    @Test
    void passwordRules() {
        assertThrows(IllegalArgumentException.class, () -> UserService.checkPassword("dana", "short"));
        assertThrows(IllegalArgumentException.class, () -> UserService.checkPassword("dana", "my-DANA-password-1"));
        assertThrows(IllegalArgumentException.class, () -> UserService.checkPassword("dana", "x".repeat(73)));
        assertDoesNotThrow(() -> UserService.checkPassword("dana", "correct horse battery"));
    }

    @Test
    void createValidatesUsernameAndStoresOnlyAHash() {
        assertThrows(IllegalArgumentException.class, () -> svc.create("admin", "Bad Name!", "Dana", Role.ANALYST, "correct horse battery"));
        UUID id = UUID.randomUUID();
        when(repo.create(any(), any(), any(), any())).thenReturn(id);
        when(repo.find(id)).thenReturn(Optional.of(user(id, "dana", Role.ANALYST, true)));
        svc.create("admin", " Dana ", "Dana P", Role.ANALYST, "correct horse battery");
        verify(repo).create(any(), any(), org.mockito.ArgumentMatchers.argThat(h -> h.startsWith("$2") && !h.contains("correct")), any());
    }

    @Test
    void duplicateUsernameIsAConflict() {
        when(repo.create(any(), any(), any(), any())).thenThrow(new DuplicateKeyException("dup"));
        assertEquals(409, assertThrows(ApiException.class, () -> svc.create("admin", "dana", "Dana", Role.VIEWER, "correct horse battery")).status());
    }

    @Test
    void cannotRemoveTheLastAdminOrYourselfFromAdmin() {
        UUID id = UUID.randomUUID();
        when(repo.find(id)).thenReturn(Optional.of(user(id, "root", Role.ADMIN, true)));
        when(repo.enabledAdmins()).thenReturn(1L);
        assertEquals(409, assertThrows(ApiException.class, () -> svc.update("root", id, null, Role.ANALYST, null, null)).status(), "self");
        assertEquals(409, assertThrows(ApiException.class, () -> svc.update("other", id, null, null, false, null)).status(), "last admin");
        verify(repo, never()).update(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
        when(repo.enabledAdmins()).thenReturn(2L);
        assertDoesNotThrow(() -> svc.update("other", id, null, null, false, null));
    }

    @Test
    void changingOwnPasswordNeedsTheCurrentOne() {
        when(repo.findPrincipal("dana")).thenReturn(Optional.of(new AuthUser("dana", encoder.encode("old password here"), "Dana", Role.ANALYST, true)));
        assertEquals(403, assertThrows(ApiException.class, () -> svc.changeOwnPassword("dana", "wrong", "a brand new password")).status());
        svc.changeOwnPassword("dana", "old password here", "a brand new password");
        verify(repo).setPassword(org.mockito.ArgumentMatchers.eq("dana"), org.mockito.ArgumentMatchers.argThat(h -> encoder.matches("a brand new password", h)));
    }
}
