package com.example.billing;

import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.SaleUnit;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.service.CafeBillService;
import com.example.billing.model.SnackItem;
import com.example.billing.service.HeldBills;
import com.example.billing.service.InvalidSnackException;
import com.example.billing.service.SnackItemService;
import com.example.billing.service.Upi;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.containsString;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "OWNER")
class UpiHoldTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SnackItemService items;
    @Autowired
    private CafeBillService cafe;
    @Autowired
    private CafeMenuItemRepository menu;

    private SnackItem sweet(String received) {
        return items.save(null, "", "Test Peda", "10", "5", true, received, "", "Sweets", SaleUnit.PIECE);
    }

    @Test
    void qrNeedsAGoodUpiIdAndAnAmount() {
        assertNull(Upi.qr(null, "Shop", BigDecimal.TEN));
        assertNull(Upi.qr("shop@bank", "Shop", BigDecimal.ZERO));
        assertTrue(Upi.qr("shop@bank", "Shop", BigDecimal.TEN).startsWith("<svg"));
        assertNull(Upi.read("  "));
        assertThrows(IllegalArgumentException.class, () -> Upi.read("not an id"));
    }

    @Test
    void qrIsOfferedOnceTheUpiIdIsSaved() throws Exception {
        mvc.perform(get("/snacks/billing/upi?amount=50")).andExpect(status().isNotFound());
        for (String setup : List.of("/snacks/setup", "/cafe/setup", "/setup")) {
            mvc.perform(post(setup + "/upi").param("upiId", "shop@bank").with(csrf()))
                    .andExpect(redirectedUrl(setup));
            mvc.perform(get(setup)).andExpect(content().string(containsString("value=\"shop@bank\"")));
        }
        mvc.perform(get("/snacks/billing/upi?amount=50")).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("image/svg+xml"));
        mvc.perform(get("/cafe/bill/upi?amount=50")).andExpect(status().isOk());
    }

    @Test
    void billingScreensShowTheQrButtonAndTheBillToBePaidCarriesTheQr() throws Exception {
        for (String setup : List.of("/snacks/setup", "/cafe/setup")) {
            mvc.perform(post(setup + "/upi").param("upiId", "shop@bank").with(csrf()));
        }
        SnackItem item = sweet("10");
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/snacks/billing/add").param("itemId", item.getId().toString()).session(session).with(csrf()));
        mvc.perform(get("/snacks/billing").session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Show UPI QR")))
                .andExpect(content().string(containsString("Hold bill")))
                .andExpect(content().string(containsString("Clear bill")));

        CafeMenuItem tea = new CafeMenuItem();
        tea.setName("Test Tea");
        tea.setPrice(BigDecimal.TEN);
        tea.setGstRate(BigDecimal.ZERO);
        tea.setAvailable(true);
        tea = menu.save(tea);
        CafeBill order = cafe.add(null, null, tea.getId());
        mvc.perform(get("/cafe/bill/" + order.getId())).andExpect(status().isOk())
                .andExpect(content().string(containsString("Show UPI QR")));
    }

    @Test
    void aHeldBillIsSetAsideAndResumed() throws Exception {
        SnackItem item = sweet("10");
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/snacks/billing/add").param("itemId", item.getId().toString()).session(session).with(csrf()));
        mvc.perform(post("/snacks/billing/hold").session(session).with(csrf()));
        mvc.perform(get("/snacks/billing").session(session))
                .andExpect(content().string(containsString("Held bills")))
                .andExpect(content().string(containsString("Nothing added yet")));
        mvc.perform(post("/snacks/billing/resume").param("no", "1").session(session).with(csrf()));
        assertEquals(Map.of(item.getId(), 1), session.getAttribute("snackCart"));
        assertTrue(((List<?>) session.getAttribute("snackHeld")).isEmpty());
        assertThrows(InvalidSnackException.class,
                () -> HeldBills.hold(new ArrayList<>(), Map.of(), Map.of(), ""));
    }

    @Test
    void theQrIsOnAPaidBillOnlyWhenTickedInSetup() throws Exception {
        SnackItem item = sweet("10");
        for (boolean onBills : new boolean[]{false, true}) {
            mvc.perform(post("/snacks/setup/upi").param("upiId", "shop@bank")
                    .param("onBills", String.valueOf(onBills)).with(csrf()));
            MockHttpSession session = new MockHttpSession();
            mvc.perform(post("/snacks/billing/add").param("itemId", item.getId().toString()).session(session).with(csrf()));
            String receipt = mvc.perform(post("/snacks/billing/pay").param("payment", "Cash").session(session).with(csrf()))
                    .andReturn().getResponse().getRedirectedUrl();
            String page = mvc.perform(get(receipt)).andReturn().getResponse().getContentAsString();
            assertEquals(onBills, page.contains("Scan and pay with any UPI app"));
            assertTrue(page.contains("Paid: Cash"));
        }
    }

    @Test
    void aBillPaidByUpiSaysSoWithOrWithoutTheQr() throws Exception {
        SnackItem item = sweet("10");
        for (boolean onBills : new boolean[]{false, true}) {
            mvc.perform(post("/snacks/setup/upi").param("upiId", "shop@bank")
                    .param("onBills", String.valueOf(onBills)).with(csrf()));
            MockHttpSession session = new MockHttpSession();
            mvc.perform(post("/snacks/billing/add").param("itemId", item.getId().toString()).session(session).with(csrf()));
            String receipt = mvc.perform(post("/snacks/billing/pay").param("payment", "UPI").session(session).with(csrf()))
                    .andReturn().getResponse().getRedirectedUrl();
            String page = mvc.perform(get(receipt)).andReturn().getResponse().getContentAsString();
            assertTrue(page.contains("Paid: UPI"));
        }
    }
}
