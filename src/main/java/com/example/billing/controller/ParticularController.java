package com.example.billing.controller;

import jakarta.servlet.http.HttpServletRequest;
import com.example.billing.dto.ParticularForm;
import com.example.billing.service.InvalidParticularException;
import com.example.billing.service.ParticularService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@Controller
public class ParticularController {

    private final ParticularService particularService;

    public ParticularController(ParticularService particularService) {
        this.particularService = particularService;
    }

    @GetMapping("/particulars")
    public String showParticulars(Model model) {
        model.addAttribute("particulars", particularService.findAll());
        return "particular/particulars-list";
    }

    @PostMapping("/particulars/update")
    public String saveParticulars(@ModelAttribute ParticularForm form,
                                  @RequestParam(defaultValue = "") List<Long> removedIds,
                                  @RequestParam(defaultValue = "false") boolean confirmed,
                                  HttpServletRequest request, Model model) {
        if (!confirmed && !removedIds.isEmpty()) {
            List<String> removed = particularService.findAll().stream().filter(p -> removedIds.contains(p.getId()))
                    .map(p -> p.getName() + " (₹" + p.getAmount() + ")").toList();
            return Confirmation.ask(model, request, "Remove from the price list?", removed,
                    "Yes, remove and save", "/particulars");
        }
        try {
            particularService.saveAll(form.getParticulars(), removedIds);
        } catch (InvalidParticularException e) {
            // show the page again with what was typed, so nothing is lost
            model.addAttribute("error", e.getMessage());
            model.addAttribute("particulars", particularService.filledRows(form.getParticulars()));
            model.addAttribute("removedIds", removedIds);
            return "particular/particulars-list";
        }
        return "redirect:/particulars";
    }
}
