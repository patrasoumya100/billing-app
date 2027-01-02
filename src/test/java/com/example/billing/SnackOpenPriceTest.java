package com.example.billing;

import com.example.billing.model.SnackBill;
import com.example.billing.model.SnackItem;
import com.example.billing.service.InvalidSnackException;
import com.example.billing.service.SnackBillService;
import com.example.billing.service.SnackItemService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** An item with no fixed price, such as Tiffin: "Sold by: None". */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "OWNER")
class SnackOpenPriceTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SnackItemService itemService;
    @Autowired
    private SnackBillService billService;

    /** As the Inventory form sends it with None ticked: no price. */
    private SnackItem tiffin() throws Exception {
        mvc.perform(post("/snacks/items/save").param("name", "Tiffin").param("category", "Snacks")
                        .param("unit", "PIECE").param("openPrice", "true").param("gstRate", "5")
                        .param("available", "true"))
                .andExpect(redirectedUrl("/snacks/items"));
        return itemService.items().stream().filter(item -> item.getName().equals("Tiffin")).findFirst().orElseThrow();
    }

    @Test
    void eachTypedPriceIsALineAndNoStockIsNeeded() throws Exception {
        SnackItem tiffin = tiffin();
        Map<Long, Integer> cart = new LinkedHashMap<>();
        billService.addOpen(cart, tiffin.getId(), "40");
        billService.addOpen(cart, tiffin.getId(), "60");
        billService.addOpen(cart, tiffin.getId(), "40.00");
        assertEquals(2, cart.size());
        long sixty = SnackBillService.openKey(tiffin.getId(), new BigDecimal("60"));
        billService.add(cart, sixty); // the + button
        billService.takeOne(cart, sixty);
        assertThrows(InvalidSnackException.class, () -> billService.add(cart, tiffin.getId()));
        assertThrows(InvalidSnackException.class, () -> billService.addOpen(cart, tiffin.getId(), "0"));
        assertThrows(InvalidSnackException.class, () -> billService.addOpen(cart, tiffin.getId(), ""));

        SnackBill bill = billService.pay(cart, "Cash");
        assertEquals(0, new BigDecimal("140").compareTo(bill.getTotal())); // 2 x 40 and 1 x 60
        assertEquals(2, bill.getItems().size());
        billService.cancel(bill.getId());
        assertEquals(0, itemService.item(tiffin.getId()).getStockQuantity());
        billService.pay(cart, "UPI");
        LocalDate today = LocalDate.now();
        assertEquals(3, billService.sales(today, today).items().get(0).quantity());
    }

    @Test
    void screensAskForThePrice() throws Exception {
        SnackItem tiffin = tiffin();
        String id = tiffin.getId().toString();
        MockHttpSession session = new MockHttpSession();
        mvc.perform(get("/snacks/billing").session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("data-ask=\"" + id + "\"")));
        mvc.perform(post("/snacks/billing/add").session(session).param("itemId", id).param("price", "45"))
                .andExpect(flash().attributeCount(0));
        mvc.perform(get("/snacks/billing").session(session)).andExpect(content().string(containsString("₹45.00 each")));
        String key = "" + SnackBillService.openKey(tiffin.getId(), new BigDecimal("45"));
        mvc.perform(post("/snacks/billing/add").session(session).param("itemId", key))
                .andExpect(flash().attributeCount(0));
        mvc.perform(post("/snacks/billing/less").session(session).param("itemId", key));
        mvc.perform(post("/snacks/billing/hold").session(session));
        mvc.perform(get("/snacks/billing").session(session)).andExpect(status().isOk());
        mvc.perform(get("/snacks/items")).andExpect(content().string(containsString("At billing")));
        mvc.perform(get("/snacks/items").param("id", id)).andExpect(status().isOk());
        mvc.perform(get("/snacks/items/edit")).andExpect(content().string(containsString("price at billing")));
        mvc.perform(get("/snacks/items/download")).andExpect(status().isOk());
    }

    @Test
    void anOnlineOrderTakesItsAmount() throws Exception {
        SnackItem tiffin = tiffin();
        SnackBill waiting = billService.receiveOnline("Swiggy", "77", "90");
        mvc.perform(get("/snacks/billing/online/" + waiting.getId())).andExpect(status().isOk());
        SnackBill filled = billService.fill(waiting.getId(), Map.of("quantity|" + tiffin.getId(), "2"));
        assertTrue(new BigDecimal("90").compareTo(filled.getTotal()) == 0);
        assertEquals(0, new BigDecimal("45").compareTo(filled.getItems().get(0).getPrice()));
    }

    @Test
    void itCanBeGivenAPriceLater() throws Exception {
        SnackItem tiffin = tiffin();
        mvc.perform(post("/snacks/items/save").param("id", tiffin.getId().toString()).param("name", "Tiffin")
                .param("unit", "PIECE").param("price", "30").param("gstRate", "5").param("available", "true"));
        SnackItem now = itemService.item(tiffin.getId());
        assertEquals(false, now.isOpenPrice());
        assertEquals(0, new BigDecimal("30").compareTo(now.getPrice()));
    }
}
