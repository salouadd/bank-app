package com.banking.corebanking.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.banking.corebanking.account.Account;
import com.banking.corebanking.account.AccountBalanceResponse;
import com.banking.corebanking.account.AccountController;
import com.banking.corebanking.account.AccountRepository;
import com.banking.corebanking.account.AccountResponse;
import com.banking.corebanking.account.AccountService;
import com.banking.corebanking.account.AccountType;
import com.banking.corebanking.account.TechnicalAccounts;
import com.banking.corebanking.account.CurrencyCode;
import com.banking.corebanking.config.SecurityConfig;
import com.banking.corebanking.exception.GlobalExceptionHandler;
import com.banking.corebanking.exception.ResourceNotFoundException;
import com.banking.corebanking.internal.InflowService;
import com.banking.corebanking.internal.InternalController;
import com.banking.corebanking.ledger.LedgerControllerV2;
import com.banking.corebanking.ledger.LedgerQueryService;
import com.banking.corebanking.transaction.TransactionController;
import com.banking.corebanking.transaction.TransactionControllerV2;
import com.banking.corebanking.transaction.TransactionService;
import com.banking.corebanking.transaction.TransactionServiceV2;
import com.banking.corebanking.transfer.TransferController;
import com.banking.corebanking.transfer.TransferRequest;
import com.banking.corebanking.transfer.TransferService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Contrôle d'accès de Core Banking (CONTRAT.md §2 et §4.2) : qui peut appeler quelle route,
 * et un client ne voit que SES comptes (404 identique à un compte inexistant sinon).
 */
@WebMvcTest(controllers = {AccountController.class, TransactionController.class, TransactionControllerV2.class,
        LedgerControllerV2.class, TransferController.class, InternalController.class})
@Import({SecurityConfig.class, AccessGuard.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "BANKING_ADMIN_PASSWORD=test-admin-password",
        "BANKING_OPERATOR_PASSWORD=test-operator-password",
        "security.jwt.jwks-uri=http://127.0.0.1:1/.well-known/jwks.json",
        "security.jwt.issuer=identity-service",
        "security.jwt.audience=neobank-api",
        "PAYMENT_SERVICE_PASSWORD=test-payment-password",
        "banking.technical-accounts.sepa-outgoing=NEOBANK-SEPA-OUT"
})
class AccessControlWebTest {

    private static final UUID ALICE = UUID.randomUUID();
    private static final UUID BOB = UUID.randomUUID();

    @Autowired
    private MockMvc mvc;

    @MockitoBean private com.banking.corebanking.kyc.CustomerKycGuard kycGuard;
    @MockitoBean private AccountService accountService;
    @MockitoBean private AccountRepository accountRepository;
    @MockitoBean private TransactionService transactionService;
    @MockitoBean private TransactionServiceV2 transactionServiceV2;
    @MockitoBean private LedgerQueryService ledgerQueryService;
    @MockitoBean private TransferService transferService;
    @MockitoBean private InflowService inflowService;
    @MockitoBean private JwtDecoder jwtDecoder;   // aucun appel réseau vers le JWKS dans ces tests

    private Account aliceAccount;
    private Account bobAccount;

    @BeforeEach
    void comptes() {
        aliceAccount = new Account("FR7630006000011234567890189", ALICE, AccountType.CHECKING, CurrencyCode.EUR);
        bobAccount = new Account("FR7610107001011234567890129", BOB, AccountType.CHECKING, CurrencyCode.EUR);
        when(accountRepository.findById(aliceAccount.getId())).thenReturn(Optional.of(aliceAccount));
        when(accountRepository.findById(bobAccount.getId())).thenReturn(Optional.of(bobAccount));
    }

    /** JWT tel qu'émis par Identity : sub = email, userId = UUID, role = ROLE_USER / ROLE_ADMIN. */
    private static JwtRequestPostProcessor user(UUID userId) {
        return jwt().jwt(j -> j.subject("alice@example.invalid").claim("userId", userId.toString())
                        .claim("role", "ROLE_USER"))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private static JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("admin@example.invalid").claim("userId", UUID.randomUUID().toString())
                        .claim("role", "ROLE_ADMIN"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    // ------------------------------------------------------------------ authentification

    @Test
    void sansAuthentification_401() throws Exception {
        mvc.perform(get("/api/v1/accounts/{id}/balance", aliceAccount.getId()).header("X-Trace-Id", "trace-from-gateway-0001"))
                .andExpect(status().isUnauthorized())
                // Format commun (CONTRAT.md §8), avec le traceId posé par le gateway
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.traceId").value("trace-from-gateway-0001"));
    }

    @Test
    void jwtSansRoleReconnu_403() throws Exception {
        mvc.perform(get("/api/v1/accounts/{id}/balance", aliceAccount.getId())
                        .with(jwt().jwt(j -> j.claim("userId", ALICE.toString()))))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ propriété des comptes

    @Test
    void clientLitLeSoldeDeSonCompte_200() throws Exception {
        when(accountService.getBalance(aliceAccount.getId()))
                .thenReturn(new AccountBalanceResponse(aliceAccount.getId(), BigDecimal.TEN, CurrencyCode.EUR));

        mvc.perform(get("/api/v1/accounts/{id}/balance", aliceAccount.getId()).with(user(ALICE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(10));
    }

    @Test
    void clientNePeutPasLireLeCompteDUnAutre_404CommeUnCompteInexistant() throws Exception {
        mvc.perform(get("/api/v1/accounts/{id}/balance", bobAccount.getId()).with(user(ALICE)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account not found: " + bobAccount.getId()))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        UUID inexistant = UUID.randomUUID();
        mvc.perform(get("/api/v1/accounts/{id}/balance", inexistant).with(user(ALICE)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account not found: " + inexistant));

        verify(accountService, never()).getBalance(any());
    }

    @Test
    void mesComptesUtiliseLeClaimUserId() throws Exception {
        when(accountService.findByCustomerId(ALICE)).thenReturn(List.of());

        mvc.perform(get("/api/v1/accounts/me").with(user(ALICE)))
                .andExpect(status().isOk());

        verify(accountService).findByCustomerId(ALICE);
    }

    @Test
    void comptesDUnAutreClient_404() throws Exception {
        mvc.perform(get("/api/v1/accounts/customer/{id}", BOB).with(user(ALICE)))
                .andExpect(status().isNotFound());
        verify(accountService, never()).findByCustomerId(BOB);
    }

    @Test
    void rechercheParIbanDUnCompteDUnAutre_404AvecLeMemeMessageQuUnIbanInexistant() throws Exception {
        when(accountService.findByAccountNumber("FR7610107001011234567890129"))
                .thenReturn(AccountResponse.from(bobAccount));
        when(accountService.findByAccountNumber("FR7600000000000000000000000"))
                .thenThrow(new ResourceNotFoundException("Account not found: FR7600000000000000000000000"));

        mvc.perform(get("/api/v1/accounts/by-number/{n}", "FR7610107001011234567890129").with(user(ALICE)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account not found: FR7610107001011234567890129"));
        mvc.perform(get("/api/v1/accounts/by-number/{n}", "FR7600000000000000000000000").with(user(ALICE)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account not found: FR7600000000000000000000000"));
    }

    @Test
    void historiqueV2DUnCompteDUnAutre_404_etSansAccountId_400() throws Exception {
        mvc.perform(get("/api/v2/accounts/{id}/transactions", bobAccount.getId()).with(user(ALICE)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v2/transactions").with(user(ALICE)))
                .andExpect(status().isBadRequest());
        verify(transactionServiceV2, never()).findWithFilters(any(), any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    void ecrituresLedgerDUnCompteDUnAutre_404() throws Exception {
        mvc.perform(get("/api/v2/accounts/{id}/ledger-entries", bobAccount.getId()).with(user(ALICE)))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ virements (appelés par Payments)

    @Test
    void virementDepuisLeCompteDUnAutre_404SansMouvement() throws Exception {
        mvc.perform(post("/api/v2/transfers").with(user(ALICE))
                        .header("Idempotency-Key", "k-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferJson(bobAccount.getId(), aliceAccount.getId())))
                .andExpect(status().isNotFound());
        verify(transferService, never()).createTransfer(any(), any());
    }

    @Test
    void virementDepuisSonCompte_201() throws Exception {
        mvc.perform(post("/api/v2/transfers").with(user(ALICE))
                        .header("Idempotency-Key", "k-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferJson(aliceAccount.getId(), bobAccount.getId())))
                .andExpect(status().isCreated());
        verify(transferService).createTransfer(eq("k-2"), any());
    }

    private static String transferJson(UUID source, UUID destination) {
        return "{\"sourceAccountId\":\"" + source + "\",\"destinationAccountId\":\"" + destination
                + "\",\"amount\":10.00,\"description\":\"test\"}";
    }


    // ------------------------------------------------------------------ virements par IBAN (Payments, étape 6)

    private static String byNumberJson(String source, String destination) {
        return "{\"sourceAccountNumber\":\"" + source + "\",\"destinationAccountNumber\":\"" + destination
                + "\",\"amount\":10.00,\"description\":\"test\"}";
    }

    private Account sepaOutgoing() {
        Account technical = new Account("NEOBANK-SEPA-OUT", TechnicalAccounts.BANK_CUSTOMER_ID,
                AccountType.CHECKING, CurrencyCode.EUR);
        when(accountService.findByAccountNumber("NEOBANK-SEPA-OUT")).thenReturn(AccountResponse.from(technical));
        return technical;
    }

    private void numerosConnus() {
        when(accountService.findByAccountNumber(aliceAccount.getAccountNumber())).thenReturn(AccountResponse.from(aliceAccount));
        when(accountService.findByAccountNumber(bobAccount.getAccountNumber())).thenReturn(AccountResponse.from(bobAccount));
    }

    @Test
    void virementParIbanDepuisSonCompteVersLeCompteDUnAutre_201() throws Exception {
        numerosConnus();
        mvc.perform(post("/api/v2/transfers/by-account-number").with(user(ALICE))
                        .header("Idempotency-Key", "payment-1").contentType(MediaType.APPLICATION_JSON)
                        .content(byNumberJson(aliceAccount.getAccountNumber(), bobAccount.getAccountNumber())))
                .andExpect(status().isCreated());
        verify(transferService).createTransfer(eq("payment-1"),
                eq(new TransferRequest(aliceAccount.getId(), bobAccount.getId(), new BigDecimal("10.00"), "test")));
    }

    @Test
    void virementParIbanDepuisLeCompteDUnAutre_404() throws Exception {
        numerosConnus();
        mvc.perform(post("/api/v2/transfers/by-account-number").with(user(ALICE))
                        .header("Idempotency-Key", "payment-2").contentType(MediaType.APPLICATION_JSON)
                        .content(byNumberJson(bobAccount.getAccountNumber(), aliceAccount.getAccountNumber())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account not found: " + bobAccount.getAccountNumber()));
        verify(transferService, never()).createTransfer(any(), any());
    }

    @Test
    void clientNePeutPasDebiterLeCompteTechniqueSepa_404() throws Exception {
        numerosConnus();
        sepaOutgoing();
        mvc.perform(post("/api/v2/transfers/by-account-number").with(user(ALICE))
                        .header("Idempotency-Key", "payment-3").contentType(MediaType.APPLICATION_JSON)
                        .content(byNumberJson("NEOBANK-SEPA-OUT", aliceAccount.getAccountNumber())))
                .andExpect(status().isNotFound());
        verify(transferService, never()).createTransfer(any(), any());
    }

    @Test
    void compteDeServicePaymentsRembourseDepuisLeCompteSepa_201() throws Exception {
        numerosConnus();
        Account technical = sepaOutgoing();
        mvc.perform(post("/api/v2/transfers/by-account-number")
                        .with(httpBasic("payment-service", "test-payment-password"))
                        .header("Idempotency-Key", "refund-1").contentType(MediaType.APPLICATION_JSON)
                        .content(byNumberJson("NEOBANK-SEPA-OUT", aliceAccount.getAccountNumber())))
                .andExpect(status().isCreated());
        verify(transferService).createTransfer(eq("refund-1"),
                eq(new TransferRequest(technical.getId(), aliceAccount.getId(), new BigDecimal("10.00"), "test")));
    }

    @Test
    void compteDeServicePaymentsNeDebiteAucunCompteClient_niNeLitDeCompte() throws Exception {
        numerosConnus();
        mvc.perform(post("/api/v2/transfers/by-account-number")
                        .with(httpBasic("payment-service", "test-payment-password"))
                        .header("Idempotency-Key", "refund-2").contentType(MediaType.APPLICATION_JSON)
                        .content(byNumberJson(aliceAccount.getAccountNumber(), bobAccount.getAccountNumber())))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/accounts/{id}/balance", aliceAccount.getId())
                        .with(httpBasic("payment-service", "test-payment-password")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v2/transfers").with(httpBasic("payment-service", "test-payment-password"))
                        .header("Idempotency-Key", "refund-3").contentType(MediaType.APPLICATION_JSON)
                        .content(transferJson(aliceAccount.getId(), bobAccount.getId())))
                .andExpect(status().isForbidden());
        verify(transferService, never()).createTransfer(any(), any());
    }


    // ------------------------------------------------------------------ entrées d'argent pour le Coach (étape 8)

    @Test
    void inflows_leCoachRetransmetLeJwt_seulementPourSonUtilisateur() throws Exception {
        when(inflowService.inflows(eq(ALICE), any())).thenReturn(List.of());
        mvc.perform(get("/api/v1/internal/users/{id}/inflows", ALICE).param("since", "2026-09-01").with(user(ALICE)))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/internal/users/{id}/inflows", BOB).param("since", "2026-09-01").with(user(ALICE)))
                .andExpect(status().isNotFound());
        verify(inflowService, never()).inflows(eq(BOB), any());

        mvc.perform(get("/api/v1/internal/users/{id}/inflows", ALICE).with(user(ALICE)))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ routes de back-office

    @Test
    void clientNeLancePasLesOperationsDeBackOffice_403() throws Exception {
        mvc.perform(get("/api/v1/accounts").with(user(ALICE))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/transactions").with(user(ALICE))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/accounts/{id}/deposit", aliceAccount.getId()).with(user(ALICE))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":10.00,\"description\":\"x\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/v1/accounts/{id}/status", aliceAccount.getId()).with(user(ALICE))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isForbidden());
        verify(accountService, never()).deposit(any(), any(), isNull());
    }

    @Test
    void adminJwtAccedeATousLesComptes() throws Exception {
        when(accountService.findAll()).thenReturn(List.of());
        mvc.perform(get("/api/v1/accounts").with(admin())).andExpect(status().isOk());

        when(accountService.getBalance(bobAccount.getId()))
                .thenReturn(new AccountBalanceResponse(bobAccount.getId(), BigDecimal.ONE, CurrencyCode.EUR));
        mvc.perform(get("/api/v1/accounts/{id}/balance", bobAccount.getId()).with(admin()))
                .andExpect(status().isOk());
    }

    @Test
    void operateurBasicGardeSonAccesBackOffice_maisPasLeStatut() throws Exception {
        when(accountService.findAll()).thenReturn(List.of());
        mvc.perform(get("/api/v1/accounts").with(httpBasic("operator", "test-operator-password")))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/accounts/{id}/status", aliceAccount.getId())
                        .with(httpBasic("operator", "test-operator-password"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ KYC avant ouverture de compte

    private static final String NEW_ACCOUNT = "{\"accountNumber\":\"FR7630006000011234567890189\",\"customerId\":\"%s\","
            + "\"accountType\":\"CHECKING\",\"currency\":\"EUR\"}";

    @Test
    void ouvertureDeComptePourUnClientSansKycValide_409KycRequired() throws Exception {
        org.mockito.Mockito.doThrow(new com.banking.corebanking.kyc.KycRequiredException())
                .when(kycGuard).requireVerified(ALICE);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/accounts")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(NEW_ACCOUNT.formatted(ALICE)).with(admin()))
                .andExpect(status().isConflict())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code")
                        .value("KYC_REQUIRED"));
        org.mockito.Mockito.verify(accountService, org.mockito.Mockito.never()).create(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void ouvertureDeComptePourUnClientAvecKycValide_201() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/accounts")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(NEW_ACCOUNT.formatted(BOB)).with(admin()))
                .andExpect(status().isCreated());
        org.mockito.Mockito.verify(kycGuard).requireVerified(BOB);
    }

    @Test
    void identityInjoignable_503() throws Exception {
        org.mockito.Mockito.doThrow(new com.banking.corebanking.kyc.IdentityUnavailableException("down", null))
                .when(kycGuard).requireVerified(ALICE);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/accounts")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(NEW_ACCOUNT.formatted(ALICE)).with(admin()))
                .andExpect(status().isServiceUnavailable());
    }
}
