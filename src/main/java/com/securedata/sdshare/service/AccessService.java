package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.PreCrypto;
import com.securedata.sdshare.model.*;
import com.securedata.sdshare.repository.AccessGrantRepository;
import com.securedata.sdshare.repository.AccessRequestRepository;
import com.securedata.sdshare.repository.StoredFileRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigInteger;
import java.time.LocalDateTime;
import java.util.List;

/** Sharing workflow: requests, grants (re-encryption keys), expiry, revocation, deletion and secure download. */
@Service
public class AccessService {

    public record Download(String fileName, byte[] data) {
    }

    private final StoredFileRepository files;
    private final AccessGrantRepository grants;
    private final AccessRequestRepository requests;
    private final BlockchainService chain;
    private final FileService fileService;
    private final ProxyReEncryptionService proxy;
    private final NotificationService notifications;

    public AccessService(StoredFileRepository files, AccessGrantRepository grants, AccessRequestRepository requests,
                         BlockchainService chain, FileService fileService, ProxyReEncryptionService proxy,
                         NotificationService notifications) {
        this.files = files;
        this.grants = grants;
        this.requests = requests;
        this.chain = chain;
        this.fileService = fileService;
        this.proxy = proxy;
        this.notifications = notifications;
    }

    /** 0 (or less) means the grant never expires. */
    public static LocalDateTime expiryFromDays(int days) {
        return days > 0 ? LocalDateTime.now().plusDays(Math.min(days, 365)) : null;
    }

    @Transactional
    public void requestAccess(User requester, Long fileId) {
        StoredFile file = fileService.get(fileId);
        if (requester.getRole() != Role.AUTHORIZED_USER) {
            throw new IllegalStateException("Only authorized users can request access.");
        }
        grants.findByFileAndRecipient(file, requester).filter(g -> g.isActive() && isDue(g)).ifPresent(this::expire);
        if (chain.hasActiveAccess(file.getId(), requester.getEmail())) {
            throw new IllegalStateException("You already have access to this file.");
        }
        if (requests.existsByFileAndRequesterAndStatus(file, requester, RequestStatus.PENDING)) {
            throw new IllegalStateException("A request for this file is already pending.");
        }
        requests.save(new AccessRequest(file, requester));
        chain.record(TxType.ACCESS_REQUESTED, file.getId(), requester.getId(), requester.getEmail(),
                file.getOwner().getEmail(), "Access requested for '" + file.getOriginalName() + "'");
        notifications.notify(file.getOwner(), requester.getFullName() + " requested access to '"
                + file.getOriginalName() + "'.", "/owner/requests");
    }

    @Transactional
    public void approve(User owner, Long requestId, BigInteger ownerSecret, int days) {
        AccessRequest request = pendingRequestOf(owner, requestId);
        grant(owner, request.getFile(), request.getRequester(), ownerSecret, expiryFromDays(days));
        request.setStatus(RequestStatus.APPROVED);
        request.setDecidedAt(LocalDateTime.now());
        requests.save(request);
    }

    @Transactional
    public void reject(User owner, Long requestId) {
        AccessRequest request = pendingRequestOf(owner, requestId);
        request.setStatus(RequestStatus.REJECTED);
        request.setDecidedAt(LocalDateTime.now());
        requests.save(request);
        chain.record(TxType.REQUEST_REJECTED, request.getFile().getId(), owner.getId(), owner.getEmail(),
                request.getRequester().getEmail(), "Request rejected for '" + request.getFile().getOriginalName() + "'");
        notifications.notify(request.getRequester(), "Your request for '" + request.getFile().getOriginalName()
                + "' was rejected.", "/user/catalog");
    }

    /** The Data Owner creates a re-encryption key from his secret key and the recipient's PUBLIC key. */
    @Transactional
    public void grant(User owner, StoredFile file, User recipient, BigInteger ownerSecret, LocalDateTime expiresAt) {
        if (!file.getOwner().getId().equals(owner.getId())) {
            throw new AccessDeniedException("You do not own this file.");
        }
        if (recipient.getRole() != Role.AUTHORIZED_USER || !recipient.isEnabled()) {
            throw new IllegalArgumentException("Files can only be shared with active authorized users.");
        }
        PreCrypto.ReKey reKey = PreCrypto.generateReKey(ownerSecret,
                PreCrypto.fromHex(recipient.getPublicKeyHex()), recipient.getEmail());
        AccessGrant grant = grants.findByFileAndRecipient(file, recipient)
                .orElseGet(() -> new AccessGrant(file, recipient));
        grant.setReKeyHex(PreCrypto.toHex(reKey.reKey()));
        grant.setTokenHex(PreCrypto.toHex(reKey.token()));
        grant.setActive(true);
        grant.setRevokedAt(null);
        grant.setCreatedAt(LocalDateTime.now());
        grant.setExpiresAt(expiresAt);
        grants.save(grant);
        chain.record(TxType.ACCESS_GRANTED, file.getId(), owner.getId(), owner.getEmail(), recipient.getEmail(),
                "Re-encryption key issued for '" + file.getOriginalName() + "'"
                        + (expiresAt == null ? "; no expiry" : "; expires " + expiresAt.toLocalDate()));
        notifications.notify(recipient, owner.getFullName() + " shared '" + file.getOriginalName()
                + "' with you.", "/user/shared");
    }

    @Transactional
    public void revoke(User owner, Long grantId) {
        AccessGrant grant = grants.findById(grantId).orElseThrow(() -> new IllegalArgumentException("Grant not found."));
        if (!grant.getFile().getOwner().getId().equals(owner.getId())) {
            throw new AccessDeniedException("You do not own this file.");
        }
        grant.setActive(false);
        grant.setReKeyHex(null);
        grant.setTokenHex(null);
        grant.setRevokedAt(LocalDateTime.now());
        grants.save(grant);
        chain.record(TxType.ACCESS_REVOKED, grant.getFile().getId(), owner.getId(), owner.getEmail(),
                grant.getRecipient().getEmail(), "Access revoked and re-encryption key deleted for '"
                        + grant.getFile().getOriginalName() + "'");
        notifications.notify(grant.getRecipient(), "Your access to '" + grant.getFile().getOriginalName()
                + "' was revoked.", "/user/catalog");
    }

    /** Deletes the encrypted file, every re-encryption key and every request. The blockchain history stays. */
    @Transactional
    public void deleteFile(User owner, Long fileId) {
        StoredFile file = fileService.getOwned(fileId, owner);
        List<AccessGrant> active = grants.findByFileOrderByCreatedAtDesc(file).stream()
                .filter(AccessGrant::isActive).toList();
        grants.deleteByFile(file);
        requests.deleteByFile(file);
        files.delete(file);
        fileService.removeCipher(file.getStoredName());
        chain.record(TxType.FILE_DELETED, file.getId(), owner.getId(), owner.getEmail(), null,
                "File '" + file.getOriginalName() + "' and all its re-encryption keys were deleted");
        for (AccessGrant g : active) {
            notifications.notify(g.getRecipient(), "'" + file.getOriginalName() + "' was deleted by its owner.",
                    "/user/catalog");
        }
    }

    @Transactional
    public int expireDueGrants() {
        List<AccessGrant> due = grants.findByActiveTrueAndExpiresAtBefore(LocalDateTime.now());
        due.forEach(this::expire);
        return due.size();
    }

    public Download download(User user, Long fileId, BigInteger secret) {
        StoredFile file = fileService.get(fileId);
        byte[] fileKey;
        if (file.getOwner().getId().equals(user.getId())) {
            fileKey = PreCrypto.decapsulateOwner(PreCrypto.fromHex(file.getCapsuleHex()), secret);
        } else {
            AccessGrant grant = grants.findByFileAndRecipient(file, user).filter(AccessGrant::isActive).orElse(null);
            if (grant != null && isDue(grant)) {
                expire(grant);
                throw new AccessDeniedException("Your access to this file has expired. Please request access again.");
            }
            if (user.getRole() != Role.AUTHORIZED_USER || grant == null
                    || !chain.hasActiveAccess(file.getId(), user.getEmail())) {
                chain.record(TxType.ACCESS_DENIED, file.getId(), user.getId(), user.getEmail(),
                        file.getOwner().getEmail(), "Unauthorized download attempt for '" + file.getOriginalName() + "'");
                throw new AccessDeniedException("You do not have permission to access this file.");
            }
            BigInteger reEncrypted = proxy.reEncrypt(PreCrypto.fromHex(file.getCapsuleHex()),
                    PreCrypto.fromHex(grant.getReKeyHex()));
            fileKey = PreCrypto.decapsulateRecipient(reEncrypted, PreCrypto.fromHex(grant.getTokenHex()),
                    secret, PreCrypto.fromHex(user.getPublicKeyHex()), user.getEmail());
        }
        byte[] plain = fileService.decrypt(file, fileKey);
        chain.record(TxType.FILE_DOWNLOADED, file.getId(), user.getId(), user.getEmail(), file.getOwner().getEmail(),
                "Decrypted download of '" + file.getOriginalName() + "'");
        return new Download(file.getOriginalName(), plain);
    }

    public List<AccessGrant> grantsOf(StoredFile file) {
        return grants.findByFileOrderByCreatedAtDesc(file);
    }

    /** Active grants that have not passed their expiry time. */
    public List<AccessGrant> activeGrantsFor(User recipient) {
        return grants.findByRecipientAndActiveTrueOrderByCreatedAtDesc(recipient).stream()
                .filter(g -> !isDue(g)).toList();
    }

    public List<AccessRequest> pendingFor(User owner) {
        return requests.findByFileOwnerAndStatusOrderByCreatedAtDesc(owner, RequestStatus.PENDING);
    }

    public List<AccessRequest> pendingBy(User requester) {
        return requests.findByRequesterAndStatus(requester, RequestStatus.PENDING);
    }

    private boolean isDue(AccessGrant grant) {
        return grant.getExpiresAt() != null && grant.getExpiresAt().isBefore(LocalDateTime.now());
    }

    private void expire(AccessGrant grant) {
        grant.setActive(false);
        grant.setReKeyHex(null);
        grant.setTokenHex(null);
        grant.setRevokedAt(LocalDateTime.now());
        grants.save(grant);
        StoredFile file = grant.getFile();
        chain.record(TxType.ACCESS_EXPIRED, file.getId(), null, "system", grant.getRecipient().getEmail(),
                "Access expired and re-encryption key deleted for '" + file.getOriginalName() + "'");
        notifications.notify(grant.getRecipient(), "Your access to '" + file.getOriginalName() + "' has expired.",
                "/user/catalog");
        notifications.notify(file.getOwner(), "Access of " + grant.getRecipient().getFullName() + " to '"
                + file.getOriginalName() + "' has expired.", "/owner/files/" + file.getId());
    }

    private AccessRequest pendingRequestOf(User owner, Long requestId) {
        AccessRequest request = requests.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Request not found."));
        if (!request.getFile().getOwner().getId().equals(owner.getId())) {
            throw new AccessDeniedException("You do not own this file.");
        }
        if (request.getStatus() != RequestStatus.PENDING) {
            throw new IllegalStateException("This request has already been processed.");
        }
        return request;
    }
}