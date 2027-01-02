package com.example.billing.service;

import com.example.billing.dto.CafeSales;
import com.example.billing.dto.CafeTrends;
import com.example.billing.dto.ExportSheet;
import com.example.billing.model.CafeBill;
import com.example.billing.model.SaleUnit;
import com.example.billing.model.SnackBill;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The downloads of the café's and snacks' Sales screens: bills, summary and trends. */
@Service
public class SalesExportService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final ExcelService excelService;

    public SalesExportService(ExcelService excelService) {
        this.excelService = excelService;
    }

    public byte[] cafeBills(List<CafeBill> bills) {
        List<Object[]> rows = bills.stream().map(bill -> {
            LocalDateTime time = bill.getPaidAt() != null ? bill.getPaidAt() : bill.getOpenedAt();
            return new Object[]{number(bill.getBillNo()), time.format(DATE), time.format(TIME), bill.getTableName(),
                    bill.getItems().stream().map(i -> i.getQuantityText() + " x " + i.getName())
                            .collect(Collectors.joining(", ")),
                    bill.getTotal(), status(bill.isPaid(), bill.isCancelled()), text(bill.getPaymentSummary()) + (bill.getPartnerOrderNo() != null ? " " + bill.getPartnerOrderNo() : ""),
                    text(bill.getCustomerName()), text(bill.getCustomerPhone()), bill.getDiscount(), bill.getParcel()};
        }).toList();
        return excelService.sheets(List.of(new ExportSheet("Bills",
                new String[]{"Bill No", "Date", "Time", "Table", "Items", "Total (Rs)", "Status", "Paid By", "Customer", "Phone", "Discount (Rs)", "Parcel (Rs)"}, rows)));
    }

    public byte[] snackBills(List<SnackBill> bills) {
        List<Object[]> rows = bills.stream().map(bill -> new Object[]{number(bill.getBillNo()),
                bill.getPaidAt().format(DATE), bill.getPaidAt().format(TIME),
                bill.getItems().stream().map(line -> line.getSummary())
                        .collect(Collectors.joining(", ")),
                bill.getTotal(), status(bill.isPaid(), bill.isCancelled()), text(bill.getPayment()) + (bill.getPartnerOrderNo() != null ? " " + bill.getPartnerOrderNo() : ""),
                text(bill.getCustomerName()), text(bill.getCustomerPhone()), bill.getDiscount(), bill.getParcel()}).toList();
        return excelService.sheets(List.of(new ExportSheet("Bills",
                new String[]{"Bill No", "Date", "Time", "Items", "Total (Rs)", "Status", "Paid By", "Customer", "Phone", "Discount (Rs)", "Parcel (Rs)"}, rows)));
    }

    /** What the Summary tab shows. The removed items sheet is left out when there are none. */
    public byte[] summary(CafeSales sales, LocalDate from, LocalDate to) {
        return summary(sales, from, to, Map.of());
    }

    public byte[] summary(CafeSales sales, LocalDate from, LocalDate to, Map<String, SaleUnit> units) {
        List<Object[]> totals = new ArrayList<>();
        totals.add(new Object[]{"From", from.format(DATE)});
        totals.add(new Object[]{"To", to.format(DATE)});
        totals.add(new Object[]{"Paid bills", sales.bills()});
        totals.add(new Object[]{"Sales (Rs)", sales.total()});
        totals.add(new Object[]{"Discounts Given (Rs)", sales.discounts()});
        totals.add(new Object[]{"Parcel Charges (Rs)", sales.parcels()});
        sales.byPayment().forEach((way, amount) -> totals.add(new Object[]{way + " (Rs)", amount}));
        totals.add(new Object[]{"Cancelled bills", sales.cancelled()});

        List<ExportSheet> sheets = new ArrayList<>();
        sheets.add(new ExportSheet("Summary", new String[]{"", "Value"}, totals));
        sheets.add(new ExportSheet("Items", new String[]{"Item", "Quantity", "Amount (Rs)"}, sales.items().stream()
                .map(item -> new Object[]{item.name(), sold(units, item.name(), item.quantity()), item.amount()}).toList()));
        sheets.add(new ExportSheet("GST", new String[]{"GST Rate %", "Taxable (Rs)", "CGST (Rs)", "SGST (Rs)"},
                sales.taxes().stream().map(tax -> new Object[]{tax.halfRate().add(tax.halfRate()),
                        tax.taxable(), tax.cgst(), tax.sgst()}).toList()));
        if (!sales.removals().isEmpty()) {
            sheets.add(new ExportSheet("Removed Items", new String[]{"Date", "Time", "Table", "Item"},
                    sales.removals().stream().map(r -> new Object[]{r.getRemovedAt().format(DATE),
                            r.getRemovedAt().format(TIME), r.getTableName(), r.getItemName()}).toList()));
        }
        return excelService.sheets(sheets);
    }

    public byte[] trends(CafeTrends trends) {
        return trends(trends, Map.of());
    }

    public byte[] trends(CafeTrends trends, Map<String, SaleUnit> units) {
        // the key is a date, or a month for a long period
        List<Object[]> timeline = trends.timeline().stream().map(bar -> new Object[]{
                trends.byMonth() ? bar.label() : LocalDate.parse(bar.key()).format(DATE),
                bar.count(), bar.amount()}).toList();
        List<Object[]> buyers = trends.buyers().stream().map(buyer -> new Object[]{text(buyer.name()), buyer.phone(),
                buyer.visits(), buyer.amount(), buyer.lastVisit().format(DATE)}).toList();
        return excelService.sheets(List.of(
                new ExportSheet(trends.byMonth() ? "Sales by Month" : "Sales by Day",
                        new String[]{trends.byMonth() ? "Month" : "Date", "Bills", "Sales (Rs)"}, timeline),
                new ExportSheet("What Sells", new String[]{"Item", "Quantity Sold", "Amount (Rs)"}, trends.items()
                        .stream().map(bar -> new Object[]{bar.label(), sold(units, bar.label(), bar.count()),
                        bar.amount()}).toList()),
                new ExportSheet("Not Sold", new String[]{"Item"},
                        trends.notSold().stream().map(name -> new Object[]{name}).toList()),
                new ExportSheet("Busy Hours", new String[]{"Hour", "Bills", "Sales (Rs)"}, trends.hours()
                        .stream().map(bar -> new Object[]{bar.label(), bar.count(), bar.amount()}).toList()),
                new ExportSheet("Customers", new String[]{"Customer", "Phone", "Visits", "Spent (Rs)", "Last Visit"},
                        buyers)));
    }

    /** A count stays a number in Excel; a weight or volume carries its unit. */
    private static Object sold(Map<String, SaleUnit> units, String name, int quantity) {
        SaleUnit unit = units.getOrDefault(name, SaleUnit.PIECE);
        return unit.isMeasured() ? unit.show(quantity) : quantity;
    }

    private static Object number(Long billNo) {
        return billNo != null ? billNo : "";
    }

    private static String text(String value) {
        return value != null ? value : "";
    }

    private static String status(boolean paid, boolean cancelled) {
        return cancelled ? "Cancelled" : paid ? "Paid" : "Not paid";
    }
}
