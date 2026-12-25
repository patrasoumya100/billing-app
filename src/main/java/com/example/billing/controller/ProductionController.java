package com.example.billing.controller;

import com.example.billing.dto.ProductionReport;
import com.example.billing.dto.RecipeForm;
import com.example.billing.dto.StockDay;
import com.example.billing.model.Particular;
import com.example.billing.model.ProductionBatch;
import com.example.billing.model.Recipe;
import com.example.billing.repository.ParticularRepository;
import com.example.billing.service.ExcelService;
import com.example.billing.service.InvalidProductionException;
import com.example.billing.service.ProductionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** The factory's Material Calculator (with Recipes) and its Inventory of raw material. */
@Controller
@RequestMapping("/production")
public class ProductionController {

    private final ProductionService productionService;
    private final ParticularRepository particularRepository;
    private final ExcelService excelService;

    public ProductionController(ProductionService productionService, ParticularRepository particularRepository,
                                ExcelService excelService) {
        this.productionService = productionService;
        this.particularRepository = particularRepository;
        this.excelService = excelService;
    }

    /** A calculator: the material the units typed would need. Nothing is saved and no stock moves. */
    @GetMapping
    public String calculator(Model model) {
        List<Recipe> recipes = productionService.recipes();
        model.addAttribute("materials", productionService.materials());
        model.addAttribute("recipes", recipes);
        // for working out the material on the page while the figures are typed
        model.addAttribute("needs", recipes.stream().collect(Collectors.toMap(Recipe::getProduct,
                recipe -> Map.of("pieces", recipe.getPieces(), "materials", recipe.getMaterials().stream()
                        .map(line -> Map.of("id", line.getMaterialId(), "quantity", line.getQuantity())).toList()),
                (a, b) -> a)));
        return "production/daily";
    }

    @GetMapping("/recipes")
    public String recipes(@RequestParam(required = false) Long edit, Model model) {
        RecipeForm form = productionService.recipes().stream().filter(recipe -> recipe.getId().equals(edit)).findFirst()
                .map(recipe -> new RecipeForm(recipe.getProduct(), String.valueOf(recipe.getPieces()),
                        recipe.getMaterials().stream().map(line -> new RecipeForm.Line(
                                String.valueOf(line.getMaterialId()),
                                line.getQuantity().stripTrailingZeros().toPlainString())).toList()))
                .orElse(new RecipeForm("", "100", List.of(new RecipeForm.Line("", ""))));
        return recipePage(form, model);
    }

    @PostMapping("/recipes/save")
    public String saveRecipe(@RequestParam String product, @RequestParam String pieces, HttpServletRequest request,
                             Model model, RedirectAttributes redirect) {
        String[] materialIds = values(request, "materialId");
        String[] quantities = values(request, "quantity");
        RecipeForm form = new RecipeForm(product, pieces, IntStream.range(0, materialIds.length)
                .mapToObj(i -> new RecipeForm.Line(materialIds[i], at(quantities, i))).toList());
        try {
            productionService.saveRecipe(form);
        } catch (InvalidProductionException e) {
            model.addAttribute("error", e.getMessage());
            return recipePage(form, model);
        }
        redirect.addFlashAttribute("message", "Recipe saved.");
        return "redirect:/production/recipes";
    }

    @PostMapping("/recipes/delete")
    public String deleteRecipe(@RequestParam Long id, @RequestParam(defaultValue = "false") boolean confirmed,
                               HttpServletRequest request, Model model, RedirectAttributes redirect) {
        if (!confirmed) {
            return Confirmation.ask(model, request, "Delete this recipe?",
                    List.of("Stock records stay as they are"), "Yes, delete", "/production/recipes");
        }
        productionService.deleteRecipe(id);
        redirect.addFlashAttribute("message", "Recipe deleted.");
        return "redirect:/production/recipes";
    }

    @GetMapping("/download")
    public ResponseEntity<byte[]> download(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=production_" + from + "_" + to + ".xlsx")
                .body(excelService.production(productionService.report(from, to)));
    }

    @GetMapping("/materials")
    public String materials(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                            Model model) {
        LocalDate end = to != null ? to : LocalDate.now();
        LocalDate start = from != null ? from : end.minusDays(29);
        if (end.isBefore(start)) {
            model.addAttribute("error", "The end date is before the start date.");
            start = end.minusDays(29);
        }
        model.addAttribute("from", start);
        model.addAttribute("to", end);
        model.addAttribute("days", productionService.days(start, end));
        ProductionReport stock = productionService.report(start, end);
        model.addAttribute("stock", stock);
        // the opening stock is shown only when the dates leave some out, so the columns still add up
        model.addAttribute("opening", stock.materials().stream().anyMatch(material -> material.opening().signum() != 0));
        model.addAttribute("materials", productionService.materials());
        model.addAttribute("unused", productionService.unused());
        model.addAttribute("units", ProductionService.UNITS);
        model.addAttribute("today", LocalDate.now());
        return "production/materials";
    }

    @PostMapping("/materials/add")
    public String addMaterial(@RequestParam String name, @RequestParam String unit, RedirectAttributes redirect) {
        return change(redirect, "Material added.", () -> productionService.addMaterial(name, unit));
    }

    @PostMapping("/materials/remove")
    public String removeMaterial(@RequestParam Long id, RedirectAttributes redirect) {
        return change(redirect, "Material removed.", () -> productionService.removeMaterial(id));
    }

    /** One entry of one material: received, issued or wasted. Only what is received has a price. */
    @PostMapping("/materials/stock")
    public String saveStock(@RequestParam String date, @RequestParam Long materialId, @RequestParam String type,
                            @RequestParam String quantity, @RequestParam(defaultValue = "") String price,
                            RedirectAttributes redirect) {
        return change(redirect, "Stock saved.", () -> {
            if (!List.of("received", "issued", "wasted").contains(type) || quantity.isBlank()) {
                throw new InvalidProductionException("Choose the type and enter a quantity.");
            }
            productionService.saveStock(date, Map.of(type + "|" + materialId, quantity,
                    "price|" + materialId, type.equals("received") ? price : ""));
        });
    }

    @PostMapping("/materials/day/delete")
    public String deleteDay(@RequestParam Long materialId,
                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                            @RequestParam(defaultValue = "false") boolean confirmed,
                            HttpServletRequest request, Model model, RedirectAttributes redirect) {
        try {
            if (!confirmed) {
                StockDay day = productionService.day(materialId, date);
                List<String> lines = new ArrayList<>(List.of(day.material() + " on " + date));
                if (day.came().signum() > 0) {
                    lines.add("Received " + day.came().stripTrailingZeros().toPlainString() + " " + day.unit());
                }
                if (day.issued().signum() > 0) {
                    lines.add("Issued " + day.issued().stripTrailingZeros().toPlainString() + " " + day.unit());
                }
                if (day.spoiled().signum() > 0) {
                    lines.add("Wastage " + day.spoiled().stripTrailingZeros().toPlainString() + " " + day.unit());
                }
                return Confirmation.ask(model, request, "Delete this entry?", lines, "Yes, delete",
                        "/production/materials");
            }
        } catch (InvalidProductionException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/production/materials";
        }
        change(redirect, "Entry deleted.", () -> productionService.deleteDay(materialId, date));
        return "redirect:/production/materials";
    }

    private String recipePage(RecipeForm form, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("materials", productionService.materials());
        model.addAttribute("products", particularRepository.findAll(Sort.by("name")).stream()
                .map(Particular::getName).toList());
        model.addAttribute("recipes", productionService.recipes());
        return "production/recipes";
    }

    private static String change(RedirectAttributes redirect, String done, Runnable action) {
        try {
            action.run();
            redirect.addFlashAttribute("message", done);
        } catch (InvalidProductionException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/production/materials";
    }

    private static String[] values(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values != null ? values : new String[0];
    }

    private static String at(String[] values, int i) {
        return i < values.length ? values[i] : "";
    }
}
