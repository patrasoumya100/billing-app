package com.example.billing.controller;

import jakarta.servlet.http.HttpServletRequest;
import com.example.billing.dto.CleanUpArea;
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
import java.util.EnumSet;
import java.util.Set;

@Controller
public class CleanUpController {

    private final CleanUpService cleanUpService;
    private final BackupService backupService;

    private final CleanUpExportService exportService;

    public CleanUpController(CleanUpService cleanUpService, BackupService backupService,
                             CleanUpExportService exportService) {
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
            chosen.addAll(areas);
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
            chosen.addAll(areas);
        }
        try {
            if (chosen.isEmpty()) {
                throw new InvalidOrderException("Tick at least one area to delete.");
            }
            CleanUpPreview preview = cleanUpService.preview(startDate, endDate);
            if (!confirmed) {
                List<String> details = new ArrayList<>();
                details.add("Dates " + startDate + " to " + endDate);
                chosen.forEach(area -> details.add("Delete: " + area.getLabel()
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
                    + chosen.stream().map(CleanUpArea::getLabel).collect(java.util.stream.Collectors.joining(", "))
                    + (chosen.contains(CleanUpArea.BILLS) ? " (" + deleted + " bills)" : "")
                    + ". Backup saved to " + backup);
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/clean";
    }
}
