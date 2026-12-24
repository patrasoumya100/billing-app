package com.example.billing.model;

import jakarta.persistence.*;

/** The details printed on a snacks bill. There is one row. */
@Entity
@Table(name = "snack_setting")
public class SnackSetting {
    public static final long ID = 1;

    @Id
    private Long id = ID;
    private String companyName;
    private String gstin;
    private String address;
    private String phone;
    private Long lastBillNo; // snacks has its own run of bill numbers

    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public String getGstin() { return gstin; }
    public void setGstin(String gstin) { this.gstin = gstin; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public Long getLastBillNo() { return lastBillNo; }
    public void setLastBillNo(Long lastBillNo) { this.lastBillNo = lastBillNo; }
}
