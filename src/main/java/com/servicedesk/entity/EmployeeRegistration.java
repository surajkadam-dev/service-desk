package com.servicedesk.entity;

import com.servicedesk.dto.registration.RegistrationSummary;
import com.servicedesk.enums.RegistrationStatus;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "employee_registrations")
public class EmployeeRegistration {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "employee_id", nullable = false, unique = true, updatable = false, length = 64)
    private String employeeId;

    @Column(nullable = false, unique = true, updatable = false, length = 255)
    private String email;

    @Column(name = "code_hash", length = 64)
    private String codeHash;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private User createdBy;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Instant updatedAt;
    @Column(nullable = false)
    private Instant expiresAt;
    private Instant usedAt;
    private Instant revokedAt;

    protected EmployeeRegistration() {}

    public EmployeeRegistration(String employeeId, String email, User admin, Instant now) {
        this.employeeId = employeeId;
        this.email = email;
        this.createdBy = admin;
        this.createdAt = now;
    }

    public Long getId() { return id; }
    public String getEmployeeId() { return employeeId; }
    public String getEmail() { return email; }

    public RegistrationStatus status(Instant now) {
        if (usedAt != null) return RegistrationStatus.REGISTERED;
        if (revokedAt != null) return RegistrationStatus.REVOKED;
        return expiresAt.isAfter(now) ? RegistrationStatus.PENDING : RegistrationStatus.EXPIRED;
    }

    public RegistrationSummary summary(Instant now) {
        return new RegistrationSummary(id, employeeId, email, status(now), createdAt,
                expiresAt, usedAt, revokedAt);
    }

    private void requireUnused() {
        if (usedAt != null || revokedAt != null) throw new IllegalStateException();
    }

    public void issue(String hash, Instant now, Instant expiry) {
        requireUnused();
        codeHash = hash;
        updatedAt = now;
        expiresAt = expiry;
    }

    public boolean matchesHash(String candidateHash) {
        return codeHash != null && java.security.MessageDigest.isEqual(
                codeHash.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                candidateHash.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }

    public void revoke(Instant now) {
        requireUnused();
        revokedAt = updatedAt = now;
        codeHash = null;
    }

    public void consume(Instant now) {
        if (status(now) != RegistrationStatus.PENDING) throw new IllegalStateException();
        usedAt = updatedAt = now;
        codeHash = null;
    }
}
