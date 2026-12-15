package com.digitalbank.payments.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.payments.beneficiary.BeneficiaryController;
import com.digitalbank.payments.corebanking.CoreBankingException;
import com.digitalbank.payments.corebanking.CoreBankingException.Reason;
import com.digitalbank.payments.beneficiary.BeneficiaryService;
import com.digitalbank.payments.transfer.TransferController;
import com.digitalbank.payments.transfer.TransferQueryService;
import com.digitalbank.payments.transfer.TransferService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Payments ne fait plus confiance à X-User-Id : l'identité vient du JWT vérifié (claim userId). */
@WebMvcTest(controllers = {TransferController.class, BeneficiaryController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "security.jwt.jwks-uri=http://127.0.0.1:1/.well-known/jwks.json",
        "security.jwt.issuer=identity-service",
        "security.jwt.audience=neobank-api"
})
class PaymentsSecurityTest {

    private static final UUID ALICE = UUID.randomUUID();

    @Autowired private MockMvc mvc;
    @MockitoBean private TransferService transferService;
    @MockitoBean private TransferQueryService queries;
    @MockitoBean private BeneficiaryService beneficiaryService;
    @MockitoBean private JwtDecoder jwtDecoder;

    @Test
    void sansJwt_401_memeAvecUnEnteteXUserId() throws Exception {
        mvc.perform(get("/payments/transfers").header("X-User-Id", ALICE.toString()))
                .andExpect(status().isUnauthorized());
        verify(queries, never()).list(any());
    }

    @Test
    void lIdentiteVientDuClaimUserId_etPasDeLEnteteXUserId() throws Exception {
        when(queries.list(ALICE)).thenReturn(List.of());

        mvc.perform(get("/payments/transfers")
                        .header("X-User-Id", UUID.randomUUID().toString())   // tentative d'usurpation : ignorée
                        .with(jwt().jwt(j -> j.claim("userId", ALICE.toString()).claim("role", "ROLE_USER"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk());

        verify(queries).list(eq(ALICE));
    }

    @Test
    void jwtSansUserId_401() throws Exception {
        mvc.perform(get("/payments/beneficiaries")
                        .with(jwt().jwt(j -> j.subject("alice@example.invalid"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void jwtSansRoleReconnu_403() throws Exception {
        mvc.perform(post("/payments/transfers/internal")
                        .header("Idempotency-Key", "k")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceIban\":\"FR76\",\"destinationIban\":\"DE89\",\"amount\":1.00}")
                        .with(jwt().jwt(j -> j.claim("userId", ALICE.toString()))))
                .andExpect(status().isForbidden());
    }

    // ---- Étape 9 : format commun des erreurs {code, message, traceId} (CONTRAT.md §8)

    @Test
    void erreur401_auFormatCommun_avecLeTraceIdDuGateway() throws Exception {
        mvc.perform(get("/payments/transfers").header("X-Trace-Id", "trace-from-gateway-0001"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Trace-Id", "trace-from-gateway-0001"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.traceId").value("trace-from-gateway-0001"));
    }

    @Test
    void refusDeCoreBanking_gardeSonCodePrecis() throws Exception {
        when(transferService.transfer(any(), any(), any())).thenThrow(
                new CoreBankingException(Reason.INSUFFICIENT_FUNDS, "refused", null).toResponse());

        mvc.perform(post("/payments/transfers/internal")
                        .header("Idempotency-Key", "payment-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceIban\":\"FR76\",\"destinationIban\":\"DE89\",\"amount\":1.00}")
                        .with(jwt().jwt(j -> j.claim("userId", ALICE.toString()).claim("role", "ROLE_USER")
                                        .claim("status", "ACTIVE"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"))
                .andExpect(jsonPath("$.message").value("Insufficient funds"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void enteteIdempotencyKeyManquant_400EtPas500() throws Exception {
        mvc.perform(post("/payments/transfers/internal")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceIban\":\"FR76\",\"destinationIban\":\"DE89\",\"amount\":1.00}")
                        .with(jwt().jwt(j -> j.claim("userId", ALICE.toString()).claim("role", "ROLE_USER"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value("Missing header: Idempotency-Key"));
    }

    @Test
    void corpsInvalide_400AvecLeDetailParChamp() throws Exception {
        mvc.perform(post("/payments/transfers/internal")
                        .header("Idempotency-Key", "payment-key-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceIban\":\"\",\"destinationIban\":\"DE89\",\"amount\":0}")
                        .with(jwt().jwt(j -> j.claim("userId", ALICE.toString()).claim("role", "ROLE_USER"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.sourceIban").exists())
                .andExpect(jsonPath("$.fields.amount").exists());
    }

    // ---- KYC : pas de virement ni de bénéficiaire tant que l'identité n'est pas vérifiée

    @Test
    void virementAvecKycEnAttente_403KycRequired_etRienNEstEnvoye() throws Exception {
        mvc.perform(post("/payments/transfers/internal")
                        .header("Idempotency-Key", "kyc-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceIban\":\"FR76\",\"destinationIban\":\"DE89\",\"amount\":1.00}")
                        .with(jwt().jwt(j -> j.claim("userId", ALICE.toString()).claim("role", "ROLE_USER")
                                        .claim("status", "PENDING_KYC"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("KYC_REQUIRED"));
        verify(transferService, never()).transfer(any(), any(), any());
    }

    @Test
    void virementSansClaimStatus_403KycRequired() throws Exception {
        mvc.perform(post("/payments/transfers/internal")
                        .header("Idempotency-Key", "kyc-key-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceIban\":\"FR76\",\"destinationIban\":\"DE89\",\"amount\":1.00}")
                        .with(jwt().jwt(j -> j.claim("userId", ALICE.toString()).claim("role", "ROLE_USER"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("KYC_REQUIRED"));
        verify(transferService, never()).transfer(any(), any(), any());
    }

    @Test
    void ajoutBeneficiaireAvecKycEnAttente_403KycRequired() throws Exception {
        mvc.perform(post("/payments/beneficiaries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Bob\",\"iban\":\"DE89370400440532013000\"}")
                        .with(jwt().jwt(j -> j.claim("userId", ALICE.toString()).claim("role", "ROLE_USER")
                                        .claim("status", "PENDING_KYC"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("KYC_REQUIRED"));
        verify(beneficiaryService, never()).add(any(), any());
    }

    @Test
    void lectureAvecKycEnAttente_resteAutorisee() throws Exception {
        when(queries.list(ALICE)).thenReturn(List.of());
        mvc.perform(get("/payments/transfers")
                        .with(jwt().jwt(j -> j.claim("userId", ALICE.toString()).claim("role", "ROLE_USER")
                                        .claim("status", "PENDING_KYC"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk());
    }

    @Test
    void virementAvecKycValide_passe() throws Exception {
        mvc.perform(post("/payments/transfers/internal")
                        .header("Idempotency-Key", "kyc-key-3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceIban\":\"FR76\",\"destinationIban\":\"DE89\",\"amount\":1.00}")
                        .with(jwt().jwt(j -> j.claim("userId", ALICE.toString()).claim("role", "ROLE_USER")
                                        .claim("status", "ACTIVE"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isCreated());
        verify(transferService).transfer(any(), eq("kyc-key-3"), any());
    }
}
