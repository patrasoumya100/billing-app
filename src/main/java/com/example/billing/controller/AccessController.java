package com.example.billing.controller;

import jakarta.servlet.http.HttpServletRequest;
import com.example.billing.model.AppRole;
import com.example.billing.model.AppUser;
import com.example.billing.licence.Features;
import com.example.billing.model.Screen;
import com.example.billing.service.AccessService;
import com.example.billing.service.InvalidAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/** Users and roles, for the owner. */
@Controller
public class AccessController {

    private final AccessService accessService;

    private final Features features;

    public AccessController(AccessService accessService, Features features) {
        this.features = features;
        this.accessService = accessService;
    }

    @GetMapping("/users")
    public String show(Model model) {
        model.addAttribute("roles", accessService.roles());
        model.addAttribute("users", accessService.users());
        model.addAttribute("menus", AccessService.menus(features.screens()));
        // only the sections the shop has
        model.addAttribute("parts", features.screens().stream().filter(screen -> !screen.isOwnerOnly()).map(Screen::getSection).distinct().toList());
        return "admin/users";
    }

    @PostMapping("/users/roles/save")
    public String saveRole(@RequestParam(required = false) Long id, @RequestParam String name,
                           @RequestParam(required = false) List<Screen> screen, RedirectAttributes redirect) {
        return change(redirect, "Role saved.",
                () -> accessService.saveRole(id, name,
                        AccessService.wholeMenus(screen != null ? screen : List.of(), features.screens())));
    }

    @PostMapping("/users/roles/delete")
    public String deleteRole(@RequestParam Long id, @RequestParam(defaultValue = "false") boolean confirmed,
                             HttpServletRequest request, Model model, RedirectAttributes redirect) {
        if (!confirmed) {
            String name = accessService.roles().stream().filter(r -> r.getId().equals(id))
                    .map(AppRole::getName).findFirst().orElse("this role");
            return Confirmation.ask(model, request, "Remove this role?", List.of("Role: " + name),
                    "Yes, remove the role", "/users");
        }
        return change(redirect, "Role removed.", () -> accessService.deleteRole(id));
    }

    @PostMapping("/users/add")
    public String addUser(@RequestParam String username, @RequestParam String password,
                          @RequestParam(required = false) Long roleId, RedirectAttributes redirect) {
        return change(redirect, "User added.", () -> accessService.addUser(username, password, roleId));
    }

    @PostMapping("/users/update")
    public String updateUser(@RequestParam Long id, @RequestParam(required = false) String password,
                             @RequestParam(required = false) Long roleId, RedirectAttributes redirect) {
        return change(redirect, "User saved.", () -> accessService.updateUser(id, password, roleId));
    }

    @PostMapping("/users/delete")
    public String deleteUser(@RequestParam Long id, @RequestParam(defaultValue = "false") boolean confirmed,
                             HttpServletRequest request, Model model, RedirectAttributes redirect) {
        if (!confirmed) {
            String name = accessService.users().stream().filter(u -> u.getId().equals(id))
                    .map(AppUser::getUsername).findFirst().orElse("this user");
            return Confirmation.ask(model, request, "Remove this user?", List.of("Username: " + name),
                    "Yes, remove the user", "/users");
        }
        return change(redirect, "User removed.", () -> accessService.deleteUser(id));
    }

    private String change(RedirectAttributes redirect, String done, Runnable action) {
        try {
            action.run();
            redirect.addFlashAttribute("message", done);
        } catch (InvalidAccessException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/users";
    }
}
