package com.servicedesk.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;

@Entity
@Immutable
@Table(name="sessions", indexes=@Index(name="session_owner", columnList="user_id,revoked,expires_at"))
public class DeskSession {
    protected DeskSession() {}

    @Id
    @Column(nullable=false, length=36)
    private String id;

    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="user_id", nullable=false)
    private User user;

    @Column(nullable=false)
    private Instant createdAt;

    @Column(nullable=false)
    private Instant expiresAt;

    @org.hibernate.annotations.ColumnDefault("false")
    @Column(nullable=false)
    private boolean revoked;
}
