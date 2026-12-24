package com.example.billing.model;

/** A counter with its own cash drawer, expenses and day closing. */
public enum Counter {
    CAFE("/cafe"), SNACKS("/snacks"),
    /** The factory keeps expenses only: no cash drawer, so no day closing. */
    FACTORY("");

    private final String path;

    Counter(String path) {
        this.path = path;
    }

    /** Where its screens' addresses start. */
    public String getPath() { return path; }
}
