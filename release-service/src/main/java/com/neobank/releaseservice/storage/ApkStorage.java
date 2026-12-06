package com.neobank.releaseservice.storage;

import java.io.IOException;
import java.nio.file.Path;
import org.springframework.core.io.Resource;

/**
 * Stockage des fichiers APK. Seule l'implémentation locale (volume Docker) existe ; une implémentation S3/MinIO
 * pourra la remplacer sans toucher au reste, comme pour les fichiers KYC d'Identity.
 */
public interface ApkStorage {

    /** Fichier temporaire vide, sur le même disque que le stockage final (le déplacement sera instantané). */
    Path newTempFile() throws IOException;

    /** Range définitivement un fichier temporaire déjà contrôlé ; renvoie sa clé de stockage. */
    String store(Path tempFile) throws IOException;

    Resource load(String storageKey) throws IOException;

    void delete(String storageKey);
}
