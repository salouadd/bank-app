package com.example.notificationservice.api;

import com.example.notificationservice.domain.Notification;
import com.example.notificationservice.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationRepository repository;

    /**
     * Notifications d'un utilisateur : seulement les siennes, ou n'importe lesquelles pour un ADMIN.
     * L'identité vient du JWT vérifié par ce service (claim {@code userId}, rôle {@code ROLE_ADMIN}),
     * plus des en-têtes X-User-Id / X-User-Role (étape 7).
     */
    @GetMapping("/{userId}")
    public List<Notification> getByUser(@PathVariable String userId, JwtAuthenticationToken authentication) {
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        String callerUserId = authentication.getToken().getClaimAsString("userId");
        boolean isOwner = callerUserId != null && callerUserId.equals(userId);

        if (!isAdmin && !isOwner) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Vous ne pouvez consulter que vos propres notifications.");
        }

        return repository.findByUserIdOrderByCreatedAtDesc(userId);
    }
}
