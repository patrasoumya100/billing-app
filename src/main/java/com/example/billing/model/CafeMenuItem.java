package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Something sold in the café. The price includes GST. Kept apart from the factory's price list. */
@Entity
@Table(name = "cafe_menu_item")
public class CafeMenuItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    @Column(length = 40)
    private String barcode; // none for what is made to order
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private SaleUnit unit; // what the price is for and stock is kept in; null for a piece
    // the other ways it is sold, such as by the piece beside by the kg
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "cafe_menu_way", joinColumns = @JoinColumn(name = "menu_item_id"))
    private List<SnackWay> ways = new ArrayList<>();

    // Sold by as the Menu screen sends it; not kept as such. Null where the screen did not send it
    @Transient
    private String soldBy;
    @Transient
    private Map<String, String> wayHolds = new LinkedHashMap<>();
    @Transient
    private Map<String, String> wayPrice = new LinkedHashMap<>();
    @Transient
    private Map<String, String> wayRate = new LinkedHashMap<>(); // by "UNIT|partner"
    @Transient
    private String lowText; // the alert level as typed, in kg or litres for what is weighed

    public SaleUnit getUnit() { return unit != null ? unit : SaleUnit.PIECE; }
    public void setUnit(SaleUnit unit) { this.unit = unit == SaleUnit.PIECE ? null : unit; }
    public List<SnackWay> getWays() { return ways.stream().sorted(Comparator.comparing(SnackWay::getUnit)).toList(); }
    public void setWays(List<SnackWay> chosen) {
        ways.clear();
        ways.addAll(chosen);
    }
    public SnackWay way(SaleUnit sold) {
        return ways.stream().filter(one -> one.getUnit() == sold).findFirst().orElse(null);
    }
    /** Whether ordering has to ask how it is being bought, or how much. */
    public boolean isAsked() { return getUnit().isMeasured() || !ways.isEmpty(); }
    public String getStockText() { return getUnit().show(getStockQuantity()); }
    public String priceText(String partner) { return "₹" + priceFor(partner) + getUnit().getPriceSuffix(); }

    /** The prices on the order card of an item sold by weight or in several ways: one line for each. */
    public List<String> cardPrices(String partner) {
        List<String> lines = new ArrayList<>();
        lines.add(rupees(priceFor(partner)) + " /" + (getUnit().isMeasured() ? getUnit().getPriced() : getUnit().getLabel()));
        getWays().forEach(way -> lines.add(rupees(way.priceFor(partner)) + " /" + way.getUnit().getLabel()));
        return lines;
    }
    private static String rupees(BigDecimal price) {
        BigDecimal plain = price.stripTrailingZeros();
        return "₹" + (plain.scale() <= 0 ? plain : price).toPlainString();
    }

    public String getSoldBy() { return soldBy; }
    public void setSoldBy(String soldBy) { this.soldBy = soldBy; }
    public Map<String, String> getWayHolds() { return wayHolds; }
    public void setWayHolds(Map<String, String> wayHolds) { this.wayHolds = wayHolds; }
    public Map<String, String> getWayPrice() { return wayPrice; }
    public void setWayPrice(Map<String, String> wayPrice) { this.wayPrice = wayPrice; }
    public Map<String, String> getWayRate() { return wayRate; }
    public void setWayRate(Map<String, String> wayRate) { this.wayRate = wayRate; }
    public String getLowText() { return lowText; }
    public void setLowText(String lowText) { this.lowText = lowText; }

    // what the Menu screen shows: what was just typed, or else what is kept
    public boolean ticked(SaleUnit sold) {
        return soldBy != null ? sold.name().equals(soldBy) || wayPrice.containsKey(sold.name())
                : sold == getUnit() || way(sold) != null;
    }
    public String formHolds(SaleUnit sold) {
        return soldBy != null ? wayHolds.getOrDefault(sold.name(), "") : way(sold) == null ? "" : "" + way(sold).getHolds();
    }
    public String formPrice(SaleUnit sold) {
        return soldBy != null ? wayPrice.getOrDefault(sold.name(), "")
                : way(sold) == null ? "" : way(sold).getPrice().toPlainString();
    }
    public String formRate(SaleUnit sold, String partner) {
        if (soldBy != null) {
            return wayRate.getOrDefault(sold.name() + "|" + partner, "");
        }
        BigDecimal own = way(sold) == null ? null : way(sold).ownPrice(partner);
        return own == null ? "" : own.toPlainString();
    }
    public String getLowAtText() {
        if (lowText != null) {
            return lowText;
        }
        return lowAt == null ? "" : BigDecimal.valueOf(lowAt).divide(BigDecimal.valueOf(getUnit().getPer()))
                .stripTrailingZeros().toPlainString();
    }
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private FoodType foodType; // veg where none was chosen
    private String category;
    @Column(precision = 12, scale = 2)
    private BigDecimal price;
    @Column(precision = 5, scale = 2)
    private BigDecimal gstRate;
    private boolean available = true;
    // set on the Stock screen; made-to-order items such as coffee are not counted
    private Boolean trackStock;
    private Integer stockQuantity;

    private Integer lowAt; // alert when this many or fewer are left; null for 5
    @Column(length = 300)
    private String variations; // "Half:60, Full:100", the price of each
    @Column(length = 300)
    private String addOns; // "Extra cheese:20", added to the price

    public Integer getLowAt() { return lowAt; }
    public void setLowAt(Integer lowAt) { this.lowAt = lowAt; }
    public int getLowLevel() { return lowAt != null ? lowAt : getUnit().isMeasured() ? 1000 : 5; }
    public boolean isLow() { return isTrackStock() && getStockQuantity() <= getLowLevel(); }
    public String getVariations() { return variations; }
    public void setVariations(String variations) { this.variations = variations; }
    public String getAddOns() { return addOns; }
    public void setAddOns(String addOns) { this.addOns = addOns; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public String getBarcode() { return barcode; }
    public void setBarcode(String barcode) { this.barcode = barcode; }
    public FoodType getFoodType() { return foodType != null ? foodType : FoodType.VEG; }
    public void setFoodType(FoodType foodType) { this.foodType = foodType; }
    public void setName(String name) { this.name = name; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public BigDecimal getGstRate() { return gstRate; }
    public void setGstRate(BigDecimal gstRate) { this.gstRate = gstRate; }
    public boolean isTrackStock() { return Boolean.TRUE.equals(trackStock); }
    public void setTrackStock(boolean trackStock) { this.trackStock = trackStock; }
    public int getStockQuantity() { return stockQuantity != null ? stockQuantity : 0; }
    public void setStockQuantity(int stockQuantity) { this.stockQuantity = stockQuantity; }
    /** How the Stock screen describes what is left. */
    // what is typed beside the item on the Items & stock screen; not kept
    @Transient
    private boolean counted;
    @Transient
    private String received;
    @Transient
    private String wasted;
    @Transient
    private String actual;
    @Column(length = 4000)
    private String partnerRates;
    // the partner prices typed on the Menu screen, by partner; not kept as such
    @Transient
    private java.util.Map<String, String> ratePrice = new java.util.LinkedHashMap<>();
    @Transient
    private java.util.Map<String, String> rateVariations = new java.util.LinkedHashMap<>();
    @Transient
    private java.util.Map<String, String> rateAddOns = new java.util.LinkedHashMap<>();

    public boolean isCounted() { return counted; }
    public void setCounted(boolean counted) { this.counted = counted; }
    public String getReceived() { return received; }
    public void setReceived(String received) { this.received = received; }
    public String getWasted() { return wasted; }
    public void setWasted(String wasted) { this.wasted = wasted; }
    public java.util.Map<String, String> getRatePrice() { return ratePrice; }
    public void setRatePrice(java.util.Map<String, String> ratePrice) { this.ratePrice = ratePrice; }
    public java.util.Map<String, String> getRateVariations() { return rateVariations; }
    public void setRateVariations(java.util.Map<String, String> rateVariations) { this.rateVariations = rateVariations; }
    public java.util.Map<String, String> getRateAddOns() { return rateAddOns; }
    public void setRateAddOns(java.util.Map<String, String> rateAddOns) { this.rateAddOns = rateAddOns; }

    /** A partner's rate as the Menu screen shows it: what was just typed, or else what is kept. */
    public String typedPrice(String partner) {
        if (ratePrice.containsKey(partner)) {
            return ratePrice.get(partner);
        }
        java.math.BigDecimal price = PartnerRates.of(partnerRates, partner).price();
        return price == null ? "" : price.toPlainString();
    }

    public String typedVariations(String partner) {
        return rateVariations.getOrDefault(partner, PartnerRates.of(partnerRates, partner).variations());
    }

    public String typedAddOns(String partner) {
        return rateAddOns.getOrDefault(partner, PartnerRates.of(partnerRates, partner).addOns());
    }

    /** The variations with the partner's prices, where it has its own. */
    public java.util.List<com.example.billing.dto.MenuOption> variationsFor(String partner) {
        return priced(variations, PartnerRates.of(partnerRates, partner).variations());
    }

    public java.util.List<com.example.billing.dto.MenuOption> addOnsFor(String partner) {
        return priced(addOns, PartnerRates.of(partnerRates, partner).addOns());
    }

    private static java.util.List<com.example.billing.dto.MenuOption> priced(String shop, String partner) {
        var own = com.example.billing.dto.MenuOption.parse(partner);
        return com.example.billing.dto.MenuOption.parse(shop).stream()
                .map(option -> own.stream().filter(one -> one.name().equalsIgnoreCase(option.name())).findFirst()
                        .map(one -> new com.example.billing.dto.MenuOption(option.name(), one.price(), option.takes())).orElse(option))
                .toList();
    }

    public String getActual() { return actual; }
    public void setActual(String actual) { this.actual = actual; }

    public String getPartnerRates() { return partnerRates; }
    public void setPartnerRates(String partnerRates) { this.partnerRates = partnerRates; }

    /** What it costs on a partner; for the counter (null) and where none was entered, the shop's price. */
    public java.math.BigDecimal priceFor(String partner) {
        java.math.BigDecimal own = PartnerRates.of(partnerRates, partner).price();
        return own != null ? own : getPrice();
    }

    public String getStockStatus() {
        if (!isTrackStock()) {
            return "Not counted";
        }
        if (getStockQuantity() < 0) {
            return "Check";
        }
        if (getStockQuantity() == 0) {
            return "Out of stock";
        }
        return isLow() ? "Low" : "OK";
    }

    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
}
