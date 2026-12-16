package com.servicedesk.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;

@Entity
@Immutable
@Table(name="activity", indexes=@Index(name="timeline", columnList="ticket_id,id"))
public class TicketActivity {
    protected TicketActivity() {}

    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="ticket_id", nullable=false)
    private Ticket ticket;

    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="actor")
    private User actor;

    @Column(nullable=false, length=60)
    private String action;

    @Column(length=2000)
    private String note;

    @Column(nullable=false)
    private boolean internal;

    @Column(length=150, unique=true)
    private String eventKey;

    @org.hibernate.annotations.ColumnDefault("CURRENT_TIMESTAMP(6)")
    private Instant createdAt;
}
