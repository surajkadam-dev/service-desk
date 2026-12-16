package com.servicedesk.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;

@Entity
@Immutable
@Table(name="asset_history")
public class AssetHistory {
    protected AssetHistory() {}

    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="asset_id", nullable=false)
    private Asset asset;

    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="actor", nullable=false)
    private User actor;

    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="owner_id")
    private User owner;

    @Column(nullable=false, length=40)
    private String action;

    @Column(length=1000)
    private String note;

    @Column(precision=14, scale=2)
    private BigDecimal cost;

    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="ticket_id")
    private Ticket ticket;

    @org.hibernate.annotations.ColumnDefault("CURRENT_TIMESTAMP(6)")
    private Instant createdAt;

    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="engineer_id")
    private User engineer;

    private LocalDate maintenanceDate;
}
