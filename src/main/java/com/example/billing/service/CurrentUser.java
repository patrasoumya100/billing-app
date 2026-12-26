package com.example.billing.service;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** The login name of whoever is doing this, for records that keep it. */
final class CurrentUser {

    private CurrentUser() {
    }

    static String name() {
        Authentication login = SecurityContextHolder.getContext().getAuthentication();
        return login == null ? "" : login.getName();
    }

    /** A note as typed, cut to what is kept. */
    static String note(String typed) {
        String note = typed == null ? "" : typed.trim();
        return note.length() > 100 ? note.substring(0, 100) : note;
    }
}
