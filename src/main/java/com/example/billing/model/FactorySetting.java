package com.example.billing.model;

import jakarta.persistence.*;

/** The details printed on a factory bill. There is one row. */
@Entity
@Table(name = "factory_setting")
public class FactorySetting {
    public static final long ID = 1;

    @Id
    private Long id = ID;
    private String companyName; // the heading of the bill
    private String gstin;
    private String address;
    private String phone;
    private String upiId; // for the QR a customer scans to pay; null for none
    private Boolean billOfSupply; // the heading printed on the bill

    public boolean isBillOfSupply() { return Boolean.TRUE.equals(billOfSupply); }
    public void setBillOfSupply(boolean billOfSupply) { this.billOfSupply = billOfSupply; }
    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public String getGstin() { return gstin; }
    public void setGstin(String gstin) { this.gstin = gstin; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPhone() { return phone; }
    public String getUpiId() { return upiId; }
    public void setUpiId(String upiId) { this.upiId = upiId; }
    public void setPhone(String phone) { this.phone = phone; }
}
