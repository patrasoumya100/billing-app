package com.example.billing.service;

import com.example.billing.dto.MenuOption;
import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.PartnerRates;
import com.example.billing.model.CafeSetting;
import com.example.billing.model.CafeTable;
import com.example.billing.repository.CafeBillRepository;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.repository.CafeSettingRepository;
import com.example.billing.repository.CafeTableRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.stream.Stream;
import java.util.*;
import java.util.regex.Pattern;

/** Rules for the café's menu, tables and bill details. */
@Service
public class CafeService implements ApplicationRunner {

    private static final int FIRST_TABLES = 10;
    static final Pattern GSTIN = Pattern.compile("\\d{2}[A-Z]{5}\\d{4}[A-Z][A-Z\\d]Z[A-Z\\d]");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final CafeMenuItemRepository menuRepository;
    private final CafeTableRepository tableRepository;
    private final CafeSettingRepository settingRepository;
    private final CafeBillRepository billRepository;

    private final CafeStockService stockService;
    public CafeService(CafeMenuItemRepository menuRepository, CafeTableRepository tableRepository,
                       CafeSettingRepository settingRepository, CafeBillRepository billRepository, CafeStockService stockService) {
        this.stockService = stockService;
        this.billRepository = billRepository;
        this.menuRepository = menuRepository;
        this.tableRepository = tableRepository;
        this.settingRepository = settingRepository;
    }

    /** The first start gives the café its tables. Removing them all later does not bring them back. */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (settingRepository.existsById(CafeSetting.ID)) {
            return;
        }
        settingRepository.save(new CafeSetting());
        for (int number = 1; number <= FIRST_TABLES; number++) {
            tableRepository.save(new CafeTable("T" + number));
        }
    }

    @Transactional(readOnly = true)
    public List<CafeMenuItem> menu() {
        return menuRepository.findAll(Sort.by("category", "name"));
    }

    /** What the Category box offers: the usual ones, then any other on the menu. */
    @Transactional(readOnly = true)
    public List<String> categories() {
        Map<String, String> categories = new LinkedHashMap<>();
        Stream.concat(Stream.of("Coffee", "Tea", "Cakes", "Snacks", "Cold drinks"), menu().stream().map(CafeMenuItem::getCategory))
                .filter(name -> name != null && !name.isEmpty())
                .forEach(name -> categories.putIfAbsent(name.toLowerCase(Locale.ROOT), name));
        return List.copyOf(categories.values());
    }

    /** Saves all rows of the Menu screen and removes the ones taken off it. */
    @Transactional
    public void saveMenu(List<CafeMenuItem> rows, List<Long> removedIds) {
        List<CafeMenuItem> items = rows.stream()
                // removed rows leave empty gaps in the submitted list
                .filter(item -> item.getId() != null || !clean(item.getName()).isEmpty())
                .toList();
        Set<String> names = new HashSet<>();
        Set<String> barcodes = new HashSet<>();
        for (CafeMenuItem item : items) {
            item.setName(clean(item.getName()));
            item.setCategory(clean(item.getCategory()));
            if (item.getName().isEmpty()) {
                throw new InvalidCafeException("Every item needs a name.");
            }
            if (!names.add(item.getName().toLowerCase(Locale.ROOT))) {
                throw new InvalidCafeException(item.getName() + " is on the menu twice.");
            }
            String barcode = clean(item.getBarcode());
            item.setBarcode(barcode.isEmpty() ? null : barcode);
            if (barcode.length() > 40) {
                throw new InvalidCafeException("The barcode of " + item.getName() + " is too long.");
            }
            if (!barcode.isEmpty() && !barcodes.add(barcode.toLowerCase(Locale.ROOT))) {
                throw new InvalidCafeException("Barcode " + barcode + " is on two items.");
            }
            if (item.getPrice() == null || item.getPrice().signum() < 0) {
                throw new InvalidCafeException("Enter a price for " + item.getName() + ".");
            }
            if (item.getGstRate() == null || item.getGstRate().signum() < 0 || item.getGstRate().compareTo(HUNDRED) > 0) {
                throw new InvalidCafeException("Enter a GST rate between 0 and 100 for " + item.getName() + ".");
            }
            item.setVariations(options(item.getVariations(), item));
            item.setAddOns(options(item.getAddOns(), item));
            if (MenuOption.parse(item.getAddOns()).stream().anyMatch(extra -> extra.takes() > 1)) {
                throw new InvalidCafeException("Only variations of " + item.getName() + " can say how much stock they take.");
            }
            if (item.getLowAt() != null && (item.getLowAt() < 0 || item.getLowAt() > 100_000)) {
                throw new InvalidCafeException("Enter a whole number to alert at for " + item.getName() + ".");
            }
        }
        // the Menu screen does not show stock, so saving it must not wipe the count
        items.stream().filter(item -> item.getId() != null).forEach(item ->
                menuRepository.findById(item.getId()).ifPresent(saved -> {
                    item.setTrackStock(saved.isTrackStock());
                    item.setStockQuantity(saved.getStockQuantity());
                    item.setLowAt(saved.getLowAt());
                    item.setPartnerRates(saved.getPartnerRates());
                }));
        items.forEach(CafeService::takeRates);
        menuRepository.deleteAllById(removedIds);
        menuRepository.saveAll(items);
    }

    /** Puts the partner prices typed on a row onto the item. Partners not on the screen keep theirs. */
    private static void takeRates(CafeMenuItem item) {
        Set<String> partners = new LinkedHashSet<>(item.getRatePrice().keySet());
        partners.addAll(item.getRateVariations().keySet());
        partners.addAll(item.getRateAddOns().keySet());
        for (String partner : partners) {
            BigDecimal price;
            try {
                price = PartnerRates.price(item.getRatePrice().get(partner));
            } catch (IllegalArgumentException e) {
                throw new InvalidCafeException(partner + " price of " + item.getName() + ": " + e.getMessage());
            }
            item.setPartnerRates(PartnerRates.with(item.getPartnerRates(), partner, new PartnerRates.Rate(price,
                    partnerOptions(item.getRateVariations().get(partner), item.getVariations(), partner, item),
                    partnerOptions(item.getRateAddOns().get(partner), item.getAddOns(), partner, item))));
        }
    }

    /** Partner prices of variations or add-ons; each has to be one the item has, or it would never be used. */
    private static String partnerOptions(String typed, String shop, String partner, CafeMenuItem item) {
        String text = options(typed, item);
        List<String> known = MenuOption.parse(shop).stream().map(one -> one.name().toLowerCase(Locale.ROOT)).toList();
        for (MenuOption one : MenuOption.parse(text)) {
            if (!known.contains(one.name().toLowerCase(Locale.ROOT))) {
                throw new InvalidCafeException(partner + " price of " + item.getName() + ": it has no " + one.name() + ".");
            }
        }
        return text == null ? "" : text;
    }

    /** Gives every item without prices for this partner the shop's plus so many percent. Returns how many. */
    @Transactional
    public int fillRates(String partner, String percent) {
        if (!setting().getPartners().contains(partner)) {
            throw new InvalidCafeException("Choose the online partner.");
        }
        BigDecimal more;
        try {
            more = new BigDecimal(percent.trim());
        } catch (NumberFormatException e) {
            more = null;
        }
        if (more == null || more.signum() < 0 || more.compareTo(new BigDecimal("500")) > 0) {
            throw new InvalidCafeException("Enter the percent to add, from 0 to 500.");
        }
        int filled = 0;
        for (CafeMenuItem item : menuRepository.findAll()) {
            PartnerRates.Rate rate = PartnerRates.of(item.getPartnerRates(), partner);
            if (rate.price() != null) {
                continue;
            }
            item.setPartnerRates(PartnerRates.with(item.getPartnerRates(), partner, new PartnerRates.Rate(
                    PartnerRates.markUp(item.getPrice(), more),
                    rate.variations().isEmpty() ? marked(item.getVariations(), more) : rate.variations(),
                    rate.addOns().isEmpty() ? marked(item.getAddOns(), more) : rate.addOns())));
            filled++;
        }
        return filled;
    }

    private static String marked(String options, BigDecimal percent) {
        String text = MenuOption.text(MenuOption.parse(options).stream()
                .map(one -> new MenuOption(one.name(), PartnerRates.markUp(one.price(), percent))).toList());
        return text == null ? "" : text;
    }

    /** Saves the rows and then what was counted, received and wasted beside each: all of it, or none. */
    @Transactional
    public void saveMenuAndStock(List<CafeMenuItem> rows, List<Long> removedIds, String note) {
        List<CafeMenuItem> added = rows.stream().filter(item -> item.getId() == null).toList();
        // saveMenu keeps the saved alert levels, so what was typed is set afterwards
        Map<CafeMenuItem, Integer> levels = new IdentityHashMap<>();
        rows.forEach(row -> levels.put(row, row.getLowAt()));
        try {
            saveMenu(rows, removedIds);
            for (CafeMenuItem row : rows) {
                Integer level = levels.get(row);
                if (row.getId() != null && !removedIds.contains(row.getId())) {
                    if (level != null && (level < 0 || level > 100_000)) {
                        throw new InvalidCafeException("Enter a whole number to alert at for " + row.getName() + ".");
                    }
                    menuRepository.findById(row.getId()).ifPresent(saved -> saved.setLowAt(level));
                }
            }
            List<Long> shown = new ArrayList<>();
            Set<Long> counted = new HashSet<>();
            Map<String, String> fields = new HashMap<>();
            for (CafeMenuItem row : rows) {
                if (row.getId() == null || removedIds.contains(row.getId())) {
                    continue;
                }
                shown.add(row.getId());
                if (row.isCounted()) {
                    counted.add(row.getId());
                }
                fields.put("received|" + row.getId(), row.getReceived());
                fields.put("wasted|" + row.getId(), row.getWasted());
                fields.put("actual|" + row.getId(), row.getActual());
                fields.put("note", note);
            }
            stockService.save(shown, counted, fields);
        } catch (InvalidCafeException e) {
            added.forEach(item -> item.setId(null)); // nothing was saved, so they are still new
            throw e;
        }
    }

    private static String options(String typed, CafeMenuItem item) {
        try {
            String text = MenuOption.text(MenuOption.parse(typed));
            if (text != null && text.length() > 300) {
                throw new IllegalArgumentException("too long");
            }
            return text;
        } catch (IllegalArgumentException e) {
            throw new InvalidCafeException("Write the options of " + item.getName() + " as name:price, "
                    + "such as Half:60, Full:100.");
        }
    }

    public void saveParcelCharge(String typed) {
        CafeSetting setting = setting();
        setting.setParcelCharge(ParcelCharge.read(typed));
        settingRepository.save(setting);
    }

    @Transactional(readOnly = true)
    public CafeSetting setting() {
        return settingRepository.findById(CafeSetting.ID).orElseGet(CafeSetting::new);
    }

    public void savePartners(List<String> chosen) {
        CafeSetting setting = setting();
        setting.setPartners(chosen);
        settingRepository.save(setting);
    }

    public void addPartner(String name) {
        CafeSetting setting = setting();
        try {
            setting.addPartner(name);
        } catch (IllegalArgumentException e) {
            throw new InvalidCafeException(e.getMessage());
        }
        settingRepository.save(setting);
    }

    @Transactional
    public void saveSetting(String companyName, String gstin, String address, String phone, boolean billOfSupply) {
        String number = clean(gstin).toUpperCase(Locale.ROOT);
        if (!number.isEmpty() && !GSTIN.matcher(number).matches()) {
            throw new InvalidCafeException("That GSTIN does not look right. It has 15 characters, like 21ABCDE1234F1Z5.");
        }
        CafeSetting setting = setting();
        setting.setCompanyName(clean(companyName));
        setting.setGstin(number);
        setting.setBillOfSupply(billOfSupply);
        setting.setAddress(clean(address));
        setting.setPhone(clean(phone));
        settingRepository.save(setting);
    }

    @Transactional(readOnly = true)
    public List<CafeTable> tables() {
        return tableRepository.findAll(Sort.by("id"));
    }

    @Transactional
    public void addTable(String name) {
        String table = clean(name);
        if (table.isEmpty()) {
            throw new InvalidCafeException("Give the table a name.");
        }
        if (tables().stream().anyMatch(existing -> existing.getName().equalsIgnoreCase(table))) {
            throw new InvalidCafeException("There is already a table called " + table + ".");
        }
        tableRepository.save(new CafeTable(table));
    }

    @Transactional
    public void removeTable(Long id) {
        if (billRepository.findFirstByTableIdAndStatus(id, CafeBill.OPEN).isPresent()) {
            throw new InvalidCafeException("That table has an unpaid bill.");
        }
        tableRepository.deleteById(id);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public void saveUpiId(String typed, boolean onBills) {
        CafeSetting setting = setting();
        try {
            setting.setUpiId(Upi.read(typed));
            setting.setUpiOnBills(onBills);
        } catch (IllegalArgumentException e) {
            throw new InvalidCafeException(e.getMessage());
        }
        settingRepository.save(setting);
    }

}
