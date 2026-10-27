package com.securedata.sdshare.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Record kept by the Proxy Re-Encryption server: one re-encryption key per (file, recipient). */
@Entity
@Table(name = "access_grants",
        uniqueConstraints = @UniqueConstraint(name = "uk_grant_file_recipient", columnNames = {"file_id", "recipient_id"}))
public class AccessGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "file_id", nullable = false)
    private StoredFile file;

    @ManyToOne(optional = false)
    @JoinColumn(name = "recipient_id", nullable = false)
    private User recipient;

    /** Re-encryption key rk (hex). Deleted (null) when access is revoked. */
    @Column(length = 600)
    private String reKeyHex;

    /** Public token X (hex) needed by the recipient. Deleted when access is revoked. */
    @Column(length = 600)
    private String tokenHex;

    @Column(nullable = false)
    private boolean active = true;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    private LocalDateTime revokedAt;

    /** Optional end of the delegation; null means the grant never expires. */
    private LocalDateTime expiresAt;

    public AccessGrant() {
    }

    public AccessGrant(StoredFile file, User recipient) {
        this.file = file;
        this.recipient = recipient;
    }

    public Long getId() { return id; }
    public StoredFile getFile() { return file; }
    public void setFile(StoredFile file) { this.file = file; }
    public User getRecipient() { return recipient; }
    public void setRecipient(User recipient) { this.recipient = recipient; }
    public String getReKeyHex() { return reKeyHex; }
    public void setReKeyHex(String reKeyHex) { this.reKeyHex = reKeyHex; }
    public String getTokenHex() { return tokenHex; }
    public void setTokenHex(String tokenHex) { this.tokenHex = tokenHex; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(LocalDateTime revokedAt) { this.revokedAt = revokedAt; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
}