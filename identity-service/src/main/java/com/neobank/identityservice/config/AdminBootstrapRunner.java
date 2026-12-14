package com.neobank.identityservice.config;

import com.neobank.identityservice.model.Profile;
import com.neobank.identityservice.model.Role;
import com.neobank.identityservice.model.User;
import com.neobank.identityservice.model.UserStatus;
import com.neobank.identityservice.repository.ProfileRepository;
import com.neobank.identityservice.repository.UserRepository;
import com.neobank.identityservice.util.EmailNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

/**
 * Administrateur initial (CONTRAT.md §10.1) : au démarrage, si la base ne contient AUCUN administrateur et que
 * {@code INITIAL_ADMIN_EMAIL} et {@code INITIAL_ADMIN_PASSWORD} sont fournis (secrets : .env ou Secret Kubernetes),
 * crée ce compte en ROLE_ADMIN, ou promeut le compte existant de même email.
 * <p>
 * Dès qu'un administrateur existe, ne fait plus rien : changer ces variables plus tard ne donne aucun droit.
 * Les administrateurs suivants sont nommés avec {@code infra/make-admin.sh}.
 */
@Component
public class AdminBootstrapRunner implements ApplicationRunner {

    static final int MIN_PASSWORD_LENGTH = 12;
    private static final int MAX_PASSWORD_BYTES = 72;   // limite de BCrypt, comme à l'inscription

    private static final Logger logger = LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;
    private final String firstName;
    private final String lastName;

    public AdminBootstrapRunner(
            UserRepository userRepository,
            ProfileRepository profileRepository,
            PasswordEncoder passwordEncoder,
            Environment environment
    ) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.passwordEncoder = passwordEncoder;
        this.email = environment.getProperty("identity.admin.initial-email", "").trim();
        this.password = environment.getProperty("identity.admin.initial-password", "");
        this.firstName = environment.getProperty("identity.admin.initial-first-name", "Admin").trim();
        this.lastName = environment.getProperty("identity.admin.initial-last-name", "NeoBank").trim();
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (email.isEmpty() && password.isEmpty()) {
            return;   // fonctionnalité non demandée
        }
        validate();

        if (userRepository.existsByRole(Role.ROLE_ADMIN)) {
            logger.info("Initial admin provisioning skipped: an administrator already exists");
            return;
        }

        String normalizedEmail = EmailNormalizer.normalize(email);
        userRepository.findByEmail(normalizedEmail).ifPresentOrElse(
                this::promote,
                () -> create(normalizedEmail)
        );
    }

    /** Configuration incomplète ou faible : on refuse de démarrer plutôt que de créer un admin fragile. */
    private void validate() {
        if (email.isEmpty() || password.isEmpty()) {
            throw new IllegalStateException(
                    "INITIAL_ADMIN_EMAIL et INITIAL_ADMIN_PASSWORD doivent être fournis ensemble");
        }
        if (!email.contains("@") || email.length() > 255) {
            throw new IllegalStateException("INITIAL_ADMIN_EMAIL n'est pas une adresse email valide");
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "INITIAL_ADMIN_PASSWORD doit contenir au moins " + MIN_PASSWORD_LENGTH + " caractères");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new IllegalStateException(
                    "INITIAL_ADMIN_PASSWORD ne peut pas dépasser " + MAX_PASSWORD_BYTES + " octets en UTF-8");
        }
        if (firstName.isEmpty() || firstName.length() > 100 || lastName.isEmpty() || lastName.length() > 100) {
            throw new IllegalStateException("Le prénom et le nom de l'administrateur initial font 1 à 100 caractères");
        }
    }

    /** Compte déjà inscrit : il devient ADMIN. Son mot de passe n'est pas changé. */
    private void promote(User user) {
        user.setRole(Role.ROLE_ADMIN);
        userRepository.saveAndFlush(user);
        logger.info("Initial admin: existing user id {} promoted to ROLE_ADMIN", user.getId());
    }

    private void create(String normalizedEmail) {
        User admin = userRepository.saveAndFlush(User.builder()
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(password))
                .role(Role.ROLE_ADMIN)
                .status(UserStatus.ACTIVE)   // pas de KYC pour un compte d'administration
                .build());
        profileRepository.save(Profile.builder()
                .user(admin)
                .firstName(firstName)
                .lastName(lastName)
                .build());
        logger.info("Initial admin: account id {} created with ROLE_ADMIN", admin.getId());
    }
}
