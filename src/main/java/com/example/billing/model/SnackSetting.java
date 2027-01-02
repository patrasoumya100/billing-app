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
    private String upiId; // for the QR a customer scans to pay; null for none
    private Boolean billOfSupply; // no GST is charged on the printed bill
    private java.math.BigDecimal parcelCharge; // added to a bill packed to take away; null for none
    private String partners; // the online partners used, comma separated; null means all
    @Column(length = 500)
    private String addedPartners; // the shop's own, besides the built-in ones
    private Long lastBillNo; // snacks has its own run of bill numbers
    private Boolean stockOff; // billing without a stock count; null means stock is counted

    public boolean isStockCounted() { return !Boolean.TRUE.equals(stockOff); }
    public void setStockCounted(boolean counted) { this.stockOff = !counted; }
    public java.math.BigDecimal getParcelCharge() { return parcelCharge; }
    public void setParcelCharge(java.math.BigDecimal charge) { this.parcelCharge = charge; }
    public boolean isBillOfSupply() { return Boolean.TRUE.equals(billOfSupply); }
    public void setBillOfSupply(boolean billOfSupply) { this.billOfSupply = billOfSupply; }
    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public String getGstin() { return gstin; }
    public void setGstin(String gstin) { this.gstin = gstin; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPhone() { return phone; }
    private Boolean upiOnBills; // the QR on every printed bill, not only where money is due
    public boolean isUpiOnBills() { return Boolean.TRUE.equals(upiOnBills); }
    public void setUpiOnBills(boolean upiOnBills) { this.upiOnBills = upiOnBills; }
    public String getUpiId() { return upiId; }
    public void setUpiId(String upiId) { this.upiId = upiId; }
    public void setPhone(String phone) { this.phone = phone; }
    public Long getLastBillNo() { return lastBillNo; }
    public void setLastBillNo(Long lastBillNo) { this.lastBillNo = lastBillNo; }
    public java.util.List<String> getPartners() { return Partners.chosen(partners, addedPartners); }
    public java.util.List<String> getAllPartners() { return Partners.all(addedPartners); }
    /** A new partner starts ticked. */
    public void addPartner(String name) {
        java.util.List<String> used = new java.util.ArrayList<>(getPartners());
        addedPartners = Partners.add(addedPartners, name);
        java.util.List<String> all = getAllPartners();
        used.add(all.get(all.size() - 1));
        setPartners(used);
    }
    public void setPartners(java.util.List<String> chosen) { this.partners = String.join(",", chosen); }
}
