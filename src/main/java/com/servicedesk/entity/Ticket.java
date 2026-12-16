package com.servicedesk.entity;

import com.servicedesk.dto.ticket.TicketData;
import com.servicedesk.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import org.springframework.security.access.AccessDeniedException;

@Entity
@Table(name="tickets")
public class Ticket {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Column(nullable=false, length=150)
    private String title;
    @Column(nullable=false, length=4000)
    private String description;
    @Enumerated(EnumType.STRING) @Column(nullable=false)
    private TicketPriority priority;
    @Enumerated(EnumType.STRING) @Column(nullable=false)
    private TicketStatus status = TicketStatus.OPEN;
    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    private User createdBy;
    @ManyToOne(fetch=FetchType.LAZY)
    private User assignedTo;
    @Column(length=4000)
    private String resolution;
    @Column(nullable=false, updatable=false)
    private Instant createdAt = Instant.now();
    @Column(nullable=false)
    private Instant updatedAt = createdAt;
    private Instant resolvedAt;
    @Version
    private long version;

    protected Ticket() {}

    public Ticket(User creator, TicketData.Create input) {
        createdBy = creator;
        title = input.title().strip();
        description = input.description().strip();
        priority = input.priority();
    }

    public void assignEngineer(User engineer) {
        if (engineer.getRole() != Role.ENGINEER) throw new IllegalStateException("Engineer required");
        transition(TicketStatus.OPEN, TicketStatus.ASSIGNED);
        assignedTo = engineer;
    }

    public void startWork(long actor) {
        requireAssignee(actor);
        transition(TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS);
    }

    public void resolve(long actor, String text) {
        requireAssignee(actor);
        if (text == null || text.isBlank()) throw new IllegalArgumentException();
        transition(TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED);
        resolution = text.strip();
        resolvedAt = updatedAt;
    }

    private void transition(TicketStatus expected, TicketStatus next) {
        if (status != expected) throw new IllegalStateException("Invalid transition");
        status = next;
        updatedAt = Instant.now();
    }

    private void requireAssignee(long actor) {
        if (assignedTo == null || assignedTo.getId() != actor) throw new AccessDeniedException("Forbidden");
    }

    public void checkRead(User actor) {
        if (actor.getRole() == Role.ADMIN || createdBy.getId().equals(actor.getId())) return;
        if (actor.getRole() != Role.ENGINEER) throw new AccessDeniedException("Forbidden");
        requireAssignee(actor.getId());
    }

    public TicketData data() {
        return new TicketData(id, title, description, priority, status, createdBy.getId(),
                assignedTo == null ? null : assignedTo.getId(), resolution,
                createdAt, updatedAt, resolvedAt, version);
    }
}
