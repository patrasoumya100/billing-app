package com.example.billing;

import com.example.billing.dto.BillCustomer;
import com.example.billing.dto.Discount;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.SnackItem;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.service.CafeBillService;
import com.example.billing.service.CafeService;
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
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

/** What an item costs on Swiggy or Zomato, apart from the shop's price. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional // the items added here are not left for other tests
@WithMockUser(roles = "OWNER")
class PartnerRateTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SnackItemService snacks;
    @Autowired
    private CafeService cafe;
    @Autowired
    private CafeBillService bills;
    @Autowired
    private CafeMenuItemRepository menu;

    @Test
    void aSnacksOrderTakesThePartnersPrices() throws Exception {
        SnackItem item = snacks.saveCounted(null, "", "Rate Ladoo", "80", "0", true, "10", "", "", null, null, "", "",
                Map.of("Swiggy", "99", "Zomato", ""));
        assertEquals(new BigDecimal("99.00"), item.priceFor("Swiggy"));
        assertEquals(0, item.priceFor("Zomato").compareTo(new BigDecimal("80")));
        assertEquals(0, item.priceFor(null).compareTo(new BigDecimal("80")));

        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/snacks/billing/channel").param("partner", "Swiggy").session(session).with(csrf()));
        mvc.perform(post("/snacks/billing/add").param("itemId", "" + item.getId()).session(session).with(csrf()));
        mvc.perform(get("/snacks/billing").session(session))
                .andExpect(content().string(containsString("Swiggy order")))
                .andExpect(content().string(containsString("₹99.00")));
        // a held bill says whose it is, on every channel's screen
        mvc.perform(post("/snacks/billing/hold").session(session).with(csrf()));
        mvc.perform(get("/snacks/billing").session(session))
                .andExpect(content().string(containsString("<strong>Swiggy</strong>")));
        mvc.perform(post("/snacks/billing/resume").param("no", "1").session(session).with(csrf()));

        mvc.perform(post("/snacks/billing/pay").param("payment", "Swiggy").param("orderNo", "R1")
                .param("discountValue", "10").session(session).with(csrf()));
        var sold = snacks.report(java.time.LocalDate.now(), java.time.LocalDate.now());
        assertTrue(sold.items().stream().anyMatch(row -> row.item().equals("Rate Ladoo") && row.sold() == 1));

        mvc.perform(get("/snacks/sales/summary")).andExpect(content().string(containsString("Items by channel")));

        assertTrue(snacks.fillRates("Zomato", "25") > 0);
        assertEquals(new BigDecimal("100.00"), snacks.item(item.getId()).priceFor("Zomato"));
        assertEquals(new BigDecimal("99.00"), snacks.item(item.getId()).priceFor("Swiggy")); // only empty ones
        mvc.perform(get("/snacks/items").param("id", "" + item.getId()))
                .andExpect(content().string(containsString("rate|Swiggy")));
    }

    @Test
    void aPricePerGramKeepsItsPaise() {
        SnackItem sweet = snacks.save(null, "", "Rate Chenapodo", "0.50", "0", true, "", "", "",
                com.example.billing.model.SaleUnit.GRAM);
        SnackItem ladoo = snacks.save(null, "", "Rate Peda", "12", "0", true, "", "", "");
        snacks.fillRates("Swiggy", "20");

        assertEquals(new BigDecimal("0.60"), snacks.item(sweet.getId()).priceFor("Swiggy"));
        assertEquals(new BigDecimal("14.00"), snacks.item(ladoo.getId()).priceFor("Swiggy")); // to the rupee
    }

    @Test
    void aCafeTakeawayIsRepricedForItsPartner() throws Exception {
        CafeMenuItem pizza = new CafeMenuItem();
        pizza.setName("Rate Pizza");
        pizza.setPrice(new BigDecimal("100"));
        pizza.setGstRate(BigDecimal.ZERO);
        pizza.setAvailable(true);
        pizza.setVariations("Half:60, Full:100");
        pizza.setAddOns("Cheese:20");
        pizza.getRatePrice().put("Swiggy", "");
        pizza.getRateVariations().put("Swiggy", "Half:75, Full:125");
        pizza.getRateAddOns().put("Swiggy", "Cheese:30");
        cafe.saveMenu(List.of(pizza), List.of());
        Long id = menu.findAll().stream().filter(one -> one.getName().equals("Rate Pizza")).findFirst()
                .orElseThrow().getId();

        var bill = bills.add(null, null, id, "Half", List.of("Cheese"));
        assertEquals(0, bill.getTotal().compareTo(new BigDecimal("80")));
        bills.channel(bill.getId(), "Swiggy");
        assertEquals(0, bills.bill(bill.getId()).getTotal().compareTo(new BigDecimal("105")));
        mvc.perform(get("/cafe/bill/" + bill.getId())).andExpect(content().string(containsString("Swiggy order")));
        mvc.perform(get("/cafe/menu")).andExpect(content().string(containsString("Half:75, Full:125")));
        assertThrows(RuntimeException.class, () -> bills.pay(bill.getId(), "Cash"));
        var paid = bills.pay(bill.getId(), "Swiggy", "R2", BillCustomer.NONE, Discount.NONE);
        assertEquals(0, paid.getTotal().compareTo(new BigDecimal("105")));

        mvc.perform(get("/cafe/sales")).andExpect(content().string(containsString("Items by channel")));

        var back = bills.add(null, null, id, "Full", List.of(), "Swiggy");
        assertEquals(0, back.getTotal().compareTo(new BigDecimal("125")));
        bills.channel(back.getId(), "");
        assertEquals(0, bills.bill(back.getId()).getTotal().compareTo(new BigDecimal("100")));
    }
}
