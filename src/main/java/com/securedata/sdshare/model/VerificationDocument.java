package com.securedata.sdshare.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.Locale;

/** One uploaded document. It is encrypted with the public key of the reviewing administrator. */
@Entity
@Table(name = "verification_documents")
public class VerificationDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "request_id", nullable = false)
    private VerificationRequest request;

    /** The administrator whose private key is needed to open this document. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "encrypted_for_id", nullable = false)
    private User encryptedFor;

    @Column(nullable = false, length = 150)
    private String originalName;

    @Column(nullable = false)
    private long sizeBytes;

    @Column(nullable = false, length = 60)
    private String storedName;

    @Column(nullable = false, length = 600)
    private String capsuleHex;

    @Column(nullable = false, length = 64)
    private String cipherSha256;

    @Column(nullable = false)
    private LocalDateTime uploadedAt = LocalDateTime.now();

    public VerificationDocument() {
    }

    public VerificationDocument(VerificationRequest request, User encryptedFor, String originalName, long sizeBytes,
                                String storedName, String capsuleHex, String cipherSha256) {
        this.request = request;
        this.encryptedFor = encryptedFor;
        this.originalName = originalName;
        this.sizeBytes = sizeBytes;
        this.storedName = storedName;
        this.capsuleHex = capsuleHex;
        this.cipherSha256 = cipherSha256;
    }

    public Long getId() { return id; }
    public VerificationRequest getRequest() { return request; }
    public User getEncryptedFor() { return encryptedFor; }
    public String getOriginalName() { return originalName; }
    public long getSizeBytes() { return sizeBytes; }
    public String getStoredName() { return storedName; }
    public String getCapsuleHex() { return capsuleHex; }
    public String getCipherSha256() { return cipherSha256; }
    public LocalDateTime getUploadedAt() { return uploadedAt; }

    public String getExtension() {
        int dot = originalName.lastIndexOf('.');
        return dot < 0 ? "" : originalName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public boolean isImage() {
        String extension = getExtension();
        return extension.equals("png") || extension.equals("jpg") || extension.equals("jpeg");
    }
}