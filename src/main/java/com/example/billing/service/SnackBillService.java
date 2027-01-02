package com.example.billing.service;

import com.example.billing.dto.ChannelSales;
import com.example.billing.dto.BillCustomer;
import com.example.billing.dto.Discount;
import com.example.billing.dto.CafeSales;
import com.example.billing.dto.CafeTax;
import com.example.billing.dto.CafeTrends;
import com.example.billing.dto.SalesOverview;
import com.example.billing.model.Counter;
import com.example.billing.model.CustomerBill;
import com.example.billing.model.SaleUnit;
import com.example.billing.model.SnackBill;
import com.example.billing.model.SnackBillItem;
import com.example.billing.model.SnackItem;
import com.example.billing.model.SnackWay;
import com.example.billing.repository.SnackBillRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
    private final CustomerAccountService accounts;

    public SnackBillService(SnackBillRepository billRepository, SnackItemService itemService,
                            CustomerAccountService accounts) {
        this.accounts = accounts;
        this.billRepository = billRepository;
        this.itemService = itemService;
    }

    public record CartLine(Long itemId, String name, int quantity, BigDecimal price, BigDecimal amount, int stock,
                           SaleUnit unit) {
        /** Of an item with no fixed price, at the price typed. */
        public boolean open() {
            return isOpenKey(itemId);
        }
    }

    /** A line as it should read after a correction. A quantity of 0 takes it off the bill. */
    public record Correction(int quantity, BigDecimal price, BigDecimal amount, SaleUnit unit) {
        /** What the line will be charged; amount is the typed one, or null. */
        public BigDecimal total() {
            return amount != null ? amount : unit.amount(price, quantity);
        }
    }

    /*
     * A cart is keyed by item id, counted in the unit its stock is kept in. Another way of selling the same
     * item (by the bag, say) is a line of its own, under a key below zero that names both.
     */
    public static long wayKey(Long itemId, SaleUnit way) {
        return -(itemId * 10 + way.ordinal());
    }

    /*
     * An item with no fixed price has a line for each price typed, so its key carries the price in paise
     * beside the item, and ends in a digit no way of selling uses.
     */
    private static final int OPEN = 9;
    private static final long ITEMS = 1_000_000_000L;

    public static long openKey(Long itemId, BigDecimal price) {
        return -((price.movePointRight(2).longValueExact() * ITEMS + itemId) * 10 + OPEN);
    }

    public static boolean isOpenKey(Long key) {
        return key < 0 && -key % 10 == OPEN;
    }

    private static BigDecimal openPrice(Long key) {
        return BigDecimal.valueOf(-key / 10 / ITEMS, 2);
    }

    public static boolean isWayKey(Long key) {
        return key < 0 && !isOpenKey(key);
    }

    public static Long itemOf(Long key) {
        return isOpenKey(key) ? Long.valueOf(-key / 10 % ITEMS) : isWayKey(key) ? Long.valueOf(-key / 10) : key;
    }

    private static SnackWay wayOf(SnackItem item, Long key) {
        return item.way(SaleUnit.values()[(int) (-key % 10)]);
    }

    /** Adds one to the cart, refusing what is not on sale or not in stock. */
    @Transactional(readOnly = true)
    public void add(Map<Long, Integer> cart, Long key) {
        add(cart, key, 1);
    }

    /** So many of what is counted. */
    @Transactional(readOnly = true)
    public void add(Map<Long, Integer> cart, Long key, int count) {
        SnackItem item = onSale(itemOf(key));
        if (item.isOpenPrice() != isOpenKey(key)) {
            throw new InvalidSnackException(item.isOpenPrice() ? "Enter the price of " + item.getName() + "."
                    : item.getName() + " now has a fixed price. Add it again.");
        }
        if (isWayKey(key)) {
            if (wayOf(item, key) == null) {
                throw new InvalidSnackException(item.getName() + " is no longer sold that way.");
            }
        } else if (!isOpenKey(key) && item.getUnit().isMeasured()) {
            throw new InvalidSnackException("Enter how much " + item.getName() + " is wanted.");
        }
        if (count <= 0 || count > 1000) {
            throw new InvalidSnackException("Enter how many " + item.getName() + " are wanted.");
        }
        put(cart, item, key, count);
    }

    /** One of an item with no fixed price, at the price typed; the same price again adds to its line. */
    @Transactional(readOnly = true)
    public void addOpen(Map<Long, Integer> cart, Long itemId, String typed) {
        SnackItem item = onSale(itemId);
        BigDecimal price = null;
        try {
            price = new BigDecimal(typed.trim()).setScale(2, RoundingMode.UNNECESSARY);
        } catch (NumberFormatException | ArithmeticException e) {
            // reported below
        }
        if (!item.isOpenPrice() || price == null || price.signum() <= 0
                || price.compareTo(new BigDecimal("100000")) > 0) {
            throw new InvalidSnackException("Enter the price of " + item.getName() + " in rupees.");
        }
        put(cart, item, openKey(itemId, price), 1);
    }

    /** What the cart's lines of this item take from its stock, leaving out one of them. */
    private static long taken(Map<Long, Integer> cart, SnackItem item, Long except) {
        long taken = 0;
        for (Map.Entry<Long, Integer> line : cart.entrySet()) {
            Long key = line.getKey();
            if (itemOf(key).equals(item.getId()) && !key.equals(except)) {
                SnackWay way = isWayKey(key) ? wayOf(item, key) : null;
                taken += isWayKey(key) ? way == null ? 0 : (long) line.getValue() * way.getHolds() : line.getValue();
            }
        }
        return taken;
    }

    /**
     * Adds a weighed or measured item: so many grams or millilitres, or as much as a sum of money buys.
     * {@code charges} holds the lines that are charged a set sum, not price x quantity.
     */
    @Transactional(readOnly = true)
    public void addMeasured(Map<Long, Integer> cart, Map<Long, BigDecimal> charges, Long itemId,
                            String quantity, String money) {
        addMeasured(cart, charges, itemId, quantity, money, null);
    }

    /** At a partner's price, for an order of theirs; null is the counter. */
    public void addMeasured(Map<Long, Integer> cart, Map<Long, BigDecimal> charges, Long itemId,
                            String quantity, String money, String partner) {
        SnackItem item = onSale(itemId);
        SaleUnit unit = item.getUnit();
        boolean byMoney = money != null && !money.isBlank();
        int more = 0;
        BigDecimal paid = null;
        try {
            if (byMoney) {
                paid = new BigDecimal(money.trim()).setScale(2);
                if (paid.signum() > 0 && item.priceFor(partner).signum() > 0) {
                    more = paid.multiply(BigDecimal.valueOf(unit.getPer()))
                            .divide(item.priceFor(partner), 0, RoundingMode.HALF_UP).intValueExact();
                }
            } else {
                more = Integer.parseInt(quantity.trim());
            }
        } catch (NumberFormatException | ArithmeticException | NullPointerException e) {
            more = 0;
        }
        if (!unit.isMeasured() || more <= 0 || more > 1_000_000) {
            throw new InvalidSnackException("Enter how much " + item.getName() + " is wanted.");
        }
        int before = cart.getOrDefault(itemId, 0);
        put(cart, item, itemId, more);
        if (byMoney || charges.containsKey(itemId)) {
            BigDecimal sofar = charges.getOrDefault(itemId, unit.amount(item.priceFor(partner), before));
            charges.put(itemId, sofar.add(byMoney ? paid : unit.amount(item.priceFor(partner), more)));
        }
    }

    private SnackItem onSale(Long itemId) {
        SnackItem item = itemService.item(itemId);
        if (!item.isAvailable()) {
            throw new InvalidSnackException(item.getName() + " is not on sale.");
        }
        return item;
    }

    private void put(Map<Long, Integer> cart, SnackItem item, Long key, int more) {
        int wanted = cart.getOrDefault(key, 0) + more;
        // every way of selling comes from the same stock
        long each = isWayKey(key) ? wayOf(item, key).getHolds() : 1;
        if (!item.isOpenPrice() && itemService.stockCounted() && taken(cart, item, key) + wanted * each > item.getStockQuantity()) {
            throw new InvalidSnackException(item.getStockQuantity() <= 0
                    ? item.getName() + " is out of stock. Enter what arrived under Inventory."
                    : "Only " + item.getStockText() + " " + item.getName() + " in stock.");
        }
        cart.put(key, wanted);
    }

    /** One piece off; a weighed or measured line goes altogether. */
    public void takeOne(Map<Long, Integer> cart, Long itemId) {
        boolean whole = itemId > 0 && itemService.item(itemId).getUnit().isMeasured();
        cart.computeIfPresent(itemId, (id, quantity) -> !whole && quantity > 1 ? quantity - 1 : null);
    }

    @Transactional(readOnly = true)
    public List<CartLine> lines(Map<Long, Integer> cart) {
        return lines(cart, Map.of());
    }

    @Transactional(readOnly = true)
    public List<CartLine> lines(Map<Long, Integer> cart, Map<Long, BigDecimal> charges) {
        return lines(cart, charges, null);
    }

    @Transactional(readOnly = true)
    public List<CartLine> lines(Map<Long, Integer> cart, Map<Long, BigDecimal> charges, String partner) {
        Map<Long, Integer> kept = sellable(cart);
        boolean counted = itemService.stockCounted();
        return kept.entrySet().stream().map(entry -> {
            Long key = entry.getKey();
            SnackItem item = itemService.item(itemOf(key));
            // as many as the stock allows beside the item's other lines
            long free = counted ? Math.max(0, item.getStockQuantity() - taken(kept, item, key)) : Integer.MAX_VALUE;
            if (isOpenKey(key)) {
                BigDecimal price = openPrice(key);
                return new CartLine(key, item.getName(), entry.getValue(), price,
                        SaleUnit.PIECE.amount(price, entry.getValue()), Integer.MAX_VALUE, SaleUnit.PIECE);
            }
            if (isWayKey(key)) {
                SnackWay way = wayOf(item, key);
                BigDecimal price = way.priceFor(partner);
                return new CartLine(key, item.getName(), entry.getValue(), price,
                        way.getUnit().amount(price, entry.getValue()), (int) (free / way.getHolds()), way.getUnit());
            }
            BigDecimal amount = charges.containsKey(key) ? charges.get(key)
                    : item.getUnit().amount(item.priceFor(partner), entry.getValue());
            return new CartLine(key, item.getName(), entry.getValue(), item.priceFor(partner), amount,
                    (int) free, item.getUnit());
        }).toList();
    }

    /** The cart without ways of selling that an item has since lost, or prices it no longer takes. */
    private Map<Long, Integer> sellable(Map<Long, Integer> cart) {
        Map<Long, Integer> kept = new LinkedHashMap<>(cart);
        kept.keySet().removeIf(key -> {
            SnackItem item = itemService.item(itemOf(key));
            return item.isOpenPrice() != isOpenKey(key) || isWayKey(key) && wayOf(item, key) == null;
        });
        return kept;
    }

    public SnackBill pay(Map<Long, Integer> cart, String payment) {
        return pay(cart, Map.of(), payment);
    }

    public SnackBill pay(Map<Long, Integer> cart, Map<Long, BigDecimal> charges, String payment) {
        return pay(cart, charges, payment, null);
    }

    /** {@code orderNo} is the partner's number, for an online order only. */
    public SnackBill pay(Map<Long, Integer> cart, Map<Long, BigDecimal> charges, String payment, String orderNo) {
        return pay(cart, charges, payment, orderNo, BillCustomer.NONE);
    }

    public SnackBill pay(Map<Long, Integer> cart, Map<Long, BigDecimal> charges, String payment, String orderNo,
                         BillCustomer customer) {
        return pay(cart, charges, payment, orderNo, customer, Discount.NONE);
    }

    public SnackBill pay(Map<Long, Integer> cart, Map<Long, BigDecimal> charges, String payment, String orderNo,
                         BillCustomer customer, Discount discount) {
        return pay(cart, charges, payment, orderNo, customer, discount, false);
    }

    public SnackBill pay(Map<Long, Integer> cart, Map<Long, BigDecimal> charges, String payment, String orderNo,
                         BillCustomer customer, Discount discount, boolean usePoints) {
        return pay(cart, charges, payment, orderNo, customer, discount, usePoints, false);
    }

    /** With the parcel charge of the snacks Setup added when the order is packed. */
    public SnackBill pay(Map<Long, Integer> cart, Map<Long, BigDecimal> charges, String payment, String orderNo,
                         BillCustomer customer, Discount discount, boolean usePoints, boolean parcel) {
        if (!customer.phoneIsValid()) {
            throw new InvalidSnackException("Enter a 10 digit phone number, or leave it empty.");
        }
        boolean online = itemService.setting().getAllPartners().contains(payment);
        boolean later = CustomerBill.PAY_LATER.equals(payment) && accounts.payLater(Counter.SNACKS);
        if (later && customer.phone().isEmpty()) {
            throw new InvalidSnackException("Enter the customer's phone number to pay later.");
        }
        if (!online && !later && !PAYMENTS.contains(payment)) {
            throw new InvalidSnackException("Choose Cash, UPI or Card.");
        }
        String number = orderNo == null ? "" : orderNo.trim();
        if (online && (number.isEmpty() || number.length() > 40)) {
            throw new InvalidSnackException("Enter the " + payment + " order number.");
        }
        // one online order is billed once
        if (online && billRepository.existsByPaymentAndPartnerOrderNoAndStatus(payment, number, SnackBill.PAID)) {
            throw new InvalidSnackException(payment + " order " + number + " is already billed.");
        }
        Map<Long, Integer> buying = sellable(cart);
        if (buying.isEmpty()) {
            throw new InvalidSnackException("Scan an item first.");
        }
        SnackBill bill = new SnackBill();
        boolean counted = itemService.stockCounted();
        buying.forEach((key, quantity) -> {
            SnackItem item = itemService.item(itemOf(key));
            SnackBillItem line;
            if (isWayKey(key)) {
                line = SnackBillItem.of(bill, item, wayOf(item, key), quantity, online ? payment : null);
            } else {
                line = new SnackBillItem(bill, item, quantity);
                if (isOpenKey(key)) {
                    line.setPrice(openPrice(key));
                } else if (online) {
                    line.setPrice(item.priceFor(payment));
                }
            }
            if (counted && !item.isOpenPrice()) {
                itemService.sell(item.getId(), line.stockUsed(quantity));
            } else {
                line.setUncounted();
            }
            line.setTypedAmount(charges.get(key));
            bill.getItems().add(line);
        });
        bill.setBillNo(itemService.nextBillNo());
        bill.setPayment(payment);
        bill.setPartnerOrderNo(online ? number : null);
        bill.setCustomer(customer);
        if (online) { // the partner runs its own offers
            discount = Discount.NONE;
        }
        if (!discount.fits(bill.getSubtotal())) {
            throw new InvalidSnackException("The discount cannot be more than the bill.");
        }
        bill.setDiscount(discount);
        if (usePoints && !online) {
            int points = accounts.redeemable(Counter.SNACKS, customer.phone(), bill.getTotal());
            if (points > 0) {
                bill.usePoints(points, accounts.setting(Counter.SNACKS).getPointValue().multiply(BigDecimal.valueOf(points)));
            }
        }
        // after the points, which pay for the food only
        bill.setParcel(parcel ? itemService.setting().getParcelCharge() : null);
        bill.setPointsEarned(online ? 0 : accounts.earned(Counter.SNACKS, customer.phone(), bill.getTotal()));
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
        bill.getItems().stream().filter(SnackBillItem::isFromStock)
                .forEach(line -> itemService.sell(line.getItemId(), -line.stockUsed(line.getQuantity())));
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
            if (line.isFromStock()) {
                itemService.sell(line.getItemId(),
                        line.stockUsed(correction.quantity()) - line.stockUsed(line.getQuantity()));
            }
            if (correction.quantity() == 0) {
                bill.getItems().remove(line);
            } else {
                line.setQuantity(correction.quantity());
                line.setPrice(correction.price());
                line.setTypedAmount(correction.amount());
            }
        }
        if (bill.getPointsEarned() > 0) {
            bill.setPointsEarned(accounts.earned(Counter.SNACKS, bill.getCustomerPhone(), bill.getTotal()));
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
        // GST is on what was charged: a discount is shared over the rates by value
        BigDecimal subtotal = bill.getSubtotal(), total = bill.getTotal();
        // a parcel charge is shared the same way, so it is taxed as the food is
        if (total.compareTo(subtotal) != 0 && subtotal.signum() != 0) {
            amounts.replaceAll((rate, amount) -> amount.multiply(total).divide(subtotal, 6, java.math.RoundingMode.HALF_UP));
        }
        return CafeTax.inside(amounts);
    }

    /** Each item at the counter and on each partner; orders still waiting for items have none to count. */
    @Transactional(readOnly = true)
    public ChannelSales channels(LocalDate from, LocalDate to) {
        return ChannelSales.of(billsBetween(from, to).stream().filter(SnackBill::isPaid)
                .flatMap(bill -> bill.getItems().stream().map(item -> new ChannelSales.Line(
                        bill.getPartnerOrderNo() != null ? bill.getPayment() : ChannelSales.COUNTER, item.getReportName(),
                        item.getQuantity(), item.getAmount(), item.getUnit()::show)))
                .toList());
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
                items.merge(line.getReportName(),
                        new CafeSales.ItemSold(line.getReportName(), line.getQuantity(), line.getAmount()),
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
                List.of(),
                paid.stream().map(SnackBill::getDiscount).reduce(BigDecimal.ZERO, BigDecimal::add),
                paid.stream().map(SnackBill::getParcel).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @Transactional(readOnly = true)
    public CafeTrends trends(LocalDate from, LocalDate to) {
        List<SalesTrends.Visit> paid = billsBetween(from, to).stream().filter(SnackBill::isPaid)
                .map(bill -> new SalesTrends.Visit(bill.getPaidAt(), bill.getPaidAt(), bill.getTotal(),
                        bill.getCustomerName(), bill.getCustomerPhone()))
                .toList();
        // grams and pieces cannot be compared, so a shop that weighs ranks by money
        Map<String, SaleUnit> units = units(from, to);
        // sold only by the bag, say, is still sold
        List<String> names = itemService.items().stream().map(SnackItem::getName)
                .filter(name -> Arrays.stream(SaleUnit.values())
                        .noneMatch(way -> units.containsKey(SnackBillItem.reportName(name, way))))
                .toList();
        return SalesTrends.of(sales(from, to), names,
                paid, from, to, units.values().stream().anyMatch(SaleUnit::isMeasured), overview(from, to));
    }

    private SalesOverview overview(LocalDate from, LocalDate to) {
        Map<Long, String> categories = new HashMap<>();
        itemService.items().forEach(item -> categories.put(item.getId(), item.getCategory()));
        // the same number of days, ending the day before
        long days = java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1;
        return SalesOverviews.of(salesOf(from, to, categories),
                salesOf(from.minusDays(days), from.minusDays(1), categories));
    }

    private List<SalesOverviews.Sale> salesOf(LocalDate from, LocalDate to, Map<Long, String> categories) {
        return billsBetween(from, to).stream().filter(SnackBill::isPaid).map(bill -> {
            Map<String, BigDecimal> lines = new LinkedHashMap<>();
            bill.getItems().forEach(line -> lines.merge(
                    Objects.requireNonNullElse(categories.get(line.getItemId()), "Other"),
                    line.getAmount(), BigDecimal::add));
            return new SalesOverviews.Sale(bill.getTotal(), bill.getParcel(), Map.of(bill.getPayment(), bill.getTotal()),
                    bill.getPartnerOrderNo() != null ? bill.getPayment() : "Counter", lines);
        }).toList();
    }

    /** How each item on the paid bills of these dates was sold, by its name on the bill. */
    @Transactional(readOnly = true)
    public Map<String, SaleUnit> units(LocalDate from, LocalDate to) {
        Map<String, SaleUnit> units = new HashMap<>();
        billsBetween(from, to).stream().filter(SnackBill::isPaid).flatMap(bill -> bill.getItems().stream())
                .forEach(line -> units.put(line.getReportName(), line.getUnit()));
        return units;
    }

    /** The bills Clean Up may delete: pay-later ones stay, as what the customer owes comes from them. */
    @Transactional(readOnly = true)
    public List<SnackBill> closedBills(LocalDate from, LocalDate to) {
        return billsBetween(from, to).stream().filter(bill -> !CustomerAccountService.onCredit(bill)
                && !(bill.isPaid() && bill.isPending())).toList();
    }

    /** Clean up. */
    public void delete(LocalDate from, LocalDate to) {
        List<SnackBill> bills = closedBills(from, to);
        accounts.carryPoints(Counter.SNACKS, bills);
        billRepository.deleteAll(bills);
    }

    /** A partner's order entered in a rush: its amount now, the items later. */
    public SnackBill receiveOnline(String partner, String orderNo, String amount) {
        if (!itemService.setting().getAllPartners().contains(partner)) {
            throw new InvalidSnackException("Choose the online partner.");
        }
        String number = orderNo == null ? "" : orderNo.trim();
        if (number.isEmpty() || number.length() > 40) {
            throw new InvalidSnackException("Enter the " + partner + " order number.");
        }
        if (billRepository.existsByPaymentAndPartnerOrderNoAndStatus(partner, number, SnackBill.PAID)) {
            throw new InvalidSnackException(partner + " order " + number + " is already billed.");
        }
        BigDecimal total = orderAmount(amount);
        if (total == null) {
            throw new InvalidSnackException("Enter the order amount.");
        }
        SnackBill bill = new SnackBill();
        bill.setBillNo(itemService.nextBillNo());
        bill.setPayment(partner);
        bill.setPartnerOrderNo(number);
        bill.setOrderAmount(total);
        bill.setPaidAt(LocalDateTime.now());
        return billRepository.save(bill);
    }

    /** The typed amount of an online order, or null when left empty. */
    public BigDecimal orderAmount(String typed) {
        try {
            return OnlineAmounts.read(typed);
        } catch (IllegalArgumentException e) {
            throw new InvalidSnackException(e.getMessage());
        }
    }

    /** An online order billed with its items, charged what the partner shows instead of the shop's prices. */
    public SnackBill chargeAs(Long billId, BigDecimal amount) {
        SnackBill bill = bill(billId);
        if (amount == null || bill.getPartnerOrderNo() == null || amount.compareTo(bill.getTotal()) == 0) {
            return bill;
        }
        bill.setDiscount(Discount.NONE);
        bill.setParcel(null);
        bill.setOrderAmount(amount);
        spread(bill.getItems(), OnlineAmounts.share(amount, bill.getItems().stream().map(SnackBillItem::getAmount).toList(),
                Collections.nCopies(bill.getItems().size(), null)));
        return bill;
    }

    /** Online orders whose items are still to be entered, oldest first. */
    @Transactional(readOnly = true)
    public List<SnackBill> pendingOnline() {
        return billRepository.findByOrderAmountNotNullAndStatusOrderById(SnackBill.PAID).stream()
                .filter(SnackBill::isPending).toList();
    }

    /**
     * Enters what a waiting online order was for. The fields are "quantity|itemId" (pieces, grams or ml) and
     * "amount|itemId", which may be left empty to share the order amount. Stock leaves now.
     */
    public SnackBill fill(Long billId, Map<String, String> fields) {
        SnackBill bill = pending(billId);
        BigDecimal total = bill.getTotal();
        List<BigDecimal> shop = new ArrayList<>(), typed = new ArrayList<>();
        List<SnackBillItem> lines = new ArrayList<>();
        for (SnackItem item : itemService.items()) {
            List<Long> keys = new ArrayList<>(List.of(item.getId()));
            item.getWays().forEach(way -> keys.add(wayKey(item.getId(), way.getUnit())));
            for (Long key : keys) {
                String name = isWayKey(key)
                        ? SnackBillItem.reportName(item.getName(), wayOf(item, key).getUnit()) : item.getName();
                String wanted = fields.getOrDefault("quantity|" + key, "").trim();
                if (wanted.isEmpty() || wanted.equals("0")) {
                    continue;
                }
                int quantity;
                try {
                    quantity = Integer.parseInt(wanted);
                } catch (NumberFormatException e) {
                    quantity = 0;
                }
                if (quantity <= 0 || quantity > (isWayKey(key) ? 1000 : 1_000_000)) {
                    throw new InvalidSnackException("Enter a whole quantity for " + name + ".");
                }
                SnackBillItem line;
                if (isWayKey(key)) {
                    line = SnackBillItem.of(bill, item, wayOf(item, key), quantity, bill.getPayment());
                } else {
                    line = new SnackBillItem(bill, item, quantity);
                    line.setPrice(item.priceFor(bill.getPayment()));
                }
                if (item.isOpenPrice() || !itemService.stockCounted()) {
                    line.setUncounted();
                }
                lines.add(line);
                shop.add(line.getAmount());
                typed.add(lineAmount(fields.get("amount|" + key), name));
            }
        }
        if (lines.isEmpty()) {
            throw new InvalidSnackException("Enter the quantity of at least one item.");
        }
        List<BigDecimal> amounts;
        try {
            amounts = OnlineAmounts.share(total, shop, typed);
        } catch (IllegalArgumentException e) {
            throw new InvalidSnackException(e.getMessage());
        }
        lines.stream().filter(SnackBillItem::isFromStock)
                .forEach(line -> itemService.sell(line.getItemId(), line.stockUsed(line.getQuantity())));
        spread(lines, amounts);
        bill.getItems().addAll(lines);
        return bill;
    }

    @Transactional(readOnly = true)
    public SnackBill pending(Long billId) {
        SnackBill bill = bill(billId);
        if (!bill.isPaid() || !bill.isWithoutItems()) {
            throw new InvalidSnackException("That order is not waiting for items.");
        }
        return bill;
    }

    /** Keeps a waiting order as its amount alone; nothing leaves stock for it. */
    public SnackBill closeWithoutItems(Long billId) {
        SnackBill bill = pending(billId);
        bill.closeWithoutItems();
        return bill;
    }

    private static BigDecimal lineAmount(String typed, String name) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            BigDecimal amount = new BigDecimal(typed.trim()).setScale(2, RoundingMode.UNNECESSARY);
            if (amount.signum() >= 0 && amount.compareTo(new BigDecimal("1000000")) <= 0) {
                return amount;
            }
        } catch (NumberFormatException | ArithmeticException e) {
            // reported below
        }
        throw new InvalidSnackException("Enter the amount for " + name + " in rupees.");
    }

    /** Each line takes its share, with the rate that gives it. */
    private static void spread(List<SnackBillItem> lines, List<BigDecimal> amounts) {
        for (int i = 0; i < lines.size(); i++) {
            SnackBillItem line = lines.get(i);
            line.setTypedAmount(amounts.get(i));
            line.setPrice(amounts.get(i).multiply(BigDecimal.valueOf(line.getUnit().getPer()))
                    .divide(BigDecimal.valueOf(line.getQuantity()), 2, RoundingMode.HALF_UP));
        }
    }
}
