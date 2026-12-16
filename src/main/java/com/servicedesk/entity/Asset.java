package com.servicedesk.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;

@Entity
@Immutable
@Table(name="assets")
public class Asset {
    protected Asset() {}

    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    @Column(nullable=false, length=64, unique=true)
    private String tag;

    @Column(nullable=false, length=120)
    private String name;

    @Column(nullable=false, length=40)
    private String assetType;

    @Column(length=100)
    private String manufacturer;

    @Column(length=100)
    private String model;

    @Column(length=120, unique=true)
    private String serialNumber;

    private LocalDate purchased;

    @Column(precision=14, scale=2)
    private BigDecimal cost;

    private LocalDate warranty;

    @Column(length=150)
    private String location;

    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="department_id")
    private Department department;

    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="owner_id")
    private User owner;

    @Column(nullable=false, length=40)
    private String status;

    @org.hibernate.annotations.ColumnDefault("CURRENT_TIMESTAMP(6)")
    private Instant createdAt;

    @org.hibernate.annotations.ColumnDefault("CURRENT_TIMESTAMP(6)")
    private Instant updatedAt;
}
