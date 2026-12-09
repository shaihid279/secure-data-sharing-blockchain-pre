package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.ChunkedAesGcm;
import com.securedata.sdshare.crypto.PreCrypto;
import com.securedata.sdshare.model.DataCategory;
import com.securedata.sdshare.model.OrganizationType;
import com.securedata.sdshare.model.RequestStatus;
import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.model.VerificationDocument;
import com.securedata.sdshare.model.VerificationRequest;
import com.securedata.sdshare.repository.UserRepository;
import com.securedata.sdshare.repository.VerificationDocumentRepository;
import com.securedata.sdshare.repository.VerificationRequestRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Blue tick workflow. A user submits proof of his organization (ID card, letters, certificates). The documents
 * are encrypted with the public key of the reviewing administrator, so only that administrator can open them.
 * After the review the decision is written to the blockchain.
 */
@Service
public class VerificationService {

    public static final int MAX_DOCUMENTS = 5;
    private static final long MAX_DOCUMENT_BYTES = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "png", "jpg", "jpeg");

    /** A file chosen by the user. The source can be opened more than once. */
    public record Upload(String name, long size, FileService.ContentSource source) {
    }

    private final VerificationRequestRepository requests;
    private final VerificationDocumentRepository documents;
    private final UserRepository users;
    private final BlockchainService chain;
    private final NotificationService notifications;
    private final DataValidator validator;
    private final Path directory;
    private final String adminEmail;

    public VerificationService(VerificationRequestRepository requests, VerificationDocumentRepository documents,
                               UserRepository users, BlockchainService chain, NotificationService notifications,
                               DataValidator validator,
                               @Value("${app.storage.dir}") String storageDir,
                               @Value("${app.admin.email}") String adminEmail) {
        this.requests = requests;
        this.documents = documents;
        this.users = users;
        this.chain = chain;
        this.notifications = notifications;
        this.validator = validator;
        this.directory = Paths.get(storageDir).toAbsolutePath().normalize().resolve("verification");
        this.adminEmail = adminEmail;
    }

    // ---------------------------------------------------------------- user side

    @Transactional
    public VerificationRequest submit(User user, String typeCode, String organization, String designation,
                                      String note, List<Upload> uploads) {
        if (user.getRole() == Role.ADMIN) {
            throw new IllegalStateException("Administrators do not need verification.");
        }
        if (user.isVerified()) {
            throw new IllegalStateException("Your account is already verified.");
        }
        if (requests.existsByUserAndStatus(user, RequestStatus.PENDING)) {
            throw new IllegalStateException("You already have a verification request that is waiting for review.");
        }
        OrganizationType type = OrganizationType.parse(typeCode);
        String org = required(organization, 150, "Organization name");
        String position = required(designation, 100, "Your designation");
        String comment = note == null || note.isBlank() ? null : cut(note.trim(), 500);
        if (uploads.isEmpty()) {
            throw new IllegalArgumentException("Please attach at least one document.");
        }
        if (uploads.size() > MAX_DOCUMENTS) {
            throw new IllegalArgumentException("You can attach at most " + MAX_DOCUMENTS + " documents.");
        }
        List<String> names = new ArrayList<>();
        for (Upload upload : uploads) {
            names.add(checkDocument(upload));
        }
        User reviewer = users.findByEmailIgnoreCase(adminEmail)
                .filter(u -> u.getRole() == Role.ADMIN && u.isEnabled())
                .orElseThrow(() -> new IllegalStateException("No administrator is available to review requests right now."));

        VerificationRequest request = requests.save(new VerificationRequest(user, type, org, position, comment));
        List<Path> written = new ArrayList<>();
        try {
            Files.createDirectories(directory);
            for (int i = 0; i < uploads.size(); i++) {
                documents.save(storeDocument(request, reviewer, names.get(i), uploads.get(i), written));
            }
        } catch (IOException | RuntimeException e) {
            written.forEach(VerificationService::deleteQuietly);
            if (e instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("The documents could not be saved.", e);
        }

        chain.record(TxType.VERIFICATION_REQUESTED, null, user.getId(), user.getEmail(), null,
                "Blue tick requested: " + type.getBadge() + ", " + org + " (" + uploads.size() + " documents)");
        for (User admin : users.findByRoleAndEnabledTrueOrderByFullNameAsc(Role.ADMIN)) {
            notifications.notify(admin, user.getFullName() + " requested blue tick verification.", "/admin/verification");
        }
        return request;
    }

    public VerificationRequest latestFor(User user) {
        return requests.findByUserOrderBySubmittedAtDesc(user).stream().findFirst().orElse(null);
    }

    // ---------------------------------------------------------------- administrator side

    public List<VerificationRequest> pending() {
        return requests.findByStatusOrderBySubmittedAtAsc(RequestStatus.PENDING);
    }

    public List<VerificationRequest> recentDecisions() {
        return requests.findTop20ByStatusNotOrderByReviewedAtDesc(RequestStatus.PENDING);
    }

    public long pendingCount() {
        return requests.countByStatus(RequestStatus.PENDING);
    }

    public List<User> verifiedUsers() {
        return users.findByVerifiedTrueOrderByVerifiedAtDesc();
    }

    public VerificationRequest get(Long id) {
        return requests.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Verification request not found."));
    }

    public List<VerificationDocument> documentsOf(VerificationRequest request) {
        return documents.findByRequestOrderByIdAsc(request);
    }

    public VerificationDocument document(Long id) {
        return documents.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found."));
    }

    @Transactional
    public void approve(User admin, Long requestId, String note) {
        VerificationRequest request = pendingRequest(requestId);
        User user = request.getUser();
        request.setStatus(RequestStatus.APPROVED);
        request.setReviewedAt(LocalDateTime.now());
        request.setReviewedBy(admin);
        request.setReviewNote(note == null || note.isBlank() ? null : cut(note.trim(), 500));
        user.setVerified(true);
        user.setVerifiedOrganization(request.getOrganization());
        user.setVerifiedType(request.getOrganizationType().getBadge());
        user.setVerifiedAt(LocalDateTime.now());
        users.save(user);
        requests.save(request);
        chain.record(TxType.VERIFICATION_APPROVED, null, admin.getId(), admin.getEmail(), user.getEmail(),
                "Blue tick granted: " + request.getOrganizationType().getBadge() + ", " + request.getOrganization());
        notifications.notify(user, "Your account is verified. The blue tick now appears next to your name.", "/profile");
    }

    @Transactional
    public void reject(User admin, Long requestId, String reason) {
        VerificationRequest request = pendingRequest(requestId);
        String why = required(reason, 500, "A reason");
        request.setStatus(RequestStatus.REJECTED);
        request.setReviewedAt(LocalDateTime.now());
        request.setReviewedBy(admin);
        request.setReviewNote(why);
        requests.save(request);
        chain.record(TxType.VERIFICATION_REJECTED, null, admin.getId(), admin.getEmail(), request.getUser().getEmail(),
                "Verification rejected: " + why);
        notifications.notify(request.getUser(), "Your verification request was rejected: " + why
                + " You can submit a new request with better documents.", "/verification");
    }

    @Transactional
    public void removeTick(User admin, Long userId, String reason) {
        User user = users.findById(userId).orElseThrow(() -> new IllegalArgumentException("User not found."));
        if (!user.isVerified()) {
            throw new IllegalStateException("This user does not have a blue tick.");
        }
        String why = required(reason, 400, "A reason");
        user.setVerified(false);
        user.setVerifiedOrganization(null);
        user.setVerifiedType(null);
        user.setVerifiedAt(null);
        users.save(user);
        chain.record(TxType.VERIFICATION_REJECTED, null, admin.getId(), admin.getEmail(), user.getEmail(),
                "Blue tick removed: " + why);
        notifications.notify(user, "Your blue tick was removed: " + why, "/verification");
    }

    /** Only the administrator whose public key was used can open a document. Also checks the stored hash. */
    public byte[] documentKey(User admin, VerificationDocument doc, BigInteger adminSecret) {
        if (!doc.getEncryptedFor().getId().equals(admin.getId())) {
            throw new IllegalStateException("This document was encrypted for another administrator and cannot be opened with your key.");
        }
        try {
            if (!hashOf(pathOf(doc)).equals(doc.getCipherSha256())) {
                throw new IllegalStateException("Integrity check failed: the stored document was modified.");
            }
        } catch (IOException e) {
            throw new IllegalStateException("The encrypted document is missing from storage.", e);
        }
        return PreCrypto.decapsulateOwner(PreCrypto.fromHex(doc.getCapsuleHex()), adminSecret);
    }

    public void writeDocument(VerificationDocument doc, byte[] key, OutputStream out) throws IOException {
        ChunkedAesGcm.decryptRange(pathOf(doc), key, doc.getStoredName().getBytes(StandardCharsets.UTF_8),
                0, doc.getSizeBytes() - 1, out);
    }

    // ---------------------------------------------------------------- helpers

    private VerificationRequest pendingRequest(Long id) {
        VerificationRequest request = get(id);
        if (request.getStatus() != RequestStatus.PENDING) {
            throw new IllegalStateException("This request has already been reviewed.");
        }
        return request;
    }

    private String checkDocument(Upload upload) {
        String name = sanitize(upload.name());
        String extension = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("'" + name + "' cannot be used. Upload PDF, PNG or JPG files only.");
        }
        if (upload.size() <= 0 || upload.size() > MAX_DOCUMENT_BYTES) {
            throw new IllegalArgumentException("'" + name + "' must be between 1 byte and 10 MB.");
        }
        byte[] prefix;
        try (InputStream in = upload.source().open()) {
            prefix = in.readNBytes(64);
        } catch (IOException e) {
            throw new IllegalStateException("The file '" + name + "' could not be read.", e);
        }
        DataCategory section = extension.equals("pdf") ? DataCategory.DOCUMENT : DataCategory.IMAGE;
        DataValidator.Result result = validator.validate(name, upload.size(), prefix, section);
        if (!result.ok()) {
            throw new IllegalArgumentException(result.message());
        }
        return name;
    }

    private VerificationDocument storeDocument(VerificationRequest request, User reviewer, String name, Upload upload,
                                               List<Path> written) throws IOException {
        PreCrypto.Encapsulation enc = PreCrypto.encapsulate(PreCrypto.fromHex(reviewer.getPublicKeyHex()));
        String storedName = UUID.randomUUID() + ".enc";
        Path target = directory.resolve(storedName).normalize();
        written.add(target);
        long plainLength;
        String hash;
        try (InputStream in = upload.source().open()) {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            try (OutputStream out = new DigestOutputStream(new BufferedOutputStream(Files.newOutputStream(target)), sha)) {
                plainLength = ChunkedAesGcm.encrypt(enc.key(), storedName.getBytes(StandardCharsets.UTF_8), in, out);
            }
            hash = HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
        return new VerificationDocument(request, reviewer, name, plainLength, storedName,
                PreCrypto.toHex(enc.capsule()), hash);
    }

    private Path pathOf(VerificationDocument doc) {
        return directory.resolve(doc.getStoredName()).normalize();
    }

    private static String hashOf(Path path) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(path))) {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                sha.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // nothing more can be done
        }
    }

    private static String required(String value, int max, String field) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(field + " is required.");
        }
        return cut(trimmed, max);
    }

    private static String cut(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }

    private static String sanitize(String original) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        name = cut(name, 120);
        return name.isEmpty() ? "document" : name;
    }
}