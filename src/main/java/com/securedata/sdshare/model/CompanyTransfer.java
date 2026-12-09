package com.securedata.sdshare.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * A file that travels from one company to another:
 * employee -> head of the sending company (confirms) -> head of the receiving company -> employee of that company.
 * Files are referenced by id only, so a transfer stays readable even after a file is deleted.
 */
@Entity
@Table(name = "company_transfers")
public class CompanyTransfer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long fileId;

    @Column(nullable = false, length = 150)
    private String fileName;

    @Column(nullable = false, length = 60)
    private String fileCategory;

    private long fileSize;

    @ManyToOne(optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private User sender;

    @ManyToOne(optional = false)
    @JoinColumn(name = "sender_company_id", nullable = false)
    private Company senderCompany;

    @ManyToOne(optional = false)
    @JoinColumn(name = "recipient_company_id", nullable = false)
    private Company recipientCompany;

    @ManyToOne(optional = false)
    @JoinColumn(name = "recipient_head_id", nullable = false)
    private User recipientHead;

    @Column(length = 100)
    private String targetDepartment;

    @Column(length = 300)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TransferStatus status = TransferStatus.PENDING_SENDER_HEAD;

    @Column(nullable = false)
    private LocalDateTime proposedAt = LocalDateTime.now();

    private LocalDateTime confirmedAt;

    /** The copy that was delivered into the account of the receiving head. */
    private Long receivedFileId;

    /** The copy that the receiving head forwarded to one of his employees. */
    private Long forwardedFileId;

    @ManyToOne
    @JoinColumn(name = "forwarded_to_id")
    private User forwardedTo;

    @Column(length = 300)
    private String decisionNote;

    public CompanyTransfer() {
    }

    public CompanyTransfer(StoredFile file, User sender, Company senderCompany, Company recipientCompany,
                           User recipientHead, String targetDepartment, String message) {
        this.fileId = file.getId();
        this.fileName = file.getOriginalName();
        this.fileCategory = file.getCategory();
        this.fileSize = file.getSizeBytes();
        this.sender = sender;
        this.senderCompany = senderCompany;
        this.recipientCompany = recipientCompany;
        this.recipientHead = recipientHead;
        this.targetDepartment = targetDepartment;
        this.message = message;
    }

    public Long getId() { return id; }
    public Long getFileId() { return fileId; }
    public String getFileName() { return fileName; }
    public String getFileCategory() { return fileCategory; }
    public String getFileCategoryLabel() { return DataCategory.fromStored(fileCategory).getLabel(); }
    public long getFileSize() { return fileSize; }
    public User getSender() { return sender; }
    public Company getSenderCompany() { return senderCompany; }
    public Company getRecipientCompany() { return recipientCompany; }
    public User getRecipientHead() { return recipientHead; }
    public String getTargetDepartment() { return targetDepartment; }
    public String getMessage() { return message; }
    public TransferStatus getStatus() { return status; }
    public void setStatus(TransferStatus status) { this.status = status; }
    public LocalDateTime getProposedAt() { return proposedAt; }
    public LocalDateTime getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(LocalDateTime confirmedAt) { this.confirmedAt = confirmedAt; }
    public Long getReceivedFileId() { return receivedFileId; }
    public void setReceivedFileId(Long receivedFileId) { this.receivedFileId = receivedFileId; }
    public Long getForwardedFileId() { return forwardedFileId; }
    public void setForwardedFileId(Long forwardedFileId) { this.forwardedFileId = forwardedFileId; }
    public User getForwardedTo() { return forwardedTo; }
    public void setForwardedTo(User forwardedTo) { this.forwardedTo = forwardedTo; }
    public String getDecisionNote() { return decisionNote; }
    public void setDecisionNote(String decisionNote) { this.decisionNote = decisionNote; }
}