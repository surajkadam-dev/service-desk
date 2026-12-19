package com.servicedesk.dto.registration;

import com.servicedesk.enums.RegistrationStatus;
import java.time.Instant;

public record RegistrationCodeResponse(Long id, String employeeId, String email,
        String registrationCode, RegistrationStatus status, Instant expiresAt) {
    @Override
    public String toString() {
        return "RegistrationCodeResponse[redacted]";
    }
}
