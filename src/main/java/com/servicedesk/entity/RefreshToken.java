package com.servicedesk.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name="refresh_tokens")
public class RefreshToken {
    protected RefreshToken() {}

    @Id
    @Column(nullable=false, length=64)
    private String digest;

    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="session_id", nullable=false)
    private DeskSession session;

    @org.hibernate.annotations.ColumnDefault("false")
    @Column(nullable=false)
    private boolean consumed;
}
