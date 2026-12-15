package com.neobank.identityservice.service;

import com.neobank.identityservice.dto.RegisterRequest;
import com.neobank.identityservice.dto.UserResponse;
import com.neobank.identityservice.exception.EmailAlreadyExistsException;
import com.neobank.identityservice.exception.InvalidRequestException;
import com.neobank.identityservice.exception.ResourceNotFoundException;
import com.neobank.identityservice.messaging.UserRegistered;
import com.neobank.identityservice.model.*;
import com.neobank.identityservice.repository.ProfileRepository;
import com.neobank.identityservice.repository.UserRepository;
import com.neobank.identityservice.util.EmailNormalizer;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher events;

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String normalizedEmail = EmailNormalizer.normalize(request.getEmail());
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new EmailAlreadyExistsException(normalizedEmail);
        }
        if (request.getPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new InvalidRequestException("Le mot de passe ne peut pas dépasser 72 octets en UTF-8");
        }

        User user = User.builder()
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .role(Role.ROLE_USER)
                .status(UserStatus.PENDING_KYC)
                .build();

        User savedUser;
        try {
            savedUser = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            if (isNormalizedEmailConflict(exception)) {
                throw new EmailAlreadyExistsException(normalizedEmail);
            }
            throw exception;
        }

        Profile profile = Profile.builder()
                .user(savedUser)
                .firstName(request.getFirstName().trim())
                .lastName(request.getLastName().trim())
                .dateOfBirth(request.getDateOfBirth())
                .address(request.getAddress() == null ? null : request.getAddress().trim())
                .phoneNumber(request.getPhoneNumber() == null ? null : request.getPhoneNumber().trim())
                .build();

        profileRepository.save(profile);

        // Envoyé sur Kafka (user.registered) seulement après le commit : voir UserEventsPublisher
        events.publishEvent(new UserRegistered(savedUser.getId(), savedUser.getEmail()));

        return UserResponse.builder()
                .id(savedUser.getId())
                .email(savedUser.getEmail())
                .role(savedUser.getRole())
                .status(savedUser.getStatus())
                .firstName(profile.getFirstName())
                .lastName(profile.getLastName())
                .createdAt(savedUser.getCreatedAt())
                .build();
    }

    /**
     * Liste des utilisateurs pour l'espace d'administration, du plus récent au plus ancien.
     * Seules les données d'annuaire sont exposées (jamais le hash du mot de passe ni les données civiles détaillées).
     */
    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        // Une seule requête pour les profils, indexés par utilisateur (évite une requête par utilisateur)
        Map<UUID, Profile> profiles = profileRepository.findAll().stream()
                .collect(Collectors.toMap(profile -> profile.getUser().getId(), Function.identity()));

        return userRepository.findAll().stream()
                .sorted(Comparator.comparing(User::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .map(user -> {
                    Profile profile = profiles.get(user.getId());
                    return UserResponse.builder()
                            .id(user.getId())
                            .email(user.getEmail())
                            .role(user.getRole())
                            .status(user.getStatus())
                            .firstName(profile != null ? profile.getFirstName() : null)
                            .lastName(profile != null ? profile.getLastName() : null)
                            .createdAt(user.getCreatedAt())
                            .build();
                })
                .toList();
    }

    /** Un utilisateur par son id (back-office), avec son statut : Core Banking s'en sert pour vérifier le KYC. */
    public UserResponse getUser(UUID id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Profile profile = profileRepository.findByUserId(id).orElse(null);
        return UserResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .role(user.getRole())
                .status(user.getStatus())
                .firstName(profile != null ? profile.getFirstName() : null)
                .lastName(profile != null ? profile.getLastName() : null)
                .createdAt(user.getCreatedAt())
                .build();
    }

    private boolean isNormalizedEmailConflict(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException constraintViolation
                    && ("ux_users_email_normalized".equals(constraintViolation.getConstraintName())
                    || "users_email_key".equals(constraintViolation.getConstraintName()))) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }
}