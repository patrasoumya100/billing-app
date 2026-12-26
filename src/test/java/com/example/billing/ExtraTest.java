package com.example.billing;

import com.example.billing.licence.Features;
import com.example.billing.licence.Licence;
import com.example.billing.model.Extra;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Options inside a screen that a shop did not buy. */
class ExtraTest {

    @Test
    void aLicenceKeepsEveryOptionItDoesNotLeaveOut() {
        Features features = new Features(new Licence("Shop", Set.of("SNACK_BILLING", "NO_SNACK_HOLD"),
                LocalDate.now()));
        assertTrue(features.has(Extra.SNACK_UPI));
        assertFalse(features.has(Extra.SNACK_HOLD));
        assertFalse(features.has(Extra.CAFE_UPI)); // its screen was not bought
        assertTrue(new Features(null).has(Extra.SNACK_HOLD));
    }

    @SpringBootTest
    @AutoConfigureMockMvc
    @WithMockUser(roles = "OWNER")
    static class Screens {
        @Autowired
        private MockMvc mvc;
        @MockBean
        private Features features;
        @Autowired
        private com.example.billing.service.CafeBillService cafe;
        @Autowired
        private com.example.billing.repository.CafeMenuItemRepository menu;

        @Test
        void whatWasNotBoughtIsNeitherShownNorAccepted() throws Exception {
            when(features.screens()).thenReturn(java.util.List.of(com.example.billing.model.Screen.values()));
            when(features.has(any(com.example.billing.model.Screen.class))).thenReturn(true);
            when(features.has(any(Extra.class))).thenReturn(false);
            var tea = new com.example.billing.model.CafeMenuItem();
            tea.setName("Extra Test Tea");
            tea.setPrice(java.math.BigDecimal.TEN);
            tea.setGstRate(java.math.BigDecimal.ZERO);
            tea.setAvailable(true);
            var order = cafe.add(null, null, menu.save(tea).getId());
            mvc.perform(get("/cafe/bill/" + order.getId())).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("/kitchen"))))
                    .andExpect(content().string(not(containsString("openParts()\">"))))
                    .andExpect(content().string(not(containsString("class=\"table-actions\""))));
            mvc.perform(get("/snacks/setup")).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("Parcel charge"))))
                    .andExpect(content().string(not(containsString("Online partners"))))
                    .andExpect(content().string(not(containsString("UPI QR"))));
            mvc.perform(get("/snacks/sales/summary")).andExpect(content().string(not(containsString("Trending</a>"))));
            mvc.perform(get("/snacks/billing")).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("data-partner"))));
            mvc.perform(post("/snacks/billing/hold").with(csrf())).andExpect(status().isForbidden());
            mvc.perform(get("/cafe/sales/trends")).andExpect(status().isForbidden());
            mvc.perform(post("/cafe/bill/1/move").with(csrf())).andExpect(status().isForbidden());
            mvc.perform(post("/snacks/billing/pay").param("payment", "Cash").param("discountValue", "5").with(csrf()))
                    .andExpect(status().isForbidden());
        }
    }
}
