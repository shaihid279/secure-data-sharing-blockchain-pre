package com.securedata.sdshare.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** A user who is blocked by one data owner. It stays until that owner unblocks the user. */
@Entity
@Table(name = "owner_blocks",
        uniqueConstraints = @UniqueConstraint(name = "uk_owner_blocked", columnNames = {"owner_id", "blocked_user_id"}))
public class OwnerBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @ManyToOne(optional = false)
    @JoinColumn(name = "blocked_user_id", nullable = false)
    private User blockedUser;

    @Column(length = 250)
    private String reason;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public OwnerBlock() {
    }

    public OwnerBlock(User owner, User blockedUser, String reason) {
        this.owner = owner;
        this.blockedUser = blockedUser;
        this.reason = reason;
    }

    public Long getId() { return id; }
    public User getOwner() { return owner; }
    public User getBlockedUser() { return blockedUser; }
    public String getReason() { return reason; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}