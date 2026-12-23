package com.example.billing.service;

import com.example.billing.dto.ItemMovement;
import com.example.billing.dto.ProductionRow;
import com.example.billing.model.DailyTotal;
import com.example.billing.model.Particular;
import com.example.billing.model.StockCount;
import com.example.billing.repository.DailyTotalRepository;
import com.example.billing.repository.OrderItemRepository;
import com.example.billing.repository.ParticularRepository;
import com.example.billing.repository.StockCountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/**
 * Leftover stock carried from day to day.
 * To make = order - left, and left for the next day = max(left, order) - billed, neither below zero.
 */
@Service
public class StockService {

    private static final LocalDate FIRST_DAY = LocalDate.of(2000, 1, 1);

    private final StockCountRepository countRepository;
    private final DailyTotalRepository totalRepository;
    private final OrderItemRepository orderItemRepository;
    private final ParticularRepository particularRepository;
    private final DailyOrderService dailyOrderService;

    public StockService(StockCountRepository countRepository, DailyTotalRepository totalRepository,
                        OrderItemRepository orderItemRepository, ParticularRepository particularRepository,
                        DailyOrderService dailyOrderService) {
        this.countRepository = countRepository;
        this.totalRepository = totalRepository;
        this.orderItemRepository = orderItemRepository;
        this.particularRepository = particularRepository;
        this.dailyOrderService = dailyOrderService;
    }

    private static final class Day {
        private int due;       // still to be delivered from the D.O order
        private boolean hasTotal;
        private int billed;
        private int fromOrder; // already delivered from the D.O order

        private int order() {
            return due + fromOrder;
        }
    }

    @Transactional(readOnly = true)
    public List<ProductionRow> plan(LocalDate date) {
        Map<String, NavigableMap<LocalDate, Day>> history = history(date);
        Map<String, StockCount> counts = new HashMap<>(); // the latest one per item
        countRepository.findByCountDateLessThanEqualOrderByCountDate(date)
                .forEach(count -> counts.put(count.getItemName(), count));

        Set<String> items = new LinkedHashSet<>();
        particularRepository.findAll().stream().map(Particular::getName).forEach(items::add);
        items.addAll(new TreeSet<>(history.keySet()));
        items.addAll(new TreeSet<>(counts.keySet()));

        List<ProductionRow> rows = new ArrayList<>();
        for (String item : items) {
            NavigableMap<LocalDate, Day> days = history.getOrDefault(item, new TreeMap<>());
            StockCount count = counts.get(item);
            int left = count != null ? count.getQuantity() : 0;
            LocalDate from = count != null ? count.getCountDate() : FIRST_DAY;
            for (Day day : days.subMap(from, true, date, false).values()) {
                left = Math.max(0, Math.max(left, day.order()) - day.billed);
            }
            Day today = days.getOrDefault(date, new Day());
            rows.add(new ProductionRow(item, left, today.order(), Math.max(0, today.order() - left), today.hasTotal));
        }
        return rows;
    }

    /**
     * Saves the figures the user changed. Fields are "l|item" (left) and "t|item" (order),
     * each with what was shown as "ol|item" and "ot|item".
     */
    @Transactional
    public void save(LocalDate date, Map<String, String> fields) {
        Map<String, String> stillDue = new HashMap<>();
        Map<String, NavigableMap<LocalDate, Day>> history = history(date);
        fields.forEach((key, value) -> {
            if (key.startsWith("l|")) {
                String item = key.substring(2);
                int typed = DailyOrderService.quantity(value);
                if (typed != DailyOrderService.quantity(fields.get("ol|" + item))) {
                    setLeft(item, date, typed);
                }
            } else if (key.startsWith("t|")) {
                String item = key.substring(2);
                int typed = DailyOrderService.quantity(value);
                if (typed != DailyOrderService.quantity(fields.get("ot|" + item))) {
                    Day day = history.getOrDefault(item, new TreeMap<>()).getOrDefault(date, new Day());
                    stillDue.put("t|" + item, String.valueOf(Math.max(0, typed - day.fromOrder)));
                }
            }
        });
        dailyOrderService.saveTotals(date, stillDue);
    }

    public int countsBetween(LocalDate start, LocalDate end) {
        return countRepository.findByCountDateBetween(start, end).size();
    }

    /** Forgets the leftover up to the end of the range, so the next day starts from zero. */
    @Transactional
    public void resetLeftover(LocalDate start, LocalDate end) {
        LocalDate next = end.plusDays(1);
        for (ProductionRow row : plan(next)) {
            if (countRepository.findFirstByItemNameAndCountDate(row.item(), next).isEmpty()) {
                countRepository.save(new StockCount(row.item(), next, 0));
            }
        }
        countRepository.deleteAll(countRepository.findByCountDateBetween(start, end));
    }

    /** Called before days are deleted, so the leftover at the end of the range is not lost. */
    @Transactional
    public void keepLeftover(LocalDate start, LocalDate end) {
        LocalDate next = end.plusDays(1);
        for (ProductionRow row : plan(next)) {
            if (countRepository.findFirstByItemNameAndCountDate(row.item(), next).isEmpty()) {
                countRepository.save(new StockCount(row.item(), next, row.left()));
            }
        }
    }

    private void setLeft(String item, LocalDate date, int quantity) {
        StockCount count = countRepository.findFirstByItemNameAndCountDate(item, date)
                .orElseGet(() -> new StockCount(item, date, quantity));
        count.setQuantity(quantity);
        countRepository.save(count);
    }

    /** What happened to each item on each day up to and including {@code date}. */
    private Map<String, NavigableMap<LocalDate, Day>> history(LocalDate date) {
        Map<String, NavigableMap<LocalDate, Day>> history = new HashMap<>();
        for (DailyTotal total : totalRepository.findByOrderDateBetween(FIRST_DAY, date)) {
            Day day = day(history, total.getItemName(), total.getOrderDate());
            day.due += total.getTotalQuantity();
            day.hasTotal = true;
        }
        for (ItemMovement movement : orderItemRepository.findItemMovements(FIRST_DAY, date)) {
            Day day = day(history, movement.item(), movement.date());
            day.billed += movement.billed().intValue();
            day.fromOrder += movement.fromOrder().intValue();
        }
        return history;
    }

    private static Day day(Map<String, NavigableMap<LocalDate, Day>> history, String item, LocalDate date) {
        return history.computeIfAbsent(item, name -> new TreeMap<>()).computeIfAbsent(date, d -> new Day());
    }
}
