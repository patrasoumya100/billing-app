package com.example.billing.model;

import jakarta.persistence.*;

import java.time.LocalDate;

/** A day a section has off. The other sections keep their own. */
@Entity
@Table(name = "holiday", uniqueConstraints = @UniqueConstraint(columnNames = {"counter", "holiday_on"}))
public class Holiday {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String counter; // Counter name: the section
    @Column(name = "holiday_on", nullable = false)
    private LocalDate day;
    private String name;

    public Holiday() {
    }

    public Holiday(Counter counter, LocalDate day) {
        this.counter = counter.name();
        this.day = day;
    }

    public void rename(String name) { this.name = name; }
    public LocalDate getDay() { return day; }
    public String getName() { return name; }
}
