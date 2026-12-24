package com.example.billing;

import com.example.billing.dto.CleanUpArea;
import com.example.billing.model.Screen;
import com.example.billing.model.SnackBill;
import com.example.billing.model.SnackItem;
import com.example.billing.service.CleanUpService;
import com.example.billing.service.InvalidSnackException;
import com.example.billing.service.SnackBillService;
import com.example.billing.service.SnackItemService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SnackTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SnackItemService itemService;
    @Autowired
    private SnackBillService billService;
    @Autowired
    private CleanUpService cleanUpService;

    private SnackItem item(String barcode, String name, String price, String received) {
        return itemService.save(null, barcode, name, price, "18", true, received, "");
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void addsAnItemByBarcodeAndRefusesMistakes() throws Exception {
        mvc.perform(get("/snacks/items").param("code", "890100"))
                .andExpect(content().string(containsString("New item")))
                .andExpect(content().string(containsString("value=\"890100\"")));
        mvc.perform(post("/snacks/items/save").param("barcode", "890100").param("name", "Chips").param("price", "20")
                        .param("gstRate", "12").param("available", "true").param("received", "10"))
                .andExpect(flash().attribute("message", "Chips saved. In stock: 10."));
        mvc.perform(get("/snacks/items").param("code", "890100"))
                .andExpect(content().string(containsString("In stock: 10")));

        assertThrows(InvalidSnackException.class, () -> item("890100", "Other", "5", ""));
        assertThrows(InvalidSnackException.class, () -> item("111", "chips", "5", ""));
        assertThrows(InvalidSnackException.class, () -> item("222", "Juice", "-1", ""));
        // a barcode scanned into the quantity box must not become stock
        assertThrows(InvalidSnackException.class, () -> item("333", "Cola", "40", "8901030865278"));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void scansPaysAndPrintsTakingStock() throws Exception {
        SnackItem chips = item("890100", "Chips", "20", "2");
        item("", "Loose biscuit", "5", "4");
        MockHttpSession session = new MockHttpSession();

        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/snacks/billing/scan").session(session).param("barcode", "890100"));
        }
        mvc.perform(post("/snacks/billing/scan").session(session).param("barcode", "890100"))
                .andExpect(flash().attribute("error", "Only 2 Chips in stock."));
        mvc.perform(post("/snacks/billing/scan").session(session).param("barcode", "999"))
                .andExpect(flash().attribute("unknown", "999"));
        mvc.perform(get("/snacks/billing").session(session))
                .andExpect(content().string(containsString("₹40")))
                .andExpect(content().string(containsString("Loose biscuit")))
                .andExpect(content().string(containsString("Payment received?")))
                .andExpect(content().string(containsString("\"barcode\":\"890100\""))); // for the suggestions
        assertEquals(2, chips.getStockQuantity()); // nothing leaves until it is paid

        mvc.perform(post("/snacks/billing/pay").session(session).param("payment", "UPI"))
                .andExpect(redirectedUrlPattern("/snacks/billing/receipt/*?print=true"));
        SnackBill bill = billService.billsBetween(LocalDate.now(), LocalDate.now()).get(0);
        assertEquals(1L, bill.getBillNo());
        assertEquals(0, chips.getStockQuantity());
        mvc.perform(get("/snacks/billing/receipt/" + bill.getId()))
                .andExpect(content().string(containsString("SHOP BILLING SNACKS")))
                .andExpect(content().string(containsString("(UPI)")));
        // the bill is not taken twice
        mvc.perform(post("/snacks/billing/pay").session(session).param("payment", "UPI"))
                .andExpect(flash().attribute("error", "Scan an item first."));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void correctsCancelsReportsAndCleansUp() throws Exception {
        SnackItem chips = item("890100", "Chips", "20", "10");
        Map<Long, Integer> cart = new LinkedHashMap<>();
        cart.put(chips.getId(), 2);
        SnackBill first = billService.pay(cart, "Cash");
        SnackBill second = billService.pay(cart, "Card");
        assertEquals(6, chips.getStockQuantity());

        Long line = first.getItems().get(0).getId();
        // a typed amount is the line's total, whatever the price of one
        billService.correct(first.getId(), Map.of("quantity|" + line, "3", "price|" + line, "25", "amount|" + line, "70"));
        assertEquals(0, new BigDecimal("70").compareTo(billService.bill(first.getId()).getTotal()));
        billService.correct(first.getId(), Map.of("quantity|" + line, "3", "price|" + line, "25"));
        assertEquals(5, chips.getStockQuantity());
        mvc.perform(post("/snacks/sales/cancel/" + second.getId()).param("confirmed", "true"));
        assertEquals(7, chips.getStockQuantity());

        LocalDate today = LocalDate.now();
        var sales = billService.sales(today, today);
        assertEquals(1, sales.bills());
        assertEquals(0, new BigDecimal("75").compareTo(sales.total()));
        for (String url : new String[]{"/snacks/sales", "/snacks/sales/summary", "/snacks/sales/trends",
                "/snacks/items", "/snacks/items/report", "/snacks/setup", "/snacks/sales/edit/" + first.getId(), "/"}) {
            mvc.perform(get(url)).andExpect(status().isOk());
        }
        String week = today.minusDays(7).toString();
        mvc.perform(get("/snacks/sales").param("from", week).param("to", today.toString()))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Paid by Cash")));
        mvc.perform(get("/snacks/sales").param("from", week).param("to", week))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("No bills on these dates.")));
        mvc.perform(get("/snacks/sales").param("from", today.toString()).param("to", week))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("The end date is before the start date.")));
        for (String url : new String[]{"/snacks/sales/download", "/snacks/sales/summary/download",
                "/snacks/sales/trends/download"}) {
            mvc.perform(get(url).param("from", week).param("to", today.toString())).andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                            .string("Content-Disposition", org.hamcrest.Matchers.containsString(".xlsx")));
        }
        assertEquals(7, itemService.report(today, today).total().closing());

        cleanUpService.cleanUp(today, today, Set.of(CleanUpArea.SNACK_BILLS, CleanUpArea.SNACK_STOCK), true);
        assertEquals(0, billService.billsBetween(today, today).size());
        assertEquals(7, itemService.report(today, today).total().closing());
        assertEquals(7, chips.getStockQuantity());
    }

    @Test
    void eachRoleSeesOnlyItsSnackScreens() throws Exception {
        var biller = user("s").authorities(new SimpleGrantedAuthority(Screen.SNACK_BILLING.authority()));
        mvc.perform(get("/snacks/billing").with(biller)).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("href=\"/snacks/items\""))));
        mvc.perform(get("/snacks/items").with(biller)).andExpect(status().isForbidden());
        mvc.perform(get("/cafe/tables").with(biller)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void stockDownloadFollowsTheStatusPicked() throws Exception {
        item("890100", "Chips", "20", "3");
        item("890200", "Juice", "30", "");
        mvc.perform(get("/snacks/items")).andExpect(content().string(containsString("data-status=\"Low\"")));

        for (String status : new String[]{"", "Out of stock"}) {
            byte[] file = mvc.perform(get("/snacks/items/download").param("status", status))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(file))) {
                var sheet = book.getSheetAt(0);
                assertEquals(status.isEmpty() ? 2 : 1, sheet.getLastRowNum());
                var row = sheet.getRow(1);
                assertEquals(status.isEmpty() ? "890100" : "890200", row.getCell(1).getStringCellValue());
                assertEquals(status.isEmpty() ? "Low" : "Out of stock", row.getCell(5).getStringCellValue());
            }
        }
    }
}
