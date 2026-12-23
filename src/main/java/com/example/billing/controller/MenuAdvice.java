package com.example.billing.controller;

import com.example.billing.model.Screen;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Tells every page which screens the logged-in user may see, for the menu and buttons. */
@ControllerAdvice
public class MenuAdvice {

    @ModelAttribute("screens")
    public List<Screen> screens(Authentication authentication) {
        Set<String> granted = granted(authentication);
        return Arrays.stream(Screen.values())
                .filter(screen -> granted.contains("ROLE_OWNER") || granted.contains(screen.authority()))
                .toList();
    }

    /** The same screens by name, for pages that ask about one of them. */
    @ModelAttribute("allowed")
    public Set<String> allowed(Authentication authentication) {
        return screens(authentication).stream().map(Screen::name).collect(Collectors.toSet());
    }

    /** The factory screens the user may see. Clean Up is left out: it is reached through Admin. */
    @ModelAttribute("factoryScreens")
    public List<Screen> factoryScreens(Authentication authentication) {
        return screens(authentication).stream()
                .filter(screen -> !screen.isCafe() && screen != Screen.CLEAN_UP).toList();
    }

    @ModelAttribute("cafeScreens")
    public List<Screen> cafeScreens(Authentication authentication) {
        return screens(authentication).stream().filter(Screen::isCafe).toList();
    }

    /** Whether the menu shows the café's links: on a café page, or when the user has nothing else. */
    @ModelAttribute("inCafe")
    public boolean inCafe(Authentication authentication, HttpServletRequest request) {
        return request.getRequestURI().startsWith(request.getContextPath() + "/cafe")
                || (factoryScreens(authentication).isEmpty() && !cafeScreens(authentication).isEmpty());
    }

    @ModelAttribute("isOwner")
    public boolean isOwner(Authentication authentication) {
        return granted(authentication).contains("ROLE_OWNER");
    }

    @ModelAttribute("canCorrectBills")
    public boolean canCorrectBills(Authentication authentication) {
        return screens(authentication).contains(Screen.CUSTOMER_ORDERS);
    }

    private static Set<String> granted(Authentication authentication) {
        return authentication == null ? Set.of() : authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }
}
