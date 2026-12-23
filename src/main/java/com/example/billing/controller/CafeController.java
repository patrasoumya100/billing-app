package com.example.billing.controller;

import com.example.billing.dto.CafeMenuForm;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.CafeTable;
import com.example.billing.service.CafeService;
import com.example.billing.service.InvalidCafeException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/** The café's Menu and Café Setup screens. */
@Controller
@RequestMapping("/cafe")
public class CafeController {

    private final CafeService cafeService;

    public CafeController(CafeService cafeService) {
        this.cafeService = cafeService;
    }

    @GetMapping("/menu")
    public String menu(Model model) {
        model.addAttribute("items", cafeService.menu());
        return "cafe/menu";
    }

    @PostMapping("/menu/save")
    public String saveMenu(@ModelAttribute CafeMenuForm form,
                           @RequestParam(required = false) List<Long> removedIds,
                           @RequestParam(defaultValue = "false") boolean confirmed,
                           HttpServletRequest request, Model model, RedirectAttributes redirect) {
        List<Long> removed = removedIds != null ? removedIds : List.of();
        if (!removed.isEmpty() && !confirmed) {
            List<String> names = cafeService.menu().stream().filter(item -> removed.contains(item.getId()))
                    .map(CafeMenuItem::getName).toList();
            return Confirmation.ask(model, request, "Remove from the menu?", names, "Yes, save", "/cafe/menu");
        }
        try {
            cafeService.saveMenu(form.getItems(), removed);
            redirect.addFlashAttribute("message", "Menu saved.");
        } catch (InvalidCafeException e) {
            // show what was typed again, so nothing has to be entered twice
            model.addAttribute("error", e.getMessage());
            model.addAttribute("items", form.getItems().stream()
                    .filter(item -> item.getId() != null || item.getName() != null).toList());
            model.addAttribute("removedIds", removed);
            return "cafe/menu";
        }
        return "redirect:/cafe/menu";
    }

    @GetMapping("/setup")
    public String setup(Model model) {
        model.addAttribute("setting", cafeService.setting());
        model.addAttribute("tables", cafeService.tables());
        return "cafe/setup";
    }

    @PostMapping("/setup/details")
    public String saveDetails(@RequestParam String companyName, @RequestParam String gstin, @RequestParam String address, @RequestParam String phone,
                              RedirectAttributes redirect) {
        return change(redirect, "Bill details saved.", () -> cafeService.saveSetting(companyName, gstin, address, phone));
    }

    @PostMapping("/setup/tables/add")
    public String addTable(@RequestParam String name, RedirectAttributes redirect) {
        return change(redirect, "Table added.", () -> cafeService.addTable(name));
    }

    @PostMapping("/setup/tables/delete")
    public String removeTable(@RequestParam Long id, @RequestParam(defaultValue = "false") boolean confirmed,
                              HttpServletRequest request, Model model, RedirectAttributes redirect) {
        if (!confirmed) {
            String name = cafeService.tables().stream().filter(table -> table.getId().equals(id))
                    .map(CafeTable::getName).findFirst().orElse("this table");
            return Confirmation.ask(model, request, "Remove this table?", List.of("Table: " + name),
                    "Yes, remove the table", "/cafe/setup");
        }
        return change(redirect, "Table removed.", () -> cafeService.removeTable(id));
    }

    private String change(RedirectAttributes redirect, String done, Runnable action) {
        try {
            action.run();
            redirect.addFlashAttribute("message", done);
        } catch (InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cafe/setup";
    }
}
