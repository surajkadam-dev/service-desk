package com.servicedesk.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name="engineer_profiles")
public class EngineerProfile {
    protected EngineerProfile() {}

    @Id
    @Column(name="user_id")
    private Long userId;

    @MapsId
    @OneToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="user_id", nullable=false)
    private User user;

    @Column(nullable=false, length=500)
    private String skills;

    @Column(nullable=false, length=60)
    private String specialty;

    @Column(nullable=false)
    private int capacity;

    @Column(nullable=false)
    private boolean available;

    @Column(nullable=false)
    private int experience;
}
