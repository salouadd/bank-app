package com.neobank.identityservice.kyc;

import com.neobank.identityservice.model.KycRecord;
import com.neobank.identityservice.repository.KycRecordRepository;
import com.neobank.identityservice.service.DocumentStorage;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Au démarrage : chiffre ce qui a été enregistré avant le chiffrement applicatif (idempotent, ne touche pas
 * à ce qui est déjà chiffré). Numéro de pièce en clair → chiffré + empreinte ; fichier en clair → réécrit chiffré
 * (remplacement atomique). Les journaux ne contiennent que des compteurs, jamais de données KYC.
 */
@Component
public class KycEncryptionMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(KycEncryptionMigration.class);

    private final KycRecordRepository records;
    private final DocumentStorage storage;
    private final KycCrypto crypto;
    private final TransactionTemplate transactions;

    public KycEncryptionMigration(KycRecordRepository records, DocumentStorage storage, KycCrypto crypto,
                                  TransactionTemplate transactions) {
        this.records = records;
        this.storage = storage;
        this.crypto = crypto;
        this.transactions = transactions;
    }

    @Override
    public void run(ApplicationArguments args) {
        int[] counts = new int[3];   // numéros chiffrés, fichiers chiffrés, fichiers introuvables
        transactions.executeWithoutResult(status -> {
            for (KycRecord record : records.findAll()) {
                String number = record.getDocumentNumber();
                if (!crypto.isEncryptedField(number)) {
                    record.setDocumentNumberHash(crypto.documentFingerprint(record.getDocumentType().name(), number));
                    record.setDocumentNumber(crypto.encryptField(number));
                    counts[0]++;
                } else if (record.getDocumentNumberHash() == null) {
                    record.setDocumentNumberHash(crypto.documentFingerprint(record.getDocumentType().name(),
                            crypto.decryptField(number)));
                }
                try {
                    byte[] stored = storage.load(record.getStorageKey()).getContentAsByteArray();
                    if (!crypto.isEncryptedFile(stored)) {
                        storage.replace(record.getStorageKey(), crypto.encryptFile(stored));
                        counts[1]++;
                    }
                } catch (IOException e) {
                    counts[2]++;
                }
            }
        });
        if (counts[0] + counts[1] + counts[2] > 0) {
            log.info("KYC encryption migration: {} document number(s) and {} file(s) encrypted, {} file(s) missing",
                    counts[0], counts[1], counts[2]);
        }
    }
}
