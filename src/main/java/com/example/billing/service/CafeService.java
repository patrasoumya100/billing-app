package com.example.billing.service;

import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeMenuItem;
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
import java.util.*;
import java.util.regex.Pattern;

/** Rules for the café's menu, tables and bill details. */
@Service
public class CafeService implements ApplicationRunner {

    private static final int FIRST_TABLES = 10;
    private static final Pattern GSTIN = Pattern.compile("\\d{2}[A-Z]{5}\\d{4}[A-Z][A-Z\\d]Z[A-Z\\d]");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final CafeMenuItemRepository menuRepository;
    private final CafeTableRepository tableRepository;
    private final CafeSettingRepository settingRepository;
    private final CafeBillRepository billRepository;

    public CafeService(CafeMenuItemRepository menuRepository, CafeTableRepository tableRepository,
                       CafeSettingRepository settingRepository, CafeBillRepository billRepository) {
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

    /** Saves all rows of the Menu screen and removes the ones taken off it. */
    @Transactional
    public void saveMenu(List<CafeMenuItem> rows, List<Long> removedIds) {
        List<CafeMenuItem> items = rows.stream()
                // removed rows leave empty gaps in the submitted list
                .filter(item -> item.getId() != null || !clean(item.getName()).isEmpty())
                .toList();
        Set<String> names = new HashSet<>();
        for (CafeMenuItem item : items) {
            item.setName(clean(item.getName()));
            item.setCategory(clean(item.getCategory()));
            if (item.getName().isEmpty()) {
                throw new InvalidCafeException("Every item needs a name.");
            }
            if (!names.add(item.getName().toLowerCase(Locale.ROOT))) {
                throw new InvalidCafeException(item.getName() + " is on the menu twice.");
            }
            if (item.getPrice() == null || item.getPrice().signum() < 0) {
                throw new InvalidCafeException("Enter a price for " + item.getName() + ".");
            }
            if (item.getGstRate() == null || item.getGstRate().signum() < 0 || item.getGstRate().compareTo(HUNDRED) > 0) {
                throw new InvalidCafeException("Enter a GST rate between 0 and 100 for " + item.getName() + ".");
            }
        }
        // the Menu screen does not show stock, so saving it must not wipe the count
        items.stream().filter(item -> item.getId() != null).forEach(item ->
                menuRepository.findById(item.getId()).ifPresent(saved -> {
                    item.setTrackStock(saved.isTrackStock());
                    item.setStockQuantity(saved.getStockQuantity());
                }));
        menuRepository.deleteAllById(removedIds);
        menuRepository.saveAll(items);
    }

    @Transactional(readOnly = true)
    public CafeSetting setting() {
        return settingRepository.findById(CafeSetting.ID).orElseGet(CafeSetting::new);
    }

    @Transactional
    public void saveSetting(String companyName, String gstin, String address, String phone) {
        String number = clean(gstin).toUpperCase(Locale.ROOT);
        if (!number.isEmpty() && !GSTIN.matcher(number).matches()) {
            throw new InvalidCafeException("That GSTIN does not look right. It has 15 characters, like 21ABCDE1234F1Z5.");
        }
        CafeSetting setting = setting();
        setting.setCompanyName(clean(companyName));
        setting.setGstin(number);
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
}
