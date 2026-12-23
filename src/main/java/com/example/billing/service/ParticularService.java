package com.example.billing.service;

import com.example.billing.model.Particular;
import com.example.billing.repository.ParticularRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class ParticularService {

    private final ParticularRepository particularRepository;

    private final DailyOrderService dailyOrderService;

    public ParticularService(ParticularRepository particularRepository, DailyOrderService dailyOrderService) {
        this.dailyOrderService = dailyOrderService;
        this.particularRepository = particularRepository;
    }

    public List<Particular> findAll() {
        return particularRepository.findAll();
    }

    /**
     * Deletes the removed items and saves the edited and new ones. Nothing changes if any row is invalid.
     * Saved orders keep the item name and price they were billed with.
     */
    @Transactional
    public void saveAll(List<Particular> rows, List<Long> removedIds) {
        List<Particular> filled = filledRows(rows);
        Set<String> names = new HashSet<>();
        for (Particular row : filled) {
            String name = row.getName() == null ? "" : row.getName().trim();
            if (name.isEmpty()) {
                throw new InvalidParticularException("Every item needs a name.");
            }
            if (row.getAmount() == null || row.getAmount().signum() < 0) {
                throw new InvalidParticularException("Enter a price of 0 or more for " + name + ".");
            }
            // Orders look up the price by name, so names must be unique
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw new InvalidParticularException("The item name " + name + " is used more than once.");
            }
            row.setName(name);
        }
        // keep pending daily orders attached to renamed items
        for (Particular row : filled) {
            if (row.getId() != null) {
                particularRepository.findById(row.getId())
                        .map(Particular::getName)
                        .filter(oldName -> !oldName.equals(row.getName()))
                        .ifPresent(oldName -> dailyOrderService.renameItem(oldName, row.getName()));
            }
        }
        particularRepository.deleteAllById(removedIds);
        particularRepository.saveAll(filled);
    }

    /** Leaves out blank rows, including the gaps left by removed rows. */
    public List<Particular> filledRows(List<Particular> rows) {
        return rows.stream().filter(row -> !isEmpty(row)).toList();
    }

    /** A row with nothing in it. */
    private static boolean isEmpty(Particular row) {
        return row.getId() == null && row.getAmount() == null
                && (row.getName() == null || row.getName().isBlank());
    }
}
