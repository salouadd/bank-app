package com.neobank.coachservice.service;

import com.neobank.coachservice.model.SmartVault;
import com.neobank.coachservice.model.SmartVault.VaultType;
import com.neobank.coachservice.repository.AuditLogRepository;
import com.neobank.coachservice.repository.SmartVaultRepository;
import com.neobank.coachservice.repository.VaultLedgerEntryRepository;
import com.neobank.coachservice.repository.VaultLockIntentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Suppression d'un coffre : un coffre vide qui a connu des tentatives de verrouillage non abouties
 * (code faux, annulation, expiration) doit pouvoir être supprimé ; auparavant la clé étrangère
 * fk_vault_lock_intents_vault faisait échouer la suppression en 500.
 */
class SmartVaultDeletionTest {

    private final UUID userId = UUID.randomUUID();
    private final UUID vaultId = UUID.randomUUID();

    private SmartVaultRepository vaultRepository;
    private VaultLockIntentRepository intentRepository;
    private VaultLedgerEntryRepository ledgerRepository;
    private SmartVaultService service;

    @BeforeEach
    void setUp() {
        vaultRepository = mock(SmartVaultRepository.class);
        intentRepository = mock(VaultLockIntentRepository.class);
        ledgerRepository = mock(VaultLedgerEntryRepository.class);
        service = new SmartVaultService(vaultRepository, mock(AuditLogRepository.class), intentRepository, ledgerRepository);
    }

    private SmartVault vault(BigDecimal balance) {
        SmartVault vault = new SmartVault(userId, "Coffre", VaultType.SAVINGS, null, null);
        if (balance.signum() > 0) vault.credit(balance);
        when(vaultRepository.findByIdAndUserId(vaultId, userId)).thenReturn(Optional.of(vault));
        return vault;
    }

    @Test
    void emptyVaultWithUnfinishedLockIntentsIsDeletedWithThem() {
        SmartVault vault = vault(BigDecimal.ZERO);
        when(ledgerRepository.existsByUserIdAndVaultId(userId, vaultId)).thenReturn(false);

        service.deleteVault(userId, vaultId, "127.0.0.1");

        InOrder order = inOrder(intentRepository, vaultRepository);
        order.verify(intentRepository).deleteVaultIntentsWithoutLedger(userId, vaultId);
        order.verify(vaultRepository).delete(vault);
    }

    @Test
    void vaultWithLedgerHistoryIsKept() {
        vault(BigDecimal.ZERO);
        when(ledgerRepository.existsByUserIdAndVaultId(userId, vaultId)).thenReturn(true);

        assertThatThrownBy(() -> service.deleteVault(userId, vaultId, "127.0.0.1"))
                .isInstanceOf(IllegalStateException.class);

        verify(intentRepository, never()).deleteVaultIntentsWithoutLedger(any(), any());
        verify(vaultRepository, never()).delete(any());
    }

    @Test
    void vaultWithBalanceIsKept() {
        vault(new BigDecimal("150.00"));

        assertThatThrownBy(() -> service.deleteVault(userId, vaultId, "127.0.0.1"))
                .isInstanceOf(IllegalStateException.class);

        verify(intentRepository, never()).deleteVaultIntentsWithoutLedger(any(), any());
        verify(vaultRepository, never()).delete(any());
    }
}
