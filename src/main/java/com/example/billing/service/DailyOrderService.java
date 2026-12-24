package com.example.billing.service;

import com.example.billing.model.Customer;
import com.example.billing.model.DailyOrder;
import com.example.billing.model.DailyTotal;
import com.example.billing.model.Particular;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.DailyOrderRepository;
import com.example.billing.repository.DailyTotalRepository;
import com.example.billing.repository.OrderRepository;
import com.example.billing.repository.ParticularRepository;
import com.example.billing.repository.StockCountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class DailyOrderService {

    private final DailyOrderRepository orderRepository;
    private final DailyTotalRepository totalRepository;
    private final CustomerRepository customerRepository;
    private final ParticularRepository particularRepository;

    private final StockCountRepository countRepository;
    private final OrderRepository billRepository; // the bills, not the daily orders

    public DailyOrderService(DailyOrderRepository orderRepository, DailyTotalRepository totalRepository,
                             StockCountRepository countRepository,
                             CustomerRepository customerRepository, ParticularRepository particularRepository,
                             OrderRepository billRepository) {
        this.billRepository = billRepository;
        this.orderRepository = orderRepository;
        this.totalRepository = totalRepository;
        this.countRepository = countRepository;
        this.customerRepository = customerRepository;
        this.particularRepository = particularRepository;
    }

    /** Quantity per customer name, then item name. */
    public Map<String, Map<String, Integer>> quantities(LocalDate date) {
        return orderRepository.findByOrderDate(date).stream().collect(Collectors.groupingBy(DailyOrder::getCustomerName,
                Collectors.toMap(DailyOrder::getItemName, DailyOrder::getQuantity, Integer::sum)));
    }

    /**
     * What each customer ordered for the day: what is still to deliver, plus what their bills have taken
     * off it. By customer name, then item name.
     */
    @Transactional(readOnly = true)
    public Map<String, Map<String, Integer>> ordered(LocalDate date) {
        Map<String, Map<String, Integer>> ordered = new HashMap<>();
        quantities(date).forEach((customer, items) -> ordered.put(customer, new HashMap<>(items)));
        billRepository.findByDateBetween(date, date).forEach(bill -> bill.getItems().forEach(line -> {
            int delivered = Math.min(line.getQuantity(), line.getPendingQty());
            if (delivered > 0) {
                ordered.computeIfAbsent(bill.getName(), name -> new HashMap<>())
                        .merge(line.getParticular(), delivered, Integer::sum);
            }
        }));
        return ordered;
    }

    /** Pending quantity per item for one customer. */
    public Map<String, Integer> pending(String customerName, LocalDate date) {
        return orderRepository.findByCustomerNameAndOrderDate(customerName, date).stream()
                .collect(Collectors.toMap(DailyOrder::getItemName, DailyOrder::getQuantity, Integer::sum));
    }

    /** For each item, the customers still to get it and how many, by customer name. */
    public Map<String, Map<String, Integer>> waiting(LocalDate date) {
        Map<String, Map<String, Integer>> waiting = new HashMap<>();
        orderRepository.findByOrderDate(date).stream().filter(order -> order.getQuantity() > 0)
                .forEach(order -> waiting.computeIfAbsent(order.getItemName(), item -> new TreeMap<>())
                        .merge(order.getCustomerName(), order.getQuantity(), Integer::sum));
        return waiting;
    }

    /** Total still due per item, by item name. */
    public Map<String, Integer> totals(LocalDate date) {
        return totalRepository.findByOrderDate(date).stream().collect(Collectors.toMap(
                DailyTotal::getItemName, DailyTotal::getTotalQuantity, Integer::sum, TreeMap::new));
    }

    /**
     * Saves the cells the user changed. Fields are "q|customerId|itemId" (typed) and "o|..." (shown),
     * so a page left open does not undo billing done in the meantime.
     */
    @Transactional
    public int saveGrid(LocalDate date, Map<String, String> fields) {
        Map<Long, String> customers = customerRepository.findAll().stream()
                .collect(Collectors.toMap(Customer::getId, Customer::getName));
        Map<Long, String> items = particularRepository.findAll().stream()
                .collect(Collectors.toMap(Particular::getId, Particular::getName));
        int changed = 0;
        for (Map.Entry<String, String> field : fields.entrySet()) {
            String[] key = field.getKey().split("\\|");
            if (key.length != 3 || !key[0].equals("q")) {
                continue;
            }
            int typed = quantity(field.getValue());
            if (typed == quantity(fields.get("o|" + key[1] + "|" + key[2]))) {
                continue;
            }
            String customer = customers.get(Long.valueOf(key[1]));
            String item = items.get(Long.valueOf(key[2]));
            if (customer != null && item != null) {
                setQuantity(customer, item, date, typed);
                changed++;
            }
        }
        return changed;
    }

    /** Replaces item totals. Fields are "t|itemName". Customers' own quantities are not changed. */
    @Transactional
    public void saveTotals(LocalDate date, Map<String, String> fields) {
        Map<String, Integer> current = totals(date);
        fields.forEach((key, value) -> {
            String item = key.startsWith("t|") ? key.substring(2) : null;
            if (item != null && current.containsKey(item) && quantity(value) != current.get(item)) {
                addToTotal(item, date, quantity(value) - current.get(item));
            }
        });
    }

    /**
     * Takes a billed quantity off the customer's pending quantity and the day's total. Only what the customer
     * had on order comes off, so an extra or walk-in sale does not reduce what others are still due.
     */
    @Transactional
    public void deductBilled(String customerName, String itemName, LocalDate date, int billed) {
        orderRepository.findByCustomerNameAndOrderDate(customerName, date).stream()
                .filter(order -> order.getItemName().equals(itemName))
                .findFirst()
                .ifPresent(order -> {
                    int delivered = Math.min(billed, order.getQuantity());
                    order.setQuantity(order.getQuantity() - delivered);
                    if (delivered > 0 && totals(date).containsKey(itemName)) {
                        addToTotal(itemName, date, -delivered);
                    }
                });
    }

    /** Puts back a quantity that a cancelled or edited bill had taken off the order. */
    @Transactional
    public void returnToPending(String customerName, String itemName, LocalDate date, int quantity) {
        int current = pending(customerName, date).getOrDefault(itemName, 0);
        setQuantity(customerName, itemName, date, current + quantity);
    }

    public void renameCustomer(String oldName, String newName) {
        orderRepository.renameCustomer(oldName, newName);
    }

    public void renameItem(String oldName, String newName) {
        orderRepository.renameItem(oldName, newName);
        totalRepository.renameItem(oldName, newName);
        countRepository.renameItem(oldName, newName);
    }

    private void setQuantity(String customer, String item, LocalDate date, int quantity) {
        List<DailyOrder> existing = orderRepository.findByCustomerNameAndOrderDate(customer, date).stream()
                .filter(order -> order.getItemName().equals(item))
                .toList();
        int before = existing.stream().mapToInt(DailyOrder::getQuantity).sum();
        orderRepository.deleteAll(existing);
        if (quantity > 0) {
            orderRepository.save(new DailyOrder(customer, item, quantity, date));
        }
        addToTotal(item, date, quantity - before);
    }

    /** Changes the day's total by a difference, which keeps any correction made on the totals page. */
    private void addToTotal(String item, LocalDate date, int difference) {
        List<DailyTotal> rows = totalRepository.findByOrderDate(date).stream()
                .filter(total -> total.getItemName().equals(item))
                .toList();
        int result = Math.max(0, rows.stream().mapToInt(DailyTotal::getTotalQuantity).sum() + difference);
        if (rows.isEmpty()) {
            totalRepository.save(new DailyTotal(item, result, date));
        } else {
            rows.get(0).setTotalQuantity(result);
            totalRepository.save(rows.get(0));
            totalRepository.deleteAll(rows.subList(1, rows.size()));
        }
    }

    static int quantity(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            return Math.max(0, Integer.parseInt(value.trim()));
        } catch (NumberFormatException e) {
            throw new InvalidOrderException("Quantities must be whole numbers.");
        }
    }
}
