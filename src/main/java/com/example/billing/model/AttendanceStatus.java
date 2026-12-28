package com.example.billing.model;

public enum AttendanceStatus {
    PRESENT("Present", "P", 1), ABSENT("Absent", "A", 0), HALF_DAY("Half day", "H", 0.5), LEAVE("Leave", "L", 0),
    WEEKLY_OFF("Weekly off", "WO", 0);

    private final String label;
    private final String letter;
    private final double worked;

    AttendanceStatus(String label, String letter, double worked) {
        this.label = label;
        this.letter = letter;
        this.worked = worked;
    }

    public String getLabel() { return label; }

    /** Its mark in the month's grid. */
    public String getLetter() { return letter; }

    /** How much of a day's work it counts as. */
    public double getWorked() { return worked; }
}
