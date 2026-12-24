package com.example.billing;

import com.example.billing.dto.BillCustomer;
import com.example.billing.dto.Discount;
import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.service.CafeBillService;
import com.example.billing.service.CafeReportService;
import com.example.billing.service.CafeService;
import com.example.billing.service.InvalidCafeException;
import com.example.billing.service.SnackItemService;
import com.example.billing.model.SaleUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

/** Variations, kitchen notes, moving, joining and splitting orders, part payment and low stock. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CafeServiceFeaturesTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private CafeService cafeService;
    @Autowired
    private CafeBillService billService;
    @Autowired
    private CafeReportService reportService;
    @Autowired
    private SnackItemService snackItems;

    private static CafeMenuItem row(String name, String price, String variations, String addOns) {
        CafeMenuItem item = new CafeMenuItem();
        item.setName(name);
        item.setPrice(new BigDecimal(price));
        item.setGstRate(BigDecimal.ZERO);
        item.setAvailable(true);
        item.setVariations(variations);
        item.setAddOns(addOns);
        return item;
    }

    private Long menu(CafeMenuItem item) {
        cafeService.saveMenu(List.of(item), List.of());
        return item.getId() != null ? item.getId() : cafeService.menu().stream()
                .filter(saved -> saved.getName().equals(item.getName())).findFirst().orElseThrow().getId();
    }

    private Long table(String name) {
        cafeService.addTable(name);
        return cafeService.tables().stream().filter(t -> t.getName().equals(name)).findFirst().orElseThrow().getId();
    }

    private static void same(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), actual.toPlainString());
    }

    @Test
    void variationsAndAddOnsSetTheNameAndPrice() {
        Long pizza = menu(row("Pizza", "0", "Half:60, Full:100", "Cheese:20"));
        CafeBill bill = billService.add(null, null, pizza, "Full", List.of("Cheese"));
        assertEquals("Pizza (Full) + Cheese", bill.getItems().get(0).getName());
        same("120", bill.getTotal());
        billService.add(bill.getId(), null, pizza, "Half", List.of());
        assertEquals(2, bill.getItems().size());
        assertThrows(InvalidCafeException.class, () -> billService.add(bill.getId(), null, pizza));
        assertThrows(InvalidCafeException.class, () -> menu(row("Tea", "10", "Small", null)));
    }

    @Test
    void aNotedLineStaysApartAndTheNoteStopsAtTheKitchen() {
        Long tea = menu(row("Tea", "10", null, null));
        CafeBill bill = billService.add(null, null, tea);
        Long line = bill.getItems().get(0).getId();
        billService.note(bill.getId(), line, "less sugar");
        billService.add(bill.getId(), null, tea);
        assertEquals(2, bill.getItems().size());
        billService.sendToKitchen(bill.getId());
        assertThrows(InvalidCafeException.class, () -> billService.note(bill.getId(), line, "no sugar"));
    }

    @Test
    void ordersMoveJoinAndSplit() {
        Long tea = menu(row("Tea", "10", null, null));
        Long one = table("A1"), two = table("A2");
        CafeBill first = billService.add(null, one, tea);
        billService.add(first.getId(), null, tea);
        CafeBill second = billService.add(null, two, tea);
        assertThrows(InvalidCafeException.class, () -> billService.move(first.getId(), two));

        billService.join(first.getId(), second.getId());
        assertEquals(3, first.getItemCount());
        assertTrue(billService.openBillAt(two).isEmpty());
        billService.move(first.getId(), two);
        assertEquals("A2", first.getTableName());

        billService.sendToKitchen(first.getId());
        Long line = first.getItems().get(0).getId();
        assertThrows(InvalidCafeException.class, () -> billService.split(first.getId(), Map.of(line, 3)));
        CafeBill part = billService.split(first.getId(), Map.of(line, 1));
        assertEquals("A2 (split)", part.getTableName());
        same("10", part.getTotal());
        same("20", first.getTotal());
        assertEquals(0, part.getUnsent());
        assertEquals(0, first.getUnsent());
    }

    @Test
    void partPaymentCountsUnderBothWays() {
        Long cake = menu(row("Cake", "100", null, null));
        CafeBill bill = billService.add(null, null, cake);
        for (String cash : new String[]{"", "0", "90", "x"}) {
            assertThrows(InvalidCafeException.class, () -> billService.payInParts(bill.getId(), cash, "UPI",
                    BillCustomer.NONE, Discount.of("10", "percent")), cash);
        }
        billService.payInParts(bill.getId(), "50", "UPI", BillCustomer.NONE, Discount.of("10", "percent"));
        same("50", reportService.sales(LocalDate.now(), LocalDate.now()).byPayment().get("Cash"));
        same("40", reportService.sales(LocalDate.now(), LocalDate.now()).byPayment().get("UPI"));
        assertEquals("Paid by Cash ₹50.00 and UPI ₹40.00", bill.getPaymentText());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void theScreensShowTheNewFeatures() throws Exception {
        CafeMenuItem counted = row("Puff", "20", "Plain:20", null);
        Long puff = menu(counted);
        CafeMenuItem stored = cafeService.menu().stream().filter(i -> i.getId().equals(puff)).findFirst().orElseThrow();
        stored.setTrackStock(true);
        stored.setStockQuantity(8);
        stored.setLowAt(10);
        CafeBill bill = billService.add(null, table("B1"), puff, "Plain", List.of());

        mvc.perform(get("/cafe/tables")).andExpect(content().string(containsString("Low stock: Puff (7)")));
        mvc.perform(get("/cafe/bill/" + bill.getId()))
                .andExpect(content().string(containsString("Move, join or split")))
                .andExpect(content().string(containsString("name=\"split|" + bill.getItems().get(0).getId())))
                .andExpect(content().string(containsString("Note for kitchen")));
        mvc.perform(get("/cafe/menu")).andExpect(content().string(containsString("Plain:20")));

        var sweet = snackItems.save(null, "", "Barfi", "400", "0", true, "2", "", "", SaleUnit.WEIGHT, "3");
        assertTrue(sweet.isLow());
        assertEquals("3", sweet.getLowAtText());
        mvc.perform(get("/snacks/billing")).andExpect(content().string(containsString("Low stock: Barfi (2 kg)")));
        mvc.perform(get("/snacks/items?id=" + sweet.getId())).andExpect(content().string(containsString("Alert at or below")));
    }
}
