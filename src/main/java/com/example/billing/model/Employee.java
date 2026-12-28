package com.example.billing.model;

import jakarta.persistence.*;

import java.time.LocalDate;

/** Someone who works in one section. One who leaves is marked left, never deleted. */
@Entity
@Table(name = "employee")
public class Employee {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String counter; // Counter name: the section
    private String name;
    private String phone;
    private String job;
    private LocalDate joinedOn; // empty: not known
    private LocalDate leftOn;   // the last day worked; empty while working

    public Employee() {
    }

    public Employee(Counter counter) {
        this.counter = counter.name();
    }

    public void update(String name, String phone, String job, LocalDate joinedOn, LocalDate leftOn) {
        this.name = name;
        this.phone = phone;
        this.job = job;
        this.joinedOn = joinedOn;
        this.leftOn = leftOn;
    }

    /** Whether they worked here on that day. */
    public boolean worksOn(LocalDate day) {
        return (joinedOn == null || !day.isBefore(joinedOn)) && (leftOn == null || !day.isAfter(leftOn));
    }

    public Long getId() { return id; }
    public String getCounter() { return counter; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public String getJob() { return job; }
    public LocalDate getJoinedOn() { return joinedOn; }
    public LocalDate getLeftOn() { return leftOn; }
}
