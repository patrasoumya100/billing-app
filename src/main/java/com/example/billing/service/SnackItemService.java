package com.example.billing.service;

import com.example.billing.dto.CafeStockReport;
import com.example.billing.model.SnackItem;
import com.example.billing.model.SnackSetting;
import com.example.billing.model.SnackStockEntry;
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

    private final SnackItemRepository itemRepository;
    private final SnackStockEntryRepository entryRepository;
    private final SnackSettingRepository settingRepository;

    public SnackItemService(SnackItemRepository itemRepository, SnackStockEntryRepository entryRepository,
                            SnackSettingRepository settingRepository) {
        this.itemRepository = itemRepository;
        this.entryRepository = entryRepository;
        this.settingRepository = settingRepository;
    }

    @Transactional(readOnly = true)
    public List<SnackItem> items() {
        return itemRepository.findAllByOrderByNameAsc();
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
                          String received, String wasted) {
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
        int in = quantity(received);
        int out = quantity(wasted);
        if (out > item.getStockQuantity() + in) {
            throw new InvalidSnackException("There is not that much " + title + " to waste.");
        }
        item.setBarcode(code.isEmpty() ? null : code);
        item.setName(title);
        item.setPrice(amount);
        item.setGstRate(gst);
        item.setAvailable(available);
        item.setStockQuantity(item.getStockQuantity() + in - out);
        SnackItem saved = itemRepository.save(item);
        record(saved, StockLedger.RECEIVED, in);
        record(saved, StockLedger.WASTED, out);
        return saved;
    }

    /** Takes sold items out of stock, or puts them back when the number is negative. */
    void sell(Long itemId, int quantity) {
        SnackItem item = itemRepository.findById(itemId).orElse(null);
        if (item == null || quantity == 0) {
            return;
        }
        if (quantity > 0 && quantity > item.getStockQuantity()) {
            throw new InvalidSnackException(item.getStockQuantity() <= 0
                    ? item.getName() + " is out of stock. Enter what arrived under Items & Stock."
                    : "Only " + item.getStockQuantity() + " " + item.getName() + " in stock.");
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
                        entry.getType(), entry.getQuantity(), entry.getRecordedAt()))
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

    public void saveSetting(String companyName, String gstin, String address, String phone) {
        String number = clean(gstin).toUpperCase(Locale.ROOT);
        if (!number.isEmpty() && !GSTIN.matcher(number).matches()) {
            throw new InvalidSnackException("That GSTIN does not look right. It has 15 characters, like 21ABCDE1234F1Z5.");
        }
        SnackSetting setting = setting();
        setting.setCompanyName(clean(companyName));
        setting.setGstin(number);
        setting.setAddress(clean(address));
        setting.setPhone(clean(phone));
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

    private void record(SnackItem item, String type, int quantity) {
        if (quantity > 0) {
            entryRepository.save(new SnackStockEntry(item.getId(), item.getName(), type, quantity, LocalDateTime.now()));
        }
    }

    private static int quantity(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            int number = Integer.parseInt(value.trim());
            if (number >= 0 && number <= MOST) {
                return number;
            }
        } catch (NumberFormatException e) {
            // reported below; a barcode scanned into a quantity box ends up here
        }
        throw new InvalidSnackException("Enter a whole number for the quantity.");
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
}
