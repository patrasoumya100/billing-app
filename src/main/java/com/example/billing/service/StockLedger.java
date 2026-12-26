package com.example.billing.service;

import com.example.billing.dto.CafeStockReport;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Turns stock movements into a report. Used by the café and snacks. */
final class StockLedger {

    static final String RECEIVED = "RECEIVED";
    static final String WASTED = "WASTED";
    static final String SOLD = "SOLD";
    /** The count was wrong: what was added (or, below zero, taken off) to match what is there. */
    static final String ADJUSTED = "ADJUSTED";
    /** Not a movement: the total of movements that clean up removed. */
    static final String CARRIED = "CARRIED";

    record Movement(String item, String type, int quantity, LocalDateTime recordedAt,
                    Integer countBefore, String by, String note) {
    }

    private StockLedger() {
    }

    /** The movements up to the end of the period, oldest first. Those before {@code from} make the opening stock. */
    static CafeStockReport report(List<Movement> movements, LocalDate from) {
        Map<String, Integer> stock = new HashMap<>();
        Map<String, CafeStockReport.Row> items = new TreeMap<>();
        Map<LocalDate, Map<String, CafeStockReport.Row>> days = new TreeMap<>(Comparator.reverseOrder());
        List<CafeStockReport.Correction> corrections = new ArrayList<>();

        for (Movement movement : movements) {
            String item = movement.item();
            LocalDate date = movement.recordedAt().toLocalDate();
            if (CARRIED.equals(movement.type())) {
                // it only shifts what was there, so a row already started moves with it
                int quantity = movement.quantity();
                stock.merge(item, quantity, Integer::sum);
                items.computeIfPresent(item, (name, row) -> new CafeStockReport.Row(row.date(), name,
                        row.opening() + quantity, row.received(), row.sold(), row.wasted(), row.corrected(),
                        row.closing() + quantity));
                continue;
            }
            int received = of(movement, RECEIVED);
            int sold = of(movement, SOLD);
            int wasted = of(movement, WASTED);
            int before = stock.getOrDefault(item, 0);
            int corrected = of(movement, ADJUSTED);
            int after = before + received - sold - wasted + corrected;
            stock.put(item, after);
            if (!date.isBefore(from)) {
                CafeStockReport.Row row = new CafeStockReport.Row(date, item, before, received, sold, wasted,
                        corrected, after);
                if (movement.countBefore() != null) { // only corrections and noted entries keep it
                    corrections.add(0, new CafeStockReport.Correction(movement.recordedAt(), item, movement.type(),
                            movement.countBefore(), movement.countBefore() + received - wasted + corrected, movement.by(), movement.note()));
                }
                items.merge(item, row, StockLedger::join);
                days.computeIfAbsent(date, d -> new TreeMap<>()).merge(item, row, StockLedger::join);
            }
        }
        // items with stock but no movement in the period still have it
        stock.forEach((item, quantity) -> {
            if (quantity != 0) {
                items.putIfAbsent(item, new CafeStockReport.Row(null, item, quantity, 0, 0, 0, 0, quantity));
            }
        });

        CafeStockReport.Row total = items.values().stream().reduce(
                new CafeStockReport.Row(null, "Total", 0, 0, 0, 0, 0, 0),
                (a, b) -> new CafeStockReport.Row(null, "Total", a.opening() + b.opening(),
                        a.received() + b.received(), a.sold() + b.sold(), a.wasted() + b.wasted(),
                        a.corrected() + b.corrected(), a.closing() + b.closing()));
        return new CafeStockReport(List.copyOf(items.values()), total,
                days.values().stream().flatMap(day -> day.values().stream()).toList(), corrections);
    }

    /** Two movements of the same item, the earlier one first. */
    private static CafeStockReport.Row join(CafeStockReport.Row first, CafeStockReport.Row then) {
        return new CafeStockReport.Row(first.date(), first.item(), first.opening(), first.received() + then.received(),
                first.sold() + then.sold(), first.wasted() + then.wasted(), first.corrected() + then.corrected(),
                then.closing());
    }

    private static int of(Movement movement, String type) {
        return movement.type().equals(type) ? movement.quantity() : 0;
    }
}
