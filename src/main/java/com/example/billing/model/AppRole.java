package com.example.billing.model;

import jakarta.persistence.*;

import java.util.HashSet;
import java.util.Set;

/** A named set of screens, such as "Factory" or "Retail counter". */
@Entity
@Table(name = "app_role")
public class AppRole {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private String name;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "app_role_screen", joinColumns = @JoinColumn(name = "role_id"))
    @Column(name = "screen")
    @Convert(converter = ScreenConverter.class)
    private Set<Screen> screens = new HashSet<>();

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Set<Screen> getScreens() { return screens; }
}
