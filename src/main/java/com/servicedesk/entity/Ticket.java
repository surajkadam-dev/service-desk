package com.servicedesk.entity;

import com.servicedesk.dto.ticket.TicketData;
import com.servicedesk.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import org.springframework.security.access.AccessDeniedException;

@Entity
@Table(name="tickets", indexes={
        @Index(name="ticket_queue", columnList="assigned_to_id,status"),
        @Index(name="ticket_period", columnList="created_at,priority"),
        @Index(name="deadlines", columnList="status,resolution_due")
})
public class Ticket {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Column(nullable=false, length=150)
    private String title;
    @Column(nullable=false, length=4000)
    private String description;
    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(nullable=false, length=30)
    private TicketPriority priority;
    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(nullable=false, length=30)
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
    @Column(length=50,nullable=false)
    @org.hibernate.annotations.ColumnDefault("'OTHER'")
    private String category;
    @Column(length=1000)
    private String holdReason;
    @Column(length=1000)
    private String cancellationReason;
    @Column(length=1000)
    private String reopenReason;
    @Column(name="department_id")
    private Long departmentId;
    @Column(name="asset_id")
    private Long assetId;

    // JDBC commands supply the IDs. These lazy associations describe the database foreign keys.
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="department_id", insertable=false, updatable=false)
    private Department department;
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="asset_id", insertable=false, updatable=false)
    private Asset asset;
    @Column(length=1000)
    private String reason;
    private Instant assignedAt;
    private Instant firstResponse;
    private Instant responseDue;
    private Instant resolutionDue;
    private Instant closedAt;
    @Version @Column(nullable=false)
    private long version;

    protected Ticket() {}

    public Ticket(User creator, TicketData.Create input) {
        createdBy = creator;
        title = input.title().strip();
        description = input.description().strip();
        priority = input.priority();
        category = input.category()==null ? Category.OTHER.name() : input.category();
        assetId = input.assetId();
    }

    public void initialize(Long department,Instant time) {
        if (id!=null) throw new IllegalStateException();
        departmentId=department;
        createdAt=updatedAt=time;
    }

    public void deadlines(Instant response,Instant resolution) {
        responseDue=response;
        resolutionDue=resolution;
    }

    public void reassign(User engineer) {
        if (engineer.getRole()!=Role.ENGINEER || !java.util.Set.of(TicketStatus.ASSIGNED,TicketStatus.IN_PROGRESS,
                TicketStatus.ON_HOLD,TicketStatus.REOPENED).contains(status)
                || assignedTo.getId().equals(engineer.getId())) throw new IllegalStateException();
        transition(status,TicketStatus.ASSIGNED);
        assignedTo=engineer;
        assignedAt=updatedAt;
    }

    public void hold(long actor,String text) {
        requireAssignee(actor);
        transition(TicketStatus.IN_PROGRESS,TicketStatus.ON_HOLD);
        holdReason=reason=text;
    }

    public void resume(long actor) {
        requireAssignee(actor);
        transition(TicketStatus.ON_HOLD,TicketStatus.IN_PROGRESS);
    }

    private void owner(long actor) {
        if (createdBy.getId()!=actor) throw new AccessDeniedException("Creator only");
    }

    public void close(long actor) {
        owner(actor);
        transition(TicketStatus.RESOLVED,TicketStatus.CLOSED);
        closedAt=updatedAt;
    }

    public void cancel(long actor,String text) {
        owner(actor);
        if (status!=TicketStatus.OPEN && status!=TicketStatus.ASSIGNED) throw new IllegalStateException();
        transition(status,TicketStatus.CANCELLED);
        cancellationReason=reason=text;
        closedAt=updatedAt;
    }

    public void reopen(long actor,String text) {
        owner(actor);
        transition(TicketStatus.RESOLVED,TicketStatus.REOPENED);
        reopenReason=reason=text;
        resolution=null;
        resolvedAt=null;
        firstResponse=null;
    }

    public void edit(long actor,TicketData.Create input) {
        owner(actor);
        if (status!=TicketStatus.OPEN || !java.util.Objects.equals(input.assetId(),assetId)) throw new IllegalStateException();
        title=input.title().strip();
        description=input.description().strip();
        priority=input.priority();
        if (input.category()!=null) category=input.category();
        updatedAt=Instant.now();
    }

    public void assignEngineer(User engineer) {
        if (engineer.getRole() != Role.ENGINEER) throw new IllegalStateException("Engineer required");
        transition(TicketStatus.OPEN, TicketStatus.ASSIGNED);
        assignedTo = engineer;
        assignedAt=updatedAt;
    }

    public void startWork(long actor) {
        requireAssignee(actor);
        transition(status==TicketStatus.REOPENED ? status : TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS);
        if (firstResponse==null) firstResponse=updatedAt;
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
                createdAt, updatedAt, resolvedAt, version, "INC-"+id,category,departmentId,assetId,reason,
                assignedAt,firstResponse,responseDue,resolutionDue,closedAt,holdReason,cancellationReason,reopenReason);
    }
}
