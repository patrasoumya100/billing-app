package com.example.billing.model;

import jakarta.persistence.*;

/** Points from bills that Clean Up deleted, so the customer keeps them. */
@Entity
@Table(name = "carried_points")
public class CarriedPoints {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String phone;
    private int points;

    public CarriedPoints() {
    }

    public CarriedPoints(String phone, int points) {
        this.phone = phone;
        this.points = points;
    }

    public String getPhone() { return phone; }
    public int getPoints() { return points; }
}
