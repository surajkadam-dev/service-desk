package com.servicedesk.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name="catalogue")
@IdClass(CatalogueEntry.Key.class)
public class CatalogueEntry {
    protected CatalogueEntry() {}

    public record Key(String kind, String code) implements java.io.Serializable {}

    @Id
    @Column(nullable=false, length=20)
    private String kind;

    @Id
    @Column(nullable=false, length=50)
    private String code;

    @Column(nullable=false)
    private boolean active;
}
