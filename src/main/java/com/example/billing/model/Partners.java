package com.example.billing.model;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Online food partners. They take the customer's money and pay the shop later.
 * A shop has the built-in ones and any it has added, both kept comma separated.
 */
public final class Partners {

    private static final List<String> BUILT_IN = List.of("Swiggy", "Zomato");
    private static final int MOST_ADDED = 10;
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N} &.'-]{2,30}");
    // ways of paying, and the other words of the Status filter
    private static final List<String> TAKEN = List.of("cash", "upi", "card", "pay later", "paid", "open", "cancelled");

    private Partners() {
    }

    /** The built-in partners, then those the shop added. */
    public static List<String> all(String added) {
        List<String> all = new ArrayList<>(BUILT_IN);
        if (added != null && !added.isEmpty()) {
            all.addAll(List.of(added.split(",")));
        }
        return all;
    }

    /** Those a shop uses, from what its setting holds: null, never chosen, means all. */
    public static List<String> chosen(String stored, String added) {
        List<String> all = all(added);
        return stored == null ? all : all.stream().filter(List.of(stored.split(","))::contains).toList();
    }

    /** What the shop has added, with one more. Throws IllegalArgumentException, saying why, for a name that cannot be used. */
    public static String add(String added, String name) {
        String clean = name.trim().replaceAll("\\s+", " ");
        if (!NAME.matcher(clean).matches()) {
            throw new IllegalArgumentException("Enter a partner name of 2 to 30 letters or numbers.");
        }
        if (TAKEN.contains(clean.toLowerCase()) || all(added).stream().anyMatch(clean::equalsIgnoreCase)) {
            throw new IllegalArgumentException(clean + " is already there.");
        }
        if (all(added).size() >= BUILT_IN.size() + MOST_ADDED) {
            throw new IllegalArgumentException("No more than " + MOST_ADDED + " partners can be added.");
        }
        return added == null || added.isEmpty() ? clean : added + "," + clean;
    }
}
