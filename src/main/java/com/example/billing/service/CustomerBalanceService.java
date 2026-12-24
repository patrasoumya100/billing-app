package com.example.billing.service;

import com.example.billing.dto.OpeningBalanceForm;
import com.example.billing.model.Customer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

/** Balances typed on the customer list, saved together with the customers. */
@Service
@Transactional
public class CustomerBalanceService {

    private static final BigDecimal MOST = new BigDecimal("10000000");

    private final CustomerService customerService;
    private final OrderService orderService;

    public CustomerBalanceService(CustomerService customerService, OrderService orderService) {
        this.customerService = customerService;
        this.orderService = orderService;
    }

    public record Change(String name, BigDecimal before, BigDecimal after) {
    }

    /**
     * The balances that were edited. "balance|row" is what was typed and "shown|row" what the page showed;
     * a box left as it was, or emptied, changes nothing. Refuses a balance that has moved since the page
     * was opened, so a bill made meanwhile is not written over.
     */
    @Transactional(readOnly = true)
    public List<Change> changes(List<Customer> rows, Map<String, String> fields) {
        Map<Long, String> names = new HashMap<>();
        customerService.findAll().forEach(customer -> names.put(customer.getId(), customer.getName()));
        List<Change> changes = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Customer row = rows.get(i);
            String typed = fields.getOrDefault("balance|" + i, "").trim();
            if (typed.isEmpty() || row.getName() == null || row.getName().isBlank()) {
                continue;
            }
            String name = row.getName().trim();
            BigDecimal shown = amount(fields.getOrDefault("shown|" + i, "0"), name);
            BigDecimal after = amount(typed, name);
            if (after.compareTo(shown) == 0) {
                continue;
            }
            if (after.signum() < 0 || after.compareTo(MOST) > 0) {
                throw new InvalidCustomerException("The balance of " + name + " must be 0 or more.");
            }
            String saved = names.get(row.getId());
            if (saved != null && orderService.findOldDue(saved).compareTo(shown) != 0) {
                throw new InvalidCustomerException("The balance of " + name
                        + " changed while this page was open. Reload and enter it again.");
            }
            changes.add(new Change(name, shown, after));
        }
        return changes;
    }

    /** Saves the customers, then records each edited balance. Nothing changes if any part is refused. */
    public void save(List<Customer> rows, List<Long> removedIds, Map<String, String> fields) {
        List<Change> changes = changes(rows, fields);
        customerService.saveAll(rows, removedIds);
        Map<String, Long> ids = new HashMap<>();
        customerService.findAll().forEach(customer -> ids.put(customer.getName(), customer.getId()));
        orderService.setOpeningBalances(changes.stream().map(change -> {
            OpeningBalanceForm.Row row = new OpeningBalanceForm.Row();
            row.setCustomerId(ids.get(change.name()));
            row.setAmount(change.after());
            return row;
        }).toList());
    }

    private static BigDecimal amount(String value, String name) {
        try {
            BigDecimal amount = new BigDecimal(value.trim());
            if (amount.scale() <= 2) {
                return amount;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new InvalidCustomerException("Enter the balance of " + name + " as an amount.");
    }
}
