package com.example.billing.controller;

import com.example.billing.licence.Features;
import com.example.billing.model.Extra;
import com.example.billing.model.Screen;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Tells every page which screens the logged-in user may see, for the menu and buttons. */
@ControllerAdvice
public class MenuAdvice {

    private final Features features;

    public MenuAdvice(Features features) {
        this.features = features;
    }

    @ModelAttribute("screens")
    public List<Screen> screens(Authentication authentication) {
        Set<String> granted = granted(authentication);
        return features.screens().stream()
                .filter(screen -> granted.contains("ROLE_OWNER") || granted.contains(screen.authority()))
                .toList();
    }

    /** The same screens by name, for pages that ask about one of them. */
    @ModelAttribute("allowed")
    public Set<String> allowed(Authentication authentication) {
        return screens(authentication).stream().map(Screen::name).collect(Collectors.toSet());
    }

    /** The options the shop bought, by name, for their buttons. */
    @ModelAttribute("extras")
    public Set<String> extras() {
        return Arrays.stream(Extra.values()).filter(features::has).map(Extra::name).collect(Collectors.toSet());
    }

    /**
     * The menu links of each section the user may use, in order. Where screens share a link it opens the
     * first one the user has. Clean Up is left out: it is reached through Admin.
     */
    @ModelAttribute("sections")
    public Map<String, List<Screen>> sections(Authentication authentication) {
        Map<String, Screen> links = new LinkedHashMap<>();
        screens(authentication).stream()
                .filter(screen -> screen != Screen.CLEAN_UP && !screen.isOwnerOnly())
                .forEach(screen -> links.putIfAbsent(screen.getSection() + "|" + screen.getMenuLabel(), screen));
        return links.values().stream()
                .sorted(java.util.Comparator.comparing(Screen::getGroup)) // those of a heading stay together
                .collect(Collectors.groupingBy(Screen::getSection, LinkedHashMap::new, Collectors.toList()));
    }

    /** The section whose links the menu shows: that of the page, or else the user's first. */
    @ModelAttribute("section")
    public String section(Authentication authentication, HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.startsWith("/cafe")) {
            return "Café";
        }
        if (path.startsWith("/snacks")) {
            return "Snacks";
        }
        return sections(authentication).keySet().stream().findFirst().orElse("Factory");
    }

    /** The menu link of the page being shown, as "section|label", to highlight it. */
    @ModelAttribute("activeMenu")
    public String activeMenu(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.equals("/admin") || path.equals("/profit-loss") || path.startsWith("/users") || path.startsWith("/clean")) {
            return "Admin";
        }
        // the longest address that fits: /production/materials is Inventory, not the calculator at /production
        String found = "";
        int longest = 0;
        for (Screen screen : features.screens()) {
            for (String pattern : screen.getPaths()) {
                String base = pattern.replace("/**", "");
                if (base.length() > longest && (path.equals(base) || path.startsWith(base + "/"))) {
                    longest = base.length();
                    found = screen.getSection() + "|" + screen.getMenuLabel();
                }
            }
        }
        return found;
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
