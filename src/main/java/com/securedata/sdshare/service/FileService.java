package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.AesGcm;
import com.securedata.sdshare.crypto.ChunkedAesGcm;
import com.securedata.sdshare.crypto.PreCrypto;
import com.securedata.sdshare.model.DataCategory;
import com.securedata.sdshare.model.StoredFile;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.StoredFileRepository;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.UncheckedIOException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


/**
 * Validates, encrypts (streaming AES-256-GCM) and stores files,
 * and verifies their integrity against the blockchain before
 * they are decrypted.
 */
@Service
public class FileService {

    /**
     * Opens a fresh stream over the uploaded content.
     * It may be called more than once.
     */
    @FunctionalInterface
    public interface ContentSource {
        InputStream open() throws IOException;
    }

    /**
     * One data section with the number of files
     * and distinct owners in it.
     */
    public record SectionCard(
            DataCategory category,
            long fileCount,
            long ownerCount
    ) {
    }

    private static final String FORMAT_CHUNKED = "CHUNKED1";

    private static final long VERIFY_CACHE_MILLIS = 10 * 60_000L;

    private final StoredFileRepository files;

    private final BlockchainService chain;

    private final DataValidator validator;

    private final Path root;

    private final Map<Long, Long> verifiedAt =
            new ConcurrentHashMap<>();

    // Executor for streaming file transfers
    private final ExecutorService copyExecutor =
            Executors.newCachedThreadPool();


    public FileService(
            StoredFileRepository files,
            BlockchainService chain,
            DataValidator validator,
            @Value("${app.storage.dir}") String storageDir
    ) {
        this.files = files;
        this.chain = chain;
        this.validator = validator;

        this.root = Paths.get(storageDir)
                .toAbsolutePath()
                .normalize();
    }


    @PostConstruct
    void init() throws IOException {
        Files.createDirectories(root);
    }


    // =====================================================
    // FILE UPLOAD AND ENCRYPTION
    // =====================================================

    /**
     * User upload:
     * The content is checked against the chosen section first,
     * then encrypted while streamed to disk.
     */
    public StoredFile encryptAndStore(
            User owner,
            String originalName,
            ContentSource source,
            long size,
            String categoryCode,
            String description
    ) {

        String name = sanitize(originalName);

        DataCategory category = DataCategory.parse(categoryCode);

        byte[] prefix;

        try (InputStream in = source.open()) {

            prefix = in.readNBytes(DataValidator.PREFIX_BYTES);

        } catch (IOException e) {

            throw new IllegalStateException(
                    "The uploaded file could not be read.", e
            );
        }

        DataValidator.Result result =
                validator.validate(name, size, prefix, category);

        if (!result.ok()) {
            throw new IllegalArgumentException(result.message());
        }

        return store(owner, name, source, category, description);
    }


    /**
     * For data created by the platform itself
     * (simulator, IoT devices): no content check.
     */
    public StoredFile encryptAndStore(
            User owner,
            String originalName,
            byte[] data,
            String categoryCode,
            String description
    ) {

        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("The file is empty.");
        }

        return store(
                owner,
                sanitize(originalName),
                () -> new ByteArrayInputStream(data),
                DataCategory.fromStored(categoryCode),
                description
        );
    }


    /**
     * Encrypts and stores a file.
     * Generates a fresh encryption key and capsule.
     */
    private StoredFile store(
            User owner,
            String name,
            ContentSource source,
            DataCategory category,
            String description
    ) {

        PreCrypto.Encapsulation enc =
                PreCrypto.encapsulate(
                        PreCrypto.fromHex(owner.getPublicKeyHex())
                );

        String storedName = UUID.randomUUID() + ".enc";

        Path target = root.resolve(storedName).normalize();

        long plainLength;

        String cipherHash;

        try (InputStream in = source.open()) {

            MessageDigest sha =
                    MessageDigest.getInstance("SHA-256");

            try (
                    OutputStream out = new DigestOutputStream(
                            new BufferedOutputStream(
                                    Files.newOutputStream(target)
                            ),
                            sha
                    )
            ) {

                plainLength = ChunkedAesGcm.encrypt(
                        enc.key(),
                        storedName.getBytes(StandardCharsets.UTF_8),
                        in,
                        out
                );
            }

            cipherHash = HexFormat.of().formatHex(sha.digest());

        } catch (
                IOException |
                NoSuchAlgorithmException |
                RuntimeException e
        ) {

            deleteQuietly(target);

            if (e instanceof RuntimeException runtime) {
                throw runtime;
            }

            throw new IllegalStateException(
                    "The encrypted file could not be saved to storage.",
                    e
            );
        }


        StoredFile file = new StoredFile();

        file.setOwner(owner);

        file.setOriginalName(name);

        file.setCategory(category.name());

        file.setDescription(
                description == null || description.isBlank()
                        ? null
                        : trim(description.trim(), 250)
        );

        file.setSizeBytes(plainLength);

        file.setStoredName(storedName);

        file.setCapsuleHex(
                PreCrypto.toHex(enc.capsule())
        );

        file.setCipherSha256(cipherHash);

        file.setEncryptionFormat(FORMAT_CHUNKED);

        file = files.save(file);


        chain.record(
                TxType.FILE_UPLOADED,
                file.getId(),
                owner.getId(),
                owner.getEmail(),
                null,
                "name=" + name +
                        "; section=" + category.name() +
                        "; size=" + plainLength +
                        "; sha256=" + cipherHash
        );

        return file;
    }


    // =====================================================
    // FILE INTEGRITY VERIFICATION
    // =====================================================

    /**
     * Checks the stored ciphertext against the hash
     * in the database and the hash recorded on blockchain.
     *
     * A successful check is remembered for ten minutes.
     */
    public void verifyIntegrity(StoredFile file) {

        Long checked = verifiedAt.get(file.getId());

        if (
                checked != null &&
                        System.currentTimeMillis() - checked
                                < VERIFY_CACHE_MILLIS
        ) {
            return;
        }

        String actual;

        try {

            actual = hashOf(
                    root.resolve(file.getStoredName()).normalize()
            );

        } catch (IOException e) {

            throw new IllegalStateException(
                    "The encrypted file is missing from storage.", e
            );
        }

        String onChain =
                chain.recordedCipherHash(file.getId());

        if (
                !actual.equals(file.getCipherSha256()) ||
                        !actual.equals(onChain)
        ) {

            throw new IllegalStateException(
                    "Integrity check failed: the stored file does not match its blockchain record."
            );
        }

        verifiedAt.put(
                file.getId(),
                System.currentTimeMillis()
        );
    }


    // =====================================================
    // FILE DECRYPTION
    // =====================================================

    /**
     * Decrypts plaintext bytes from start to endInclusive.
     *
     * Files in the older single-block format
     * are also supported.
     */
    public void decryptTo(
            StoredFile file,
            byte[] key,
            long start,
            long endInclusive,
            OutputStream out
    ) throws IOException {

        Path path = root.resolve(file.getStoredName()).normalize();

        byte[] context =
                file.getStoredName().getBytes(StandardCharsets.UTF_8);

        if (file.getEncryptionFormat() == null) {

            byte[] plain = AesGcm.decrypt(
                    key,
                    Files.readAllBytes(path),
                    context
            );

            out.write(
                    plain,
                    (int) start,
                    (int) (endInclusive - start + 1)
            );

            return;
        }

        ChunkedAesGcm.decryptRange(
                path,
                key,
                context,
                start,
                endInclusive,
                out
        );
    }


    // =====================================================
    // DATA SECTIONS
    // =====================================================

    /**
     * The data sections that contain files,
     * with file and owner counts.
     */
    public List<SectionCard> sections(List<StoredFile> list) {

        Map<DataCategory, List<StoredFile>> bySection =
                new EnumMap<>(DataCategory.class);

        for (StoredFile file : list) {

            bySection.computeIfAbsent(
                    file.getCategoryEnum(),
                    k -> new ArrayList<>()
            ).add(file);
        }

        return bySection.entrySet()
                .stream()
                .map(e -> new SectionCard(
                        e.getKey(),
                        e.getValue().size(),
                        e.getValue()
                                .stream()
                                .map(f -> f.getOwner().getId())
                                .distinct()
                                .count()
                ))
                .toList();
    }


    // =====================================================
    // FILE REMOVAL
    // =====================================================

    public void removeCipher(String storedName) {

        try {

            Files.deleteIfExists(
                    root.resolve(storedName).normalize()
            );

        } catch (IOException e) {

            throw new IllegalStateException(
                    "The encrypted file could not be removed from storage.",
                    e
            );
        }
    }


    // =====================================================
    // FILE RETRIEVAL
    // =====================================================

    public StoredFile get(Long id) {

        return files.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "File not found."
                        )
                );
    }


    public StoredFile getOwned(Long id, User owner) {

        StoredFile file = get(id);

        if (!file.getOwner().getId().equals(owner.getId())) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You do not own this file."
            );
        }

        return file;
    }


    public List<StoredFile> ownedBy(User owner) {

        return files.findByOwnerOrderByUploadedAtDesc(owner);
    }


    public List<StoredFile> all() {

        return files.findAllByOrderByUploadedAtDesc();
    }


    // =====================================================
    // COPY FILE TO ANOTHER OWNER (CHANGE B)
    // =====================================================

    /**
     * Copies a file to another owner.
     *
     * The source file is decrypted using the source key
     * and simultaneously encrypted again for the new owner.
     *
     * A fresh encryption key and capsule are generated.
     *
     * Plaintext is never written to disk.
     */
    public StoredFile copyToOwner(
            StoredFile source,
            byte[] sourceKey,
            User newOwner,
            String description,
            boolean unlisted
    ) {

        // Verify original file integrity before copying
        verifyIntegrity(source);

        if (source.getSizeBytes() <= 0) {

            throw new IllegalArgumentException(
                    "Cannot copy an empty file."
            );
        }

        PipedOutputStream pipeOut =
                new PipedOutputStream();

        PipedInputStream pipeIn;

        try {

            pipeIn = new PipedInputStream(
                    pipeOut,
                    2 * ChunkedAesGcm.CHUNK_SIZE
            );

        } catch (IOException e) {

            throw new IllegalStateException(
                    "The transfer could not be started.", e
            );
        }


        // Decrypt original file in a separate thread
        CompletableFuture<Void> decryptor =
                CompletableFuture.runAsync(() -> {

                    try (pipeOut) {

                        decryptTo(
                                source,
                                sourceKey,
                                0,
                                source.getSizeBytes() - 1,
                                pipeOut
                        );

                    } catch (IOException e) {

                        throw new UncheckedIOException(e);
                    }

                }, copyExecutor);


        StoredFile copy = null;

        try {

            // Encrypt streamed plaintext for new owner
            copy = store(
                    newOwner,
                    source.getOriginalName(),
                    () -> pipeIn,
                    source.getCategoryEnum(),
                    description
            );


            // Ensure decryption completed successfully
            decryptor.join();


            // Verify copied file size
            if (
                    copy.getSizeBytes() !=
                            source.getSizeBytes()
            ) {

                throw new IllegalStateException(
                        "The copy is incomplete."
                );
            }


            // Apply unlisted status if requested
            if (unlisted) {

                copy.setUnlisted(true);

                copy = files.save(copy);
            }

            return copy;

        } catch (RuntimeException e) {

            // Close input pipe
            try {

                pipeIn.close();

            } catch (IOException ignored) {
                // Pipe already closed.
            }


            // Remove incomplete copy
            if (copy != null) {

                try {

                    discard(copy);

                } catch (RuntimeException cleanupError) {

                    e.addSuppressed(cleanupError);
                }
            }


            throw new IllegalStateException(
                    "The file could not be copied. It may be damaged or the key is wrong.",
                    e
            );
        }
    }


    /**
     * Removes an incomplete copy from database,
     * encrypted storage and blockchain.
     */
    private void discard(StoredFile copy) {

        files.delete(copy);

        removeCipher(copy.getStoredName());

        chain.record(
                TxType.FILE_DELETED,
                copy.getId(),
                copy.getOwner().getId(),
                copy.getOwner().getEmail(),
                null,
                "Incomplete copy of '" +
                        copy.getOriginalName() +
                        "' was removed"
        );
    }


    // =====================================================
    // EXECUTOR SHUTDOWN
    // =====================================================

    @PreDestroy
    void shutdownCopyExecutor() {

        copyExecutor.shutdown();
    }


    // =====================================================
    // HELPER METHODS
    // =====================================================

    private static String hashOf(Path path) throws IOException {

        try (
                InputStream in = new BufferedInputStream(
                        Files.newInputStream(path)
                )
        ) {

            MessageDigest sha =
                    MessageDigest.getInstance("SHA-256");

            byte[] buffer = new byte[64 * 1024];

            int read;

            while ((read = in.read(buffer)) != -1) {

                sha.update(buffer, 0, read);
            }

            return HexFormat.of().formatHex(sha.digest());

        } catch (NoSuchAlgorithmException e) {

            throw new IllegalStateException(
                    "SHA-256 is not available", e
            );
        }
    }


    private static void deleteQuietly(Path path) {

        try {

            Files.deleteIfExists(path);

        } catch (IOException ignored) {
            // Nothing more can be done.
        }
    }


    private static String sanitize(String original) {

        String name = original == null ? "" : original;

        name = name.substring(
                Math.max(
                        name.lastIndexOf('/'),
                        name.lastIndexOf('\\')
                ) + 1
        );

        name = name.replaceAll(
                "[^A-Za-z0-9._ -]",
                "_"
        ).trim();

        name = trim(name, 120);

        return name.isEmpty() ? "file" : name;
    }


    private static String trim(String value, int max) {

        return value.length() > max
                ? value.substring(0, max)
                : value;
    }

}