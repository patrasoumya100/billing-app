package com.example.billing.service;

import com.example.billing.dto.BillCustomer;
import com.example.billing.dto.Discount;
import com.example.billing.dto.CafeTax;
import com.example.billing.dto.MenuOption;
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
    private final CustomerAccountService accounts;

    public CafeBillService(CafeBillRepository billRepository, CafeTableRepository tableRepository,
                           CafeMenuItemRepository menuRepository, CafeSettingRepository settingRepository,
                           CafeRemovalRepository removalRepository, CafeStockService stockService,
                           CustomerAccountService accounts) {
        this.accounts = accounts;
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
        return add(billId, tableId, menuItemId, null, List.of());
    }

    /** With the variation chosen, for an item that has them, and any add-ons. */
    public CafeBill add(Long billId, Long tableId, Long menuItemId, String variation, List<String> addOns) {
        return add(billId, tableId, menuItemId, variation, addOns, null);
    }

    /** {@code channel} is the partner a new takeaway order is for, whose prices it takes. */
    public CafeBill add(Long billId, Long tableId, Long menuItemId, String variation, List<String> addOns,
                        String channel) {
        return add(billId, tableId, menuItemId, variation, addOns, channel, null, null);
    }

    /**
     * {@code sold} is the way it is bought, for an item sold in more than one; {@code quantity} is how many,
     * or how many grams or ml of what is weighed.
     */
    public CafeBill add(Long billId, Long tableId, Long menuItemId, String variation, List<String> addOns,
                        String channel, String sold, String quantity) {
        CafeMenuItem item = menuRepository.findById(menuItemId)
                .filter(CafeMenuItem::isAvailable)
                .orElseThrow(() -> new InvalidCafeException("That item is not available."));
        SnackWay way = null;
        if (sold != null && !sold.isBlank() && !sold.equals(item.getUnit().name())) {
            way = item.getWays().stream().filter(one -> one.getUnit().name().equals(sold)).findFirst()
                    .orElseThrow(() -> new InvalidCafeException("Choose how " + item.getName() + " is sold."));
        }
        SaleUnit unit = way != null ? way.getUnit() : item.getUnit();
        int takes = way != null ? way.getHolds() : item.variationsFor(null).stream()
                .filter(option -> option.name().equals(variation)).mapToInt(MenuOption::takes).findFirst().orElse(1);
        int more = amountWanted(item, unit, quantity);
        stockService.requireStock(menuItemId, more * takes);
        CafeBill bill;
        if (billId != null) {
            bill = openBill(billId);
        } else if (tableId != null) {
            bill = openBillAt(tableId).orElseGet(() -> start(table(tableId)));
        } else {
            bill = start(null);
            bill.setChannel(partner(channel));
        }
        String name = way == null ? item.getName() : item.getName() + " (" + unit.getLabel() + ")";
        BigDecimal price = way == null ? item.priceFor(bill.getChannel()) : way.priceFor(bill.getChannel());
        List<MenuOption> variations = item.variationsFor(bill.getChannel());
        if (!variations.isEmpty()) {
            MenuOption chosen = variations.stream().filter(option -> option.name().equals(variation)).findFirst()
                    .orElseThrow(() -> new InvalidCafeException("Choose which " + item.getName() + "."));
            name += " (" + chosen.name() + ")";
            price = chosen.price();
        }
        for (MenuOption option : item.addOnsFor(bill.getChannel())) {
            if (addOns.contains(option.name())) {
                name += " + " + option.name();
                price = price.add(option.price());
            }
        }
        String title = name;
        BigDecimal each = price;
        CafeBillItem line = bill.getItems().stream()
                .filter(existing -> existing.sameAs(title, each, item.getGstRate(), null) && existing.getHolds() == takes && existing.getUnit() == unit)
                .findFirst().orElse(null);
        if (line == null) {
            line = new CafeBillItem(bill, item);
            line.choose(title, each);
            line.setHolds(takes);
            line.setUnit(unit);
            bill.getItems().add(line);
        }
        line.setQuantity(line.getQuantity() + more);
        bill.ordered(LocalDateTime.now());
        if (stockService.take(item.getId(), more * takes)) {
            line.setStockTaken(line.getStockTaken() + more * takes);
        }
        return billRepository.save(bill);
    }

    private static int amountWanted(CafeMenuItem item, SaleUnit unit, String typed) {
        if (!unit.isMeasured() && (typed == null || typed.isBlank())) {
            return 1;
        }
        int more;
        try {
            more = Integer.parseInt(typed.trim());
        } catch (NumberFormatException | NullPointerException e) {
            more = 0;
        }
        if (more <= 0 || more > (unit.isMeasured() ? 1_000_000 : 1000)) {
            throw new InvalidCafeException("Enter how much " + item.getName() + " is wanted"
                    + (unit.isMeasured() ? ", in " + unit.getSmall() + "." : "."));
        }
        return more;
    }

    /** Makes an open takeaway order a partner's, or the counter's again, at those prices. */
    public void channel(Long billId, String channel) {
        CafeBill bill = openBill(billId);
        if (bill.getTableId() != null) {
            throw new InvalidCafeException("A table cannot be an online order. Move it to takeaway first.");
        }
        bill.setChannel(partner(channel));
        reprice(bill, bill.getChannel());
    }

    /** The partner named, or null for none. */
    private String partner(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        if (!settingRepository.findById(CafeSetting.ID).orElseGet(CafeSetting::new).getAllPartners().contains(name)) {
            throw new InvalidCafeException("Choose the online partner.");
        }
        return name;
    }

    /** Each line at the partner's price for its item, variation and add-ons; null is the shop's. */
    private void reprice(CafeBill bill, String partner) {
        for (CafeBillItem line : bill.getItems()) {
            CafeMenuItem item = line.getMenuItemId() == null ? null
                    : menuRepository.findById(line.getMenuItemId()).orElse(null);
            if (item == null || !line.getName().startsWith(item.getName())) {
                continue; // taken off the menu or renamed since: it keeps what it was
            }
            if (line.getUnit() != item.getUnit()) {
                SnackWay way = item.way(line.getUnit());
                if (way != null) {
                    line.setPrice(way.priceFor(partner));
                }
                continue;
            }
            BigDecimal price = item.variationsFor(partner).stream()
                    .filter(one -> line.getName().startsWith(item.getName() + " (" + one.name() + ")"))
                    .map(MenuOption::price).findFirst().orElse(item.priceFor(partner));
            for (MenuOption extra : item.addOnsFor(partner)) {
                if (line.getName().contains(" + " + extra.name())) {
                    price = price.add(extra.price());
                }
            }
            line.setPrice(price);
        }
    }

    private static void requireCounter(CafeBill bill) {
        if (bill.getChannel() != null) {
            throw new InvalidCafeException("This is a " + bill.getChannel() + " order. Make it a counter order first.");
        }
    }

    /**
     * Adds to or takes from a line. Returns null when the last item goes from a bill that was never
     * printed: the bill is dropped and the table is free again. What is taken off after the kitchen
     * had it is kept on record.
     */
    public CafeBill change(Long billId, Long lineId, int by) {
        CafeBill bill = openBill(billId);
        CafeBillItem line = line(bill, lineId);
        // a weight goes as a whole; more of it is ordered by choosing the item again
        if (line.getUnit().isMeasured() && by > 0) {
            throw new InvalidCafeException("Tap " + line.getName() + " again to add more.");
        }
        int quantity = line.getUnit().isMeasured() ? 0 : line.getQuantity() + Integer.signum(by);
        if (by > 0) {
            stockService.requireStock(line.getMenuItemId(), line.getHolds());
        }
        boolean fromKitchen = quantity < line.getSentQuantity();
        if (quantity <= 0 && bill.getItems().size() == 1 && bill.getBillNo() != null) {
            // a numbered bill has been handed out, so it must not disappear
            throw new InvalidCafeException("This bill has been printed. Cancel it from Bills instead.");
        }
        if (by > 0 && stockService.take(line.getMenuItemId(), line.getHolds())) {
            line.setStockTaken(line.getStockTaken() + line.getHolds());
        } else if (by < 0 && line.getStockTaken() > quantity * line.getHolds()) {
            stockService.giveBack(line.getMenuItemId(), line.getStockTaken() - quantity * line.getHolds());
            line.setStockTaken(quantity * line.getHolds());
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

    /** A note for the kitchen, while some of the line has not gone there yet. */
    public void note(Long billId, Long lineId, String note) {
        CafeBillItem line = line(openBill(billId), lineId);
        String text = note.trim();
        if (text.length() > 100) {
            throw new InvalidCafeException("Keep the note within 100 characters.");
        }
        if (line.getUnsent() == 0) {
            throw new InvalidCafeException(line.getName() + " is already with the kitchen. Tell them directly.");
        }
        line.setNote(text.isEmpty() ? null : text);
    }

    /** Moves an open order to a free table, or to takeaway with no table. */
    public void move(Long billId, Long tableId) {
        CafeBill bill = openBill(billId);
        requireCounter(bill);
        if (tableId == null) {
            bill.setTableId(null);
            bill.setTableName("Takeaway");
            return;
        }
        CafeTable table = table(tableId);
        if (openBillAt(tableId).isPresent()) {
            throw new InvalidCafeException(table.getName() + " already has an order. Join the orders instead.");
        }
        bill.setTableId(table.getId());
        bill.setTableName(table.getName());
    }

    /** Brings everything on another open order onto this one. */
    public void join(Long billId, Long otherId) {
        CafeBill bill = openBill(billId);
        CafeBill other = openBill(otherId);
        if (bill.getId().equals(other.getId())) {
            throw new InvalidCafeException("Choose a different order to join.");
        }
        requireCounter(bill);
        requireCounter(other);
        for (CafeBillItem from : other.getItems()) {
            CafeBillItem same = bill.getItems().stream()
                    .filter(line -> line.sameAs(from.getName(), from.getPrice(), from.getGstRate(), from.getNote())
                            && line.getHolds() == from.getHolds() && line.getUnit() == from.getUnit())
                    .findFirst().orElse(null);
            if (same == null) {
                bill.getItems().add(new CafeBillItem(bill, from));
            } else {
                same.setQuantity(same.getQuantity() + from.getQuantity());
                same.setStockTaken(same.getStockTaken() + from.getStockTaken());
                same.setSentQuantity(same.getSentQuantity() + from.getSentQuantity());
                same.setLastSlip(same.getLastSlip() + from.getLastSlip());
            }
        }
        bill.join(other);
        billRepository.delete(other);
    }

    /** Puts the chosen quantities, by line, on a bill of their own to be paid separately. */
    public CafeBill split(Long billId, Map<Long, Integer> quantities) {
        CafeBill bill = openBill(billId);
        requireCounter(bill);
        int chosen = 0;
        for (CafeBillItem line : bill.getItems()) {
            int quantity = quantities.getOrDefault(line.getId(), 0);
            if (quantity < 0 || quantity > line.getQuantity()) {
                throw new InvalidCafeException("There are only " + line.getQuantityText() + " " + line.getName() + ".");
            }
            if (line.getUnit().isMeasured() && quantity != 0 && quantity != line.getQuantity()) {
                throw new InvalidCafeException("A weight moves as a whole: " + line.getName() + ".");
            }
            chosen += line.getUnit().isMeasured() ? Math.min(quantity, 1) : quantity;
        }
        if (chosen == 0 || chosen == bill.getItemCount()) {
            throw new InvalidCafeException("Choose some of the items for the new bill, and leave some on this one.");
        }
        CafeBill part = new CafeBill();
        part.setTableName(bill.getTableName().endsWith(" (split)") ? bill.getTableName() : bill.getTableName() + " (split)");
        part.setOpenedAt(bill.getOpenedAt());
        if (bill.isServed()) {
            part.serve();
        }
        for (CafeBillItem line : List.copyOf(bill.getItems())) {
            int quantity = quantities.getOrDefault(line.getId(), 0);
            if (quantity == 0) {
                continue;
            }
            CafeBillItem moved = new CafeBillItem(part, line);
            moved.setQuantity(quantity);
            moved.setStockTaken(Math.min(line.getStockTaken(), quantity * line.getHolds()));
            moved.setSentQuantity(Math.min(line.getSentQuantity(), quantity));
            moved.setLastSlip(Math.min(line.getLastSlip(), quantity));
            part.getItems().add(moved);
            if (quantity == line.getQuantity()) {
                bill.getItems().remove(line);
            } else {
                line.setQuantity(line.getQuantity() - quantity);
                line.setStockTaken(line.getStockTaken() - moved.getStockTaken());
                line.setSentQuantity(line.getSentQuantity() - moved.getSentQuantity());
                line.setLastSlip(line.getLastSlip() - moved.getLastSlip());
            }
        }
        return billRepository.save(part);
    }

    /** Part in cash and the rest by UPI or card. */
    public CafeBill payInParts(Long billId, String cash, String otherWay, BillCustomer customer, Discount discount) {
        return payInParts(billId, cash, otherWay, customer, discount, false);
    }

    public CafeBill payInParts(Long billId, String cash, String otherWay, BillCustomer customer, Discount discount,
                               boolean usePoints) {
        return payInParts(billId, cash, otherWay, customer, discount, usePoints, false);
    }

    public CafeBill payInParts(Long billId, String cash, String otherWay, BillCustomer customer, Discount discount,
                               boolean usePoints, boolean parcel) {
        if (!"UPI".equals(otherWay) && !"Card".equals(otherWay)) {
            throw new InvalidCafeException("Choose UPI or Card for the rest.");
        }
        CafeBill open = openBill(billId);
        if (!discount.fits(open.getSubtotal())) {
            throw new InvalidCafeException("The discount cannot be more than the bill.");
        }
        BigDecimal total = open.getSubtotal().subtract(discount.value().signum() == 0 ? BigDecimal.ZERO : discount.on(open.getSubtotal()));
        if (usePoints) {
            int points = accounts.redeemable(Counter.CAFE, customer.phone(), total);
            if (points > 0) {
                total = total.subtract(accounts.setting(Counter.CAFE).getPointValue().multiply(BigDecimal.valueOf(points)));
            }
        }
        if (parcel && parcelCharge() != null) {
            total = total.add(parcelCharge());
        }
        BigDecimal part;
        try {
            part = new BigDecimal(cash.trim()).setScale(2, java.math.RoundingMode.UNNECESSARY);
        } catch (ArithmeticException | NumberFormatException e) {
            throw new InvalidCafeException("Enter the cash received.");
        }
        if (part.signum() <= 0 || part.compareTo(total) >= 0) {
            throw new InvalidCafeException("The cash part must be more than 0 and less than ₹" + total + ".");
        }
        CafeBill bill = pay(billId, "Cash", null, customer, discount, usePoints, parcel);
        bill.setSecondPayment(otherWay, total.subtract(part));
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
        return pay(billId, payment, orderNo, customer, discount, false);
    }

    /** With the customer's reward points taken off when they want to use them. */
    public CafeBill pay(Long billId, String payment, String orderNo, BillCustomer customer, Discount discount,
                        boolean usePoints) {
        return pay(billId, payment, orderNo, customer, discount, usePoints, false);
    }

    /** With the parcel charge of the café's Setup added when the order is packed. */
    public CafeBill pay(Long billId, String payment, String orderNo, BillCustomer customer, Discount discount,
                        boolean usePoints, boolean parcel) {
        if (!customer.phoneIsValid()) {
            throw new InvalidCafeException("Enter a 10 digit phone number, or leave it empty.");
        }
        boolean online = settingRepository.findById(CafeSetting.ID).orElseGet(CafeSetting::new).getAllPartners().contains(payment);
        boolean later = CustomerBill.PAY_LATER.equals(payment) && accounts.payLater(Counter.CAFE);
        if (later && customer.phone().isEmpty()) {
            throw new InvalidCafeException("Enter the customer's phone number to pay later.");
        }
        if (!online && !later && !PAYMENTS.contains(payment)) {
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
        if (online) {
            reprice(bill, payment);
            bill.setChannel(payment);
            discount = Discount.NONE; // the partner runs its own offers
        } else {
            requireCounter(bill);
        }
        if (!discount.fits(bill.getSubtotal())) {
            throw new InvalidCafeException("The discount cannot be more than the bill.");
        }
        bill.setDiscount(discount);
        if (usePoints && !online) {
            int points = accounts.redeemable(Counter.CAFE, customer.phone(), bill.getTotal());
            if (points > 0) {
                bill.usePoints(points, accounts.setting(Counter.CAFE).getPointValue().multiply(BigDecimal.valueOf(points)));
            }
        }
        // after the points, which pay for the food only
        bill.setParcel(parcel ? parcelCharge() : null);
        bill.setPointsEarned(online ? 0 : accounts.earned(Counter.CAFE, customer.phone(), bill.getTotal()));
        number(bill);
        bill.setPartnerOrderNo(online ? number : null);
        bill.setPayment(payment);
        bill.setCustomer(customer);
        bill.setStatus(CafeBill.PAID);
        bill.setPaidAt(LocalDateTime.now());
        return bill;
    }

    /** A line as it should read after a correction. A quantity of 0 takes it off the bill. */
    public record Correction(int quantity, BigDecimal price, BigDecimal amount, SaleUnit unit) {
        /** What the line will be charged; amount is the typed one, or null. */
        public BigDecimal total() {
            return amount != null ? amount : unit.amount(price, quantity);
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
                if (quantity < 0 || quantity > (line.getUnit().isMeasured() ? 1_000_000 : 1000) || price.signum() < 0 || price.scale() > 2
                        || price.compareTo(new BigDecimal("100000")) > 0) {
                    throw new NumberFormatException();
                }
                String typed = fields.getOrDefault("amount|" + line.getId(), "").trim();
                BigDecimal amount = typed.isEmpty() ? null : new BigDecimal(typed);
                if (amount != null && (amount.signum() < 0 || amount.scale() > 2
                        || amount.compareTo(new BigDecimal("100000000")) > 0)) {
                    throw new NumberFormatException();
                }
                corrections.put(line.getId(), new Correction(quantity, price, amount, line.getUnit()));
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
            int extra = (quantity - line.getQuantity()) * line.getHolds();
            if (extra > 0) {
                stockService.requireStock(line.getMenuItemId(), extra);
                if (stockService.take(line.getMenuItemId(), extra)) {
                    line.setStockTaken(line.getStockTaken() + extra);
                }
            }
            if (line.getStockTaken() > quantity * line.getHolds()) {
                stockService.giveBack(line.getMenuItemId(), line.getStockTaken() - quantity * line.getHolds());
                line.setStockTaken(quantity * line.getHolds());
            }
            if (quantity == 0) {
                bill.getItems().remove(line);
            } else {
                line.setQuantity(quantity);
                line.setPrice(correction.price());
                line.setTypedAmount(correction.amount());
            }
        }
        // the part paid by UPI or card stays, and cash takes the difference
        if (bill.getSecondAmount() != null && bill.getTotal().compareTo(bill.getSecondAmount()) <= 0) {
            throw new InvalidCafeException("This bill was paid partly by UPI or card, and the new total is not more "
                    + "than that part. Cancel it and bill again.");
        }
        if (bill.getPointsEarned() > 0) {
            bill.setPointsEarned(accounts.earned(Counter.CAFE, bill.getCustomerPhone(), bill.getTotal()));
        }
    }

    private BigDecimal parcelCharge() {
        return settingRepository.findById(CafeSetting.ID).orElseGet(CafeSetting::new).getParcelCharge();
    }

    /** The GST already inside the prices, by rate. */
    public List<CafeTax> taxes(CafeBill bill) {
        Map<BigDecimal, BigDecimal> amounts = new TreeMap<>();
        bill.getItems().forEach(item -> amounts.merge(item.getGstRate(), item.getAmount(), BigDecimal::add));
        // GST is on what was charged: a discount is shared over the rates by value
        BigDecimal subtotal = bill.getSubtotal(), total = bill.getTotal();
        // a parcel charge is shared the same way, so it is taxed as the food is
        if (total.compareTo(subtotal) != 0 && subtotal.signum() != 0) {
            amounts.replaceAll((rate, amount) -> amount.multiply(total).divide(subtotal, 6, java.math.RoundingMode.HALF_UP));
        }
        return CafeTax.inside(amounts);
    }

    private static CafeBillItem line(CafeBill bill, Long lineId) {
        return bill.getItems().stream().filter(item -> item.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new InvalidCafeException("That item is no longer on the bill."));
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

    /** A partner's order entered in a rush: its amount now, the items later. */
    public CafeBill receiveOnline(String partner, String orderNo, String amount) {
        if (!settingRepository.findById(CafeSetting.ID).orElseGet(CafeSetting::new).getAllPartners().contains(partner)) {
            throw new InvalidCafeException("Choose the online partner.");
        }
        String number = orderNo == null ? "" : orderNo.trim();
        if (number.isEmpty() || number.length() > 40) {
            throw new InvalidCafeException("Enter the " + partner + " order number.");
        }
        if (billRepository.existsByPaymentAndPartnerOrderNoAndStatus(partner, number, CafeBill.PAID)) {
            throw new InvalidCafeException(partner + " order " + number + " is already billed.");
        }
        BigDecimal total = orderAmount(amount);
        if (total == null) {
            throw new InvalidCafeException("Enter the order amount.");
        }
        CafeBill bill = start(null);
        bill.setTableName("Online");
        number(bill);
        bill.setPayment(partner);
        bill.setPartnerOrderNo(number);
        bill.setOrderAmount(total);
        bill.setStatus(CafeBill.PAID);
        bill.setPaidAt(LocalDateTime.now());
        bill.serve();
        return billRepository.save(bill);
    }

    /** The typed amount of an online order, or null when left empty. */
    public BigDecimal orderAmount(String typed) {
        try {
            return OnlineAmounts.read(typed);
        } catch (IllegalArgumentException e) {
            throw new InvalidCafeException(e.getMessage());
        }
    }

    /** An online order billed with its items, charged what the partner shows instead of the menu prices. */
    public CafeBill chargeAs(Long billId, BigDecimal amount) {
        CafeBill bill = bill(billId);
        if (amount == null || bill.getPartnerOrderNo() == null || amount.compareTo(bill.getTotal()) == 0) {
            return bill;
        }
        bill.setDiscount(Discount.NONE);
        bill.setParcel(null);
        bill.setOrderAmount(amount);
        spread(bill.getItems(), OnlineAmounts.share(amount, bill.getItems().stream().map(CafeBillItem::getAmount).toList(),
                java.util.Collections.nCopies(bill.getItems().size(), null)));
        return bill;
    }

    /** Online orders whose items are still to be entered, oldest first. */
    @Transactional(readOnly = true)
    public List<CafeBill> pendingOnline() {
        return billRepository.findByOrderAmountNotNullAndStatusOrderById(CafeBill.PAID).stream()
                .filter(CafeBill::isPending).toList();
    }

    @Transactional(readOnly = true)
    public CafeBill pending(Long billId) {
        CafeBill bill = bill(billId);
        if (!bill.isPaid() || !bill.isPending()) {
            throw new InvalidCafeException("That order is not waiting for items.");
        }
        return bill;
    }

    /**
     * One thing that can be put on a waiting online order: a menu item, or one variation of it.
     *
     * @param key "itemId", or "itemId|variation"
     */
    public record OnlineChoice(String key, CafeMenuItem item, String name, BigDecimal price, int takes,
                               SaleUnit unit) {
    }

    @Transactional(readOnly = true)
    public List<OnlineChoice> onlineChoices() {
        return onlineChoices(null);
    }

    /** At a partner's prices. */
    @Transactional(readOnly = true)
    public List<OnlineChoice> onlineChoices(String partner) {
        List<OnlineChoice> choices = new java.util.ArrayList<>();
        menuRepository.findAll().stream().filter(CafeMenuItem::isAvailable)
                .sorted(java.util.Comparator.comparing(CafeMenuItem::getName, String.CASE_INSENSITIVE_ORDER))
                .forEach(item -> {
                    List<MenuOption> variations = item.variationsFor(partner);
                    if (variations.isEmpty()) {
                        choices.add(new OnlineChoice(item.getId().toString(), item, item.getName(), item.priceFor(partner), 1,
                                item.getUnit()));
                    }
                    variations.forEach(option -> choices.add(new OnlineChoice(item.getId() + "|" + option.name(), item,
                            item.getName() + " (" + option.name() + ")", option.price(), option.takes(), SaleUnit.PIECE)));
                    item.getWays().forEach(way -> choices.add(new OnlineChoice(item.getId() + "|#" + way.getUnit(), item,
                            item.getName() + " (" + way.getUnit().getLabel() + ")", way.priceFor(partner), way.getHolds(),
                            way.getUnit())));
                });
        return choices;
    }

    /**
     * Enters what a waiting online order was for. The fields are "quantity|key" and "amount|key", the amount
     * left empty to share the order amount. Counted stock leaves now.
     */
    public CafeBill fill(Long billId, java.util.Map<String, String> fields) {
        CafeBill bill = pending(billId);
        BigDecimal total = bill.getTotal();
        List<BigDecimal> shop = new java.util.ArrayList<>(), typed = new java.util.ArrayList<>();
        List<CafeBillItem> lines = new java.util.ArrayList<>();
        for (OnlineChoice choice : onlineChoices(bill.getPayment())) {
            String wanted = fields.getOrDefault("quantity|" + choice.key(), "").trim();
            if (wanted.isEmpty() || wanted.equals("0")) {
                continue;
            }
            int quantity;
            try {
                quantity = Integer.parseInt(wanted);
            } catch (NumberFormatException e) {
                quantity = 0;
            }
            if (quantity <= 0 || quantity > (choice.unit().isMeasured() ? 1_000_000 : 1000)) {
                throw new InvalidCafeException("Enter a whole quantity for " + choice.name() + ".");
            }
            CafeBillItem line = new CafeBillItem(bill, choice.item());
            line.choose(choice.name(), choice.price());
            line.setHolds(choice.takes());
            line.setUnit(choice.unit());
            line.setQuantity(quantity);
            line.setSentQuantity(quantity); // already made and gone
            int needed = quantity * choice.takes();
            stockService.requireStock(choice.item().getId(), needed);
            if (stockService.take(choice.item().getId(), needed)) {
                line.setStockTaken(needed);
            }
            lines.add(line);
            shop.add(line.getAmount());
            typed.add(lineAmount(fields.get("amount|" + choice.key()), choice.name()));
        }
        if (lines.isEmpty()) {
            throw new InvalidCafeException("Enter the quantity of at least one item.");
        }
        try {
            spread(lines, OnlineAmounts.share(total, shop, typed));
        } catch (IllegalArgumentException e) {
            throw new InvalidCafeException(e.getMessage());
        }
        bill.getItems().addAll(lines);
        return bill;
    }

    private static BigDecimal lineAmount(String typed, String name) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            BigDecimal amount = new BigDecimal(typed.trim()).setScale(2, java.math.RoundingMode.UNNECESSARY);
            if (amount.signum() >= 0 && amount.compareTo(new BigDecimal("1000000")) <= 0) {
                return amount;
            }
        } catch (NumberFormatException | ArithmeticException e) {
            // reported below
        }
        throw new InvalidCafeException("Enter the amount for " + name + " in rupees.");
    }

    /** Each line takes its share, with the rate that gives it. */
    private static void spread(List<CafeBillItem> lines, List<BigDecimal> amounts) {
        for (int i = 0; i < lines.size(); i++) {
            CafeBillItem line = lines.get(i);
            line.setTypedAmount(amounts.get(i));
            line.setPrice(amounts.get(i).multiply(BigDecimal.valueOf(line.getUnit().getPer()))
                    .divide(BigDecimal.valueOf(line.getQuantity()), 2,
                    java.math.RoundingMode.HALF_UP));
        }
    }
}
