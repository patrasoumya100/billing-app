package com.example.billing.service;

import com.example.billing.dto.OpeningBalanceForm;
import com.example.billing.model.Customer;
import com.example.billing.model.Order;
import com.example.billing.model.OrderItem;
import com.example.billing.model.Particular;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.OrderRepository;
import com.example.billing.repository.ParticularRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ParticularRepository particularRepository;

    private final CustomerRepository customerRepository;

    private final DailyOrderService dailyOrderService;

    public OrderService(OrderRepository orderRepository, ParticularRepository particularRepository,
                        CustomerRepository customerRepository, DailyOrderService dailyOrderService) {
        this.dailyOrderService = dailyOrderService;
        this.customerRepository = customerRepository;
        this.orderRepository = orderRepository;
        this.particularRepository = particularRepository;
    }

    /** An empty order for the form, with one row per particular. */
    public Order newOrder(String customerName, int rows) {
        Order order = new Order();
        for (int i = 0; i < rows; i++) {
            order.getItems().add(new OrderItem());
        }
        order.setName(customerName);
        order.setOldDue(findOldDue(customerName));
        order.setInvoiceNo(nextInvoiceNo());
        return order;
    }

    public BigDecimal findOldDue(String customerName) {
        BigDecimal due = orderRepository.findOldDueByCustomerName(customerName);
        return due != null ? due : BigDecimal.ZERO;
    }

    /** A customer's bills and payments from {@code from} to {@code to}, newest first; all of them without dates. */
    @Transactional(readOnly = true)
    public List<Order> findOrders(String customerName, LocalDate from, LocalDate to) {
        return withItems(orderRepository.findByNameOrderByDateDescIdDesc(customerName).stream()
                .filter(order -> from == null || order.getDate() != null
                        && !order.getDate().isBefore(from) && !order.getDate().isAfter(to))
                .toList());
    }

    /** Everyone's bills over the dates, oldest day first and by customer within a day. */
    @Transactional(readOnly = true)
    public List<Order> ordersBetween(LocalDate from, LocalDate to) {
        return withItems(orderRepository.findByDateBetween(from, to).stream()
                .sorted(Comparator.comparing(Order::getDate)
                        .thenComparing(Order::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                        .thenComparing(Order::getId))
                .toList());
    }

    /** Loads the items while the session is open. */
    private static List<Order> withItems(List<Order> orders) {
        orders.forEach(order -> order.getItems().size());
        return orders;
    }

    /** The customer's latest bill with items, to bill the same again. */
    @Transactional(readOnly = true)
    public Optional<Order> lastBill(String customerName) {
        Optional<Order> last = orderRepository.findByNameOrderByDateDescIdDesc(customerName).stream()
                .filter(order -> order.getTotalItems() > 0).findFirst();
        last.ifPresent(found -> found.getItems().size()); // load the items while the session is open
        return last;
    }

    /** An order with its items, for viewing or reprinting. */
    @Transactional(readOnly = true)
    public Optional<Order> findOrder(Long id) {
        Optional<Order> order = orderRepository.findById(id);
        order.ifPresent(found -> found.getItems().size()); // load the items while the session is open
        return order;
    }

    /** Whether nothing was entered for this customer after it, so its balance is what they owe now. */
    public boolean isLatest(Order order) {
        return orderRepository.findByNameAndIdGreaterThanOrderById(order.getName(), order.getId()).isEmpty();
    }

    /** What was owed before this bill. */
    public BigDecimal previousDue(Order order) {
        return order.getPreviousDue();
    }

    /**
     * Saves a submitted order. Prices, totals and the old due are worked out here,
     * so values sent by the browser are not trusted.
     */
    @Transactional
    public Order placeOrder(Order order) {
        if (order.getName() == null || order.getName().isBlank()) {
            throw new InvalidOrderException("Select a customer before submitting the order.");
        }
        if (order.getPaid().signum() < 0) {
            throw new InvalidOrderException("Paid amount cannot be negative.");
        }
        // money with nothing billed is a customer clearing their balance
        boolean amountTyped = order.getItems().stream().anyMatch(item -> item.getQuantity() <= 0
                && item.getCustomAmount() != null && item.getCustomAmount().signum() != 0);
        order.getItems().removeIf(item -> item.getQuantity() <= 0);
        if (order.getItems().isEmpty()) {
            if (order.getPaid().signum() > 0 && !amountTyped) {
                return receivePayment(order.getName(), order.getPaid(),
                        order.getDate() != null ? order.getDate() : LocalDate.now());
            }
            throw new InvalidOrderException("Add at least one item before submitting the order.");
        }

        int totalItems = 0;
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (OrderItem item : order.getItems()) {
            Particular particular = particularRepository.findFirstByName(item.getParticular())
                    .orElseThrow(() -> new InvalidOrderException("Unknown item: " + item.getParticular()));
            item.setId(null);
            item.setOrder(order);
            item.setAmount(particular.getAmount());
            item.setActualAmount(lineAmount(item.getCustomAmount(), item.getTotal()));
            totalItems += item.getQuantity();
            totalAmount = totalAmount.add(item.getActualAmount());
        }

        BigDecimal payable = toWholeRupees(totalAmount.add(findOldDue(order.getName())));
        order.setId(null); // always a new order, never an overwrite
        if (order.getDate() == null) {
            order.setDate(LocalDate.now());
        }
        order.setTotalItems(totalItems);
        order.setTotalAmount(totalAmount);
        order.setTotalPayable(payable);
        order.setOldDue(toWholeRupees(payable.subtract(order.getPaid())));

        // billing delivers the day's order, so take it off what is pending
        Map<String, Integer> pending = dailyOrderService.pending(order.getName(), order.getDate());
        for (OrderItem item : order.getItems()) {
            item.setPendingQty(pending.getOrDefault(item.getParticular(), 0));
            dailyOrderService.deductBilled(order.getName(), item.getParticular(), order.getDate(), item.getQuantity());
        }
        return orderRepository.save(order);
    }

    /**
     * Sets what customers owe, as an entry with no items that becomes their latest balance.
     * Blank and unchanged amounts are skipped. Returns how many balances changed.
     */
    @Transactional
    public int setOpeningBalances(List<OpeningBalanceForm.Row> rows) {
        int updated = 0;
        for (OpeningBalanceForm.Row row : rows) {
            BigDecimal amount = row.getAmount();
            if (amount == null || row.getCustomerId() == null) {
                continue;
            }
            if (amount.signum() < 0) {
                throw new InvalidOrderException("A balance cannot be negative.");
            }
            Customer customer = customerRepository.findById(row.getCustomerId())
                    .orElseThrow(() -> new InvalidOrderException("That customer no longer exists."));
            if (amount.compareTo(findOldDue(customer.getName())) == 0) {
                continue;
            }
            Order order = new Order();
            order.setName(customer.getName());
            order.setDate(LocalDate.now());
            order.setOldDue(amount);
            order.setTotalPayable(amount);
            order.setInvoiceNo(nextInvoiceNo());
            orderRepository.save(order);
            updated++;
        }
        return updated;
    }

    /**
     * Money a customer pays without a bill. It is saved as an entry with no items that becomes their latest
     * balance. Paying more than is owed leaves a balance below zero, which is the customer's advance.
     */
    @Transactional
    public Order receivePayment(String name, BigDecimal amount, LocalDate date) {
        if (name == null || name.isBlank()
                || !customerRepository.findAllCustomerNames().contains(name) && !orderRepository.existsByName(name)) {
            throw new InvalidOrderException("Select a customer.");
        }
        if (amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 0) {
            throw new InvalidOrderException("Enter the amount received in whole rupees.");
        }
        if (date == null || date.isAfter(LocalDate.now())) {
            throw new InvalidOrderException("Choose today or an earlier date.");
        }
        BigDecimal due = findOldDue(name);
        Order order = new Order();
        order.setName(name);
        order.setDate(date);
        order.setPaid(amount.setScale(2));
        order.setTotalPayable(due);
        order.setOldDue(toWholeRupees(due.subtract(amount)));
        order.setInvoiceNo(nextInvoiceNo());
        return orderRepository.save(order);
    }

    /** The latest payments received without a bill, newest first. */
    public List<Order> recentPayments() {
        return orderRepository.findTop10ByTotalItemsAndPaidGreaterThanOrderByIdDesc(0, BigDecimal.ZERO);
    }

    /** What a line is charged: the typed amount if there is one, else price x quantity. */
    static BigDecimal lineAmount(BigDecimal typed, BigDecimal worked) {
        if (typed == null) {
            return worked;
        }
        if (typed.signum() < 0) {
            throw new InvalidOrderException("An amount cannot be negative.");
        }
        return typed.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal toWholeRupees(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP).setScale(2);
    }

    private int nextInvoiceNo() {
        int invoiceNo;
        do {
            invoiceNo = ThreadLocalRandom.current().nextInt(10_000_000, 100_000_000);
        } while (orderRepository.existsByInvoiceNo(invoiceNo));
        return invoiceNo;
    }
}
