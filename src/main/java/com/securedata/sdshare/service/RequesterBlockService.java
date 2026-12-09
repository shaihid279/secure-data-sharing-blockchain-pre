package com.securedata.sdshare.service;

import com.securedata.sdshare.model.AccessRequest;
import com.securedata.sdshare.model.AlertType;
import com.securedata.sdshare.model.OwnerBlock;
import com.securedata.sdshare.model.RequestStatus;
import com.securedata.sdshare.model.Severity;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.AccessRequestRepository;
import com.securedata.sdshare.repository.OwnerBlockRepository;
import com.securedata.sdshare.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Per-owner blocking of users who keep sending access requests. A block lasts until the owner removes it. */
@Service
public class RequesterBlockService {

    private final OwnerBlockRepository blocks;
    private final AccessRequestRepository requests;
    private final UserRepository users;
    private final BlockchainService chain;
    private final NotificationService notifications;
    private final SecurityAlertService alerts;

    public RequesterBlockService(OwnerBlockRepository blocks, AccessRequestRepository requests, UserRepository users,
                                 BlockchainService chain, NotificationService notifications,
                                 SecurityAlertService alerts) {
        this.blocks = blocks;
        this.requests = requests;
        this.users = users;
        this.chain = chain;
        this.notifications = notifications;
        this.alerts = alerts;
    }

    public boolean isBlocked(User owner, User requester) {
        return blocks.existsByOwnerAndBlockedUser(owner, requester);
    }

    /** Ids of the owners who have blocked this user. */
    public Set<Long> ownersWhoBlocked(User requester) {
        return blocks.findByBlockedUser(requester).stream()
                .map(b -> b.getOwner().getId()).collect(Collectors.toSet());
    }

    public List<OwnerBlock> blockedBy(User owner) {
        return blocks.findByOwnerOrderByCreatedAtDesc(owner);
    }

    /** Runs in its own transaction so the block is kept even if the caller rejects the request. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void block(User owner, User requester, String reason) {
        if (blocks.existsByOwnerAndBlockedUser(owner, requester)) {
            return;
        }
        blocks.save(new OwnerBlock(owner, requester, reason));
        for (AccessRequest pending : requests.findByRequesterAndFileOwnerAndStatus(requester, owner, RequestStatus.PENDING)) {
            pending.setStatus(RequestStatus.REJECTED);
            pending.setDecidedAt(LocalDateTime.now());
            requests.save(pending);
        }
        chain.record(TxType.USER_BLOCKED, null, owner.getId(), owner.getEmail(), requester.getEmail(),
                "Requester blocked automatically: " + reason);
        alerts.record(null, AlertType.REQUESTER_BLOCKED, Severity.WARNING, requester.getEmail(), owner.getId(),
                requester.getFullName() + " was blocked (" + reason + ")");
        notifications.notify(owner, requester.getFullName()
                        + " was blocked automatically after repeated access requests. You can unblock them in Blocked Users.",
                "/owner/blocked");
        notifications.notify(requester, "You have been blocked by " + owner.getFullName()
                        + " because of repeated access requests. They must unblock you before you can request their data again.",
                "/user/catalog");
    }

    @Transactional
    public void unblock(User owner, Long blockedUserId) {
        User blocked = users.findById(blockedUserId)
                .orElseThrow(() -> new IllegalArgumentException("User not found."));
        if (!blocks.existsByOwnerAndBlockedUser(owner, blocked)) {
            throw new IllegalArgumentException("This user is not blocked.");
        }
        blocks.deleteByOwnerAndBlockedUser(owner, blocked);
        chain.record(TxType.USER_UNBLOCKED, null, owner.getId(), owner.getEmail(), blocked.getEmail(),
                "Requester unblocked by the data owner");
        notifications.notify(blocked, owner.getFullName()
                + " has unblocked you. You can request access to their data again.", "/user/catalog");
    }
}