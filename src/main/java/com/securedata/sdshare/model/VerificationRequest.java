package com.securedata.sdshare.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** A request for the blue tick, with the organization details. The documents are stored separately and encrypted. */
@Entity
@Table(name = "verification_requests")
public class VerificationRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrganizationType organizationType;

    @Column(nullable = false, length = 150)
    private String organization;

    @Column(nullable = false, length = 100)
    private String designation;

    @Column(length = 500)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RequestStatus status = RequestStatus.PENDING;

    @Column(nullable = false)
    private LocalDateTime submittedAt = LocalDateTime.now();

    private LocalDateTime reviewedAt;

    @ManyToOne
    @JoinColumn(name = "reviewed_by_id")
    private User reviewedBy;

    @Column(length = 500)
    private String reviewNote;

    public VerificationRequest() {
    }

    public VerificationRequest(User user, OrganizationType organizationType, String organization,
                               String designation, String note) {
        this.user = user;
        this.organizationType = organizationType;
        this.organization = organization;
        this.designation = designation;
        this.note = note;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public OrganizationType getOrganizationType() { return organizationType; }
    public String getOrganization() { return organization; }
    public String getDesignation() { return designation; }
    public String getNote() { return note; }
    public RequestStatus getStatus() { return status; }
    public void setStatus(RequestStatus status) { this.status = status; }
    public LocalDateTime getSubmittedAt() { return submittedAt; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
    public User getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(User reviewedBy) { this.reviewedBy = reviewedBy; }
    public String getReviewNote() { return reviewNote; }
    public void setReviewNote(String reviewNote) { this.reviewNote = reviewNote; }
}