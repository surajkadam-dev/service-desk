package com.servicedesk.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;

@Entity
@Immutable
@Table(name="departments")
public class Department {
    protected Department() {}

    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    @Column(nullable=false, length=100, unique=true)
    private String name;

    @Column(nullable=false, length=32, unique=true)
    private String code;

    @Column(length=500)
    private String description;

    @org.hibernate.annotations.ColumnDefault("true")
    @Column(nullable=false)
    private boolean active;

    @org.hibernate.annotations.ColumnDefault("CURRENT_TIMESTAMP(6)")
    private Instant createdAt;

    @org.hibernate.annotations.ColumnDefault("CURRENT_TIMESTAMP(6)")
    private Instant updatedAt;
}
