package com.example.billing.controller;

import com.example.billing.service.FactorySettingService;
import com.example.billing.service.InvalidOrderException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** The factory's Setup screen. Its Customers and Items tabs have their own controllers. */
@Controller
public class FactorySetupController {

    private final FactorySettingService settingService;

    public FactorySetupController(FactorySettingService settingService) {
        this.settingService = settingService;
    }

    @GetMapping("/setup")
    public String setup(Model model) {
        model.addAttribute("setting", settingService.setting());
        return "admin/factory-setup";
    }

    @PostMapping("/setup/upi")
    public String saveUpi(@RequestParam String upiId, RedirectAttributes redirect) {
        try {
            settingService.saveUpiId(upiId);
            redirect.addFlashAttribute("message", "UPI ID saved.");
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/setup";
    }

    @PostMapping("/setup")
    public String save(@RequestParam String companyName, @RequestParam String gstin,
                       @RequestParam String address, @RequestParam String phone,
                       @RequestParam(defaultValue = "false") boolean billOfSupply, RedirectAttributes redirect) {
        try {
            settingService.save(companyName, gstin, address, phone, billOfSupply);
            redirect.addFlashAttribute("message", "Bill details saved.");
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/setup";
    }
}
