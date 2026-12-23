package com.example.billing.model;

import jakarta.persistence.*;

/** The details printed on a café bill. There is one row. */
@Entity
@Table(name = "cafe_setting")
public class CafeSetting {
    public static final long ID = 1;

    @Id
    private Long id = ID;
    private String companyName; // the heading of the bill
    private String gstin;
    private String address;
    private String phone;
    private Long lastBillNo; // bill numbers run in sequence

    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public String getGstin() { return gstin; }
    public void setGstin(String gstin) { this.gstin = gstin; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public Long getLastBillNo() { return lastBillNo; }
    public void setLastBillNo(Long lastBillNo) { this.lastBillNo = lastBillNo; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
}
