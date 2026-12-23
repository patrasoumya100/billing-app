package com.example.billing.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** The Admin screen: Users &amp; Access and Clean Up, each shown to those who may open it. */
@Controller
public class AdminController {

    @GetMapping("/admin")
    public String show() {
        return "admin/admin";
    }
}
