package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.AesGcm;
import com.securedata.sdshare.crypto.HashUtil;
import com.securedata.sdshare.crypto.PreCrypto;
import com.securedata.sdshare.model.StoredFile;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.StoredFileRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Encrypts files before they touch the disk and verifies their integrity against the blockchain. */
@Service
public class FileService {

    private static final Set<String> ALLOWED_EXTENSIONS =
            Set.of("csv", "json", "txt", "xml", "log", "pdf", "png", "jpg", "jpeg", "xlsx", "docx");
    private static final Set<String> CATEGORIES = Set.of(
            "IoT Sensor Data", "Smart Meter Data", "Environmental Data", "Medical Device Data", "General Document");

    private final StoredFileRepository files;
    private final BlockchainService chain;
    private final Path root;

    public FileService(StoredFileRepository files, BlockchainService chain,
                       @Value("${app.storage.dir}") String storageDir) {
        this.files = files;
        this.chain = chain;
        this.root = Paths.get(storageDir).toAbsolutePath().normalize();
    }

    @PostConstruct
    void init() throws IOException {
        Files.createDirectories(root);
    }

    public static Set<String> categories() {
        return CATEGORIES;
    }

    public StoredFile encryptAndStore(User owner, String originalName, byte[] data, String category, String description) {
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("The selected file is empty.");
        }
        String name = sanitize(originalName);
        String extension = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("This file type is not allowed. Allowed types: "
                    + String.join(", ", new java.util.TreeSet<>(ALLOWED_EXTENSIONS)) + ".");
        }
        String safeCategory = CATEGORIES.contains(category) ? category : "General Document";

        PreCrypto.Encapsulation enc = PreCrypto.encapsulate(PreCrypto.fromHex(owner.getPublicKeyHex()));
        String storedName = UUID.randomUUID() + ".enc";
        byte[] blob = AesGcm.encrypt(enc.key(), data, storedName.getBytes(StandardCharsets.UTF_8));
        try {
            Files.write(root.resolve(storedName), blob);
        } catch (IOException e) {
            throw new IllegalStateException("The encrypted file could not be saved to storage.", e);
        }

        StoredFile file = new StoredFile();
        file.setOwner(owner);
        file.setOriginalName(name);
        file.setCategory(safeCategory);
        file.setDescription(description == null || description.isBlank() ? null : trim(description.trim(), 250));
        file.setSizeBytes(data.length);
        file.setStoredName(storedName);
        file.setCapsuleHex(PreCrypto.toHex(enc.capsule()));
        file.setCipherSha256(HashUtil.sha256Hex(blob));
        file = files.save(file);

        chain.record(TxType.FILE_UPLOADED, file.getId(), owner.getId(), owner.getEmail(), null,
                "name=" + name + "; size=" + data.length + "; sha256=" + file.getCipherSha256());
        return file;
    }

    /** Reads the ciphertext and checks it against both the database and the hash stored on the blockchain. */
    public byte[] decrypt(StoredFile file, byte[] key) {
        byte[] blob;
        try {
            blob = Files.readAllBytes(root.resolve(file.getStoredName()).normalize());
        } catch (IOException e) {
            throw new IllegalStateException("The encrypted file is missing from storage.", e);
        }
        String actual = HashUtil.sha256Hex(blob);
        String onChain = chain.recordedCipherHash(file.getId());
        if (!actual.equals(file.getCipherSha256()) || !actual.equals(onChain)) {
            throw new IllegalStateException("Integrity check failed: the stored file does not match its blockchain record.");
        }
        return AesGcm.decrypt(key, blob, file.getStoredName().getBytes(StandardCharsets.UTF_8));
    }

    public void removeCipher(String storedName) {
        try {
            Files.deleteIfExists(root.resolve(storedName).normalize());
        } catch (IOException e) {
            throw new IllegalStateException("The encrypted file could not be removed from storage.", e);
        }
    }

    public StoredFile get(Long id) {
        return files.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found."));
    }

    public StoredFile getOwned(Long id, User owner) {
        StoredFile file = get(id);
        if (!file.getOwner().getId().equals(owner.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not own this file.");
        }
        return file;
    }

    public List<StoredFile> ownedBy(User owner) {
        return files.findByOwnerOrderByUploadedAtDesc(owner);
    }

    public List<StoredFile> all() {
        return files.findAllByOrderByUploadedAtDesc();
    }

    private static String sanitize(String original) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        name = trim(name, 120);
        return name.isEmpty() ? "file" : name;
    }

    private static String trim(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }
}