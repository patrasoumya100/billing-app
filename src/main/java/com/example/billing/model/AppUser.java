package com.example.billing.model;

import jakarta.persistence.*;

/** A login. The owner has no role and can open everything. */
@Entity
@Table(name = "app_user")
public class AppUser {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private String username;
    /** Stored as typed, at the owner's request. */
    @Column(nullable = false)
    private String password;
    private boolean owner;
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "role_id")
    private AppRole role;

    public AppUser() {
    }

    public AppUser(String username, String password, boolean owner, AppRole role) {
        this.username = username;
        this.password = password;
        this.owner = owner;
        this.role = role;
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public boolean isOwner() { return owner; }
    public AppRole getRole() { return role; }
    public void setRole(AppRole role) { this.role = role; }
}
