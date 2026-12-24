package com.example.billing.service;

import com.example.billing.dto.BatchForm;
import com.example.billing.dto.ProductionDay;
import com.example.billing.dto.ProductionReport;
import com.example.billing.dto.RecipeForm;
import com.example.billing.dto.StockDay;
import com.example.billing.model.*;
import com.example.billing.repository.ProductionBatchRepository;
import com.example.billing.repository.RawMaterialEntryRepository;
import com.example.billing.repository.RawMaterialRepository;
import com.example.billing.repository.RecipeRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

/** Raw material stock, recipes, and production: the pieces made take their recipe's material from stock. */
@Service
@Transactional
public class ProductionService {

    public static final List<String> UNITS = List.of("kg", "g", "litre", "ml", "packet", "bag", "piece");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final BigDecimal MOST = new BigDecimal("1000000");

    private final RawMaterialRepository materialRepository;
    private final RawMaterialEntryRepository entryRepository;
    private final ProductionBatchRepository batchRepository;

    private final RecipeRepository recipeRepository;

    public ProductionService(RawMaterialRepository materialRepository, RawMaterialEntryRepository entryRepository,
                             ProductionBatchRepository batchRepository, RecipeRepository recipeRepository) {
        this.recipeRepository = recipeRepository;
        this.materialRepository = materialRepository;
        this.entryRepository = entryRepository;
        this.batchRepository = batchRepository;
    }

    @Transactional(readOnly = true)
    public List<RawMaterial> materials() {
        return materialRepository.findAllByOrderByNameAsc();
    }

    /** Materials nothing has been recorded against, which may be removed. */
    @Transactional(readOnly = true)
    public Set<Long> unused() {
        Set<Long> unused = new HashSet<>();
        materials().stream().filter(material -> !entryRepository.existsByMaterialId(material.getId()))
                .forEach(material -> unused.add(material.getId()));
        return unused;
    }

    public void addMaterial(String name, String unit) {
        String title = name == null ? "" : name.trim();
        if (title.isEmpty()) {
            throw new InvalidProductionException("Give the material a name.");
        }
        if (!UNITS.contains(unit)) {
            throw new InvalidProductionException("Choose a unit.");
        }
        if (materialRepository.existsByNameIgnoreCase(title)) {
            throw new InvalidProductionException(title + " is already in the list.");
        }
        materialRepository.save(new RawMaterial(title, unit));
    }

    public void removeMaterial(Long id) {
        if (entryRepository.existsByMaterialId(id)) {
            throw new InvalidProductionException("This material has records, so it stays.");
        }
        if (recipes().stream().anyMatch(recipe -> recipe.getMaterials().stream()
                .anyMatch(line -> line.getMaterialId().equals(id)))) {
            throw new InvalidProductionException("This material is in a recipe, so it stays.");
        }
        materialRepository.deleteById(id);
    }

    /** Records what arrived or was spoiled. The fields are "received|id", "wasted|id" and "price|id". */
    public void saveStock(String date, Map<String, String> fields) {
        LocalDate day = date(date);
        for (RawMaterial material : materials()) {
            BigDecimal received = quantity(fields.get("received|" + material.getId()), material.getName());
            BigDecimal wasted = quantity(fields.get("wasted|" + material.getId()), material.getName());
            BigDecimal stock = material.getStock().add(received).subtract(wasted);
            if (stock.signum() < 0) {
                throw new InvalidProductionException("There is not that much " + material.getName() + " to waste.");
            }
            material.setStock(stock);
            BigDecimal price = price(fields.get("price|" + material.getId()), material.getName());
            if (price != null) {
                material.setPrice(price); // before recording, so these entries carry it
            }
            record(material, RawMaterialEntry.RECEIVED, received, day, null);
            record(material, RawMaterialEntry.WASTED, wasted, day, null);
        }
    }

    @Transactional(readOnly = true)
    public ProductionBatch batch(Long id) {
        return batchRepository.findById(id)
                .orElseThrow(() -> new InvalidProductionException("That batch is no longer there."));
    }

    @Transactional(readOnly = true)
    public List<ProductionBatch> batches(LocalDate from, LocalDate to) {
        List<ProductionBatch> batches = batchRepository.findByBatchDateBetweenOrderByBatchDateDescIdDesc(from, to);
        batches.forEach(batch -> {
            batch.getMaterials().size(); // read while the database is open
            batch.getOutputs().size();
        });
        return batches;
    }

    @Transactional(readOnly = true)
    public List<Recipe> recipes() {
        List<Recipe> recipes = recipeRepository.findAllByOrderByProductAsc();
        recipes.forEach(recipe -> recipe.getMaterials().size()); // read while the database is open
        return recipes;
    }

    /** Saves a product's recipe, replacing the one it had. */
    public void saveRecipe(RecipeForm form) {
        if (blank(form.product())) {
            throw new InvalidProductionException("Choose the product.");
        }
        String product = form.product().trim();
        int pieces = count(form.pieces(), product);
        if (pieces == 0) {
            throw new InvalidProductionException("Enter how many pieces the material makes.");
        }
        Map<Long, BatchMaterial> lines = new LinkedHashMap<>();
        for (RecipeForm.Line row : form.lines()) {
            if (blank(row.materialId()) && blank(row.quantity())) {
                continue;
            }
            if (blank(row.materialId())) {
                throw new InvalidProductionException("Choose the material for each quantity.");
            }
            RawMaterial material = material(row.materialId());
            BigDecimal quantity = quantity(row.quantity(), material.getName());
            if (quantity.signum() == 0) {
                throw new InvalidProductionException("Enter how much " + material.getName() + " is needed.");
            }
            if (lines.put(material.getId(), new BatchMaterial(material, quantity)) != null) {
                throw new InvalidProductionException(material.getName() + " is listed twice.");
            }
        }
        if (lines.isEmpty()) {
            throw new InvalidProductionException("Add at least one raw material.");
        }
        Recipe recipe = recipeRepository.findByProduct(product).orElseGet(Recipe::new);
        recipe.setProduct(product);
        recipe.setPieces(pieces);
        recipe.getMaterials().clear();
        recipe.getMaterials().addAll(lines.values());
        recipeRepository.save(recipe);
    }

    public void deleteRecipe(Long id) {
        recipeRepository.deleteById(id);
    }

    /**
     * Saves the units made, one entry for each product, taking from stock what the recipes need. Editing
     * replaces the entry with that id.
     */
    public List<ProductionBatch> save(BatchForm form) {
        ProductionBatch edited = form.id() == null ? null : batch(form.id());
        LocalDate day = date(form.date());
        if (edited != null) {
            giveBack(edited.getId());
        }

        List<BatchOutput> outputs = new ArrayList<>();
        List<Map<Long, BigDecimal>> needs = new ArrayList<>();
        Map<Long, BigDecimal> total = new LinkedHashMap<>();
        for (BatchForm.Line row : form.lines()) {
            if (blank(row.product()) && blank(row.pieces())) {
                continue;
            }
            if (blank(row.product())) {
                throw new InvalidProductionException("Choose the product for each line.");
            }
            String product = row.product().trim();
            int units = count(row.pieces(), product);
            if (units == 0) {
                throw new InvalidProductionException("Enter how many " + product + " were made.");
            }
            Recipe recipe = recipeRepository.findByProduct(product).orElseThrow(() ->
                    new InvalidProductionException("Save a recipe for " + product + " first."));
            Map<Long, BigDecimal> need = new LinkedHashMap<>();
            recipe.getMaterials().forEach(line -> need.put(line.getMaterialId(),
                    line.getQuantity().multiply(BigDecimal.valueOf(units))
                            .divide(BigDecimal.valueOf(recipe.getPieces()), 3, RoundingMode.HALF_UP)));
            need.forEach((id, quantity) -> total.merge(id, quantity, BigDecimal::add));
            outputs.add(new BatchOutput(product, units));
            needs.add(need);
        }
        if (outputs.isEmpty()) {
            throw new InvalidProductionException("Enter how many units were made.");
        }
        // before anything is written, so a refused entry leaves nothing behind
        total.forEach((id, quantity) -> {
            RawMaterial material = materialRepository.findById(id).orElseThrow();
            if (quantity.compareTo(material.getStock()) > 0) {
                throw new InvalidProductionException("This needs " + plain(quantity) + " " + material.getUnit() + " of "
                        + material.getName() + " but only " + plain(material.getStock())
                        + " is in stock. Enter what arrived under Raw material stock.");
            }
        });

        List<ProductionBatch> saved = new ArrayList<>();
        for (int i = 0; i < outputs.size(); i++) {
            ProductionBatch batch = i == 0 && edited != null ? edited : new ProductionBatch();
            batch.setBatchDate(day);
            batch.getMaterials().clear();
            batch.getOutputs().clear();
            batch.getOutputs().add(outputs.get(i));
            ProductionBatch stored = batchRepository.save(batch);
            needs.get(i).forEach((id, quantity) -> {
                RawMaterial material = materialRepository.findById(id).orElseThrow();
                material.setStock(material.getStock().subtract(quantity));
                record(material, RawMaterialEntry.USED, quantity, day, stored.getId());
                stored.getMaterials().add(new BatchMaterial(material, quantity));
            });
            saved.add(stored);
        }
        return saved;
    }

    /** The production of a period, day by day, newest first. */
    @Transactional(readOnly = true)
    public List<ProductionDay> productionDays(LocalDate from, LocalDate to) {
        Map<LocalDate, List<ProductionBatch>> dates = new LinkedHashMap<>();
        batches(from, to).forEach(batch ->
                dates.computeIfAbsent(batch.getBatchDate(), date -> new ArrayList<>()).add(batch));
        return dates.entrySet().stream().map(entry -> {
            Map<Long, BigDecimal> totals = new HashMap<>();
            entry.getValue().forEach(batch -> batch.getMaterials().forEach(line ->
                    totals.merge(line.getMaterialId(), line.getQuantity(), BigDecimal::add)));
            return new ProductionDay(entry.getKey(), entry.getValue(), totals);
        }).toList();
    }

    /** Deletes a batch entered by mistake; its raw material goes back into stock. */
    public void delete(Long id) {
        ProductionBatch batch = batch(id);
        giveBack(id);
        batchRepository.delete(batch);
    }

    @Transactional(readOnly = true)
    public ProductionReport report(LocalDate from, LocalDate to) {
        Map<Long, List<RawMaterialEntry>> entries = new HashMap<>();
        entryRepository.findByEntryDateLessThanEqual(to)
                .forEach(entry -> entries.computeIfAbsent(entry.getMaterialId(), id -> new ArrayList<>()).add(entry));
        List<ProductionReport.Material> materials = materials().stream().map(material -> {
            List<RawMaterialEntry> own = entries.getOrDefault(material.getId(), List.of());
            BigDecimal opening = BigDecimal.ZERO, received = BigDecimal.ZERO, used = BigDecimal.ZERO, wasted = BigDecimal.ZERO;
            BigDecimal receivedValue = BigDecimal.ZERO;
            for (RawMaterialEntry entry : own) {
                BigDecimal quantity = entry.getQuantity();
                boolean came = entry.getType().equals(RawMaterialEntry.RECEIVED);
                if (entry.getType().equals(RawMaterialEntry.CARRIED)) {
                    opening = opening.add(quantity);
                } else if (entry.getEntryDate().isBefore(from)) {
                    opening = came ? opening.add(quantity) : opening.subtract(quantity);
                } else if (came) {
                    received = received.add(quantity);
                    receivedValue = receivedValue.add(value(quantity, priceOf(entry, material)));
                } else if (entry.getType().equals(RawMaterialEntry.WASTED)) {
                    wasted = wasted.add(quantity);
                } else {
                    used = used.add(quantity);
                }
            }
            BigDecimal left = opening.add(received).subtract(used).subtract(wasted);
            BigDecimal average = average(own, material);
            return new ProductionReport.Material(material.getId(), material.getName(), material.getUnit(), opening,
                    received, used, wasted, left, average != null, receivedValue, value(used, average),
                    value(wasted, average), value(left, average));
        }).toList();
        return new ProductionReport(materials, batches(from, to));
    }

    /** What came and what was spoiled, material by material for each day, newest first. */
    @Transactional(readOnly = true)
    public List<StockDay> days(LocalDate from, LocalDate to) {
        Map<Long, RawMaterial> materials = new HashMap<>();
        materials().forEach(material -> materials.put(material.getId(), material));
        Map<String, StockDay> days = new HashMap<>();
        for (RawMaterialEntry entry : entryRepository.findByEntryDateBetween(from, to)) {
            boolean came = entry.getType().equals(RawMaterialEntry.RECEIVED);
            RawMaterial material = materials.get(entry.getMaterialId());
            if (material == null || !came && !entry.getType().equals(RawMaterialEntry.WASTED)) {
                continue;
            }
            BigDecimal quantity = entry.getQuantity();
            BigDecimal price = priceOf(entry, material);
            days.merge(entry.getEntryDate() + "|" + material.getId(), new StockDay(entry.getEntryDate(),
                            material.getId(), material.getName(), material.getUnit(),
                            came ? quantity : BigDecimal.ZERO,
                            came && price != null ? value(quantity, price) : null,
                            came ? BigDecimal.ZERO : quantity),
                    (a, b) -> new StockDay(a.date(), a.materialId(), a.material(), a.unit(), a.came().add(b.came()),
                            sum(a.cost(), b.cost()), a.spoiled().add(b.spoiled())));
        }
        return days.values().stream()
                .sorted(Comparator.comparing(StockDay::date).reversed()
                        .thenComparing(StockDay::material, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** One row of the day-wise list. */
    @Transactional(readOnly = true)
    public StockDay day(Long materialId, LocalDate date) {
        return days(date, date).stream().filter(day -> day.materialId().equals(materialId)).findFirst()
                .orElseThrow(() -> new InvalidProductionException("That entry is no longer there."));
    }

    /** Takes back a day's entry made by mistake: what came leaves the stock and what was spoiled returns. */
    public void deleteDay(Long materialId, LocalDate date) {
        StockDay day = day(materialId, date);
        RawMaterial material = materialRepository.findById(materialId).orElseThrow();
        BigDecimal stock = material.getStock().subtract(day.came()).add(day.spoiled());
        if (stock.signum() < 0) {
            throw new InvalidProductionException(usedUp(material, stock.negate()));
        }
        material.setStock(stock);
        entryRepository.deleteAll(entryRepository.findByEntryDateBetween(date, date).stream()
                .filter(entry -> entry.getMaterialId().equals(materialId)
                        && (entry.getType().equals(RawMaterialEntry.RECEIVED)
                        || entry.getType().equals(RawMaterialEntry.WASTED)))
                .toList());
    }

    /** Why a day's entry cannot go: names the newest production entries that would give back enough of the material. */
    private String usedUp(RawMaterial material, BigDecimal shortBy) {
        List<String> named = new ArrayList<>();
        BigDecimal back = BigDecimal.ZERO;
        for (ProductionBatch batch : batchRepository.findAll(Sort.by(Sort.Direction.DESC, "batchDate", "id"))) {
            BigDecimal used = batch.getMaterials().stream()
                    .filter(line -> line.getMaterialId().equals(material.getId()))
                    .map(BatchMaterial::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (used.signum() > 0 && back.compareTo(shortBy) < 0) {
                back = back.add(used);
                named.add(batch.getBatchDate().format(DAY) + " ("
                        + batch.getOutputs().stream().map(BatchOutput::getProduct).collect(Collectors.joining(", "))
                        + ")");
            }
        }
        if (named.isEmpty()) {
            return "Some of that " + material.getName() + " has already gone from stock as spoiled on another day.";
        }
        return "Some of that " + material.getName() + " is already used. First delete "
                + (named.size() == 1 ? "this entry" : "these entries") + " on the Daily production tab: "
                + String.join("; ", named) + ".";
    }

    /** The stock history of a period, as it was entered or taken by production. */
    @Transactional(readOnly = true)
    public List<RawMaterialEntry> history(LocalDate from, LocalDate to) {
        return entryRepository.findByEntryDateBetween(from, to).stream()
                .filter(entry -> !entry.getType().equals(RawMaterialEntry.CARRIED))
                .sorted(Comparator.comparing(RawMaterialEntry::getEntryDate))
                .toList();
    }

    /** How many records clean up would delete: production entries, purchases and spoiled quantities. */
    @Transactional(readOnly = true)
    public int recordsBetween(LocalDate from, LocalDate to) {
        return batches(from, to).size() + (int) history(from, to).stream()
                .filter(entry -> !entry.getType().equals(RawMaterialEntry.USED)).count();
    }

    /**
     * Clean up: deletes the period's production and stock history. What it added up to is carried forward
     * for each material, at the average price, so the stock screen still agrees with what is in stock.
     */
    public void deleteRecords(LocalDate from, LocalDate to) {
        List<RawMaterialEntry> entries = entryRepository.findByEntryDateBetween(from, to);
        for (RawMaterial material : materials()) {
            List<RawMaterialEntry> own = entries.stream()
                    .filter(entry -> entry.getMaterialId().equals(material.getId())).toList();
            BigDecimal net = own.stream().map(entry -> entry.getType().equals(RawMaterialEntry.RECEIVED)
                            || entry.getType().equals(RawMaterialEntry.CARRIED)
                            ? entry.getQuantity() : entry.getQuantity().negate())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (net.signum() != 0) {
                BigDecimal price = average(entryRepository.findByEntryDateLessThanEqual(to).stream()
                        .filter(entry -> entry.getMaterialId().equals(material.getId())).toList(), material);
                entryRepository.save(new RawMaterialEntry(material.getId(), RawMaterialEntry.CARRIED, net, to, null,
                        price == null ? null : price.setScale(2, RoundingMode.HALF_UP)));
            }
        }
        entryRepository.deleteAll(entries);
        batchRepository.deleteAll(batches(from, to));
    }

    /** The price of that day; entries made before prices were kept take the material's price. */
    private static BigDecimal priceOf(RawMaterialEntry entry, RawMaterial material) {
        return entry.getPrice() != null ? entry.getPrice() : material.getPrice();
    }

    /** What a unit has cost on average over the purchases, or null when no price is known. */
    private static BigDecimal average(List<RawMaterialEntry> entries, RawMaterial material) {
        BigDecimal quantity = BigDecimal.ZERO, paid = BigDecimal.ZERO;
        for (RawMaterialEntry entry : entries) {
            BigDecimal price = priceOf(entry, material);
            boolean bought = entry.getType().equals(RawMaterialEntry.RECEIVED)
                    || entry.getType().equals(RawMaterialEntry.CARRIED) && entry.getQuantity().signum() > 0;
            if (bought && price != null) {
                quantity = quantity.add(entry.getQuantity());
                paid = paid.add(entry.getQuantity().multiply(price));
            }
        }
        return quantity.signum() == 0 ? material.getPrice() : paid.divide(quantity, 6, RoundingMode.HALF_UP);
    }

    private static BigDecimal value(BigDecimal quantity, BigDecimal price) {
        return price == null ? BigDecimal.ZERO : quantity.multiply(price).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal sum(BigDecimal a, BigDecimal b) {
        return a == null ? b : b == null ? a : a.add(b);
    }

    /** Null when left empty, which keeps the price as it is. */
    private static BigDecimal price(String value, String name) {
        if (blank(value)) {
            return null;
        }
        try {
            BigDecimal price = new BigDecimal(value.trim());
            if (price.signum() >= 0 && price.stripTrailingZeros().scale() <= 2 && price.compareTo(MOST) <= 0) {
                return price;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new InvalidProductionException("Enter a price for " + name + ".");
    }

    private void giveBack(Long batchId) {
        List<RawMaterialEntry> entries = entryRepository.findByBatchId(batchId);
        entries.forEach(entry -> materialRepository.findById(entry.getMaterialId())
                .ifPresent(material -> material.setStock(material.getStock().add(entry.getQuantity()))));
        entryRepository.deleteAll(entries);
    }

    private void record(RawMaterial material, String type, BigDecimal quantity, LocalDate date, Long batchId) {
        if (quantity.signum() > 0) {
            entryRepository.save(new RawMaterialEntry(material.getId(), type, quantity, date, batchId,
                    material.getPrice()));
        }
    }

    private RawMaterial material(String id) {
        try {
            return materialRepository.findById(Long.valueOf(id.trim()))
                    .orElseThrow(() -> new InvalidProductionException("That material is no longer there."));
        } catch (NumberFormatException e) {
            throw new InvalidProductionException("That material is no longer there.");
        }
    }

    private static LocalDate date(String value) {
        try {
            LocalDate date = LocalDate.parse(value == null ? "" : value.trim());
            if (!date.isAfter(LocalDate.now())) {
                return date;
            }
        } catch (DateTimeParseException e) {
            // reported below
        }
        throw new InvalidProductionException("Choose a date, today or earlier.");
    }

    private static BigDecimal quantity(String value, String name) {
        if (blank(value)) {
            return BigDecimal.ZERO;
        }
        try {
            BigDecimal quantity = new BigDecimal(value.trim());
            if (quantity.signum() >= 0 && quantity.scale() <= 3 && quantity.compareTo(MOST) <= 0) {
                return quantity;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new InvalidProductionException("Enter a quantity for " + name + ".");
    }

    private static int count(String value, String product) {
        try {
            int count = Integer.parseInt(value == null ? "" : value.trim());
            if (count >= 0 && count <= 1_000_000) {
                return count;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new InvalidProductionException("Enter a whole number for " + product + ".");
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
