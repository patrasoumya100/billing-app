package com.example.billing.controller;

import com.example.billing.dto.BatchForm;
import com.example.billing.dto.ProductionDay;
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

/** The factory's Production screen: Daily production, Recipes and Raw material stock. */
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

    /** The production of the chosen dates (the last week unless chosen), with a form for new figures or the entry being edited. */
    @GetMapping
    public String daily(@RequestParam(required = false) Long edit,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                        Model model, RedirectAttributes redirect) {
        BatchForm form = new BatchForm(null, LocalDate.now().toString(), List.of(new BatchForm.Line("", "")));
        if (edit != null) {
            try {
                ProductionBatch batch = productionService.batches(LocalDate.of(2000, 1, 1), LocalDate.now()).stream()
                        .filter(one -> one.getId().equals(edit)).findFirst()
                        .orElseThrow(() -> new InvalidProductionException("That entry is no longer there."));
                form = new BatchForm(batch.getId(), batch.getBatchDate().toString(), batch.getOutputs().stream()
                        .map(line -> new BatchForm.Line(line.getProduct(), String.valueOf(line.getPieces()))).toList());
            } catch (InvalidProductionException e) {
                redirect.addFlashAttribute("error", e.getMessage());
                return "redirect:/production";
            }
        }
        if (from != null) {
            model.addAttribute("from", from);
        }
        if (to != null) {
            model.addAttribute("to", to);
        }
        return page(form, model);
    }

    @PostMapping("/save")
    public String save(@RequestParam(required = false) Long id, @RequestParam String date,
                       HttpServletRequest request, Model model, RedirectAttributes redirect) {
        // read as arrays: a name with a comma in it must stay one value
        String[] products = values(request, "product");
        String[] pieces = values(request, "pieces");
        BatchForm form = new BatchForm(id, date, IntStream.range(0, products.length)
                .mapToObj(i -> new BatchForm.Line(products[i], at(pieces, i))).toList());
        try {
            Map<String, BigDecimal> taken = new LinkedHashMap<>();
            productionService.save(form).forEach(entry -> entry.getMaterials().forEach(line ->
                    taken.merge(line.getUnit() + " " + line.getName(), line.getQuantity(), BigDecimal::add)));
            redirect.addFlashAttribute("message", "Saved. Raw material taken from stock: " + taken.entrySet().stream()
                    .map(one -> one.getValue().stripTrailingZeros().toPlainString() + " " + one.getKey())
                    .collect(Collectors.joining(", ")) + ".");
        } catch (InvalidProductionException e) {
            // the page again with what was typed
            model.addAttribute("error", e.getMessage());
            return page(form, model);
        }
        return "redirect:/production";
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
                    List.of("Production already saved stays as it is"), "Yes, delete", "/production/recipes");
        }
        productionService.deleteRecipe(id);
        redirect.addFlashAttribute("message", "Recipe deleted.");
        return "redirect:/production/recipes";
    }

    @PostMapping("/delete")
    public String delete(@RequestParam Long id, @RequestParam(defaultValue = "false") boolean confirmed,
                         HttpServletRequest request, Model model, RedirectAttributes redirect) {
        try {
            if (!confirmed) {
                ProductionBatch batch = productionService.batch(id);
                return Confirmation.ask(model, request, "Delete this production?", List.of("Date " + batch.getBatchDate(),
                        "Its raw material goes back into stock"), "Yes, delete", "/production");
            }
            productionService.delete(id);
            redirect.addFlashAttribute("message", "Production deleted.");
        } catch (InvalidProductionException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/production";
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

    /** One purchase, or spoiled quantity, of one material. */
    @PostMapping("/materials/stock")
    public String saveStock(@RequestParam String date, @RequestParam Long materialId,
                            @RequestParam(defaultValue = "") String price,
                            @RequestParam(defaultValue = "") String received,
                            @RequestParam(defaultValue = "") String wasted, RedirectAttributes redirect) {
        return change(redirect, "Stock saved.", () -> productionService.saveStock(date, Map.of(
                "price|" + materialId, price, "received|" + materialId, received, "wasted|" + materialId, wasted)));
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
                    lines.add("Came " + day.came().stripTrailingZeros().toPlainString() + " " + day.unit());
                }
                if (day.spoiled().signum() > 0) {
                    lines.add("Spoiled " + day.spoiled().stripTrailingZeros().toPlainString() + " " + day.unit());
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

    private String page(BatchForm form, Model model) {
        List<Recipe> recipes = productionService.recipes();
        model.addAttribute("form", form);
        model.addAttribute("materials", productionService.materials());
        model.addAttribute("recipes", recipes);
        // for working out the material on the page while the figures are typed
        model.addAttribute("needs", recipes.stream().collect(Collectors.toMap(Recipe::getProduct,
                recipe -> Map.of("pieces", recipe.getPieces(), "materials", recipe.getMaterials().stream()
                        .map(line -> Map.of("id", line.getMaterialId(), "quantity", line.getQuantity())).toList()),
                (a, b) -> a)));
        LocalDate to = model.getAttribute("to") instanceof LocalDate date ? date : LocalDate.now();
        LocalDate from = model.getAttribute("from") instanceof LocalDate date ? date : to.minusDays(6);
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        List<ProductionDay> days = productionService.productionDays(from, to);
        model.addAttribute("days", days);
        // a column for each material those days took
        Map<Long, String> columns = new LinkedHashMap<>();
        days.forEach(day -> day.entries().forEach(entry -> entry.getMaterials().forEach(line ->
                columns.put(line.getMaterialId(), line.getName() + " (" + line.getUnit() + ")"))));
        model.addAttribute("columns", columns);
        model.addAttribute("today", LocalDate.now());
        return "production/daily";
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
