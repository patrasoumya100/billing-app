package com.example.billing.service;

import com.example.billing.dto.Bar;
import com.example.billing.dto.CustomerItemSales;
import com.example.billing.dto.CustomerSales;
import com.example.billing.dto.ParticularSales;
import com.example.billing.dto.Series;
import com.example.billing.dto.Trends;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Builds the sales reports as Excel files. */
@Service
public class ExcelService {

    public byte[] customerSales(List<CustomerSales> sales, Map<String, List<CustomerItemSales>> items) {
        List<Object[]> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (CustomerSales sale : sales) {
            String taken = items.getOrDefault(sale.name(), List.of()).stream()
                    .map(item -> item.item() + ": " + item.quantity())
                    .collect(Collectors.joining(", "));
            rows.add(new Object[]{sale.name(), sale.totalSales(), sale.averageSales(), taken});
            total = total.add(sale.totalSales());
        }
        return workbook("Customer Sales",
                new String[]{"Customer Name", "Total Sales (Rs)", "Average Sales per Day (Rs)", "Items Taken (Quantity)"},
                rows, new Object[]{"Grand Total", total});
    }

    public byte[] particularSales(List<ParticularSales> sales, Map<String, List<CustomerItemSales>> customers) {
        List<Object[]> rows = new ArrayList<>();
        long total = 0;
        for (ParticularSales sale : sales) {
            String takenBy = customers.getOrDefault(sale.name(), List.of()).stream()
                    .map(taken -> taken.customer() + ": " + taken.quantity())
                    .collect(Collectors.joining(", "));
            rows.add(new Object[]{sale.name(), sale.quantity(), takenBy});
            total += sale.quantity();
        }
        return workbook("Item Sales", new String[]{"Particular", "Total Quantity", "Customers (Quantity)"},
                rows, new Object[]{"Grand Total", total});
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
