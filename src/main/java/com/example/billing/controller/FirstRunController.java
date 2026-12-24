package com.example.billing.controller;

import com.example.billing.service.AccessService;
import com.example.billing.service.InvalidAccessException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.InetAddress;
import java.net.UnknownHostException;

/** A new installation: the owner chooses a password before anyone can sign in. */
@Controller
public class FirstRunController {

    private final AccessService accessService;

    public FirstRunController(AccessService accessService) {
        this.accessService = accessService;
    }

    @GetMapping("/first-run")
    public String show(HttpServletRequest request, Model model) {
        if (accessService.hasOwner()) {
            return "redirect:/login";
        }
        model.addAttribute("here", fromThisComputer(request));
        return "first-run";
    }

    @PostMapping("/first-run")
    public String save(@RequestParam String password, @RequestParam String again,
                       HttpServletRequest request, RedirectAttributes redirect) {
        // nobody else on the network may claim a new installation
        if (accessService.hasOwner() || !fromThisComputer(request)) {
            return "redirect:/login";
        }
        try {
            accessService.createOwner(password, again);
        } catch (InvalidAccessException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/first-run";
        }
        redirect.addFlashAttribute("message", "Password saved. Sign in as owner.");
        return "redirect:/login";
    }

    private static boolean fromThisComputer(HttpServletRequest request) {
        try {
            return InetAddress.getByName(request.getRemoteAddr()).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
