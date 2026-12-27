package com.example.billing;

import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.Counter;
import com.example.billing.model.SaleUnit;
import com.example.billing.model.SnackBill;
import com.example.billing.model.SnackItem;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.service.CafeBillService;
import com.example.billing.service.DayCloseService;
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
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "OWNER")
class OnlineOrderTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SnackItemService items;
    @Autowired
    private SnackBillService snacks;
    @Autowired
    private CafeBillService cafe;
    @Autowired
    private CafeMenuItemRepository menu;
    @Autowired
    private DayCloseService dayClose;

    private SnackItem sweet(String name, String price) {
        return items.save(null, "", name, price, "5", true, "20", "", "Sweets", SaleUnit.PIECE);
    }

    private static void same(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> "was " + actual);
    }

    @Test
    void anOrderSavedByAmountCountsInSalesAndTakesStockWhenItsItemsAreEntered() throws Exception {
        SnackItem rasgulla = sweet("Test Rasgulla", "15");
        SnackItem jamun = sweet("Test Jamun", "10");
        mvc.perform(post("/snacks/billing/online").param("payment", "Swiggy").param("orderNo", "S1")
                .param("orderAmount", "100").with(csrf())).andExpect(redirectedUrl("/snacks/billing"));

        SnackBill bill = snacks.pendingOnline().get(0);
        same("100", bill.getTotal());
        same("100", dayClose.sales(Counter.SNACKS, LocalDate.now()).get("Swiggy"));
        assertEquals(1, dayClose.pendingOrders(Counter.SNACKS));
        mvc.perform(get("/snacks/billing")).andExpect(content().string(containsString("need items: 1")));
        mvc.perform(get("/snacks/billing/online/" + bill.getId())).andExpect(status().isOk())
                .andExpect(content().string(containsString("Test Rasgulla")));
        mvc.perform(get("/snacks/sales")).andExpect(content().string(containsString("Items pending")));
        mvc.perform(get("/snacks/day-close")).andExpect(content().string(containsString("still need items: 1")));
        mvc.perform(get("/snacks/sales/trends")).andExpect(status().isOk());

        snacks.fill(bill.getId(), Map.of("quantity|" + rasgulla.getId(), "2", "quantity|" + jamun.getId(), "3"));
        same("100", bill.getTotal());
        assertEquals(18, items.item(rasgulla.getId()).getStockQuantity());
        assertEquals(17, items.item(jamun.getId()).getStockQuantity());
        assertTrue(snacks.pendingOnline().isEmpty());
        mvc.perform(get("/snacks/billing/receipt/" + bill.getId())).andExpect(status().isOk());
    }

    @Test
    void theSameOrderNumberIsNotTakenTwiceAndAnAmountIsNeeded() {
        snacks.receiveOnline("Zomato", "Z1", "50");
        assertThrows(InvalidSnackException.class, () -> snacks.receiveOnline("Zomato", "Z1", "50"));
        assertThrows(InvalidSnackException.class, () -> snacks.receiveOnline("Zomato", "Z2", ""));
        assertThrows(InvalidSnackException.class, () -> snacks.receiveOnline("Cash", "Z3", "50"));
    }

    @Test
    void typedLineAmountsMustNotComeToMoreThanTheOrder() {
        SnackItem peda = sweet("Test Peda", "10");
        SnackBill bill = snacks.receiveOnline("Swiggy", "S2", "50");
        assertThrows(InvalidSnackException.class, () -> snacks.fill(bill.getId(),
                Map.of("quantity|" + peda.getId(), "1", "amount|" + peda.getId(), "60")));
        assertThrows(InvalidSnackException.class, () -> snacks.fill(bill.getId(),
                Map.of("quantity|" + peda.getId(), "1", "amount|" + peda.getId(), "40")));
    }

    @Test
    void itemsPickedFirstAreChargedTheAmountThePartnerShows() throws Exception {
        SnackItem peda = sweet("Test Peda", "10");
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/snacks/billing/add").param("itemId", peda.getId().toString()).session(session).with(csrf()));
        mvc.perform(post("/snacks/billing/pay").param("payment", "Swiggy").param("orderNo", "S3")
                .param("orderAmount", "13").session(session).with(csrf()));
        SnackBill bill = snacks.billsBetween(LocalDate.now(), LocalDate.now()).get(0);
        same("13", bill.getTotal());
        same("13", bill.getItems().get(0).getAmount());
        assertFalse(bill.isPending());
        assertEquals(19, items.item(peda.getId()).getStockQuantity());
    }

    @Test
    void theCafeTakesAnOrderByAmountAndItsItemsLater() throws Exception {
        CafeMenuItem pizza = new CafeMenuItem();
        pizza.setName("Test Pizza");
        pizza.setPrice(new BigDecimal("80"));
        pizza.setGstRate(new BigDecimal("5"));
        pizza.setAvailable(true);
        pizza.setVariations("Half:50, Full:80");
        pizza = menu.save(pizza);
        mvc.perform(post("/cafe/tables/online").param("payment", "Zomato").param("orderNo", "C1")
                .param("orderAmount", "130").with(csrf())).andExpect(redirectedUrl("/cafe/tables"));

        CafeBill bill = cafe.pendingOnline().get(0);
        assertTrue(snacks.pendingOnline().isEmpty()); // kept apart
        mvc.perform(get("/cafe/tables")).andExpect(content().string(containsString("need items: 1")));
        mvc.perform(get("/cafe/tables/online/" + bill.getId()))
                .andExpect(content().string(containsString("Test Pizza (Half)")));
        mvc.perform(get("/cafe/bills")).andExpect(content().string(containsString("Items pending")));
        mvc.perform(get("/cafe/sales")).andExpect(status().isOk());

        mvc.perform(post("/cafe/tables/online/" + bill.getId()).param("quantity|" + pizza.getId() + "|Full", "1")
                .param("quantity|" + pizza.getId() + "|Half", "1").with(csrf()))
                .andExpect(redirectedUrl("/cafe/tables"));
        same("130", cafe.bill(bill.getId()).getTotal());
        assertEquals(2, cafe.bill(bill.getId()).getItems().size());
        assertTrue(cafe.pendingOnline().isEmpty());
    }

    @Test
    void aCafeOrderBilledWithItemsIsChargedThePartnersAmount() throws Exception {
        CafeMenuItem tea = new CafeMenuItem();
        tea.setName("Test Tea");
        tea.setPrice(BigDecimal.TEN);
        tea.setGstRate(BigDecimal.ZERO);
        tea.setAvailable(true);
        tea = menu.save(tea);
        CafeBill order = cafe.add(null, null, tea.getId());
        mvc.perform(post("/cafe/bill/" + order.getId() + "/channel").param("partner", "Swiggy").with(csrf()));
        mvc.perform(get("/cafe/bill/" + order.getId())).andExpect(content().string(containsString("orderAmount")));
        mvc.perform(post("/cafe/bill/" + order.getId() + "/pay").param("payment", "Swiggy").param("orderNo", "C2")
                .param("orderAmount", "14").with(csrf()));
        same("14", cafe.bill(order.getId()).getTotal());
        same("14", cafe.bill(order.getId()).getItems().get(0).getAmount());
    }
}
