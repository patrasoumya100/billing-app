package com.example.billing.service;

import com.example.billing.dto.CafeStockReport;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.CafeStockEntry;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.repository.CafeStockEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    public void requireStock(Long menuItemId) {
        CafeMenuItem item = menuItemId == null ? null : menuRepository.findById(menuItemId).orElse(null);
        if (item != null && item.isTrackStock() && item.getStockQuantity() <= 0) {
            throw new InvalidCafeException(item.getName() + " is out of stock. Enter what arrived on the Stock screen.");
        }
    }

    /** Takes one out of stock when it is ordered. False when the item is not counted. */
    public boolean take(Long menuItemId) {
        return move(menuItemId, 1);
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
     */
    public void save(List<Long> shown, Set<Long> tracked, Map<String, String> fields) {
        for (CafeMenuItem item : menuRepository.findAllById(shown)) {
            int received = number(fields.get("received|" + item.getId()), item);
            int wasted = number(fields.get("wasted|" + item.getId()), item);
            if (!tracked.contains(item.getId()) && received == 0 && wasted == 0) {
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
        }
    }

    /** Stock from one date to another. What was there at the start comes from everything entered before. */
    @Transactional(readOnly = true)
    public CafeStockReport report(LocalDate from, LocalDate to) {
        Map<Long, String> names = menuRepository.findAll().stream()
                .collect(Collectors.toMap(CafeMenuItem::getId, CafeMenuItem::getName));
        Map<String, Integer> stock = new HashMap<>();
        Map<String, CafeStockReport.Row> items = new TreeMap<>();
        Map<LocalDate, Map<String, CafeStockReport.Row>> days = new TreeMap<>(Comparator.reverseOrder());

        for (CafeStockEntry entry : entryRepository.findByRecordedAtBeforeOrderByRecordedAt(to.plusDays(1).atStartOfDay())) {
            String item = names.getOrDefault(entry.getMenuItemId(), entry.getItemName());
            if (CafeStockEntry.CARRIED.equals(entry.getType())) {
                // not a movement: it only shifts what was there, so a row already started moves with it
                int quantity = entry.getQuantity();
                stock.merge(item, quantity, Integer::sum);
                items.computeIfPresent(item, (name, row) -> new CafeStockReport.Row(row.date(), name,
                        row.opening() + quantity, row.received(), row.sold(), row.wasted(), row.closing() + quantity));
                continue;
            }
            LocalDate date = entry.getRecordedAt().toLocalDate();
            int received = of(entry, CafeStockEntry.RECEIVED);
            int sold = of(entry, CafeStockEntry.SOLD);
            int wasted = of(entry, CafeStockEntry.WASTED);
            int before = stock.getOrDefault(item, 0);
            int after = before + received - sold - wasted;
            stock.put(item, after);
            if (!date.isBefore(from)) {
                CafeStockReport.Row row = new CafeStockReport.Row(date, item, before, received, sold, wasted, after);
                items.merge(item, row, CafeStockService::join);
                days.computeIfAbsent(date, d -> new TreeMap<>()).merge(item, row, CafeStockService::join);
            }
        }
        // items with stock but no movement in the period still have it
        stock.forEach((item, quantity) -> {
            if (quantity != 0) {
                items.putIfAbsent(item, new CafeStockReport.Row(null, item, quantity, 0, 0, 0, quantity));
            }
        });

        CafeStockReport.Row total = items.values().stream().reduce(
                new CafeStockReport.Row(null, "Total", 0, 0, 0, 0, 0),
                (a, b) -> new CafeStockReport.Row(null, "Total", a.opening() + b.opening(),
                        a.received() + b.received(), a.sold() + b.sold(), a.wasted() + b.wasted(),
                        a.closing() + b.closing()));
        return new CafeStockReport(List.copyOf(items.values()), total,
                days.values().stream().flatMap(day -> day.values().stream()).toList());
    }

    /** Two movements of the same item, the earlier one first. */
    private static CafeStockReport.Row join(CafeStockReport.Row first, CafeStockReport.Row then) {
        return new CafeStockReport.Row(first.date(), first.item(), first.opening(), first.received() + then.received(),
                first.sold() + then.sold(), first.wasted() + then.wasted(), then.closing());
    }

    private static int of(CafeStockEntry entry, String type) {
        return entry.getType().equals(type) ? entry.getQuantity() : 0;
    }

    private void record(CafeMenuItem item, String type, int quantity) {
        if (quantity > 0) {
            entryRepository.save(new CafeStockEntry(item.getId(), item.getName(), type, quantity));
        }
    }

    private static int number(String value, CafeMenuItem item) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            int number = Integer.parseInt(value.trim());
            if (number >= 0 && number <= 100_000) {
                return number;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new InvalidCafeException("Enter a whole number for " + item.getName() + ".");
    }
}
