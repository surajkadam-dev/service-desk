package com.servicedesk.dto.ticket;

import com.servicedesk.enums.*;
import jakarta.validation.constraints.*;
import java.time.Instant;

public record TicketData(Long id, String title, String description, TicketPriority priority,
                         TicketStatus status, Long createdBy, Long assignedTo, String resolution,
                         Instant createdAt, Instant updatedAt, Instant resolvedAt, long version,
                         String number, String category, Long departmentId, Long assetId, String reason,
                         Instant assignedAt, Instant firstResponse, Instant responseDue, Instant resolutionDue, Instant closedAt,String holdReason,String cancellationReason,String reopenReason) {
    public record Create(@NotBlank @Size(max=150) String title,
                         @NotBlank @Size(max=4000) String description,
                         @NotNull TicketPriority priority, @Pattern(regexp="[A-Z][A-Z0-9_]{0,49}") String category, @Positive Long assetId) {
        public Create(String title,String description,TicketPriority priority) {
            this(title,description,priority,Category.OTHER.name(),null);
        }
    }
    public record Assign(@NotNull @Positive Long engineerId) {}
    public record Resolve(@NotBlank @Size(max=4000) String resolution) {}
}
