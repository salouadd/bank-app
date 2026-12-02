package com.example.notificationservice.api;

import com.example.notificationservice.repository.NotificationRepository;
import com.example.notificationservice.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Accès aux notifications : identité tirée du JWT vérifié (étape 7), plus des en-têtes X-User-*. */
@WebMvcTest(NotificationController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "security.jwt.jwks-uri=http://127.0.0.1:1/.well-known/jwks.json",
        "security.jwt.issuer=identity-service",
        "security.jwt.audience=neobank-api"
})
class NotificationControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    NotificationRepository repository;

    @MockitoBean
    JwtDecoder jwtDecoder;

    private static JwtRequestPostProcessor token(String userId, String role) {
        return jwt().jwt(j -> j.claim("userId", userId).claim("role", role))
                .authorities(new SimpleGrantedAuthority(role));
    }

    @Test
    void le_proprietaire_voit_ses_notifications() throws Exception {
        when(repository.findByUserIdOrderByCreatedAtDesc("user-42")).thenReturn(List.of());
        mvc.perform(get("/notifications/user-42").with(token("user-42", "ROLE_USER")))
                .andExpect(status().isOk());
    }

    @Test
    void un_admin_voit_les_notifications_d_un_autre() throws Exception {
        when(repository.findByUserIdOrderByCreatedAtDesc("user-42")).thenReturn(List.of());
        mvc.perform(get("/notifications/user-42").with(token("admin-1", "ROLE_ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void un_autre_utilisateur_recoit_403() throws Exception {
        mvc.perform(get("/notifications/user-42").with(token("user-99", "ROLE_USER")))
                .andExpect(status().isForbidden());
        verify(repository, never()).findByUserIdOrderByCreatedAtDesc(any());
    }

    @Test
    void les_entetes_X_User_ne_donnent_plus_aucun_droit() throws Exception {
        // Sans JWT : 401, même avec des en-têtes qui se prétendent ADMIN
        mvc.perform(get("/notifications/user-42").header("X-User-Id", "user-42").header("X-User-Role", "ROLE_ADMIN"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
        // Avec le JWT de user-99 : les en-têtes falsifiés sont ignorés
        mvc.perform(get("/notifications/user-42").with(token("user-99", "ROLE_USER"))
                        .header("X-User-Id", "user-42").header("X-User-Role", "ROLE_ADMIN"))
                .andExpect(status().isForbidden());
        verify(repository, never()).findByUserIdOrderByCreatedAtDesc(any());
    }

    @Test
    void jwt_sans_role_reconnu_403() throws Exception {
        mvc.perform(get("/notifications/user-42").with(jwt().jwt(j -> j.claim("userId", "user-42"))))
                .andExpect(status().isForbidden());
    }
}
