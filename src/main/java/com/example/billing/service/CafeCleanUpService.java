package com.example.billing.service;

import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeStockEntry;
import com.example.billing.repository.CafeBillRepository;
import com.example.billing.repository.CafeRemovalRepository;
import com.example.billing.repository.CafeStockEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The café's part of clean up. Menu, tables, café setup and open bills are never deleted. */
@Service
@Transactional
public class CafeCleanUpService {

    private final CafeBillRepository billRepository;
    private final CafeRemovalRepository removalRepository;
    private final CafeStockEntryRepository entryRepository;
    private final CustomerAccountService accounts;

    public CafeCleanUpService(CafeBillRepository billRepository, CafeRemovalRepository removalRepository,
                              CafeStockEntryRepository entryRepository, CustomerAccountService accounts) {
        this.accounts = accounts;
        this.billRepository = billRepository;
        this.removalRepository = removalRepository;
        this.entryRepository = entryRepository;
    }

    /** Paid and cancelled bills of the range. Pay-later bills stay: what the customer owes comes from them. */
    @Transactional(readOnly = true)
    public List<CafeBill> closedBills(LocalDate start, LocalDate end) {
        return billRepository.findBetween(start.atStartOfDay(), end.plusDays(1).atStartOfDay()).stream()
                .filter(bill -> !bill.isOpen() && !CustomerAccountService.onCredit(bill))
                .filter(bill -> !(bill.isPaid() && bill.isPending())) // items still to be entered
                .toList();
    }

    public BigDecimal sales(List<CafeBill> bills) {
        return bills.stream().filter(CafeBill::isPaid).map(CafeBill::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void deleteBills(LocalDate start, LocalDate end) {
        List<CafeBill> bills = closedBills(start, end);
        accounts.carryPoints(com.example.billing.model.Counter.CAFE, bills);
        billRepository.deleteAll(bills);
        removalRepository.deleteAll(removalRepository.findByRemovedAtBetweenOrderById(
                start.atStartOfDay(), end.atTime(23, 59, 59, 999_999_000)));
    }

    @Transactional(readOnly = true)
    public List<CafeStockEntry> stockEntries(LocalDate start, LocalDate end) {
        return entryRepository.findByRecordedAtGreaterThanEqualAndRecordedAtLessThan(
                start.atStartOfDay(), end.plusDays(1).atStartOfDay());
    }

    /**
     * Deletes the stock movements of the range. What they added up to is carried forward for each item,
     * so the stock report still agrees with what is in stock.
     */
    public void deleteStockEntries(LocalDate start, LocalDate end) {
        List<CafeStockEntry> entries = stockEntries(start, end);
        Map<Long, Integer> net = new LinkedHashMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        for (CafeStockEntry entry : entries) {
            net.merge(entry.getMenuItemId(), entry.getEffect(), Integer::sum);
            names.put(entry.getMenuItemId(), entry.getItemName());
        }
        entryRepository.deleteAll(entries);
        // never in the future, so it stays before anything entered after this
        LocalDateTime endOfRange = end.atTime(23, 59, 59);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime at = endOfRange.isBefore(now) ? endOfRange : now;
        net.forEach((item, quantity) -> {
            if (quantity != 0) {
                entryRepository.save(new CafeStockEntry(item, names.get(item), CafeStockEntry.CARRIED, quantity, at));
            }
        });
    }
}
