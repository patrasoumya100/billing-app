package com.example.billing;

import com.example.billing.model.SaleUnit;
import com.example.billing.model.SnackItem;
import com.example.billing.service.SnackItemService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Many snacks items changed and saved together. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional // the items added here are not left for other tests
@WithMockUser(roles = "OWNER")
class SnackEditAllTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SnackItemService snacks;

    private SnackItem add(String name, SaleUnit unit) {
        return snacks.saveCounted(null, "", name, "0", "5", true, "", "", "Sweets", unit, null, "", "", Map.of());
    }

    @Test
    void pricesStockAndAlertsAreSavedTogether() throws Exception {
        SnackItem peda = add("Edit Peda", SaleUnit.WEIGHT);
        SnackItem bara = add("Edit Bara", SaleUnit.PIECE);
        mvc.perform(get("/snacks/items/edit"))
                .andExpect(content().string(containsString("Edit Peda")))
                .andExpect(content().string(containsString("Swiggy")));

        mvc.perform(post("/snacks/items/edit").with(csrf())
                        .param("price|" + peda.getId(), "480").param("rate|Swiggy|" + peda.getId(), "520")
                        .param("add|" + peda.getId(), "5").param("low|" + peda.getId(), "1.5")
                        .param("price|" + bara.getId(), "10"))
                .andExpect(redirectedUrl("/snacks/items"))
                .andExpect(flash().attribute("message", "Saved 2 items."));
        assertEquals(0, peda.getPrice().compareTo(new BigDecimal("480")));
        assertEquals(0, peda.priceFor("Swiggy").compareTo(new BigDecimal("520")));
        assertEquals(5000, peda.getStockQuantity());
        assertEquals(1500, peda.getLowAt());
        assertEquals(0, bara.getStockQuantity());
        assertEquals(1, snacks.entriesBetween(LocalDate.now(), LocalDate.now()).stream()
                .filter(entry -> entry.getItemId().equals(peda.getId())).count());

        // an emptied partner price goes back to the shop's; what is not sent stays
        mvc.perform(post("/snacks/items/edit").with(csrf()).param("rate|Swiggy|" + peda.getId(), ""));
        assertNull(peda.ownPrice("Swiggy"));
        assertEquals(5000, peda.getStockQuantity());
    }

    @Test
    void newRowsBecomeItemsAndEmptyOnesAreIgnored() throws Exception {
        mvc.perform(post("/snacks/items/edit").with(csrf())
                        .param("new|0|name", "Edit Jalebi").param("new|0|category", "Sweets").param("new|0|unit", "WEIGHT")
                        .param("new|0|price", "200").param("new|0|gst", "5").param("new|0|add", "2.5")
                        .param("new|0|rate|Swiggy", "220")
                        .param("new|1|name", "").param("new|1|unit", "PIECE").param("new|1|price", "").param("new|1|gst", "0")
                        .param("new|2|name", "Edit Kachori").param("new|2|unit", "PIECE").param("new|2|price", "12"))
                .andExpect(flash().attribute("message", "Saved 2 items."));
        SnackItem jalebi = snacks.items().stream().filter(one -> one.getName().equals("Edit Jalebi")).findFirst().orElseThrow();
        assertEquals(2500, jalebi.getStockQuantity());
        assertEquals(0, jalebi.priceFor("Swiggy").compareTo(new BigDecimal("220")));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED) // to see that the real transaction is undone
    void aRefusedNewRowSavesNoneOfThem() throws Exception {
        mvc.perform(post("/snacks/items/edit").with(csrf())
                        .param("new|0|name", "Edit Lassi").param("new|0|price", "30")
                        .param("new|1|name", "Edit Chai").param("new|1|price", ""))
                .andExpect(content().string(containsString("Edit Chai: Enter a price.")));
        assertEquals(0, snacks.items().stream().filter(one -> one.getName().startsWith("Edit ")).count());
    }

    @Test
    void oneWrongBoxSavesNothing() throws Exception {
        SnackItem first = add("Edit Aloo", SaleUnit.PIECE);
        SnackItem second = add("Edit Zarda", SaleUnit.PIECE);
        mvc.perform(post("/snacks/items/edit").with(csrf())
                        .param("price|" + first.getId(), "20").param("add|" + first.getId(), "3")
                        .param("add|" + second.getId(), "2.5"))
                .andExpect(view().name("snacks/items-edit"))
                .andExpect(content().string(containsString("Edit Zarda: Enter a whole number")))
                .andExpect(content().string(containsString("value=\"20\"")));
        assertEquals(0, first.getPrice().signum());
        assertEquals(0, first.getStockQuantity());
    }
}
