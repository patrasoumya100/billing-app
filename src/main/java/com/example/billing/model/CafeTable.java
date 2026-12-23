package com.example.billing.model;

import jakarta.persistence.*;

/** A table guests sit at. */
@Entity
@Table(name = "cafe_table")
public class CafeTable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;

    public CafeTable() {
    }

    public CafeTable(String name) {
        this.name = name;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
}
