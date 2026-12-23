package com.example.billing.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.ui.Model;

import java.util.*;

/**
 * The "are you sure?" page shown before anything is deleted. It holds the submitted form, and "Yes"
 * sends it again with confirmed=true.
 */
final class Confirmation {

    record Field(String name, String value) {
    }

    private Confirmation() {
    }

    static String ask(Model model, HttpServletRequest request, String question, List<String> details,
                      String yes, String backUrl) {
        List<Field> fields = new ArrayList<>();
        request.getParameterMap().forEach((name, values) -> {
            if (!name.equals("password") && !name.equals("confirmed")) {
                for (String value : values) {
                    fields.add(new Field(name, value));
                }
            }
        });
        model.addAttribute("question", question);
        model.addAttribute("details", details);
        model.addAttribute("yes", yes);
        model.addAttribute("action", request.getRequestURI());
        model.addAttribute("backUrl", backUrl);
        model.addAttribute("fields", fields);
        return "admin/confirm";
    }
}
