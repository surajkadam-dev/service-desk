package com.servicedesk.dto.registration;

import jakarta.validation.constraints.*;
import java.util.Locale;

public record AuthoriseEmployeeRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = AuthoriseEmployeeRequest.ID_PATTERN) String employeeId,
        @NotBlank @Email @Size(max = 255) String email) {

    public static final String ID_PATTERN = "[A-Za-z0-9][A-Za-z0-9._/-]*";

    public AuthoriseEmployeeRequest {
        employeeId = normaliseId(employeeId);
        email = normaliseEmail(email);
    }

    public static String normaliseId(String value) {
        if (value == null) return null;
        String id = value.strip();
        // Validate the original alphabet before case conversion can expand characters.
        return id.matches(ID_PATTERN) ? id.toUpperCase(Locale.ROOT) : id;
    }

    public static String normaliseEmail(String value) {
        return value == null ? null : value.strip().toLowerCase(Locale.ROOT);
    }
}
