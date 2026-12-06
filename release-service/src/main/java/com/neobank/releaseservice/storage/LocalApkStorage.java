package com.neobank.releaseservice.storage;

import com.neobank.releaseservice.config.ReleaseProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.PathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * APK rangés dans {@code <storage-root>/apks/<uuid>.apk}. Le nom vient toujours du serveur (jamais du client) :
 * aucune traversée de répertoire possible.
 */
@Component
public class LocalApkStorage implements ApkStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalApkStorage.class);
    private static final Pattern KEY = Pattern.compile("^apks/[0-9a-f-]{36}\\.apk$");

    private final Path apkDir;
    private final Path tmpDir;

    public LocalApkStorage(ReleaseProperties properties) {
        Path root = Path.of(properties.storageRoot()).toAbsolutePath().normalize();
        this.apkDir = root.resolve("apks");
        this.tmpDir = root.resolve("tmp");
        try {
            Files.createDirectories(apkDir);
            Files.createDirectories(tmpDir);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create APK storage under " + root, e);
        }
    }

    @Override
    public Path newTempFile() throws IOException {
        return Files.createTempFile(tmpDir, "upload-", ".apk");
    }

    @Override
    public String store(Path tempFile) throws IOException {
        String key = "apks/" + UUID.randomUUID() + ".apk";
        Files.move(tempFile, resolve(key), StandardCopyOption.ATOMIC_MOVE);
        return key;
    }

    @Override
    public Resource load(String storageKey) throws IOException {
        Path file = resolve(storageKey);
        if (!Files.isRegularFile(file)) {
            throw new NoSuchFileException(storageKey);
        }
        return new PathResource(file);
    }

    @Override
    public void delete(String storageKey) {
        try {
            Files.deleteIfExists(resolve(storageKey));
        } catch (IOException e) {
            log.warn("Could not delete APK {}", storageKey, e);
        }
    }

    private Path resolve(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        return apkDir.getParent().resolve(key).normalize();
    }
}
