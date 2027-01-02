package com.example.billing;

import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeBillItem;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.SaleUnit;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.service.CafeBillService;
import com.example.billing.service.CafeReportService;
import com.example.billing.service.CafeService;
import com.example.billing.service.InvalidCafeException;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** A café item sold by the kg and by the piece, with one stock. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "OWNER")
class CafeWeightTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private CafeService cafeService;
    @Autowired
    private CafeBillService billService;
    @Autowired
    private CafeReportService reportService;
    @Autowired
    private CafeMenuItemRepository menuRepository;

    /** Barfi at ₹400 a kg, a 40 g piece at ₹20, with 5 kg in stock; entered as the Inventory screen sends it. */
    private CafeMenuItem barfi() throws Exception {
        mvc.perform(post("/cafe/menu/save").param("items[0].name", "Barfi").param("items[0].soldBy", "WEIGHT")
                        .param("items[0].price", "400").param("items[0].gstRate", "0").param("items[0].available", "true")
                        .param("items[0].wayHolds[PIECE]", "40").param("items[0].wayPrice[PIECE]", "20"))
                .andExpect(redirectedUrl("/cafe/menu"));
        CafeMenuItem item = menuRepository.findAll().stream().filter(one -> one.getName().equals("Barfi"))
                .findFirst().orElseThrow();
        item.setStockQuantity(5000);
        item.setTrackStock(true);
        return item;
    }

    private static void money(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), actual.toPlainString());
    }

    @Test
    void weightsAndPiecesComeFromOneStock() throws Exception {
        CafeMenuItem item = barfi();
        assertEquals(SaleUnit.WEIGHT, item.getUnit());
        Long id = item.getId();

        mvc.perform(get("/cafe/tables/takeaway")).andExpect(content().string(containsString("₹400 /kg")))
                .andExpect(content().string(containsString("₹20 /piece")));
        CafeBill bill = billService.add(null, null, id, null, List.of(), null, "WEIGHT", "500");
        Long billId = bill.getId();
        billService.add(billId, null, id, null, List.of(), null, "PIECE", "2");
        assertEquals(5000 - 580, item.getStockQuantity());
        assertEquals("4.42 kg", item.getStockText());
        money("240", bill.getSubtotal()); // 200 for the weight and 40 for two pieces
        assertEquals(3, bill.getItemCount());
        CafeBillItem weighed = bill.getItems().get(0);
        assertEquals("500 g", weighed.getQuantityText());
        assertEquals("400.00/kg", weighed.getRateText());
        assertEquals("Barfi (piece)", bill.getItems().get(1).getName());

        // a weight is never one gram more or less
        assertThrows(InvalidCafeException.class, () -> billService.change(billId, weighed.getId(), 1));
        mvc.perform(get("/cafe/bill/" + billId)).andExpect(status().isOk())
                .andExpect(content().string(containsString("500 g new")));
        billService.sendToKitchen(billId);
        mvc.perform(get("/cafe/bill/" + billId + "/kitchen")).andExpect(content().string(containsString("500 g")));

        billService.pay(billId, "Cash");
        mvc.perform(get("/cafe/bills/" + billId + "/receipt")).andExpect(content().string(containsString("500 g")));
        billService.correct(billId, Map.of("quantity|" + weighed.getId(), "750", "price|" + weighed.getId(), "400",
                "quantity|" + bill.getItems().get(1).getId(), "2", "price|" + bill.getItems().get(1).getId(), "20"));
        assertEquals(5000 - 830, item.getStockQuantity());
        money("340", bill.getSubtotal());
        assertEquals(SaleUnit.WEIGHT, reportService.units(LocalDate.now(), LocalDate.now()).get("Barfi"));
        for (String page : List.of("/cafe/sales", "/cafe/sales/trends", "/cafe/stock/report")) {
            mvc.perform(get(page)).andExpect(status().isOk());
        }
        mvc.perform(get("/cafe/sales")).andExpect(content().string(containsString("750 g")));
        billService.cancel(billId);
        assertEquals(5000, item.getStockQuantity());
    }

    @Test
    void aWeightIsRemovedWholeAndCannotOverrunTheStock() throws Exception {
        CafeMenuItem item = barfi();
        CafeBill bill = billService.add(null, null, item.getId(), null, List.of(), null, null, "250");
        billService.add(bill.getId(), null, item.getId(), null, List.of(), null, null, "250"); // joins the line
        assertEquals(1, bill.getItems().size());
        assertEquals(500, bill.getItems().get(0).getQuantity());
        Long billId = bill.getId();
        assertThrows(InvalidCafeException.class,
                () -> billService.add(billId, null, item.getId(), null, List.of(), null, null, "4600"));
        assertNull(billService.change(billId, bill.getItems().get(0).getId(), -1));
        assertEquals(5000, item.getStockQuantity());
    }

    @Test
    void anOnlineOrderTakesWeightsAndPieces() throws Exception {
        CafeMenuItem item = barfi();
        CafeBill waiting = billService.receiveOnline("Swiggy", "77", "300");
        mvc.perform(get("/cafe/tables/online/" + waiting.getId())).andExpect(status().isOk())
                .andExpect(content().string(containsString("Barfi (piece)")));
        billService.fill(waiting.getId(), Map.of("quantity|" + item.getId(), "500",
                "quantity|" + item.getId() + "|#PIECE", "5"));
        assertEquals(5000 - 700, item.getStockQuantity());
        money("300", waiting.getTotal());
    }

    @Test
    void aWeighedItemHasNoVariationsAndItsUnitStaysOnceStocked() throws Exception {
        CafeMenuItem item = barfi();
        item.setVariations("Half:60");
        assertThrows(InvalidCafeException.class, () -> cafeService.saveMenu(List.of(item), List.of()));
        item.setVariations(null);
        CafeMenuItem row = new CafeMenuItem();
        row.setId(item.getId());
        row.setName("Barfi");
        row.setPrice(new BigDecimal("400"));
        row.setGstRate(BigDecimal.ZERO);
        row.setSoldBy("PIECE");
        assertThrows(InvalidCafeException.class, () -> cafeService.saveMenu(List.of(row), List.of()));
        mvc.perform(get("/cafe/menu")).andExpect(status().isOk())
                .andExpect(content().string(containsString("5 kg")));
    }
}
