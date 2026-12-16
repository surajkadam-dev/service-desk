package com.servicedesk.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name="sla_policies")
public class SlaPolicy {
    protected SlaPolicy() {}

    @Id
    @Column(nullable=false, length=30)
    private String priority;

    @Column(nullable=false)
    private int responseMinutes;

    @Column(nullable=false)
    private int resolutionMinutes;
}
