package com.securedata.sdshare.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "stored_files")
public class StoredFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(nullable = false, length = 150)
    private String originalName;

    /** The code of a {@link DataCategory}. Older files may contain a free-text label. */
    @Column(nullable = false, length = 60)
    private String category;

    @Column(length = 255)
    private String description;

    /** Size of the original (plaintext) file in bytes. */
    @Column(nullable = false)
    private long sizeBytes;

    /** Random file name used inside the encrypted storage folder. */
    @Column(nullable = false, length = 60)
    private String storedName;

    /** PRE capsule Z = g^r (hex). It is useless without the owner's or a delegated key. */
    @Column(nullable = false, length = 600)
    private String capsuleHex;

    @Column(nullable = false, length = 64)
    private String cipherSha256;

    /** "CHUNKED1" for streaming encryption (all new files). Null for older single-block files. */
    @Column(length = 12)
    private String encryptionFormat;

    /** True for confidential copies (company transfers). They never appear in the public file catalog. */
    @Column(nullable = false)
    private boolean unlisted;

    @Column(nullable = false)
    private LocalDateTime uploadedAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public User getOwner() { return owner; }
    public void setOwner(User owner) { this.owner = owner; }
    public String getOriginalName() { return originalName; }
    public void setOriginalName(String originalName) { this.originalName = originalName; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public long getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(long sizeBytes) { this.sizeBytes = sizeBytes; }
    public String getStoredName() { return storedName; }
    public void setStoredName(String storedName) { this.storedName = storedName; }
    public String getCapsuleHex() { return capsuleHex; }
    public void setCapsuleHex(String capsuleHex) { this.capsuleHex = capsuleHex; }
    public String getCipherSha256() { return cipherSha256; }
    public void setCipherSha256(String cipherSha256) { this.cipherSha256 = cipherSha256; }
    public String getEncryptionFormat() { return encryptionFormat; }
    public void setEncryptionFormat(String encryptionFormat) { this.encryptionFormat = encryptionFormat; }
    public boolean isUnlisted() { return unlisted; }
    public void setUnlisted(boolean unlisted) { this.unlisted = unlisted; }
    public LocalDateTime getUploadedAt() { return uploadedAt; }
    public void setUploadedAt(LocalDateTime uploadedAt) { this.uploadedAt = uploadedAt; }

    public DataCategory getCategoryEnum() { return DataCategory.fromStored(category); }
    public String getCategoryLabel() { return getCategoryEnum().getLabel(); }
    public boolean isStreamable() { return getCategoryEnum().isStreamable(); }
    public boolean isVideo() { return getCategoryEnum().getKind() == DataCategory.Kind.VIDEO; }
}