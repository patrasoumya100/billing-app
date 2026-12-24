package com.example.billing.controller;

import jakarta.servlet.http.HttpServletRequest;
import com.example.billing.dto.CleanUpArea;
import com.example.billing.licence.Brand;
import com.example.billing.licence.Features;
import com.example.billing.dto.CleanUpPreview;
import java.util.List;
import com.example.billing.service.BackupService;
import com.example.billing.service.CleanUpExportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.example.billing.service.CleanUpService;
import com.example.billing.service.InvalidOrderException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

@Controller
public class CleanUpController {

    private final CleanUpService cleanUpService;
    private final BackupService backupService;

    private final CleanUpExportService exportService;

    private final Features features;
    private final Brand brand;

    public CleanUpController(CleanUpService cleanUpService, BackupService backupService,
                             CleanUpExportService exportService, Features features, Brand brand) {
        this.brand = brand;
        this.features = features;
        this.exportService = exportService;
        this.cleanUpService = cleanUpService;
        this.backupService = backupService;
    }

    /** Without dates shows the form; with dates shows what would be deleted. */
    @GetMapping("/clean")
    public String showCleanUp(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            Model model) {
        model.addAttribute("areaNames", Arrays.stream(CleanUpArea.values()).filter(features::has)
                .map(CleanUpArea::name).toList());
        // only the sections the shop has
        model.addAttribute("groups", Arrays.stream(CleanUpArea.values()).filter(features::has)
                .map(CleanUpArea::getGroup).distinct().toList());
        if (startDate != null && endDate != null) {
            try {
                model.addAttribute("preview", cleanUpService.preview(startDate, endDate));
            } catch (InvalidOrderException e) {
                model.addAttribute("error", e.getMessage());
            }
        }
        return "admin/clean-up";
    }

    /** The ticked areas' records as an Excel file; nothing is deleted. */
    @PostMapping("/clean/download")
    public Object download(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) List<CleanUpArea> areas,
            RedirectAttributes redirect) {
        Set<CleanUpArea> chosen = EnumSet.noneOf(CleanUpArea.class);
        if (areas != null) {
            areas.stream().filter(features::has).forEach(chosen::add);
        }
        try {
            byte[] file = exportService.export(startDate, endDate, chosen);
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=records_" + startDate + "_" + endDate + ".xlsx")
                    .body(file);
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/clean?startDate=" + startDate + "&endDate=" + endDate;
        }
    }

    @PostMapping("/clean")
    public String cleanUp(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) List<CleanUpArea> areas,
            @RequestParam(defaultValue = "false") boolean keepBalances,
            @RequestParam(defaultValue = "false") boolean confirmed,
            HttpServletRequest request, Model model,
            RedirectAttributes redirect) {
        Set<CleanUpArea> chosen = EnumSet.noneOf(CleanUpArea.class);
        if (areas != null) {
            areas.stream().filter(features::has).forEach(chosen::add);
        }
        try {
            if (chosen.isEmpty()) {
                throw new InvalidOrderException("Tick at least one area to delete.");
            }
            CleanUpPreview preview = cleanUpService.preview(startDate, endDate);
            if (!confirmed) {
                List<String> details = new ArrayList<>();
                details.add("Dates " + startDate + " to " + endDate);
                chosen.forEach(area -> details.add("Delete: " + brand.rename(area.getLabel())
                        + " (" + preview.records().get(area) + " records)"));
                if (chosen.contains(CleanUpArea.BILLS)) {
                    details.add(keepBalances ? "Customers will still owe the same as now"
                            : "Money customers owe will NOT be kept");
                }
                details.add("A backup is saved first");
                return Confirmation.ask(model, request, "Delete old records?", details, "Yes, delete", "/clean");
            }
            // if the backup fails, this throws and nothing is deleted
            Path backup = backupService.backup();
            int deleted = cleanUpService.cleanUp(startDate, endDate, chosen, keepBalances);
            redirect.addFlashAttribute("message", "Deleted "
                    + chosen.stream().map(area -> brand.rename(area.getLabel())).collect(java.util.stream.Collectors.joining(", "))
                    + (chosen.contains(CleanUpArea.BILLS) ? " (" + deleted + " bills)" : "")
                    + ". Backup saved to " + backup);
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/clean";
    }
}
