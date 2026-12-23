package com.example.billing.service;

import com.example.billing.model.Customer;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.OrderRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final OrderRepository orderRepository;

    private final DailyOrderService dailyOrderService;

    public CustomerService(CustomerRepository customerRepository, OrderRepository orderRepository,
                           DailyOrderService dailyOrderService) {
        this.dailyOrderService = dailyOrderService;
        this.customerRepository = customerRepository;
        this.orderRepository = orderRepository;
    }

    public List<Customer> findAll() {
        return customerRepository.findAll(Sort.by("name"));
    }

    /** Balance due per customer id, for customers who owe something. */
    public Map<Long, BigDecimal> balances(List<Customer> customers) {
        Map<Long, BigDecimal> balances = new HashMap<>();
        for (Customer customer : customers) {
            BigDecimal due = customer.getId() == null ? null
                    : orderRepository.findOldDueByCustomerName(customer.getName());
            if (due != null && due.signum() != 0) {
                balances.put(customer.getId(), due);
            }
        }
        return balances;
    }

    /** Leaves out blank rows, including the gaps left by removed rows. */
    public List<Customer> filledRows(List<Customer> rows) {
        return rows.stream()
                .filter(row -> row.getId() != null || !(isBlank(row.getName())
                        && isBlank(row.getPhone()) && isBlank(row.getAddress())))
                .toList();
    }

    /**
     * Deletes the removed customers and saves the edited and new ones. Nothing changes if any row is invalid.
     * Orders are matched to customers by name, so a rename is applied to their orders too.
     */
    @Transactional
    public void saveAll(List<Customer> rows, List<Long> removedIds) {
        List<Customer> filled = filledRows(rows);
        Set<String> names = new HashSet<>();
        for (Customer row : filled) {
            if (isBlank(row.getName())) {
                throw new InvalidCustomerException("Every customer needs a name.");
            }
            row.setName(row.getName().trim());
            if (!names.add(row.getName().toLowerCase(Locale.ROOT))) {
                throw new InvalidCustomerException("The customer name " + row.getName() + " is used more than once.");
            }
        }

        customerRepository.deleteAllById(removedIds);
        for (Customer row : filled) {
            Customer saved = row.getId() == null ? new Customer()
                    : customerRepository.findById(row.getId()).orElseGet(Customer::new);
            String oldName = saved.getName();
            if (oldName != null && !oldName.equals(row.getName())) {
                rename(oldName, row.getName());
            }
            saved.setName(row.getName());
            saved.setPhone(row.getPhone());
            saved.setAddress(row.getAddress());
            customerRepository.save(saved);
        }
    }

    private void rename(String oldName, String newName) {
        // never merge two order histories, which would mix up their dues
        if (orderRepository.existsByName(newName)) {
            throw new InvalidCustomerException("There are already orders under " + newName + ". Choose another name.");
        }
        orderRepository.renameCustomer(oldName, newName);
        dailyOrderService.renameCustomer(oldName, newName);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
