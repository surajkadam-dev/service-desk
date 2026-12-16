package com.servicedesk.dto.auth;

import jakarta.validation.constraints.*;

public record Login(@NotBlank @Email @Size(max=255) String email,
                    @NotBlank @Size(max=72) String password) {
    @Override
    public String toString() { return "Login[REDACTED]"; }

    public record Token(String accessToken, long expiresIn) {}
}
