package com.example.billing.model;

import jakarta.persistence.*;

import java.time.LocalDate;

/** One employee's mark for one day. */
@Entity
@Table(name = "attendance", uniqueConstraints = @UniqueConstraint(columnNames = {"employee_id", "work_day"}))
public class Attendance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false)
    @JoinColumn(name = "employee_id")
    private Employee employee;
    @Column(name = "work_day", nullable = false)
    private LocalDate day;
    @Convert(converter = AttendanceStatusConverter.class)
    private AttendanceStatus status;
    private String markedBy;

    public Attendance() {
    }

    public Attendance(Employee employee, LocalDate day) {
        this.employee = employee;
        this.day = day;
    }

    /** The name kept is of whoever last changed the mark. */
    public void mark(AttendanceStatus status, String by) {
        if (status != this.status) {
            this.status = status;
            this.markedBy = by;
        }
    }

    public Employee getEmployee() { return employee; }
    public LocalDate getDay() { return day; }
    public AttendanceStatus getStatus() { return status; }
    public String getMarkedBy() { return markedBy; }
}
