package com.servicedesk.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import com.servicedesk.dto.registration.AuthoriseEmployeeRequest;

public record RegisterRequest(

        @NotBlank(message = "Name is required")
        @Size(max = 100, message = "Name is too long")
        String name,

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email address")
        @Size(max = 255, message = "Email is too long")
        String email,

        @NotBlank(message = "Password is required")
        @Size(
                min = 8,
                max = 72,
                message = "Password must contain 8 to 72 characters"
        )
        String password,

        @NotBlank @Size(max = 64) @Pattern(regexp = AuthoriseEmployeeRequest.ID_PATTERN)
        String employeeId,

        @NotBlank @Size(max = 128)
        String registrationCode

) {
    public RegisterRequest {
        employeeId = AuthoriseEmployeeRequest.normaliseId(employeeId);
        email = AuthoriseEmployeeRequest.normaliseEmail(email);
    }

    @Override
    public String toString() {
        return "RegisterRequest[redacted]";
    }
}
