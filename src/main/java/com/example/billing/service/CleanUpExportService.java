package com.example.billing.service;

import com.example.billing.model.SaleUnit;
import com.example.billing.dto.CleanUpArea;
import com.example.billing.dto.ExportSheet;
import com.example.billing.model.*;
import com.example.billing.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/** The records clean up would delete, to download and keep before or instead of deleting them. */
@Service
@Transactional(readOnly = true)
public class CleanUpExportService {

    private final OrderRepository orderRepository;
    private final DailyOrderRepository dailyOrderRepository;
    private final DailyTotalRepository dailyTotalRepository;
    private final StockCountRepository stockCountRepository;
    private final CafeRemovalRepository cafeRemovalRepository;
    private final ProductionService productionService;
    private final CafeCleanUpService cafeCleanUpService;
    private final SnackBillService snackBillService;
    private final SnackItemService snackItemService;
    private final ExcelService excelService;

    public CleanUpExportService(OrderRepository orderRepository, DailyOrderRepository dailyOrderRepository,
                                DailyTotalRepository dailyTotalRepository, StockCountRepository stockCountRepository,
                                CafeRemovalRepository cafeRemovalRepository, ProductionService productionService,
                                CafeCleanUpService cafeCleanUpService, SnackBillService snackBillService,
                                SnackItemService snackItemService, ExcelService excelService) {
        this.orderRepository = orderRepository;
        this.dailyOrderRepository = dailyOrderRepository;
        this.dailyTotalRepository = dailyTotalRepository;
        this.stockCountRepository = stockCountRepository;
        this.cafeRemovalRepository = cafeRemovalRepository;
        this.productionService = productionService;
        this.cafeCleanUpService = cafeCleanUpService;
        this.snackBillService = snackBillService;
        this.snackItemService = snackItemService;
        this.excelService = excelService;
    }

    public byte[] export(LocalDate start, LocalDate end, Set<CleanUpArea> areas) {
        if (areas.isEmpty()) {
            throw new InvalidOrderException("Tick at least one area to download.");
        }
        if (end.isBefore(start)) {
            throw new InvalidOrderException("The end date is before the start date.");
        }
        List<ExportSheet> sheets = new ArrayList<>();
        areas.forEach(area -> add(sheets, area, start, end));
        return excelService.sheets(sheets);
    }

    private void add(List<ExportSheet> sheets, CleanUpArea area, LocalDate start, LocalDate end) {
        switch (area) {
            case BILLS -> sheets.add(sheet("Factory Bills",
                    orderRepository.findByDateBetween(start, end).stream().map(order -> row(order.getDate(),
                            order.getInvoiceNo(), order.getName(), order.getItems().stream()
                                    .map(item -> item.getQuantity() + " x " + item.getParticular())
                                    .collect(Collectors.joining(", ")),
                            order.getOldDue(), order.getTotalAmount(), order.getPaid(), order.getTotalPayable())),
                    "Date", "Invoice No", "Customer", "Items", "Balance due", "Bill Amount", "Paid", "Payable"));
            case DAILY -> {
                sheets.add(sheet("Daily Orders", dailyOrderRepository.findByOrderDateBetween(start, end).stream()
                                .map(o -> row(o.getOrderDate(), o.getCustomerName(), o.getItemName(), o.getQuantity())),
                        "Date", "Customer", "Item", "Quantity"));
                sheets.add(sheet("Production Demand", dailyTotalRepository.findByOrderDateBetween(start, end).stream()
                        .map(t -> row(t.getOrderDate(), t.getItemName(), t.getTotalQuantity())),
                        "Date", "Item", "Quantity"));
            }
            case STOCK -> sheets.add(sheet("Leftover Stock",
                    stockCountRepository.findByCountDateBetween(start, end).stream()
                            .map(c -> row(c.getCountDate(), c.getItemName(), c.getQuantity())),
                    "Date", "Item", "Quantity"));
            case RAW_MATERIAL -> {
                Map<Long, RawMaterial> materials = productionService.materials().stream()
                        .collect(Collectors.toMap(RawMaterial::getId, material -> material));
                sheets.add(sheet("Raw Material Stock", productionService.history(start, end).stream().map(e -> {
                    RawMaterial material = materials.get(e.getMaterialId());
                    return row(e.getEntryDate(), material == null ? "" : material.getName(),
                            material == null ? "" : material.getUnit(), kind(e.getType()), e.getQuantity(), e.getPrice());
                }), "Date", "Material", "Unit", "Kind", "Quantity", "Price Per Unit"));
                sheets.add(sheet("Daily Production", productionService.batches(start, end).stream()
                        .flatMap(batch -> batch.getOutputs().stream().map(o -> row(batch.getBatchDate(), o.getProduct(),
                                o.getPieces(), batch.getMaterials().stream().map(BatchMaterial::getText)
                                        .collect(Collectors.joining(", "))))),
                        "Date", "Item", "Units", "Raw Material Used"));
            }
            case CAFE_BILLS -> {
                sheets.add(sheet("Cafe Bills", cafeCleanUpService.closedBills(start, end).stream()
                        .map(b -> row(b.isPaid() ? b.getPaidAt() : b.getCancelledAt(), b.getBillNo(), b.getTableName(),
                                b.getStatus(), b.getPayment() == null || b.getPartnerOrderNo() == null
                                        ? b.getPaymentSummary() : b.getPayment() + " " + b.getPartnerOrderNo(), b.getItems().stream()
                                        .map(i -> i.getQuantityText() + " x " + i.getName())
                                        .collect(Collectors.joining(", ")), b.getTotal(), b.getCustomerName(), b.getCustomerPhone())),
                        "Date", "Bill No", "Table", "Status", "Paid By", "Items", "Total", "Customer", "Phone"));
                sheets.add(sheet("Cafe Removed Items", cafeRemovalRepository.findByRemovedAtBetweenOrderById(
                                start.atStartOfDay(), end.atTime(23, 59, 59, 999_999_000)).stream()
                        .map(r -> row(r.getRemovedAt(), r.getTableName(), r.getItemName())),
                        "Date", "Table", "Item"));
            }
            case CAFE_STOCK -> sheets.add(sheet("Cafe Stock", cafeCleanUpService.stockEntries(start, end).stream()
                            .map(e -> row(e.getRecordedAt(), e.getItemName(), e.getType(), e.getQuantity())),
                    "Date", "Item", "Kind", "Quantity"));
            case SNACK_BILLS -> sheets.add(sheet("Snacks Bills", snackBillService.closedBills(start, end).stream()
                            .map(b -> row(b.getPaidAt(), b.getBillNo(), b.getStatus(), b.getPayment() == null || b.getPartnerOrderNo() == null
                                        ? b.getPayment() : b.getPayment() + " " + b.getPartnerOrderNo(), b.getItems()
                                    .stream().map(line -> line.getSummary())
                                    .collect(Collectors.joining(", ")), b.getTotal(), b.getCustomerName(), b.getCustomerPhone())),
                    "Date", "Bill No", "Status", "Paid By", "Items", "Total", "Customer", "Phone"));
            case SNACK_STOCK -> sheets.add(sheet("Snacks Stock", snackItemService.entriesBetween(start, end).stream()
                            .map(e -> row(e.getRecordedAt(), e.getItemName(), e.getType(),
                                    snackQuantity(e.getItemId(), e.getQuantity()))),
                    "Date", "Item", "Kind", "Quantity"));
        }
    }

    private Object snackQuantity(Long itemId, int quantity) {
        SaleUnit unit = snackItemService.items().stream().filter(item -> item.getId().equals(itemId))
                .map(item -> item.getUnit()).findFirst().orElse(SaleUnit.PIECE);
        return unit.isMeasured() ? unit.show(quantity) : quantity;
    }

    private static ExportSheet sheet(String name, java.util.stream.Stream<Object[]> rows, String... headings) {
        return new ExportSheet(name, headings, rows.toList());
    }

    /** Empty cells for missing values, and dates without the "T" of a time stamp. */
    private static Object[] row(Object... values) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == null) {
                values[i] = "";
            } else if (values[i] instanceof java.time.LocalDateTime time) {
                values[i] = time.toString().replace('T', ' ').substring(0, 16);
            }
        }
        return values;
    }

    private static String kind(String type) {
        return switch (type) {
            case RawMaterialEntry.RECEIVED -> "Received";
            case RawMaterialEntry.USED -> "Issued";
            case RawMaterialEntry.WASTED -> "Wastage";
            default -> "Extra used";
        };
    }
}
