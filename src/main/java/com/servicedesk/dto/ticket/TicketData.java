package com.servicedesk.dto.ticket;

import com.servicedesk.enums.*;
import jakarta.validation.constraints.*;
import java.time.Instant;

public record TicketData(Long id, String title, String description, TicketPriority priority,
                         TicketStatus status, Long createdBy, Long assignedTo, String resolution,
                         Instant createdAt, Instant updatedAt, Instant resolvedAt, long version) {
    public record Create(@NotBlank @Size(max=150) String title,
                         @NotBlank @Size(max=4000) String description,
                         @NotNull TicketPriority priority) {}
    public record Assign(@NotNull @Positive Long engineerId) {}
    public record Resolve(@NotBlank @Size(max=4000) String resolution) {}
}
