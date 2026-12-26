package com.example.billing.service;

import com.example.billing.model.FactorySetting;
import com.example.billing.repository.FactorySettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/** The company details printed on factory bills. */
@Service
public class FactorySettingService {

    private final FactorySettingRepository repository;

    public FactorySettingService(FactorySettingRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public FactorySetting setting() {
        return repository.findById(FactorySetting.ID).orElseGet(FactorySetting::new);
    }

    @Transactional
    public void save(String companyName, String gstin, String address, String phone, boolean billOfSupply) {
        String number = gstin.trim().toUpperCase(Locale.ROOT);
        if (!number.isEmpty() && !CafeService.GSTIN.matcher(number).matches()) {
            throw new InvalidOrderException("That GSTIN does not look right. It has 15 characters, like 21ABCDE1234F1Z5.");
        }
        FactorySetting setting = setting();
        setting.setCompanyName(companyName.trim());
        setting.setGstin(number);
        setting.setBillOfSupply(billOfSupply);
        setting.setAddress(address.trim());
        setting.setPhone(phone.trim());
        repository.save(setting);
    }

    @Transactional
    public void saveUpiId(String typed) {
        FactorySetting setting = setting();
        try {
            setting.setUpiId(Upi.read(typed));
        } catch (IllegalArgumentException e) {
            throw new InvalidOrderException(e.getMessage());
        }
        repository.save(setting);
    }

}
