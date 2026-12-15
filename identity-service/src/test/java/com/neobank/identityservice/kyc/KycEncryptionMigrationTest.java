package com.neobank.identityservice.kyc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.neobank.identityservice.model.DocumentType;
import com.neobank.identityservice.model.KycRecord;
import com.neobank.identityservice.repository.KycRecordRepository;
import com.neobank.identityservice.service.DocumentStorage;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class KycEncryptionMigrationTest {

    private final KycRecordRepository records = mock(KycRecordRepository.class);
    private final DocumentStorage storage = mock(DocumentStorage.class);
    private final KycCrypto crypto = crypto();
    private final KycEncryptionMigration migration = new KycEncryptionMigration(records, storage, crypto,
            new TransactionTemplate(mock(PlatformTransactionManager.class)));

    private static KycCrypto crypto() {
        KycEncryptionProperties p = new KycEncryptionProperties();
        p.setAllowEphemeralKeys(true);
        return new KycCrypto(p);
    }

    private static KycRecord record(String number, String key) {
        return KycRecord.builder().id(UUID.randomUUID()).documentType(DocumentType.PASSPORT)
                .documentNumber(number).storageKey(key).build();
    }

    @Test
    void chiffreLesDonneesEnClair() throws Exception {
        String key = UUID.randomUUID().toString();
        KycRecord legacy = record("AB123456", key);
        byte[] plain = "%PDF-1.7 ancien document".getBytes(StandardCharsets.UTF_8);
        when(records.findAll()).thenReturn(List.of(legacy));
        when(storage.load(key)).thenReturn(new ByteArrayResource(plain));

        migration.run(null);

        assertThat(legacy.getDocumentNumber()).startsWith("v1:");
        assertThat(crypto.decryptField(legacy.getDocumentNumber())).isEqualTo("AB123456");
        assertThat(legacy.getDocumentNumberHash()).isEqualTo(crypto.documentFingerprint("PASSPORT", "AB123456"));
        ArgumentCaptor<byte[]> written = ArgumentCaptor.forClass(byte[].class);
        verify(storage).replace(eq(key), written.capture());
        assertThat(crypto.decryptFile(written.getValue())).isEqualTo(plain);
    }

    @Test
    void neRetouchePasCeQuiEstDejaChiffre() throws Exception {
        String key = UUID.randomUUID().toString();
        String sealedNumber = crypto.encryptField("AB123456");
        KycRecord done = record(sealedNumber, key);
        done.setDocumentNumberHash("deja-calculee");
        when(records.findAll()).thenReturn(List.of(done));
        when(storage.load(key)).thenReturn(new ByteArrayResource(crypto.encryptFile("%PDF".getBytes(StandardCharsets.UTF_8))));

        migration.run(null);

        assertThat(done.getDocumentNumber()).isEqualTo(sealedNumber);
        assertThat(done.getDocumentNumberHash()).isEqualTo("deja-calculee");
        verify(storage, never()).replace(any(), any());
    }

    @Test
    void fichierIntrouvable_nArretePasLaMigration() throws Exception {
        KycRecord legacy = record("AB123456", UUID.randomUUID().toString());
        when(records.findAll()).thenReturn(List.of(legacy));
        when(storage.load(any())).thenThrow(new java.io.IOException("missing"));

        migration.run(null);

        assertThat(legacy.getDocumentNumber()).startsWith("v1:");
    }
}
