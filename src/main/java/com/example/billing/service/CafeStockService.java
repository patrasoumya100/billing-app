package com.example.billing.service;

import com.example.billing.dto.CafeStockReport;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.CafeStockEntry;
import com.example.billing.model.SaleUnit;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.repository.CafeStockEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Stock of the café items that are counted. An item with none left cannot be ordered.
 * What is left carries over to the next day.
 */
@Service
@Transactional
public class CafeStockService {

    private final CafeMenuItemRepository menuRepository;
    private final CafeStockEntryRepository entryRepository;

    public CafeStockService(CafeMenuItemRepository menuRepository, CafeStockEntryRepository entryRepository) {
        this.menuRepository = menuRepository;
        this.entryRepository = entryRepository;
    }

    /** Refuses a counted item that has none left. Call it before putting the item on an order. */
    @Transactional(readOnly = true)
    public void requireStock(Long menuItemId, int needed) {
        CafeMenuItem item = menuItemId == null ? null : menuRepository.findById(menuItemId).orElse(null);
        if (item != null && item.isTrackStock() && item.getStockQuantity() <= 0) {
            throw new InvalidCafeException(item.getName() + " is out of stock. Enter what arrived under Inventory.");
        }
        if (item != null && item.isTrackStock() && item.getStockQuantity() < needed) {
            throw new InvalidCafeException("Only " + item.getStockText() + " " + item.getName() + " left, and "
                    + "this takes " + item.getUnit().show(needed) + ".");
        }
    }

    /** Takes it out of stock when it is ordered. False when the item is not counted. */
    public boolean take(Long menuItemId, int quantity) {
        return move(menuItemId, quantity);
    }

    /** Puts back what was taken off an order or a cancelled bill. */
    public void giveBack(Long menuItemId, int quantity) {
        if (quantity > 0) {
            move(menuItemId, -quantity);
        }
    }

    private boolean move(Long menuItemId, int sold) {
        CafeMenuItem item = menuItemId == null ? null : menuRepository.findById(menuItemId).orElse(null);
        if (item == null || !item.isTrackStock()) {
            return false;
        }
        item.setStockQuantity(item.getStockQuantity() - sold);
        entryRepository.save(new CafeStockEntry(item.getId(), item.getName(), CafeStockEntry.SOLD, sold));
        return true;
    }

    /**
     * Saves the Stock screen: for each row shown, whether it is counted and what came in or was thrown
     * away. The fields are "received|id" and "wasted|id". Entering something received starts the count.
     * "actual|id" is what was counted on the shelf, after those; a different count is corrected to it,
     * with the one "note" of the screen.
     */
    public void save(List<Long> shown, Set<Long> tracked, Map<String, String> fields) {
        for (CafeMenuItem item : menuRepository.findAllById(shown)) {
            int received = number(fields.get("received|" + item.getId()), item);
            int wasted = number(fields.get("wasted|" + item.getId()), item);
            String typed = fields.get("actual|" + item.getId());
            Integer actual = typed == null || typed.isBlank() ? null : number(typed, item);
            if (!tracked.contains(item.getId()) && received == 0 && wasted == 0 && actual == null) {
                item.setTrackStock(false); // the count is kept, so the report still adds up
                continue;
            }
            if (wasted > 0 && wasted > item.getStockQuantity() + received) {
                throw new InvalidCafeException("There is not that much " + item.getName() + " to waste.");
            }
            item.setTrackStock(true);
            item.setStockQuantity(item.getStockQuantity() + received - wasted);
            record(item, CafeStockEntry.RECEIVED, received);
            record(item, CafeStockEntry.WASTED, wasted);
            if (actual != null && actual != item.getStockQuantity()) {
                entryRepository.save(new CafeStockEntry(item.getId(), item.getName(), CafeStockEntry.ADJUSTED,
                        actual - item.getStockQuantity())
                        .correcting(item.getStockQuantity(), CurrentUser.name(), CurrentUser.note(fields.get("note"))));
                item.setStockQuantity(actual);
            }
        }
    }

    /** Stock from one date to another. What was there at the start comes from everything entered before. */
    @Transactional(readOnly = true)
    public CafeStockReport report(LocalDate from, LocalDate to) {
        Map<Long, String> names = menuRepository.findAll().stream()
                .collect(Collectors.toMap(CafeMenuItem::getId, CafeMenuItem::getName));
        return StockLedger.report(entryRepository.findByRecordedAtBeforeOrderByRecordedAt(to.plusDays(1).atStartOfDay())
                .stream()
                .map(entry -> new StockLedger.Movement(names.getOrDefault(entry.getMenuItemId(), entry.getItemName()),
                        entry.getType(), entry.getQuantity(), entry.getRecordedAt(), entry.getCountBefore(),
                        entry.getEnteredBy(), entry.getNote()))
                .toList(), from);
    }

    private void record(CafeMenuItem item, String type, int quantity) {
        if (quantity > 0) {
            entryRepository.save(new CafeStockEntry(item.getId(), item.getName(), type, quantity));
        }
    }

    /** What was typed, in what stock is counted in: pieces, or g or ml for an amount typed in kg or litres. */
    static int number(String value, CafeMenuItem item) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        SaleUnit unit = item.getUnit();
        try {
            int number = new BigDecimal(value.trim()).multiply(BigDecimal.valueOf(unit.getPer())).intValueExact();
            if (number >= 0 && number <= (unit.isMeasured() ? 10_000_000 : 100_000)) {
                return number;
            }
        } catch (NumberFormatException | ArithmeticException e) {
            // reported below
        }
        throw new InvalidCafeException(unit.isMeasured()
                ? "Enter how much " + item.getName() + " in " + unit.getPriced() + "."
                : "Enter a whole number for " + item.getName() + ".");
    }
}
