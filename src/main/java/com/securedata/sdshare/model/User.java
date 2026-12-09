package com.securedata.sdshare.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "users", uniqueConstraints = @UniqueConstraint(name = "uk_users_email", columnNames = "email"))
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String fullName;

    @Column(nullable = false, length = 150)
    private String email;

    @Column(length = 120)
    private String organization;

    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Role role;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(nullable = false)
    private int failedAttempts;

    @Column(nullable = false)
    private long lockUntilMillis;

    /** PRE public key (hex). */
    @Column(nullable = false, length = 600)
    private String publicKeyHex;

    /** PRE secret key, encrypted with a key derived from the user's password. */
    @Column(nullable = false, length = 1000)
    private String wrappedSecret;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /** True when an administrator has verified the user's organization (blue tick). */
    @Column(nullable = false)
    private boolean verified;

    @Column(length = 150)
    private String verifiedOrganization;

    /** Short label such as "Government" or "Large company". */
    @Column(length = 60)
    private String verifiedType;

    private LocalDateTime verifiedAt;

    /** The company of a company head or employee. Null for individual accounts. */
    @ManyToOne
    @JoinColumn(name = "company_id")
    private Company company;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private CompanyRole companyRole;

    /** Department (section) of an employee, for example "Finance". */
    @Column(length = 100)
    private String department;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getOrganization() { return organization; }
    public void setOrganization(String organization) { this.organization = organization; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int getFailedAttempts() { return failedAttempts; }
    public void setFailedAttempts(int failedAttempts) { this.failedAttempts = failedAttempts; }
    public long getLockUntilMillis() { return lockUntilMillis; }
    public void setLockUntilMillis(long lockUntilMillis) { this.lockUntilMillis = lockUntilMillis; }
    public String getPublicKeyHex() { return publicKeyHex; }
    public void setPublicKeyHex(String publicKeyHex) { this.publicKeyHex = publicKeyHex; }
    public String getWrappedSecret() { return wrappedSecret; }
    public void setWrappedSecret(String wrappedSecret) { this.wrappedSecret = wrappedSecret; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public boolean isVerified() { return verified; }
    public void setVerified(boolean verified) { this.verified = verified; }
    public String getVerifiedOrganization() { return verifiedOrganization; }
    public void setVerifiedOrganization(String verifiedOrganization) { this.verifiedOrganization = verifiedOrganization; }
    public String getVerifiedType() { return verifiedType; }
    public void setVerifiedType(String verifiedType) { this.verifiedType = verifiedType; }
    public LocalDateTime getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(LocalDateTime verifiedAt) { this.verifiedAt = verifiedAt; }

    public Company getCompany() { return company; }
    public void setCompany(Company company) { this.company = company; }
    public CompanyRole getCompanyRole() { return companyRole; }
    public void setCompanyRole(CompanyRole companyRole) { this.companyRole = companyRole; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }

    public boolean isCompanyMember() { return company != null && companyRole != null; }
    public boolean isCompanyHead() { return isCompanyMember() && companyRole == CompanyRole.HEAD; }
    public boolean isEmployee() { return isCompanyMember() && companyRole == CompanyRole.EMPLOYEE; }

    /** Tooltip text of the blue tick. */
    public String getVerifiedTitle() {
        return "Verified " + (verifiedType == null ? "organization" : verifiedType.toLowerCase())
                + (verifiedOrganization == null ? "" : ": " + verifiedOrganization);
    }
}