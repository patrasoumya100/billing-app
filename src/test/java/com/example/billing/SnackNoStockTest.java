package com.example.billing;

import com.example.billing.model.SaleUnit;
import com.example.billing.model.SnackBill;
import com.example.billing.model.SnackItem;
import com.example.billing.service.InvalidSnackException;
import com.example.billing.service.SnackBillService;
import com.example.billing.service.SnackItemService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Snacks billing with "Keep stock count" unticked in Setup. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "OWNER")
class SnackNoStockTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SnackItemService itemService;
    @Autowired
    private SnackBillService billService;

    private SnackItem item(String name, String stock) {
        return itemService.save(null, "", name, "20", "0", true, stock, "", "");
    }

    private int stock(SnackItem item) {
        return itemService.item(item.getId()).getStockQuantity();
    }

    private SnackBill bill(SnackItem item, int count) {
        Map<Long, Integer> cart = new LinkedHashMap<>();
        billService.add(cart, item.getId(), count);
        return billService.pay(cart, "Cash");
    }

    private void keepCount(boolean keep) throws Exception {
        mvc.perform(post("/snacks/setup/stock").param("counted", String.valueOf(keep)))
                .andExpect(redirectedUrl("/snacks/setup"));
    }

    @Test
    void withoutACountAnythingIsBilledAndStockStaysAsItWas() throws Exception {
        SnackItem puff = item("Puff", "");
        assertThrows(InvalidSnackException.class, () -> bill(puff, 1)); // counted unless switched off
        keepCount(false);
        SnackBill first = bill(puff, 5);
        assertEquals(0, stock(puff));
        billService.correct(first.getId(), Map.of("quantity|" + first.getItems().get(0).getId(), "8",
                "price|" + first.getItems().get(0).getId(), "20"));
        assertEquals(0, stock(puff));

        // cancelled after switching on again: it took nothing, so nothing comes back
        keepCount(true);
        billService.cancel(first.getId());
        assertEquals(0, stock(puff));
    }

    @Test
    void aBillMadeWithACountGivesItsStockBackEvenAfterSwitchingOff() throws Exception {
        SnackItem cake = item("Cake", "10");
        SnackBill counted = bill(cake, 4);
        keepCount(false);
        billService.cancel(counted.getId());
        assertEquals(10, stock(cake));
    }

    @Test
    void anOnlineOrderCanBeClosedWithoutItems() throws Exception {
        SnackBill waiting = billService.receiveOnline("Swiggy", "34567", "600");
        String id = waiting.getId().toString();
        // with stock counted too: the button shows and the question says stock stays as it is
        mvc.perform(post("/snacks/billing/online/" + id + "/skip"))
                .andExpect(content().string(containsString("not taken out of stock")));
        mvc.perform(get("/snacks/billing")).andExpect(content().string(containsString("No items needed")));
        // the waiting order can be printed with its amount alone, with no empty item lines
        mvc.perform(get("/snacks/billing")).andExpect(content().string(containsString("/snacks/billing/receipt/" + id + "?print=true")));
        mvc.perform(get("/snacks/billing/receipt/" + id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("G.TOTAL")))
                .andExpect(content().string(containsString("Swiggy order 34567")))
                .andExpect(content().string(not(containsString("Item Qty"))));
        mvc.perform(post("/snacks/billing/online/" + id + "/skip")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Close this order without items?")));
        mvc.perform(post("/snacks/billing/online/" + id + "/skip").param("confirmed", "true"))
                .andExpect(redirectedUrl("/snacks/billing"));
        assertEquals(0, billService.pendingOnline().size());
        SnackBill closed = billService.bill(waiting.getId());
        assertEquals(0, new java.math.BigDecimal("600").compareTo(closed.getTotal()));
        java.time.LocalDate today = java.time.LocalDate.now();
        assertEquals(0, new java.math.BigDecimal("600").compareTo(billService.sales(today, today).total()));
        mvc.perform(get("/snacks/sales")).andExpect(content().string(containsString("No items")))
                .andExpect(content().string(containsString("Add items")));
        mvc.perform(get("/snacks/sales/receipt/" + id)).andExpect(status().isOk());

        // closed by mistake: the items can still be added
        SnackItem puff = item("Puff", "5");
        billService.fill(waiting.getId(), Map.of("quantity|" + puff.getId(), "3"));
        assertEquals(1, billService.bill(waiting.getId()).getItems().size());
    }

    @Test
    void screensShowNoStock() throws Exception {
        SnackItem puff = item("Puff", "");
        itemService.save(null, "", "Laddu", "480", "0", true, "", "", "", SaleUnit.WEIGHT);
        mvc.perform(get("/snacks/billing")).andExpect(content().string(containsString("No stock")));
        keepCount(false);
        mvc.perform(get("/snacks/billing")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("<small>No stock"))))
                .andExpect(content().string(not(containsString("Low stock"))))
                .andExpect(content().string(not(containsString("disabled=\"disabled\""))));
        mvc.perform(get("/snacks/items")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("In stock"))))
                .andExpect(content().string(not(containsString("Stock report"))));
        mvc.perform(get("/snacks/items").param("id", puff.getId().toString())).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Stock change"))));
        mvc.perform(get("/snacks/items").param("add", "true")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Opening stock</label>"))));
        mvc.perform(get("/snacks/items/edit")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Add stock"))));
        mvc.perform(get("/snacks/items/report")).andExpect(redirectedUrl("/snacks/items"));
        mvc.perform(get("/snacks/items/download")).andExpect(status().isOk());
        mvc.perform(get("/snacks/setup")).andExpect(content().string(containsString("Keep stock count")));
    }
}
