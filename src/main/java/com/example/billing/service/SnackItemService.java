package com.example.billing.service;

import com.example.billing.dto.CafeStockReport;
import com.example.billing.model.SaleUnit;
import com.example.billing.model.SnackItem;
import com.example.billing.model.SnackSetting;
import com.example.billing.model.PartnerRates;
import com.example.billing.model.SnackStockEntry;
import com.example.billing.repository.SnackBillRepository;
import com.example.billing.repository.SnackItemRepository;
import com.example.billing.repository.SnackSettingRepository;
import com.example.billing.repository.SnackStockEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Snacks items, their barcodes and stock, and the bill details. */
@Service
@Transactional
public class SnackItemService {

    private static final Pattern GSTIN = Pattern.compile("\\d{2}[A-Z]{5}\\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]");
    private static final int MOST = 100_000;
    private static final BigDecimal MOST_MEASURED = new BigDecimal("10000"); // kg or litres

    private final SnackItemRepository itemRepository;
    private final SnackStockEntryRepository entryRepository;
    private final SnackSettingRepository settingRepository;
    private final SnackBillRepository billRepository;

    public SnackItemService(SnackBillRepository billRepository,SnackItemRepository itemRepository, SnackStockEntryRepository entryRepository,
                            SnackSettingRepository settingRepository) {
        this.billRepository = billRepository;
        this.itemRepository = itemRepository;
        this.entryRepository = entryRepository;
        this.settingRepository = settingRepository;
    }

    @Transactional(readOnly = true)
    public List<SnackItem> items() {
        return itemRepository.findAllByOrderByNameAsc();
    }

    /** Only an item never sold can go: on no bill, nor in the stock records of a bill since cleaned up. */
    @Transactional(readOnly = true)
    public boolean canDelete(Long id) {
        return !billRepository.existsByItemsItemId(id)
                && !entryRepository.existsByItemIdAndType(id, StockLedger.SOLD);
    }

    /** Returns the name of the item removed. */
    public String delete(Long id) {
        SnackItem item = itemRepository.findById(id)
                .orElseThrow(() -> new InvalidSnackException("That item is no longer there."));
        if (!canDelete(id)) {
            throw new InvalidSnackException(item.getName()
                    + " has been sold, so it stays. Untick On sale to stop selling it.");
        }
        entryRepository.deleteByItemId(id); // or the stock report would still list it
        itemRepository.delete(item);
        return item.getName();
    }

    /** The categories in use, in order. */
    @Transactional(readOnly = true)
    public List<String> categories() {
        return itemRepository.findAll().stream().map(SnackItem::getCategory).filter(Objects::nonNull)
                .distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

    @Transactional(readOnly = true)
    public Optional<SnackItem> byBarcode(String barcode) {
        String code = clean(barcode);
        return code.isEmpty() ? Optional.empty() : itemRepository.findByBarcode(code);
    }

    @Transactional(readOnly = true)
    public SnackItem item(Long id) {
        return itemRepository.findById(id).orElseThrow(() -> new InvalidSnackException("That item is no longer there."));
    }

    /**
     * Adds an item (no id) or updates one, and records what arrived or was thrown away.
     * A blank quantity means none.
     */
    public SnackItem save(Long id, String barcode, String name, String price, String gstRate, boolean available,
                          String received, String wasted, String category) {
        return save(id, barcode, name, price, gstRate, available, received, wasted, category, null);
    }

    /** With how it is sold; null keeps what it was. Stock of a weighed item is entered in kg or litres. */
    public SnackItem save(Long id, String barcode, String name, String price, String gstRate, boolean available,
                          String received, String wasted, String category, SaleUnit soldBy) {
        return store(id, barcode, name, price, gstRate, available, received, wasted, category, soldBy, "");
    }

    /** A note is kept with what was received or wasted. */
    private SnackItem store(Long id, String barcode, String name, String price, String gstRate, boolean available,
                            String received, String wasted, String category, SaleUnit soldBy, String note) {
        String code = clean(barcode);
        String title = clean(name);
        if (title.isEmpty()) {
            throw new InvalidSnackException("Give the item a name.");
        }
        if (code.length() > 64) {
            throw new InvalidSnackException("That barcode is too long.");
        }
        SnackItem item = id == null ? new SnackItem() : item(id);
        if (!code.isEmpty()) {
            itemRepository.findByBarcode(code).filter(other -> !other.getId().equals(item.getId())).ifPresent(other -> {
                throw new InvalidSnackException("That barcode is already on " + other.getName() + ".");
            });
        }
        itemRepository.findByNameIgnoreCase(title).filter(other -> !other.getId().equals(item.getId()))
                .ifPresent(other -> {
                    throw new InvalidSnackException("There is already an item called " + other.getName()
                            + ". Add the size to the name, like " + title + " 250ml.");
                });
        BigDecimal amount = decimal(price, "100000", "Enter a price.");
        BigDecimal gst = decimal(gstRate, "40", "Enter the GST %, or 0 for none.");
        SaleUnit unit = soldBy != null ? soldBy : item.getUnit();
        // 10 pieces must not turn into 10 grams
        if (id != null && unit != item.getUnit() && (unit.isMeasured() || item.getUnit().isMeasured())
                && (item.getStockQuantity() != 0 || entryRepository.existsByItemId(id))) {
            throw new InvalidSnackException(item.getName() + " already has stock or sales, so how it is sold cannot "
                    + "change. Add a new item instead.");
        }
        int in = quantity(received, unit);
        int out = quantity(wasted, unit);
        if (out > item.getStockQuantity() + in) {
            throw new InvalidSnackException("There is not that much " + title + " to waste.");
        }
        String group = clean(category);
        if (group.length() > 40) {
            throw new InvalidSnackException("Keep the category name under 40 letters.");
        }
        String before = item.getCategory();
        if (before != null && before.equalsIgnoreCase(group) && !before.equals(group)) {
            // the spelling of this item's own category was changed: the whole category takes it
            String typed = group;
            itemRepository.findAll().stream().filter(other -> typed.equalsIgnoreCase(other.getCategory()))
                    .forEach(other -> other.setCategory(typed));
        } else {
            // one spelling for a category, however it is typed
            group = categories().stream().filter(group::equalsIgnoreCase).findFirst().orElse(group);
        }
        item.setCategory(group.isEmpty() ? null : group);
        item.setBarcode(code.isEmpty() ? null : code);
        item.setName(title);
        item.setUnit(unit);
        item.setPrice(amount);
        item.setGstRate(gst);
        item.setAvailable(available);
        int had = item.getStockQuantity();
        item.setStockQuantity(had + in - out);
        SnackItem saved = itemRepository.save(item);
        record(saved, StockLedger.RECEIVED, in, had, note);
        record(saved, StockLedger.WASTED, out, had + in, note);
        return saved;
    }

    /** As above, with the alert level as typed: null keeps it, blank goes back to the usual one. */
    public SnackItem save(Long id, String barcode, String name, String price, String gstRate, boolean available,
                          String received, String wasted, String category, SaleUnit soldBy, String lowAt) {
        SnackItem item = save(id, barcode, name, price, gstRate, available, received, wasted, category, soldBy);
        setLowAt(item, lowAt);
        return item;
    }

    private static void setLowAt(SnackItem item, String lowAt) {
        if (lowAt != null) {
            item.setLowAt(lowAt.isBlank() ? null : quantity(lowAt, item.getUnit()));
        }
    }

    /** The save of the Inventory screen, with the actual count; all of it is saved, or none. */
    public SnackItem saveCounted(Long id, String barcode, String name, String price, String gstRate, boolean available,
                                 String received, String wasted, String category, SaleUnit soldBy, String lowAt,
                                 String actual, String note) {
        SnackItem item = store(id, barcode, name, price, gstRate, available, received, wasted, category, soldBy, note);
        setLowAt(item, lowAt);
        correct(item.getId(), actual, note);
        return item;
    }

    /** The save of the Inventory screen with the partner prices typed, by partner; blank is the shop's price. */
    public SnackItem saveCounted(Long id, String barcode, String name, String price, String gstRate, boolean available,
                                 String received, String wasted, String category, SaleUnit soldBy, String lowAt,
                                 String actual, String note, Map<String, String> partnerPrices) {
        SnackItem item = saveCounted(id, barcode, name, price, gstRate, available, received, wasted, category, soldBy,
                lowAt, actual, note);
        partnerPrices.forEach((partner, typed) -> {
            try {
                item.setPartnerRates(PartnerRates.with(item.getPartnerRates(), partner,
                        new PartnerRates.Rate(PartnerRates.price(typed), "", "")));
            } catch (IllegalArgumentException e) {
                throw new InvalidSnackException(e.getMessage());
            }
        });
        return item;
    }

    /** Gives every item without a price for this partner the shop's plus so many percent. Returns how many. */
    public int fillRates(String partner, String percent) {
        if (!setting().getPartners().contains(partner)) {
            throw new InvalidSnackException("Choose the online partner.");
        }
        BigDecimal more = decimal(percent, "500", "Enter the percent to add, from 0 to 500.");
        int filled = 0;
        for (SnackItem item : items()) {
            if (PartnerRates.of(item.getPartnerRates(), partner).price() == null) {
                item.setPartnerRates(PartnerRates.with(item.getPartnerRates(), partner,
                        new PartnerRates.Rate(PartnerRates.markUp(item.getPrice(), more,
                                // priced for one gram or ml, a whole rupee would double it
                                item.getUnit().isMeasured() && item.getUnit().getPer() == 1 ? 2 : 0), "", "")));
                filled++;
            }
        }
        return filled;
    }

    /**
     * Makes the stock what was counted on the shelf, keeping the difference as a correction. Blank, or
     * the count it already has, changes nothing.
     */
    public void correct(Long id, String actual, String note) {
        if (actual == null || actual.isBlank()) {
            return;
        }
        SnackItem item = item(id);
        int counted = quantity(actual, item.getUnit());
        int before = item.getStockQuantity();
        if (counted != before) {
            entryRepository.save(new SnackStockEntry(id, item.getName(), StockLedger.ADJUSTED, counted - before,
                    LocalDateTime.now()).correcting(before, CurrentUser.name(), CurrentUser.note(note)));
            item.setStockQuantity(counted);
        }
    }

    /** Takes sold items out of stock, or puts them back when the number is negative. */
    void sell(Long itemId, int quantity) {
        SnackItem item = itemRepository.findById(itemId).orElse(null);
        if (item == null || quantity == 0) {
            return;
        }
        if (quantity > 0 && quantity > item.getStockQuantity()) {
            throw new InvalidSnackException(item.getStockQuantity() <= 0
                    ? item.getName() + " is out of stock. Enter what arrived under Inventory."
                    : "Only " + item.getStockText() + " " + item.getName() + " in stock.");
        }
        item.setStockQuantity(item.getStockQuantity() - quantity);
        entryRepository.save(new SnackStockEntry(itemId, item.getName(), StockLedger.SOLD, quantity, LocalDateTime.now()));
    }

    @Transactional(readOnly = true)
    public CafeStockReport report(LocalDate from, LocalDate to) {
        Map<Long, String> names = itemRepository.findAll().stream()
                .collect(Collectors.toMap(SnackItem::getId, SnackItem::getName));
        return StockLedger.report(entryRepository.findByRecordedAtBeforeOrderByRecordedAt(to.plusDays(1).atStartOfDay())
                .stream()
                .map(entry -> new StockLedger.Movement(names.getOrDefault(entry.getItemId(), entry.getItemName()),
                        entry.getType(), entry.getQuantity(), entry.getRecordedAt(), entry.getCountBefore(),
                        entry.getEnteredBy(), entry.getNote()))
                .toList(), from);
    }

    @Transactional(readOnly = true)
    public List<SnackStockEntry> entriesBetween(LocalDate start, LocalDate end) {
        return entryRepository.findByRecordedAtGreaterThanEqualAndRecordedAtLessThan(
                start.atStartOfDay(), end.plusDays(1).atStartOfDay());
    }

    /** Clean up: deletes the movements of the range, carrying forward what they added up to. */
    public void deleteEntries(LocalDate start, LocalDate end) {
        List<SnackStockEntry> entries = entriesBetween(start, end);
        Map<Long, Integer> net = new LinkedHashMap<>();
        Map<Long, String> names = new HashMap<>();
        for (SnackStockEntry entry : entries) {
            boolean out = entry.getType().equals(StockLedger.SOLD) || entry.getType().equals(StockLedger.WASTED);
            net.merge(entry.getItemId(), out ? -entry.getQuantity() : entry.getQuantity(), Integer::sum);
            names.put(entry.getItemId(), entry.getItemName());
        }
        entryRepository.deleteAll(entries);
        // never in the future, so it stays before anything entered after this
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime at = end.atTime(23, 59, 59).isBefore(now) ? end.atTime(23, 59, 59) : now;
        net.forEach((item, quantity) -> {
            if (quantity != 0) {
                entryRepository.save(new SnackStockEntry(item, names.get(item), StockLedger.CARRIED, quantity, at));
            }
        });
    }

    @Transactional(readOnly = true)
    public SnackSetting setting() {
        return settingRepository.findById(SnackSetting.ID).orElseGet(SnackSetting::new);
    }

    public void saveSetting(String companyName, String gstin, String address, String phone, boolean billOfSupply) {
        String number = clean(gstin).toUpperCase(Locale.ROOT);
        if (!number.isEmpty() && !GSTIN.matcher(number).matches()) {
            throw new InvalidSnackException("That GSTIN does not look right. It has 15 characters, like 21ABCDE1234F1Z5.");
        }
        SnackSetting setting = setting();
        setting.setCompanyName(clean(companyName));
        setting.setGstin(number);
        setting.setBillOfSupply(billOfSupply);
        setting.setAddress(clean(address));
        setting.setPhone(clean(phone));
        settingRepository.save(setting);
    }

    public void saveParcelCharge(String typed) {
        SnackSetting setting = setting();
        setting.setParcelCharge(ParcelCharge.read(typed));
        settingRepository.save(setting);
    }

    public void savePartners(List<String> chosen) {
        SnackSetting setting = setting();
        setting.setPartners(chosen);
        settingRepository.save(setting);
    }

    public void addPartner(String name) {
        SnackSetting setting = setting();
        try {
            setting.addPartner(name);
        } catch (IllegalArgumentException e) {
            throw new InvalidSnackException(e.getMessage());
        }
        settingRepository.save(setting);
    }

    /** The next number for a bill. */
    long nextBillNo() {
        SnackSetting setting = setting();
        long next = setting.getLastBillNo() == null ? 1 : setting.getLastBillNo() + 1;
        setting.setLastBillNo(next);
        settingRepository.save(setting);
        return next;
    }

    private void record(SnackItem item, String type, int quantity, int before, String note) {
        if (quantity > 0) {
            SnackStockEntry entry = new SnackStockEntry(item.getId(), item.getName(), type, quantity, LocalDateTime.now());
            String why = CurrentUser.note(note);
            entryRepository.save(why.isEmpty() ? entry : entry.correcting(before, CurrentUser.name(), why));
        }
    }

    /** A count, or a weight or volume as grams or millilitres. */
    private static int quantity(String value, SaleUnit unit) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            BigDecimal number = new BigDecimal(value.trim());
            // up to 10,000 kg or litres, however it is entered
            BigDecimal most = unit.isMeasured()
                    ? MOST_MEASURED.multiply(BigDecimal.valueOf(1000 / unit.getPer())) : BigDecimal.valueOf(MOST);
            if (number.signum() >= 0 && number.compareTo(most) <= 0) {
                return number.multiply(BigDecimal.valueOf(unit.getPer())).intValueExact();
            }
        } catch (NumberFormatException | ArithmeticException e) {
            // reported below; a barcode scanned into a quantity box ends up here
        }
        throw new InvalidSnackException(unit.getPer() > 1
                ? "Enter the quantity in " + unit.getPriced() + ", with at most 3 decimals."
                : "Enter a whole number for the quantity.");
    }

    private static BigDecimal decimal(String value, String most, String message) {
        try {
            BigDecimal number = new BigDecimal(clean(value));
            if (number.signum() >= 0 && number.scale() <= 2 && number.compareTo(new BigDecimal(most)) <= 0) {
                return number;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new InvalidSnackException(message);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public void saveUpiId(String typed, boolean onBills) {
        SnackSetting setting = setting();
        try {
            setting.setUpiId(Upi.read(typed));
            setting.setUpiOnBills(onBills);
        } catch (IllegalArgumentException e) {
            throw new InvalidSnackException(e.getMessage());
        }
        settingRepository.save(setting);
    }

}
