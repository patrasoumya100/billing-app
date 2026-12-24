package com.example.billing.service;

import com.example.billing.dto.CafeSales;
import com.example.billing.dto.CafeTax;
import com.example.billing.dto.CafeTrends;
import com.example.billing.model.SnackBill;
import com.example.billing.model.SnackBillItem;
import com.example.billing.model.SnackItem;
import com.example.billing.repository.SnackBillRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Snacks sales. What is being bought is a cart of item ids and quantities; it becomes a bill,
 * and leaves stock, when it is paid.
 */
@Service
@Transactional
public class SnackBillService {

    public static final List<String> PAYMENTS = CafeBillService.PAYMENTS;

    private final SnackBillRepository billRepository;
    private final SnackItemService itemService;

    public SnackBillService(SnackBillRepository billRepository, SnackItemService itemService) {
        this.billRepository = billRepository;
        this.itemService = itemService;
    }

    public record CartLine(Long itemId, String name, int quantity, BigDecimal price, BigDecimal amount, int stock) {
    }

    /** A line as it should read after a correction. A quantity of 0 takes it off the bill. */
    public record Correction(int quantity, BigDecimal price, BigDecimal amount) {
        /** What the line will be charged; amount is the typed one, or null. */
        public BigDecimal total() {
            return amount != null ? amount : price.multiply(BigDecimal.valueOf(quantity));
        }
    }

    /** Adds one to the cart, refusing what is not on sale or not in stock. */
    @Transactional(readOnly = true)
    public void add(Map<Long, Integer> cart, Long itemId) {
        SnackItem item = itemService.item(itemId);
        if (!item.isAvailable()) {
            throw new InvalidSnackException(item.getName() + " is not on sale.");
        }
        int wanted = cart.getOrDefault(itemId, 0) + 1;
        if (wanted > item.getStockQuantity()) {
            throw new InvalidSnackException(item.getStockQuantity() <= 0
                    ? item.getName() + " is out of stock. Enter what arrived under Items & Stock."
                    : "Only " + item.getStockQuantity() + " " + item.getName() + " in stock.");
        }
        cart.put(itemId, wanted);
    }

    public void takeOne(Map<Long, Integer> cart, Long itemId) {
        cart.computeIfPresent(itemId, (id, quantity) -> quantity > 1 ? quantity - 1 : null);
    }

    @Transactional(readOnly = true)
    public List<CartLine> lines(Map<Long, Integer> cart) {
        return cart.entrySet().stream().map(entry -> {
            SnackItem item = itemService.item(entry.getKey());
            return new CartLine(item.getId(), item.getName(), entry.getValue(), item.getPrice(),
                    item.getPrice().multiply(BigDecimal.valueOf(entry.getValue())), item.getStockQuantity());
        }).toList();
    }

    public SnackBill pay(Map<Long, Integer> cart, String payment) {
        if (!PAYMENTS.contains(payment)) {
            throw new InvalidSnackException("Choose Cash, UPI or Card.");
        }
        if (cart.isEmpty()) {
            throw new InvalidSnackException("Scan an item first.");
        }
        SnackBill bill = new SnackBill();
        cart.forEach((itemId, quantity) -> {
            itemService.sell(itemId, quantity);
            bill.getItems().add(new SnackBillItem(bill, itemService.item(itemId), quantity));
        });
        bill.setBillNo(itemService.nextBillNo());
        bill.setPayment(payment);
        bill.setPaidAt(LocalDateTime.now());
        return billRepository.save(bill);
    }

    @Transactional(readOnly = true)
    public SnackBill bill(Long id) {
        return billRepository.findById(id).orElseThrow(() -> new InvalidSnackException("That bill is no longer there."));
    }

    @Transactional(readOnly = true)
    public List<SnackBill> billsBetween(LocalDate from, LocalDate to) {
        return billRepository.findByPaidAtGreaterThanEqualAndPaidAtLessThanOrderById(
                from.atStartOfDay(), to.plusDays(1).atStartOfDay());
    }

    /** Cancels a bill. It stays on record and its items go back into stock. */
    public void cancel(Long id) {
        SnackBill bill = bill(id);
        if (bill.isCancelled()) {
            throw new InvalidSnackException("This bill is already cancelled.");
        }
        bill.getItems().forEach(line -> itemService.sell(line.getItemId(), -line.getQuantity()));
        bill.setStatus(SnackBill.CANCELLED);
    }

    /** Reads "quantity|lineId" and "price|lineId" for every line of a bill. */
    @Transactional(readOnly = true)
    public Map<Long, Correction> corrections(Long id, Map<String, String> fields) {
        SnackBill bill = paidBill(id);
        Map<Long, Correction> corrections = new LinkedHashMap<>();
        for (SnackBillItem line : bill.getItems()) {
            try {
                int quantity = Integer.parseInt(fields.getOrDefault("quantity|" + line.getId(), "").trim());
                BigDecimal price = new BigDecimal(fields.getOrDefault("price|" + line.getId(), "").trim());
                if (quantity < 0 || quantity > 1000 || price.signum() < 0 || price.scale() > 2
                        || price.compareTo(new BigDecimal("100000")) > 0) {
                    throw new NumberFormatException();
                }
                String typed = fields.getOrDefault("amount|" + line.getId(), "").trim();
                BigDecimal amount = typed.isEmpty() ? null : new BigDecimal(typed);
                if (amount != null && (amount.signum() < 0 || amount.scale() > 2
                        || amount.compareTo(new BigDecimal("100000000")) > 0)) {
                    throw new NumberFormatException();
                }
                corrections.put(line.getId(), new Correction(quantity, price, amount));
            } catch (NumberFormatException e) {
                throw new InvalidSnackException("Enter a whole quantity and an amount for " + line.getName() + ".");
            }
        }
        if (corrections.values().stream().allMatch(correction -> correction.quantity() == 0)) {
            throw new InvalidSnackException("A bill needs at least one item. To drop it, cancel the bill instead.");
        }
        return corrections;
    }

    /** Replaces the quantities and prices of a bill. Stock follows the new quantities. */
    public void correct(Long id, Map<String, String> fields) {
        Map<Long, Correction> corrections = corrections(id, fields);
        SnackBill bill = paidBill(id);
        for (SnackBillItem line : List.copyOf(bill.getItems())) {
            Correction correction = corrections.get(line.getId());
            itemService.sell(line.getItemId(), correction.quantity() - line.getQuantity());
            if (correction.quantity() == 0) {
                bill.getItems().remove(line);
            } else {
                line.setQuantity(correction.quantity());
                line.setPrice(correction.price());
                line.setTypedAmount(correction.amount());
            }
        }
    }

    private SnackBill paidBill(Long id) {
        SnackBill bill = bill(id);
        if (!bill.isPaid()) {
            throw new InvalidSnackException("Only a paid bill can be edited.");
        }
        return bill;
    }

    public List<CafeTax> taxes(SnackBill bill) {
        Map<BigDecimal, BigDecimal> amounts = new TreeMap<>();
        bill.getItems().forEach(line -> amounts.merge(line.getGstRate(), line.getAmount(), BigDecimal::add));
        return CafeTax.inside(amounts);
    }

    @Transactional(readOnly = true)
    public CafeSales sales(LocalDate from, LocalDate to) {
        List<SnackBill> all = billsBetween(from, to);
        List<SnackBill> paid = all.stream().filter(SnackBill::isPaid).toList();
        Map<String, BigDecimal> byPayment = new LinkedHashMap<>();
        PAYMENTS.forEach(way -> byPayment.put(way, BigDecimal.ZERO));
        Map<String, CafeSales.ItemSold> items = new TreeMap<>();
        Map<BigDecimal, CafeTax> taxes = new TreeMap<>();
        for (SnackBill bill : paid) {
            byPayment.merge(bill.getPayment(), bill.getTotal(), BigDecimal::add);
            for (SnackBillItem line : bill.getItems()) {
                items.merge(line.getName(), new CafeSales.ItemSold(line.getName(), line.getQuantity(), line.getAmount()),
                        (a, b) -> new CafeSales.ItemSold(a.name(), a.quantity() + b.quantity(), a.amount().add(b.amount())));
            }
            // added up bill by bill, so the report agrees with the invoices
            taxes(bill).forEach(tax -> taxes.merge(tax.halfRate(), tax, (a, b) -> new CafeTax(
                    a.halfRate(), a.taxable().add(b.taxable()), a.cgst().add(b.cgst()), a.sgst().add(b.sgst()))));
        }
        return new CafeSales(paid.size(),
                paid.stream().map(SnackBill::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add),
                byPayment,
                items.values().stream().sorted(Comparator.comparing(CafeSales.ItemSold::amount).reversed()).toList(),
                List.copyOf(taxes.values()),
                (int) all.stream().filter(SnackBill::isCancelled).count(),
                List.of());
    }

    @Transactional(readOnly = true)
    public CafeTrends trends(LocalDate from, LocalDate to) {
        List<SalesTrends.Visit> paid = billsBetween(from, to).stream().filter(SnackBill::isPaid)
                .map(bill -> new SalesTrends.Visit(bill.getPaidAt(), bill.getPaidAt(), bill.getTotal()))
                .toList();
        return SalesTrends.of(sales(from, to), itemService.items().stream().map(SnackItem::getName).toList(),
                paid, from, to);
    }

    /** Clean up. */
    public void delete(LocalDate from, LocalDate to) {
        billRepository.deleteAll(billsBetween(from, to));
    }
}
