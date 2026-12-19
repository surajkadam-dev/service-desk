package com.servicedesk.dto.registration;

import com.servicedesk.enums.RegistrationStatus;
import java.time.Instant;

public record RegistrationSummary(Long id, String employeeId, String email,
        RegistrationStatus status, Instant createdAt, Instant expiresAt,
        Instant usedAt, Instant revokedAt) {}
