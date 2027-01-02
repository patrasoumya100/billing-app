package com.example.billing.controller;

import java.util.stream.Collectors;
import java.util.Set;
import java.util.Map;
import com.example.billing.model.Counter;
import com.example.billing.model.FoodType;
import com.example.billing.licence.Features;
import com.example.billing.service.CustomerAccountService;
import com.example.billing.service.InvalidCashException;
import com.example.billing.model.Screen;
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

/** The café's Menu and Setup screens. */
@Controller
@RequestMapping("/cafe")
public class CafeController {

    private final CafeService cafeService;

    private final CustomerAccountService accounts;
    private final Features features;

    public CafeController(CafeService cafeService, CustomerAccountService accounts, Features features) {
        this.cafeService = cafeService;
        this.accounts = accounts;
        this.features = features;
    }

    /** The partners whose prices are typed beside each item; none where online orders were not bought. */
    @ModelAttribute("ratePartners")
    public List<String> ratePartners() {
        return features.has(com.example.billing.model.Extra.CAFE_ONLINE) ? cafeService.setting().getPartners() : List.of();
    }

    @ModelAttribute("foodTypes")
    public FoodType[] foodTypes() {
        return FoodType.values();
    }

    @ModelAttribute("saleUnits")
    public com.example.billing.model.SaleUnit[] saleUnits() {
        return com.example.billing.model.SaleUnit.values();
    }

    @PostMapping("/menu/rates")
    public String fillRates(@RequestParam String partner, @RequestParam String percent, RedirectAttributes redirect) {
        try {
            int filled = cafeService.fillRates(partner, percent);
            redirect.addFlashAttribute("message", partner + " price filled in for " + filled + " items.");
        } catch (com.example.billing.service.InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cafe/menu";
    }

    @GetMapping("/menu")
    public String menu(Model model) {
        List<CafeMenuItem> items = cafeService.menu();
        items.forEach(item -> item.setCounted(item.isTrackStock()));
        model.addAttribute("items", items);
        model.addAttribute("categories", cafeService.categories());
        return "cafe/menu";
    }

    @PostMapping("/menu/save")
    public String saveMenu(@ModelAttribute CafeMenuForm form,
                           @RequestParam(required = false) List<Long> removedIds,
                           @RequestParam(defaultValue = "false") boolean confirmed,
                           @ModelAttribute("allowed") Set<String> allowed,
                           HttpServletRequest request, Model model, RedirectAttributes redirect) {
        List<Long> removed = removedIds != null ? removedIds : List.of();
        if (!removed.isEmpty() && !confirmed) {
            List<String> names = cafeService.menu().stream().filter(item -> removed.contains(item.getId()))
                    .map(CafeMenuItem::getName).toList();
            return Confirmation.ask(model, request, "Remove from the menu?", names, "Yes, save", "/cafe/menu");
        }
        try {
            // stock typed by someone who may not enter it is ignored
            if (allowed.contains(Screen.CAFE_STOCK.name())) {
                cafeService.saveMenuAndStock(form.getItems(), removed, request.getParameter("note"));
            } else {
                cafeService.saveMenu(form.getItems(), removed);
            }
            redirect.addFlashAttribute("message", "Menu saved.");
        } catch (InvalidCafeException e) {
            // show what was typed again, so nothing has to be entered twice
            model.addAttribute("error", e.getMessage());
            List<CafeMenuItem> typed = form.getItems().stream()
                    .filter(item -> item.getId() != null || item.getName() != null).toList();
            // the count itself is not on the form
            Map<Long, CafeMenuItem> saved = cafeService.menu().stream()
                    .collect(Collectors.toMap(CafeMenuItem::getId, item -> item));
            typed.stream().filter(item -> saved.containsKey(item.getId())).forEach(item -> {
                item.setTrackStock(saved.get(item.getId()).isTrackStock());
                item.setUnit(saved.get(item.getId()).getUnit()); // what the count is in
                item.setStockQuantity(saved.get(item.getId()).getStockQuantity());
            });
            model.addAttribute("items", typed);
            model.addAttribute("removedIds", removed);
            model.addAttribute("categories", cafeService.categories());
            return "cafe/menu";
        }
        return "redirect:/cafe/menu";
    }

    @PostMapping("/setup/upi")
    public String saveUpi(@RequestParam String upiId, @RequestParam(defaultValue = "false") boolean onBills,
                          RedirectAttributes redirect) {
        try {
            cafeService.saveUpiId(upiId, onBills);
            redirect.addFlashAttribute("message", "UPI ID saved.");
        } catch (com.example.billing.service.InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cafe/setup";
    }

    @PostMapping("/setup/parcel")
    public String saveParcelCharge(@RequestParam String charge, RedirectAttributes redirect) {
        try {
            cafeService.saveParcelCharge(charge);
            redirect.addFlashAttribute("message", "Parcel charge saved.");
        } catch (InvalidCashException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cafe/setup";
    }

    @GetMapping("/setup")
    public String setup(Model model) {
        model.addAttribute("setting", cafeService.setting());
        if (features.has(Screen.CAFE_CUSTOMERS)) {
            model.addAttribute("rewards", accounts.setting(Counter.CAFE));
        }
        model.addAttribute("tables", cafeService.tables());
        return "cafe/setup";
    }

    @PostMapping("/setup/details")
    public String saveDetails(@RequestParam String companyName, @RequestParam String gstin, @RequestParam String address, @RequestParam String phone,
                              @RequestParam(defaultValue = "false") boolean billOfSupply,
                              RedirectAttributes redirect) {
        return change(redirect, "Bill details saved.", () -> cafeService.saveSetting(companyName, gstin, address, phone, billOfSupply));
    }

    @PostMapping("/setup/partners")
    public String savePartners(@RequestParam(required = false) List<String> partner, RedirectAttributes redirect) {
        return change(redirect, "Online partners saved.",
                () -> cafeService.savePartners(partner != null ? partner : List.of()));
    }

    @PostMapping("/setup/partners/add")
    public String addPartner(@RequestParam String name, RedirectAttributes redirect) {
        return change(redirect, "Online partner added.", () -> cafeService.addPartner(name));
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
