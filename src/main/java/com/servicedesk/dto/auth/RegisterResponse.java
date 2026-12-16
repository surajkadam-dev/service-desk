package com.servicedesk.dto.auth;

import com.servicedesk.enums.Role;

import java.time.LocalDateTime;

public record RegisterResponse(

        Long id,
        String name,
        String email,
        Role role,
        LocalDateTime createdAt

) {
}