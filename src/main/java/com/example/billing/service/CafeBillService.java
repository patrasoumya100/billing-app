package com.example.billing.service;

import com.example.billing.dto.BillCustomer;
import com.example.billing.dto.Discount;
import com.example.billing.dto.CafeTax;
import com.example.billing.model.*;
import com.example.billing.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/** Orders and bills of the café: add items during a visit, take payment. */
@Service
@Transactional
public class CafeBillService {

    public static final List<String> PAYMENTS = List.of("Cash", "UPI", "Card");

    private final CafeBillRepository billRepository;
    private final CafeTableRepository tableRepository;
    private final CafeMenuItemRepository menuRepository;
    private final CafeSettingRepository settingRepository;
    private final CafeRemovalRepository removalRepository;
    private final CafeStockService stockService;

    public CafeBillService(CafeBillRepository billRepository, CafeTableRepository tableRepository,
                           CafeMenuItemRepository menuRepository, CafeSettingRepository settingRepository,
                           CafeRemovalRepository removalRepository, CafeStockService stockService) {
        this.stockService = stockService;
        this.removalRepository = removalRepository;
        this.billRepository = billRepository;
        this.tableRepository = tableRepository;
        this.menuRepository = menuRepository;
        this.settingRepository = settingRepository;
    }

    @Transactional(readOnly = true)
    public List<CafeBill> openBills() {
        return billRepository.findByStatusOrderById(CafeBill.OPEN);
    }

    @Transactional(readOnly = true)
    public Optional<CafeBill> openBillAt(Long tableId) {
        return billRepository.findFirstByTableIdAndStatus(tableId, CafeBill.OPEN);
    }

    @Transactional(readOnly = true)
    public CafeBill bill(Long id) {
        return billRepository.findById(id).orElseThrow(() -> new InvalidCafeException("That bill is no longer there."));
    }

    @Transactional(readOnly = true)
    public CafeTable table(Long id) {
        return tableRepository.findById(id).orElseThrow(() -> new InvalidCafeException("That table is no longer there."));
    }

    /** Adds one of a menu item. The bill starts with the first item: pass the bill, the table, or neither (takeaway). */
    public CafeBill add(Long billId, Long tableId, Long menuItemId) {
        CafeMenuItem item = menuRepository.findById(menuItemId)
                .filter(CafeMenuItem::isAvailable)
                .orElseThrow(() -> new InvalidCafeException("That item is not available."));
        stockService.requireStock(menuItemId);
        CafeBill bill;
        if (billId != null) {
            bill = openBill(billId);
        } else if (tableId != null) {
            bill = openBillAt(tableId).orElseGet(() -> start(table(tableId)));
        } else {
            bill = start(null);
        }
        CafeBillItem line = bill.getItems().stream()
                .filter(existing -> existing.getName().equals(item.getName())
                        && existing.getPrice().compareTo(item.getPrice()) == 0
                        && existing.getGstRate().compareTo(item.getGstRate()) == 0)
                .findFirst().orElse(null);
        if (line == null) {
            line = new CafeBillItem(bill, item);
            bill.getItems().add(line);
        }
        line.setQuantity(line.getQuantity() + 1);
        bill.ordered(LocalDateTime.now());
        if (stockService.take(item.getId())) {
            line.setStockTaken(line.getStockTaken() + 1);
        }
        return billRepository.save(bill);
    }

    /**
     * Adds to or takes from a line. Returns null when the last item goes from a bill that was never
     * printed: the bill is dropped and the table is free again. What is taken off after the kitchen
     * had it is kept on record.
     */
    public CafeBill change(Long billId, Long lineId, int by) {
        CafeBill bill = openBill(billId);
        CafeBillItem line = bill.getItems().stream().filter(item -> item.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new InvalidCafeException("That item is no longer on the bill."));
        int quantity = line.getQuantity() + Integer.signum(by);
        if (by > 0) {
            stockService.requireStock(line.getMenuItemId());
        }
        boolean fromKitchen = quantity < line.getSentQuantity();
        if (quantity <= 0 && bill.getItems().size() == 1 && bill.getBillNo() != null) {
            // a numbered bill has been handed out, so it must not disappear
            throw new InvalidCafeException("This bill has been printed. Cancel it from Bills instead.");
        }
        if (by > 0 && stockService.take(line.getMenuItemId())) {
            line.setStockTaken(line.getStockTaken() + 1);
        } else if (by < 0 && line.getStockTaken() > quantity) {
            stockService.giveBack(line.getMenuItemId(), line.getStockTaken() - quantity);
            line.setStockTaken(quantity);
        }
        if (fromKitchen) {
            removalRepository.save(new CafeRemoval(bill.getTableName(), line.getName()));
            line.setSentQuantity(quantity);
            line.setLastSlip(Math.min(line.getLastSlip(), quantity));
        }
        if (by > 0) {
            bill.ordered(LocalDateTime.now());
        }
        if (quantity > 0) {
            line.setQuantity(quantity);
        } else if (bill.getItems().size() > 1) {
            bill.getItems().remove(line);
        } else {
            billRepository.delete(bill);
            return null;
        }
        return bill;
    }

    /** Everything ordered has reached the table. */
    public CafeBill serve(Long billId) {
        CafeBill bill = openBill(billId);
        bill.serve();
        return bill;
    }

    /** Puts what the kitchen does not have yet on a new slip. */
    public CafeBill sendToKitchen(Long billId) {
        CafeBill bill = openBill(billId);
        if (bill.getUnsent() == 0) {
            throw new InvalidCafeException("There are no new items for a kitchen slip.");
        }
        bill.getItems().forEach(item -> {
            item.setLastSlip(item.getUnsent());
            item.setSentQuantity(item.getQuantity());
        });
        return bill;
    }

    /** Cancels an open or paid bill. It stays on record. */
    public void cancel(Long billId) {
        CafeBill bill = bill(billId);
        if (bill.isCancelled()) {
            throw new InvalidCafeException("This bill is already cancelled.");
        }
        bill.getItems().forEach(item -> {
            stockService.giveBack(item.getMenuItemId(), item.getStockTaken());
            item.setStockTaken(0);
        });
        bill.setStatus(CafeBill.CANCELLED);
        bill.setCancelledAt(LocalDateTime.now());
    }

    public CafeBill pay(Long billId, String payment) {
        return pay(billId, payment, null);
    }

    /** {@code orderNo} is the partner's number, for an online order only. */
    public CafeBill pay(Long billId, String payment, String orderNo) {
        return pay(billId, payment, orderNo, BillCustomer.NONE);
    }

    public CafeBill pay(Long billId, String payment, String orderNo, BillCustomer customer) {
        return pay(billId, payment, orderNo, customer, Discount.NONE);
    }

    public CafeBill pay(Long billId, String payment, String orderNo, BillCustomer customer, Discount discount) {
        if (!customer.phoneIsValid()) {
            throw new InvalidCafeException("Enter a 10 digit phone number, or leave it empty.");
        }
        boolean online = settingRepository.findById(CafeSetting.ID).orElseGet(CafeSetting::new).getAllPartners().contains(payment);
        if (!online && !PAYMENTS.contains(payment)) {
            throw new InvalidCafeException("Choose Cash, UPI or Card.");
        }
        String number = orderNo == null ? "" : orderNo.trim();
        if (online && (number.isEmpty() || number.length() > 40)) {
            throw new InvalidCafeException("Enter the " + payment + " order number.");
        }
        // one online order is billed once
        if (online && billRepository.existsByPaymentAndPartnerOrderNoAndStatus(payment, number, CafeBill.PAID)) {
            throw new InvalidCafeException(payment + " order " + number + " is already billed.");
        }
        CafeBill bill = openBill(billId);
        if (!discount.fits(bill.getSubtotal())) {
            throw new InvalidCafeException("The discount cannot be more than the bill.");
        }
        bill.setDiscount(discount);
        number(bill);
        bill.setPartnerOrderNo(online ? number : null);
        bill.setPayment(payment);
        bill.setCustomer(customer);
        bill.setStatus(CafeBill.PAID);
        bill.setPaidAt(LocalDateTime.now());
        return bill;
    }

    /** A line as it should read after a correction. A quantity of 0 takes it off the bill. */
    public record Correction(int quantity, BigDecimal price, BigDecimal amount) {
        /** What the line will be charged; amount is the typed one, or null. */
        public BigDecimal total() {
            return amount != null ? amount : price.multiply(BigDecimal.valueOf(quantity));
        }
    }

    /** Reads "quantity|lineId" and "price|lineId" for every line of a paid bill. */
    @Transactional(readOnly = true)
    public Map<Long, Correction> corrections(Long billId, Map<String, String> fields) {
        CafeBill bill = paidBill(billId);
        Map<Long, Correction> corrections = new LinkedHashMap<>();
        for (CafeBillItem line : bill.getItems()) {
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
                throw new InvalidCafeException("Enter a whole quantity and an amount for " + line.getName() + ".");
            }
        }
        if (corrections.values().stream().allMatch(correction -> correction.quantity() == 0)) {
            throw new InvalidCafeException("A bill needs at least one item. To drop it, cancel the bill instead.");
        }
        return corrections;
    }

    /**
     * Replaces the quantities and prices of a paid bill. Its number, payment type and date stay.
     * Counted stock follows the new quantities.
     */
    public void correct(Long billId, Map<String, String> fields) {
        Map<Long, Correction> corrections = corrections(billId, fields);
        CafeBill bill = paidBill(billId);
        for (CafeBillItem line : List.copyOf(bill.getItems())) {
            Correction correction = corrections.get(line.getId());
            int quantity = correction.quantity();
            for (int extra = line.getQuantity(); extra < quantity; extra++) {
                stockService.requireStock(line.getMenuItemId());
                if (stockService.take(line.getMenuItemId())) {
                    line.setStockTaken(line.getStockTaken() + 1);
                }
            }
            if (line.getStockTaken() > quantity) {
                stockService.giveBack(line.getMenuItemId(), line.getStockTaken() - quantity);
                line.setStockTaken(quantity);
            }
            if (quantity == 0) {
                bill.getItems().remove(line);
            } else {
                line.setQuantity(quantity);
                line.setPrice(correction.price());
                line.setTypedAmount(correction.amount());
            }
        }
    }

    /** The GST already inside the prices, by rate. */
    public List<CafeTax> taxes(CafeBill bill) {
        Map<BigDecimal, BigDecimal> amounts = new TreeMap<>();
        bill.getItems().forEach(item -> amounts.merge(item.getGstRate(), item.getAmount(), BigDecimal::add));
        // GST is on what was charged: a discount is shared over the rates by value
        BigDecimal subtotal = bill.getSubtotal(), total = bill.getTotal();
        if (total.compareTo(subtotal) != 0) {
            amounts.replaceAll((rate, amount) -> amount.multiply(total).divide(subtotal, 6, java.math.RoundingMode.HALF_UP));
        }
        return CafeTax.inside(amounts);
    }

    private CafeBill paidBill(Long id) {
        CafeBill bill = bill(id);
        if (!bill.isPaid()) {
            throw new InvalidCafeException("Only a paid bill can be edited here.");
        }
        return bill;
    }

    private CafeBill openBill(Long id) {
        CafeBill bill = bill(id);
        if (bill.isPaid()) {
            throw new InvalidCafeException("This bill is already paid.");
        }
        if (bill.isCancelled()) {
            throw new InvalidCafeException("This bill was cancelled.");
        }
        return bill;
    }

    private CafeBill start(CafeTable table) {
        CafeBill bill = new CafeBill();
        if (table != null) {
            bill.setTableId(table.getId());
            bill.setTableName(table.getName());
        } else {
            bill.setTableName("Takeaway");
        }
        bill.setOpenedAt(LocalDateTime.now());
        return bill;
    }

    private void number(CafeBill bill) {
        if (bill.getBillNo() != null) {
            return;
        }
        CafeSetting setting = settingRepository.findById(CafeSetting.ID).orElseGet(CafeSetting::new);
        long next = setting.getLastBillNo() == null ? 1 : setting.getLastBillNo() + 1;
        setting.setLastBillNo(next);
        settingRepository.save(setting);
        bill.setBillNo(next);
    }
}
