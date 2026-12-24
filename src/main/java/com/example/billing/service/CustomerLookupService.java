package com.example.billing.service;

import com.example.billing.dto.BillCustomer;
import com.example.billing.repository.CafeBillRepository;
import com.example.billing.repository.SnackBillRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.AbstractMap.SimpleEntry;
import java.util.Map;
import java.util.stream.Stream;

/** Who a phone number belongs to, from earlier café and snacks bills. */
@Service
@Transactional(readOnly = true)
public class CustomerLookupService {

    private final CafeBillRepository cafeBills;
    private final SnackBillRepository snackBills;

    public CustomerLookupService(CafeBillRepository cafeBills, SnackBillRepository snackBills) {
        this.cafeBills = cafeBills;
        this.snackBills = snackBills;
    }

    /** The name given last with this number, or nothing. */
    public String name(String phone) {
        BillCustomer typed = new BillCustomer("", phone);
        if (typed.phone().isEmpty() || !typed.phoneIsValid()) {
            return "";
        }
        return Stream.concat(
                        cafeBills.findFirstByCustomerPhoneAndCustomerNameNotNullOrderByPaidAtDesc(typed.phone()).stream()
                                .map(bill -> new SimpleEntry<>(bill.getPaidAt(), bill.getCustomerName())),
                        snackBills.findFirstByCustomerPhoneAndCustomerNameNotNullOrderByPaidAtDesc(typed.phone()).stream()
                                .map(bill -> new SimpleEntry<>(bill.getPaidAt(), bill.getCustomerName())))
                .max(Map.Entry.<LocalDateTime, String>comparingByKey())
                .map(Map.Entry::getValue).orElse("");
    }
}
