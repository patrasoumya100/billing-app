package com.example.billing.service;

import com.example.billing.dto.BillCustomer;
import com.example.billing.dto.CafeTax;
import com.example.billing.licence.Features;
import com.example.billing.model.*;
import com.example.billing.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Customers of the café and of the snacks counter, known by phone number: their bills, what they owe on pay
 * later, their reward points, and the WhatsApp message of a bill. The two counters share none of it.
 */
@Service
@Transactional
public class CustomerAccountService {

    public static final List<String> COLLECT_BY = List.of("Cash", "UPI", "Card");

    private final CustomerSettingRepository settingRepository;
    private final CreditPaymentRepository paymentRepository;
    private final CarriedPointsRepository carriedRepository;
    private final CafeBillRepository cafeBills;
    private final SnackBillRepository snackBills;
    private final DayCloseRepository closeRepository;
    private final Features features;

    public CustomerAccountService(CustomerSettingRepository settingRepository, CreditPaymentRepository paymentRepository,
                                  CarriedPointsRepository carriedRepository, CafeBillRepository cafeBills,
                                  SnackBillRepository snackBills, DayCloseRepository closeRepository, Features features) {
        this.settingRepository = settingRepository;
        this.paymentRepository = paymentRepository;
        this.carriedRepository = carriedRepository;
        this.cafeBills = cafeBills;
        this.snackBills = snackBills;
        this.closeRepository = closeRepository;
        this.features = features;
    }

    /** A customer in the list. */
    public record Summary(String phone, String name, int visits, BigDecimal spent, LocalDateTime lastVisit,
                          BigDecimal owes, int points) {
    }

    /** One of a customer's bills. */
    public record Visit(Counter counter, CustomerBill bill) {
    }

    @Transactional(readOnly = true)
    public CustomerSetting setting(Counter counter) {
        Long id = counter == Counter.CAFE ? CustomerSetting.CAFE : CustomerSetting.SNACKS;
        // until it has its own, the snacks counter goes by what was saved for both
        return settingRepository.findById(id).orElseGet(() -> new CustomerSetting(id,
                settingRepository.findById(CustomerSetting.CAFE).orElse(null)));
    }

    /** Blank rupees per point switches points off. */
    public void saveSetting(Counter counter, boolean payLater, String rupeesPerPoint, String pointValue, boolean whatsapp) {
        Integer per = null;
        BigDecimal value = null;
        if (!rupeesPerPoint.isBlank()) {
            try {
                per = Integer.parseInt(rupeesPerPoint.trim());
                value = new BigDecimal(pointValue.trim()).setScale(2, RoundingMode.UNNECESSARY);
            } catch (ArithmeticException | NumberFormatException e) {
                per = null;
            }
            if (per == null || per < 1 || per > 100_000 || value.signum() <= 0 || value.compareTo(new BigDecimal("1000")) > 0) {
                throw new InvalidCashException("For points, enter the rupees for one point and what a point is worth.");
            }
        }
        // the snacks' choices are written down before the café's change, so they do not follow them
        if (counter == Counter.CAFE && !settingRepository.existsById(CustomerSetting.SNACKS)) {
            settingRepository.save(setting(Counter.SNACKS));
        }
        CustomerSetting setting = setting(counter);
        setting.setPayLater(payLater);
        setting.setRupeesPerPoint(per);
        setting.setPointValue(value);
        setting.setWhatsappOff(!whatsapp);
        settingRepository.save(setting);
    }

    /** Pay later and points need the counter's Customers screen, where they are managed. */
    private boolean has(Counter counter) {
        return features.has(counter == Counter.CAFE ? Screen.CAFE_CUSTOMERS : Screen.SNACK_CUSTOMERS);
    }

    @Transactional(readOnly = true)
    public boolean payLater(Counter counter) {
        return has(counter) && features.has(counter == Counter.CAFE ? Extra.CAFE_PAY_LATER : Extra.SNACK_PAY_LATER)
                && setting(counter).isPayLater();
    }

    @Transactional(readOnly = true)
    public boolean pointsOn(Counter counter) {
        return has(counter) && features.has(counter == Counter.CAFE ? Extra.CAFE_POINTS : Extra.SNACK_POINTS)
                && setting(counter).isPoints();
    }

    // ---- Points ----

    @Transactional(readOnly = true)
    public int points(Counter counter, String phone) {
        // points carried from before the counters were separated go to the café, or to snacks where there is none
        Counter earlier = features.has(Screen.CAFE_CUSTOMERS) ? Counter.CAFE : Counter.SNACKS;
        int carried = carriedRepository.findByPhone(phone).stream()
                .filter(row -> counter.name().equals(row.getCounter() != null ? row.getCounter() : earlier.name()))
                .mapToInt(CarriedPoints::getPoints).sum();
        return carried + visits(counter, phone).stream().map(Visit::bill).filter(CustomerBill::isPaid)
                .mapToInt(bill -> bill.getPointsEarned() - bill.getPointsUsed()).sum();
    }

    /** How many of the customer's points a bill of this much can take. */
    @Transactional(readOnly = true)
    public int redeemable(Counter counter, String phone, BigDecimal amount) {
        if (phone.isEmpty() || !pointsOn(counter)) {
            return 0;
        }
        int most = amount.divide(setting(counter).getPointValue(), 0, RoundingMode.FLOOR).intValue();
        return Math.max(0, Math.min(points(counter, phone), most));
    }

    /** The points a paid bill of this much earns. */
    @Transactional(readOnly = true)
    public int earned(Counter counter, String phone, BigDecimal total) {
        return phone == null || phone.isEmpty() || !pointsOn(counter) ? 0
                : total.divide(BigDecimal.valueOf(setting(counter).getRupeesPerPoint()), 0, RoundingMode.FLOOR).intValue();
    }

    /** Clean up is about to delete these: what they added to each balance is kept. */
    public void carryPoints(Counter counter, List<? extends CustomerBill> bills) {
        Map<String, Integer> net = new LinkedHashMap<>();
        bills.stream().filter(bill -> bill.isPaid() && bill.getCustomerPhone() != null).forEach(bill ->
                net.merge(bill.getCustomerPhone(), bill.getPointsEarned() - bill.getPointsUsed(), Integer::sum));
        net.forEach((phone, points) -> {
            if (points != 0) {
                carriedRepository.save(new CarriedPoints(counter, phone, points));
            }
        });
    }

    // ---- Pay later ----

    /** What is still to be received; below zero when more was paid than is owed. */
    @Transactional(readOnly = true)
    public BigDecimal owes(Counter counter, String phone) {
        BigDecimal billed = visits(counter, phone).stream().map(Visit::bill).filter(CustomerAccountService::onCredit)
                .map(CustomerBill::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        return billed.subtract(received(payments(counter, phone)));
    }

    @Transactional(readOnly = true)
    public List<CreditPayment> payments(Counter counter, String phone) {
        return paymentRepository.findByPhoneOrderByPaidOnDescIdDesc(phone).stream()
                .filter(payment -> payment.getCounter().equals(counter.name())).toList();
    }

    /** Cash collected at the counter that day, which belongs in its drawer. */
    @Transactional(readOnly = true)
    public BigDecimal cashCollected(Counter counter, LocalDate day) {
        return received(paymentRepository.findByCounterAndPaidOn(counter.name(), day).stream()
                .filter(payment -> "Cash".equals(payment.getWay())).toList());
    }

    public void collect(Counter counter, String phone, String amount, String way) {
        BigDecimal value = Money.read(amount, "Enter the amount received.");
        if (value.signum() == 0 || value.compareTo(owes(counter, phone)) > 0) {
            throw new InvalidCashException("Enter an amount up to what is owed.");
        }
        if (!COLLECT_BY.contains(way)) {
            throw new InvalidCashException("Choose Cash, UPI or Card.");
        }
        checkOpen(counter, LocalDate.now());
        paymentRepository.save(new CreditPayment(phone, counter, value, way, LocalDate.now()));
    }

    /** The payment, if it is this counter's and may still be cancelled. */
    @Transactional(readOnly = true)
    public CreditPayment cancellable(Counter counter, Long id) {
        CreditPayment payment = paymentRepository.findById(id)
                .filter(p -> p.getCounter().equals(counter.name()) && !p.isCancelled())
                .orElseThrow(() -> new InvalidCashException("That payment is not there to cancel."));
        checkOpen(counter, payment.getPaidOn());
        return payment;
    }

    public void cancelPayment(Counter counter, Long id) {
        cancellable(counter, id).cancel();
    }

    // ---- Customers ----

    /** The customer's bills at this counter, newest first. */
    @Transactional(readOnly = true)
    public List<Visit> visits(Counter counter, String phone) {
        List<? extends CustomerBill> bills = counter == Counter.CAFE
                ? cafeBills.findByCustomerPhone(phone) : snackBills.findByCustomerPhone(phone);
        return bills.stream()
                .filter(bill -> bill.getPaidAt() != null)
                .map(bill -> new Visit(counter, bill))
                .sorted(Comparator.comparing((Visit visit) -> visit.bill().getPaidAt()).reversed())
                .toList();
    }

    /** Everyone who gave a phone number at this counter, the latest visit first. */
    @Transactional(readOnly = true)
    public List<Summary> customers(Counter counter) {
        List<? extends CustomerBill> bills = counter == Counter.CAFE
                ? cafeBills.findByCustomerPhoneNotNull() : snackBills.findByCustomerPhoneNotNull();
        Set<String> phones = bills.stream().map(CustomerBill::getCustomerPhone)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return phones.stream().map(phone -> summary(counter, phone))
                .sorted(Comparator.comparing(Summary::lastVisit, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Transactional(readOnly = true)
    public Summary summary(Counter counter, String phone) {
        List<CustomerBill> paid = visits(counter, phone).stream().map(Visit::bill).filter(CustomerBill::isPaid).toList();
        return new Summary(phone,
                paid.stream().map(CustomerBill::getCustomerName).filter(Objects::nonNull).findFirst().orElse(""),
                paid.size(), paid.stream().map(CustomerBill::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add),
                paid.isEmpty() ? null : paid.get(0).getPaidAt(), owes(counter, phone), points(counter, phone));
    }

    /** What the billing screen says under a known phone number. */
    @Transactional(readOnly = true)
    public String note(Counter counter, String phone) {
        if (phone.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        int points = pointsOn(counter) ? points(counter, phone) : 0;
        if (points > 0) {
            parts.add(points + (points == 1 ? " point (₹" : " points (₹") + setting(counter).getPointValue().multiply(BigDecimal.valueOf(points))
                    .stripTrailingZeros().toPlainString() + ")");
        }
        BigDecimal owed = payLater(counter) ? owes(counter, phone) : BigDecimal.ZERO;
        if (owed.signum() > 0) {
            parts.add("owes ₹" + owed.setScale(2, RoundingMode.HALF_UP));
        }
        return String.join(", ", parts);
    }

    /** For the billing screen to show what is to be paid: the points held and what each is worth. */
    @Transactional(readOnly = true)
    public Map<String, String> pointsHeld(Counter counter, String phone) {
        int points = phone.isEmpty() || !pointsOn(counter) ? 0 : points(counter, phone);
        return points > 0 ? Map.of("points", String.valueOf(points), "pointValue", setting(counter).getPointValue().toPlainString())
                : Map.of();
    }

    // ---- WhatsApp ----

    /** What heads a shop's bill, from its Setup. */
    public record Shop(String name, String address, String phone, String gstin, boolean billOfSupply) {
    }

    // as wide as a small phone shows without wrapping
    private static final int WIDTH = 28;

    /** Opens WhatsApp with the bill typed out, or null when there is nobody to send it to or it is off. */
    @Transactional(readOnly = true)
    public String whatsappLink(Shop shop, CustomerBill bill, List<CafeTax> taxes) {
        String phone = bill.getCustomerPhone();
        if (phone == null || !new BillCustomer("", phone).phoneIsValid() || !bill.isPaid() || setting(counterOf(bill)).isWhatsappOff()
                || !features.has(counterOf(bill) == Counter.CAFE ? Extra.CAFE_WHATSAPP : Extra.SNACK_WHATSAPP)) {
            return null;
        }
        return "https://wa.me/91" + phone + "?text="
                + URLEncoder.encode(message(shop, bill, taxes), StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** Laid out like the printed bill: between ``` WhatsApp keeps every letter the same width, so columns line up. */
    private String message(Shop shop, CustomerBill bill, List<CafeTax> taxes) {
        boolean gst = shop.gstin() != null && !shop.gstin().isBlank();
        List<String> text = new ArrayList<>();
        text.add("*" + shop.name() + "*");
        String rule = "-".repeat(WIDTH);
        // the shop's details are in the block too, cut to its width, so they line up with the bill
        text.add("```");
        List<String> details = new ArrayList<>();
        add(details, "", shop.address());
        add(details, "Phone: ", shop.phone());
        add(details, "GST NO: ", shop.gstin());
        details.forEach(detail -> text.addAll(wrap(detail)));
        if (!details.isEmpty()) {
            text.add("");
        }
        text.add(shop.billOfSupply() ? "BILL OF SUPPLY" : gst ? "TAX INVOICE" : "BILL");
        text.add("Bill No: " + bill.getBillNo());
        text.add("Date: " + bill.getPaidAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")));
        add(text, "Customer: ", bill.getCustomerName());
        text.add("Mobile: " + bill.getCustomerPhone());
        text.add(rule);
        text.add(columns("Item", "Qty", "Rate", "Amt"));
        text.add(rule);
        for (BillLine line : bill.getItems()) {
            String quantity = line.getQuantityText(), rate = line.getRateText(), amount = rupees(line.getAmount());
            if (line.getName().length() <= 11 && quantity.length() <= 4 && rate.length() <= 6 && amount.length() <= 6) {
                text.add(columns(line.getName(), quantity, rate, amount));
            } else {
                // too long for its column: the name gets a line of its own
                text.add(line.getName());
                text.add(sides("  " + quantity + " x " + rate, amount));
            }
        }
        text.add(rule);
        text.add(sides("SUB TOTAL", rupees(bill.getSubtotal())));
        // without these the items would not add up to the total
        if (bill.getDiscount().signum() > 0) {
            text.add(sides("Discount", "-" + rupees(bill.getDiscount())));
        }
        if (bill.getPointsAmount().signum() > 0) {
            text.add(sides("Points used", "-" + rupees(bill.getPointsAmount())));
        }
        if (bill.getParcel().signum() > 0) {
            text.add(sides("Parcel charge", rupees(bill.getParcel())));
        }
        text.add(sides("G.TOTAL", rupees(bill.getTotal())));
        if (gst && !shop.billOfSupply() && !taxes.isEmpty()) {
            text.add(rule);
            for (CafeTax tax : taxes) {
                String half = tax.halfRate().toPlainString() + "%";
                text.add(sides("CGST " + half, rupees(tax.cgst())));
                text.add(sides("SGST " + half, rupees(tax.sgst())));
            }
        }
        text.add(rule);
        // the closing lines stay in the block, so they are no wider than the bill
        text.add(onCredit(bill) ? "To be paid later" : bill.getPartnerOrderNo() != null
                ? bill.getPayment() + " order " + bill.getPartnerOrderNo() : "Paid by: " + bill.getPaymentSummary());
        if (bill.getPointsEarned() > 0) {
            text.add("Reward points earned: " + bill.getPointsEarned());
        }
        BigDecimal owed = onCredit(bill) ? owes(counterOf(bill), bill.getCustomerPhone()) : BigDecimal.ZERO;
        if (owed.signum() > 0) {
            text.add("Total amount due: ₹" + rupees(owed));
        }
        text.add("");
        text.addAll(wrap("Goods once sold will not be taken back or exchanged."));
        text.add("Thanks! Visit again.");
        text.add("```");
        return String.join("\n", text);
    }

    /** Broken between words into lines no wider than the bill; a longer word is cut. */
    private static List<String> wrap(String value) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : value.trim().split("\\s+")) {
            if (!line.isEmpty() && line.length() + 1 + word.length() > WIDTH) {
                lines.add(line);
                line = "";
            }
            line = line.isEmpty() ? word : line + " " + word;
            while (line.length() > WIDTH) {
                lines.add(line.substring(0, WIDTH));
                line = line.substring(WIDTH);
            }
        }
        lines.add(line);
        return lines;
    }

    private static String columns(String name, String quantity, String rate, String amount) {
        return String.format("%-11s %4s %5s %5s", name, quantity, rate, amount);
    }

    /** A label on the left and a figure at the right edge. */
    private static String sides(String left, String right) {
        return left + " ".repeat(Math.max(1, WIDTH - left.length() - right.length())) + right;
    }

    private static void add(List<String> text, String label, String value) {
        if (value != null && !value.isBlank()) {
            text.add(label + value);
        }
    }

    private static String rupees(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static Counter counterOf(CustomerBill bill) {
        return bill instanceof CafeBill ? Counter.CAFE : Counter.SNACKS;
    }

    public static boolean onCredit(CustomerBill bill) {
        return bill.isPaid() && CustomerBill.PAY_LATER.equals(bill.getPayment());
    }

    private static BigDecimal received(List<CreditPayment> payments) {
        return payments.stream().filter(p -> !p.isCancelled()).map(CreditPayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private void checkOpen(Counter counter, LocalDate day) {
        if (closeRepository.findByCounterAndDay(counter.name(), day).isPresent()) {
            throw new InvalidCashException("That day is closed. The owner can reopen it in Day Closing.");
        }
    }
}
