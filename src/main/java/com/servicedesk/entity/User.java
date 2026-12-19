package com.servicedesk.entity;

import com.servicedesk.enums.Role;
import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Legacy accounts and the bootstrap administrator have no organisation identifier.
    @Column(name = "employee_id", length = 64, unique = true, updatable = false)
    private String employeeId;

    public String getEmployeeId() { return employeeId; }

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @Column(name="department_id")
    private Long departmentId;

    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="department_id", insertable=false, updatable=false)
    private Department department;

    @Column(nullable=false)
    @org.hibernate.annotations.ColumnDefault("true")
    private boolean active=true;

    public Long getDepartmentId() { return departmentId; }
    public boolean isActive() { return active; }

    protected User() {
    }

    public User(
            String name,
            String email,
            String passwordHash
    ) {
        this(name, email, passwordHash, null);
    }

    public User(String name, String email, String passwordHash, String employeeId) {
        this.employeeId = employeeId;
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = Role.EMPLOYEE;
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();

        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void changeRole(Role role) {
        if (role == null) {
            throw new IllegalArgumentException(
                    "Role is required"
            );
        }

        this.role = role;
    }
}
