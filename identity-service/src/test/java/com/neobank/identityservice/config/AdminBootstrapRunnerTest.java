package com.neobank.identityservice.config;

import com.neobank.identityservice.model.Profile;
import com.neobank.identityservice.model.Role;
import com.neobank.identityservice.model.User;
import com.neobank.identityservice.model.UserStatus;
import com.neobank.identityservice.repository.ProfileRepository;
import com.neobank.identityservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Administrateur initial créé au démarrage, une seule fois, sur une base sans administrateur. */
class AdminBootstrapRunnerTest {

    private static final String PASSWORD = "Str0ng-Initial-Pass";

    private UserRepository users;
    private ProfileRepository profiles;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);   // coût bas : test rapide

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        profiles = mock(ProfileRepository.class);
        when(users.saveAndFlush(any(User.class))).thenAnswer(i -> {
            User u = i.getArgument(0);
            if (u.getId() == null) {
                u.setId(UUID.randomUUID());
            }
            return u;
        });
    }

    private AdminBootstrapRunner runner(String email, String password) {
        MockEnvironment env = new MockEnvironment();
        if (email != null) {
            env.setProperty("identity.admin.initial-email", email);
        }
        if (password != null) {
            env.setProperty("identity.admin.initial-password", password);
        }
        return new AdminBootstrapRunner(users, profiles, encoder, env);
    }

    private void run(AdminBootstrapRunner runner) {
        runner.run(new DefaultApplicationArguments());
    }

    @Test
    void baseSansAdmin_creeLeCompteAdminActifAvecMotDePasseChiffreEtProfil() {
        when(users.existsByRole(Role.ROLE_ADMIN)).thenReturn(false);
        when(users.findByEmail("admin@neobank.ma")).thenReturn(Optional.empty());

        run(runner(" Admin@NeoBank.ma ", PASSWORD));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(saved.capture());
        User admin = saved.getValue();
        assertEquals("admin@neobank.ma", admin.getEmail());
        assertEquals(Role.ROLE_ADMIN, admin.getRole());
        assertEquals(UserStatus.ACTIVE, admin.getStatus());
        assertNotEquals(PASSWORD, admin.getPasswordHash());
        assertTrue(encoder.matches(PASSWORD, admin.getPasswordHash()));

        ArgumentCaptor<Profile> profile = ArgumentCaptor.forClass(Profile.class);
        verify(profiles).save(profile.capture());
        assertSame(admin, profile.getValue().getUser());
        assertEquals("Admin", profile.getValue().getFirstName());
        assertEquals("NeoBank", profile.getValue().getLastName());
    }

    @Test
    void compteDejaInscrit_estPromuSansChangerSonMotDePasse() {
        User existing = User.builder().id(UUID.randomUUID()).email("admin@neobank.ma")
                .passwordHash("hash-existant").role(Role.ROLE_USER).status(UserStatus.PENDING_KYC).build();
        when(users.existsByRole(Role.ROLE_ADMIN)).thenReturn(false);
        when(users.findByEmail("admin@neobank.ma")).thenReturn(Optional.of(existing));

        run(runner("admin@neobank.ma", PASSWORD));

        assertEquals(Role.ROLE_ADMIN, existing.getRole());
        assertEquals("hash-existant", existing.getPasswordHash());
        verify(users).saveAndFlush(existing);
        verify(profiles, never()).save(any());
    }

    @Test
    void unAdminExisteDeja_rienNeChange() {
        when(users.existsByRole(Role.ROLE_ADMIN)).thenReturn(true);

        run(runner("attaquant@example.com", PASSWORD));

        verify(users, never()).findByEmail(any());
        verify(users, never()).saveAndFlush(any());
        verifyNoInteractions(profiles);
    }

    @Test
    void variablesAbsentes_rienNestFait() {
        run(runner(null, null));

        verifyNoInteractions(users, profiles);
    }

    @Test
    void emailSansMotDePasse_refuseDeDemarrer() {
        assertThrows(IllegalStateException.class, () -> run(runner("admin@neobank.ma", null)));
        verifyNoInteractions(users, profiles);
    }

    @Test
    void motDePasseTropCourt_refuseDeDemarrer() {
        assertThrows(IllegalStateException.class, () -> run(runner("admin@neobank.ma", "court123")));
        verifyNoInteractions(users, profiles);
    }

    @Test
    void motDePasseDePlusDe72Octets_refuseDeDemarrer() {
        assertThrows(IllegalStateException.class, () -> run(runner("admin@neobank.ma", "é".repeat(37))));
        verifyNoInteractions(users, profiles);
    }

    @Test
    void emailInvalide_refuseDeDemarrer() {
        assertThrows(IllegalStateException.class, () -> run(runner("pas-un-email", PASSWORD)));
        verifyNoInteractions(users, profiles);
    }
}
