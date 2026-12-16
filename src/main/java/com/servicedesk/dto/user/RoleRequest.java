package com.servicedesk.dto.user;

import com.servicedesk.enums.Role;
import jakarta.validation.constraints.NotNull;

public record RoleRequest(@NotNull Role role) {}
