package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/** Something sold at the snacks counter, found by its barcode. The price includes GST. */
@Entity
@Table(name = "snack_item")
public class SnackItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(length = 64, unique = true)
    private String barcode; // null for loose items, which are tapped instead
    private String name;
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private FoodType foodType; // veg where none was chosen
    @Column(length = 40)
    private String category; // the shop's own grouping, such as Sweets; null for none
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private SaleUnit unit; // null means piece
    @Column(precision = 12, scale = 2)
    private BigDecimal price;
    @Column(precision = 5, scale = 2)
    private BigDecimal gstRate;
    private boolean available = true;
    private int stockQuantity;
    private Integer lowAt; // alert level in pieces, g or ml; null for 5 pieces, a kg or a litre
    private Boolean openPrice; // no fixed price: it is typed while billing, and no stock is kept

    @Column(length = 2000)
    private String partnerRates;

    // the other ways it is sold; its stock is in `unit`
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "snack_item_way", joinColumns = @JoinColumn(name = "item_id"))
    private List<SnackWay> ways = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getBarcode() { return barcode; }
    public void setBarcode(String barcode) { this.barcode = barcode; }
    public String getName() { return name; }
    public FoodType getFoodType() { return foodType != null ? foodType : FoodType.VEG; }
    public void setFoodType(FoodType foodType) { this.foodType = foodType; }
    public void setName(String name) { this.name = name; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public BigDecimal getGstRate() { return gstRate; }
    public void setGstRate(BigDecimal gstRate) { this.gstRate = gstRate; }
    public boolean isOpenPrice() { return Boolean.TRUE.equals(openPrice); }
    public void setOpenPrice(boolean openPrice) { this.openPrice = openPrice; }

    /** How Inventory describes what is left. */
    public String getStockStatus() {
        if (isOpenPrice()) {
            return "Not counted";
        }
        if (stockQuantity <= 0) {
            return "Out of stock";
        }
        return isLow() ? "Low" : "OK";
    }

    public Integer getLowAt() { return lowAt; }
    public void setLowAt(Integer lowAt) { this.lowAt = lowAt; }
    public int getLowLevel() { return lowAt != null ? lowAt : getUnit().isMeasured() ? 1000 : 5; }
    /** The level as it is typed: pieces, kg or litres; empty when the usual one applies. */
    public String getLowAtText() {
        return lowAt == null ? "" : java.math.BigDecimal.valueOf(lowAt)
                .divide(java.math.BigDecimal.valueOf(getUnit().isMeasured() ? 1000 : 1)).stripTrailingZeros().toPlainString();
    }

    /** At or below its own level; without one, five pieces or a kilogram or litre. */
    public boolean isLow() {
        return !isOpenPrice() && stockQuantity <= getLowLevel();
    }

    public SaleUnit getUnit() { return unit != null ? unit : SaleUnit.PIECE; }
    public void setUnit(SaleUnit unit) { this.unit = unit; }
    public String getStockText() { return getUnit().show(stockQuantity); }
    /** The partner's price as typed, for the Inventory form. */
    public java.math.BigDecimal ownPrice(String partner) { return PartnerRates.of(partnerRates, partner).price(); }
    public String priceText(String partner) { return "₹" + priceFor(partner) + getUnit().getPriceSuffix(); }
    public String getPriceText() { return "₹" + price + getUnit().getPriceSuffix(); }

    public String getPartnerRates() { return partnerRates; }
    public void setPartnerRates(String partnerRates) { this.partnerRates = partnerRates; }

    /** What it costs on a partner; for the counter (null) and where none was entered, the shop's price. */
    public java.math.BigDecimal priceFor(String partner) {
        java.math.BigDecimal own = PartnerRates.of(partnerRates, partner).price();
        return own != null ? own : getPrice();
    }

    public List<SnackWay> getWays() {
        return ways.stream().sorted(Comparator.comparing(SnackWay::getUnit)).toList();
    }
    public void setWays(List<SnackWay> chosen) {
        ways.clear();
        ways.addAll(chosen);
    }
    /** The way of selling by this unit, or null. */
    public SnackWay way(SaleUnit sold) {
        return ways.stream().filter(one -> one.getUnit() == sold).findFirst().orElse(null);
    }
    public Integer holdsOf(SaleUnit sold) { return way(sold) == null ? null : way(sold).getHolds(); }
    public BigDecimal priceOf(SaleUnit sold) { return way(sold) == null ? null : way(sold).getPrice(); }
    public BigDecimal ownPriceOf(SaleUnit sold, String partner) { return way(sold) == null ? null : way(sold).ownPrice(partner); }
    /** Whether billing has to ask how it is being bought. */
    public boolean isAsked() { return isOpenPrice() || getUnit().isMeasured() || !ways.isEmpty(); }
    /** "about 300 pieces · about 2 bags", as things never weigh quite the same; empty without other ways. */
    public String getWaysText() {
        return getWays().stream()
                .map(way -> "about " + Math.max(0, stockQuantity / way.getHolds()) + " " + way.getUnit().getMany())
                .collect(Collectors.joining(" · "));
    }
    /** The price on the billing card: one line for each way it is sold. */
    public List<String> cardPrices(String partner) {
        if (isOpenPrice()) {
            return List.of();
        }
        if (ways.isEmpty()) {
            return List.of(priceText(partner));
        }
        List<String> lines = new ArrayList<>();
        lines.add(rupees(priceFor(partner)) + " /" + (getUnit() == SaleUnit.PIECE ? "piece" : getUnit().getPriced()));
        getWays().forEach(way -> lines.add(rupees(way.priceFor(partner)) + " /" + way.getUnit().getLabel()));
        return lines;
    }
    private static String rupees(BigDecimal price) {
        BigDecimal plain = price.stripTrailingZeros();
        return "₹" + (plain.scale() <= 0 ? plain : price).toPlainString();
    }
    /** "4.695 kg (≈117 pcs) left": the same stock, counted the other ways; "4 left" for an item sold one way. */
    public String getCardStock() {
        if (ways.isEmpty()) {
            return getStockText() + " left";
        }
        return getStockText() + getWays().stream()
                .map(way -> Math.max(0, stockQuantity / way.getHolds()) + " " + switch (way.getUnit()) {
                    case PIECE -> "pcs";
                    case PACKET -> "pkt";
                    default -> way.getUnit().getMany();
                })
                .collect(Collectors.joining(" · ", " (≈", ")")) + " left";
    }

    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
    public int getStockQuantity() { return stockQuantity; }
    public void setStockQuantity(int stockQuantity) { this.stockQuantity = stockQuantity; }
}
