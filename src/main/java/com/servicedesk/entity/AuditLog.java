package com.servicedesk.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;

@Entity
@Immutable
@Table(name="audit_logs", indexes=@Index(name="audit_filter", columnList="action,created_at"))
public class AuditLog {
    protected AuditLog() {}

    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    private Long actor;

    @Column(nullable=false, length=80)
    private String action;

    private Long resourceId;

    @Column(length=1000)
    private String detail;

    @Column(nullable=false, length=20)
    private String outcome;

    @Column(nullable=false, length=36)
    private String correlation;

    @org.hibernate.annotations.ColumnDefault("CURRENT_TIMESTAMP(6)")
    private Instant createdAt;

    @org.hibernate.annotations.ColumnDefault("'GENERAL'")
    @Column(nullable=false, length=32)
    private String resourceType;
}
