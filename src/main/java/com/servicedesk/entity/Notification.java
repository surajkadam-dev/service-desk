package com.servicedesk.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;

@Entity
@Immutable
@Table(name="notifications", indexes=@Index(name="inbox", columnList="recipient,read_at"))
public class Notification {
    protected Notification() {}

    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="recipient", nullable=false)
    private User recipient;

    @Column(nullable=false, length=60)
    private String action;

    private Long resourceId;

    @Column(nullable=false, length=256)
    private String message;

    @org.hibernate.annotations.ColumnDefault("CURRENT_TIMESTAMP(6)")
    private Instant createdAt;

    private Instant readAt;
}
