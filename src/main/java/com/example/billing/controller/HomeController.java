package com.example.billing.controller;

import com.example.billing.service.AccessService;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HomeController {

    private final AccessService accessService;

    public HomeController(AccessService accessService) {
        this.accessService = accessService;
    }

    @GetMapping("/")
    public String home() {
        return "home";
    }

    @GetMapping("/login")
    public String login() {
        return accessService.hasOwner() ? "login" : "redirect:/first-run";
    }
}
