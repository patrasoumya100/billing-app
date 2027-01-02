package com.example.billing.service;

import com.example.billing.dto.Bar;
import com.example.billing.dto.CustomerItemSales;
import com.example.billing.dto.FactorySales;
import com.example.billing.dto.CustomerSales;
import com.example.billing.dto.ExportSheet;
import com.example.billing.dto.ParticularSales;
import com.example.billing.dto.ProductionReport;
import com.example.billing.dto.Series;
import com.example.billing.dto.Trends;
import com.example.billing.model.BatchMaterial;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.SaleUnit;
import com.example.billing.model.SnackItem;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Builds the sales reports as Excel files. */
@Service
public class ExcelService {

    public byte[] customerSales(List<FactorySales.CustomerRow> sales, Map<String, List<CustomerItemSales>> items) {
        List<Object[]> rows = new ArrayList<>();
        BigDecimal billed = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        for (FactorySales.CustomerRow sale : sales) {
            String taken = items.getOrDefault(sale.name(), List.of()).stream()
                    .map(item -> item.item() + ": " + item.quantity())
                    .collect(Collectors.joining(", "));
            rows.add(new Object[]{sale.name(), sale.billed(), sale.average(), taken, sale.bills(), sale.paid(),
                    sale.balance()});
            billed = billed.add(sale.billed());
            paid = paid.add(sale.paid());
        }
        return workbook("Customer Sales",
                new String[]{"Customer Name", "Total Sales (Rs)", "Average Sales per Day (Rs)", "Items Taken (Quantity)",
                        "Bills", "Paid (Rs)", "Balance due (Rs)"},
                rows, new Object[]{"Grand Total", billed, "", "", "", paid});
    }

    public byte[] particularSales(List<FactorySales.ItemRow> sales, Map<String, List<CustomerItemSales>> customers) {
        List<Object[]> rows = new ArrayList<>();
        long total = 0;
        BigDecimal amount = BigDecimal.ZERO;
        for (FactorySales.ItemRow sale : sales) {
            String takenBy = customers.getOrDefault(sale.name(), List.of()).stream()
                    .map(taken -> taken.customer() + ": " + taken.quantity())
                    .collect(Collectors.joining(", "));
            rows.add(new Object[]{sale.name(), sale.quantity(), takenBy, sale.amount(), sale.share()});
            total += sale.quantity();
            amount = amount.add(sale.amount());
        }
        return workbook("Item Sales",
                new String[]{"Item", "Total Quantity", "Customers (Quantity)", "Amount (Rs)", "Share"},
                rows, new Object[]{"Grand Total", total, "", amount});
    }

    public byte[] dues(List<FactorySales.Due> dues) {
        List<Object[]> rows = dues.stream().map(due -> new Object[]{due.name(), due.balance(),
                due.lastBill() != null ? due.lastBill().toString() : "",
                due.lastPayment() != null ? due.lastPayment().toString() : ""}).toList();
        return workbook("Balance due", new String[]{"Customer Name", "Balance due (Rs)", "Last bill", "Last payment"},
                rows, new Object[]{"Grand Total",
                        dues.stream().map(FactorySales.Due::balance).reduce(BigDecimal.ZERO, BigDecimal::add)});
    }

    /** The café's stock as it is now. */
    public byte[] cafeStock(List<CafeMenuItem> items) {
        List<Object[]> rows = items.stream().map(item -> new Object[]{item.getName(),
                item.getCategory() != null ? item.getCategory() : "",
                item.isTrackStock() ? item.getUnit().isMeasured() ? item.getStockText() : (Object) item.getStockQuantity() : "-",
                item.getStockStatus()}).toList();
        return workbook("Stock", new String[]{"Item", "Category", "In Stock", "Status"}, rows, null);
    }

    /** The snacks items, with their stock where it is counted. */
    public byte[] snackStock(List<SnackItem> items, boolean counted) {
        List<Object[]> rows = items.stream().map(item -> new Object[]{item.getName(),
                item.getCategory() != null ? item.getCategory() : "",
                item.getBarcode() != null ? item.getBarcode() : "",
                item.isOpenPrice() ? "At billing" : item.getUnit() == SaleUnit.PIECE ? (Object) item.getPrice() : item.getPrice() + " per " + item.getUnit().getPriced()
                        + item.getWays().stream().map(way -> ", " + way.getPrice() + " per " + way.getUnit().getLabel())
                        .collect(java.util.stream.Collectors.joining()),
                item.getGstRate(),
                item.isOpenPrice() ? "-" : item.getUnit().isMeasured() ? item.getStockText() : (Object) item.getStockQuantity(),
                item.getStockStatus()}).map(row -> counted ? row : Arrays.copyOf(row, 5)).toList();
        String[] columns = {"Item", "Category", "Barcode", "Price (Rs)", "GST %", "In Stock", "Status"};
        return workbook(counted ? "Stock" : "Items", counted ? columns : Arrays.copyOf(columns, 5), rows, null);
    }

    /** Raw material over the period, and the production that used it. */
    public byte[] production(ProductionReport report) {
        List<Object[]> materials = report.materials().stream().map(m -> new Object[]{m.name(), m.unit(), m.opening(),
                m.received(), m.used(), m.wasted(), m.left(), m.priced() ? m.receivedValue() : "",
                m.priced() ? m.usedValue() : "", m.priced() ? m.wastedValue() : "",
                m.priced() ? m.leftValue() : ""}).toList();
        List<Object[]> production = new ArrayList<>();
        report.batches().forEach(batch -> {
            String used = batch.getMaterials().stream().map(BatchMaterial::getText).collect(Collectors.joining(", "));
            batch.getOutputs().forEach(o -> production.add(new Object[]{batch.getBatchDate(), o.getProduct(),
                    o.getPieces(), used}));
        });
        Table stock = new Table("Raw Material", new String[]{"Material", "Unit", "At Start", "Received", "Issued", "Wastage",
                        "Left", "Bought (Rs)", "Issued Cost (Rs)", "Wastage Loss (Rs)", "Left Value (Rs)"}, materials, null);
        // only what earlier versions saved
        return production.isEmpty() ? workbook(stock)
                : workbook(stock, new Table("Production", new String[]{"Date", "Item", "Pieces", "Raw Material Used"}, production, null));
    }

    /** The overall tab: the months, the chosen month's rankings and every item month by month. */
    public byte[] overallTrends(Trends trends) {
        String month = trends.selected().format(DateTimeFormatter.ofPattern("MMM yy", Locale.ENGLISH));
        return workbook(
                new Table("Monthly Sales", new String[]{"Month", "Sales (Rs)"}, rows(trends.monthlySales()), null),
                new Table("Top Items " + month, new String[]{"Item", "Quantity Sold"}, rows(trends.topItems()), null),
                new Table("Top Customers " + month, new String[]{"Customer", "Sales (Rs)"},
                        rows(trends.topCustomers()), null),
                byMonth("Items by Month", "Item (quantity)", trends.months(), trends.itemTrends()));
    }

    /** The customer or item tab: one row each, month by month, in the order given. */
    public byte[] seriesTrends(String sheet, String heading, List<YearMonth> months, List<Series> series) {
        return workbook(byMonth(sheet, heading, months, series));
    }

    private static Table byMonth(String sheet, String heading, List<YearMonth> months, List<Series> series) {
        DateTimeFormatter label = DateTimeFormatter.ofPattern("MMM yy", Locale.ENGLISH);
        List<String> headings = new ArrayList<>();
        headings.add(heading);
        months.forEach(month -> headings.add(month.format(label)));
        headings.add("Total");
        List<Object[]> rows = series.stream().map(one -> {
            List<Object> row = new ArrayList<>();
            row.add(one.name());
            one.months().forEach(cell -> row.add(cell.value()));
            row.add(one.total());
            return row.toArray();
        }).toList();
        return new Table(sheet, headings.toArray(String[]::new), rows, null);
    }

    private static List<Object[]> rows(List<Bar> bars) {
        return bars.stream().map(bar -> new Object[]{bar.label(), bar.value()}).toList();
    }

    /** One sheet. The totals row is left out when there is none. */
    private record Table(String name, String[] headings, List<Object[]> rows, Object[] totals) {
    }

    /** A workbook with one sheet for each given. */
    public byte[] sheets(List<ExportSheet> sheets) {
        return workbook(sheets.stream().map(sheet -> new Table(sheet.name(), sheet.headings(), sheet.rows(), null))
                .toArray(Table[]::new));
    }

    private static byte[] workbook(String name, String[] headings, List<Object[]> rows, Object[] totals) {
        return workbook(new Table(name, headings, rows, totals));
    }

    private static byte[] workbook(Table... tables) {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Font bold = workbook.createFont();
            bold.setBold(true);
            CellStyle heading = workbook.createCellStyle();
            heading.setFont(bold);
            // long text wraps inside its cell; every cell starts at the top of the row
            CellStyle body = workbook.createCellStyle();
            body.setWrapText(true);
            body.setVerticalAlignment(VerticalAlignment.TOP);

            for (Table table : tables) {
                Sheet sheet = workbook.createSheet(table.name());
                write(sheet.createRow(0), table.headings(), heading);
                int next = 1;
                for (Object[] row : table.rows()) {
                    write(sheet.createRow(next++), row, body);
                }
                if (table.totals() != null) {
                    write(sheet.createRow(next + 1), table.totals(), heading);
                }
                // month grids have many columns, so only their names are wide
                boolean grid = table.headings().length > 6;
                for (int column = 0; column < table.headings().length; column++) {
                    int width = table.headings()[column].endsWith("(Quantity)") ? 80 : grid && column > 0 ? 12 : 28;
                    sheet.setColumnWidth(column, width * 256);
                }
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void write(Row row, Object[] values, CellStyle style) {
        for (int column = 0; column < values.length; column++) {
            Cell cell = row.createCell(column);
            if (values[column] instanceof Number number) {
                cell.setCellValue(number.doubleValue());
            } else {
                cell.setCellValue(String.valueOf(values[column]));
            }
            if (style != null) {
                cell.setCellStyle(style);
            }
        }
    }
}
