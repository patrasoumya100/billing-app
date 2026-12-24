package com.example.billing.service;

import com.example.billing.model.Order;
import com.example.billing.model.OrderItem;
import com.example.billing.model.Particular;
import com.example.billing.repository.OrderRepository;
import com.example.billing.repository.ParticularRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Editing and cancelling a wrong bill. The customer's D.O pending, their due and their later bills are
 * corrected with it. Stock on P.D is worked out from the bills, so it follows by itself.
 */
@Service
public class BillCorrectionService {

    private final OrderRepository orderRepository;
    private final ParticularRepository particularRepository;
    private final DailyOrderService dailyOrderService;
    private final OrderService orderService;

    public BillCorrectionService(OrderRepository orderRepository, ParticularRepository particularRepository,
                                 DailyOrderService dailyOrderService, OrderService orderService) {
        this.orderRepository = orderRepository;
        this.particularRepository = particularRepository;
        this.dailyOrderService = dailyOrderService;
        this.orderService = orderService;
    }

    /** A line of the edit page: every item in the price list, with what the bill has of it. */
    public record Line(String item, BigDecimal rate, int quantity, BigDecimal amount) {
        /** Whether the bill charged something other than price x quantity. */
        public boolean typed() {
            return quantity > 0 && amount.compareTo(rate.multiply(BigDecimal.valueOf(quantity))) != 0;
        }
    }

    @Transactional(readOnly = true)
    public Order bill(Long id) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new InvalidOrderException("That bill no longer exists."));
        if (order.getTotalItems() == 0) {
            throw new InvalidOrderException("A balance entry cannot be changed here. Change it under Setup, Customers.");
        }
        order.getItems().size(); // load the items while the session is open
        return order;
    }

    /** A bill or a payment, which can be cancelled. An entry that only set a balance cannot. */
    @Transactional(readOnly = true)
    public Order cancellable(Long id) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new InvalidOrderException("That bill no longer exists."));
        return order.isPayment() ? order : bill(id);
    }

    @Transactional(readOnly = true)
    public List<Line> lines(Long id) {
        Order order = bill(id);
        Map<String, BigDecimal> rates = new LinkedHashMap<>();
        particularRepository.findAll().forEach(p -> rates.put(p.getName(), p.getAmount()));
        Map<String, Integer> quantities = new HashMap<>();
        Map<String, BigDecimal> amounts = new HashMap<>();
        for (OrderItem item : order.getItems()) {
            amounts.merge(item.getParticular(), item.getActualAmount(), BigDecimal::add);
            rates.put(item.getParticular(), item.getAmount()); // the price it was billed at
            quantities.merge(item.getParticular(), item.getQuantity(), Integer::sum);
        }
        return rates.entrySet().stream()
                .map(e -> new Line(e.getKey(), e.getValue(), quantities.getOrDefault(e.getKey(), 0),
                        amounts.getOrDefault(e.getKey(), BigDecimal.ZERO)))
                .toList();
    }

    /**
     * Replaces the quantities and the amount paid. Invoice number, date and customer stay. An item in
     * {@code amounts} is charged that; the others price x quantity.
     */
    @Transactional
    public void edit(Long id, Map<String, Integer> quantities, Map<String, BigDecimal> amounts, BigDecimal paid) {
        if (paid == null || paid.signum() < 0) {
            throw new InvalidOrderException("Paid amount cannot be negative.");
        }
        List<Line> lines = lines(id).stream()
                .map(line -> new Line(line.item(), line.rate(), quantities.getOrDefault(line.item(), 0),
                        amounts.get(line.item())))
                .filter(line -> line.quantity() > 0)
                .toList();
        if (lines.isEmpty()) {
            throw new InvalidOrderException("A bill needs at least one item. Cancel the bill instead.");
        }
        Order order = bill(id);
        BigDecimal previousDue = orderService.previousDue(order);
        BigDecimal balanceBefore = order.getOldDue();

        returnToPending(order);
        order.getItems().clear();
        Map<String, Integer> pending = dailyOrderService.pending(order.getName(), order.getDate());
        BigDecimal total = BigDecimal.ZERO;
        int count = 0;
        for (Line line : lines) {
            OrderItem item = new OrderItem();
            item.setOrder(order);
            item.setParticular(line.item());
            item.setQuantity(line.quantity());
            item.setAmount(line.rate());
            item.setActualAmount(OrderService.lineAmount(line.amount(), item.getTotal()));
            item.setPendingQty(pending.getOrDefault(line.item(), 0));
            order.getItems().add(item);
            dailyOrderService.deductBilled(order.getName(), line.item(), order.getDate(), line.quantity());
            total = total.add(item.getActualAmount());
            count += line.quantity();
        }
        order.setTotalItems(count);
        order.setTotalAmount(total);
        order.setPaid(paid);
        order.setTotalPayable(toWholeRupees(total.add(previousDue)));
        order.setOldDue(toWholeRupees(order.getTotalPayable().subtract(paid)));
        adjustLaterBills(order, order.getOldDue().subtract(balanceBefore));
    }

    /** Removes the bill or payment as if it had not been made. */
    @Transactional
    public Order cancel(Long id) {
        Order order = cancellable(id);
        BigDecimal added = order.getOldDue().subtract(orderService.previousDue(order));
        returnToPending(order);
        adjustLaterBills(order, added.negate());
        orderRepository.delete(order);
        return order;
    }

    private void returnToPending(Order order) {
        for (OrderItem item : order.getItems()) {
            int delivered = Math.min(item.getQuantity(), item.getPendingQty());
            if (delivered > 0) {
                dailyOrderService.returnToPending(order.getName(), item.getParticular(), order.getDate(), delivered);
            }
        }
    }

    /** Later bills carried this one's balance. A balance entry after it was set as a figure, so it stops there. */
    private void adjustLaterBills(Order order, BigDecimal difference) {
        for (Order later : orderRepository.findByNameAndIdGreaterThanOrderById(order.getName(), order.getId())) {
            if (later.getTotalItems() == 0 && !later.isPayment()) {
                return;
            }
            later.setTotalPayable(later.getTotalPayable().add(difference));
            later.setOldDue(later.getOldDue().add(difference));
        }
    }

    private static BigDecimal toWholeRupees(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP).setScale(2);
    }
}
