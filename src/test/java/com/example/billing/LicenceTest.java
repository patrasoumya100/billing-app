package com.example.billing;

import com.example.billing.licence.Brand;
import com.example.billing.licence.Features;
import com.example.billing.licence.Licence;
import com.example.billing.licence.LicenceTool;
import com.example.billing.model.Screen;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** A shop that bought billing and its lists, and nothing else. */
@SpringBootTest
@AutoConfigureMockMvc
class LicenceTest {

    @TestConfiguration
    static class OnlyBilling {
        @Bean
        @Primary
        Features bought() {
            return new Features(new Licence("Sample Sweets", Set.of("NEW_ORDER", "CUSTOMERS", "PRICE_LIST"),
                    LocalDate.of(2026, 1, 1), Map.of("factory", "Wholesale")));
        }
    }

    @Autowired
    private MockMvc mvc;

    @Test
    @WithMockUser(roles = "OWNER")
    void theOwnerSeesAndOpensOnlyWhatWasBought() throws Exception {
        mvc.perform(get("/")).andExpect(content().string(containsString("<strong>Billing</strong>")))
                .andExpect(content().string(not(containsString("/cafe/tables"))))
                .andExpect(content().string(not(containsString("/daily-orders"))));
        mvc.perform(get("/order-form")).andExpect(status().isOk());
        for (String closed : List.of("/daily-orders", "/view-order", "/cafe/tables", "/snacks/billing", "/production",
                "/profit-loss")) {
            mvc.perform(get(closed)).andExpect(status().isForbidden());
        }
        // the role list offers only the bought features
        mvc.perform(get("/users")).andExpect(content().string(containsString("value=\"NEW_ORDER\"")))
                .andExpect(content().string(not(containsString("value=\"CAFE_TABLES\""))));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void theShopsOwnNameIsShownInPlaceOfTribeni() throws Exception {
        for (String url : List.of("/", "/login", "/order-form", "/customers", "/particulars", "/users", "/admin")) {
            mvc.perform(get(url)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("Sample Sweets")))
                    .andExpect(content().string(not(matchesPattern("(?is).*(tribeni|triveni).*"))));
        }
        mvc.perform(get("/")).andExpect(content().string(containsString("SAMPLE SWEETS")));
        mvc.perform(get("/users")).andExpect(content().string(containsString(">Wholesale</p>")));
    }

    @Test
    void sectionNamesAreSignedToo() throws Exception {
        String[] keys = Licence.newKeys();
        String text = Licence.write("Sample Sweets", List.of("NEW_ORDER"), LocalDate.of(2026, 1, 1),
                Map.of("cafe", "Sweet Counter"), keys[0]);
        assertEquals("Sweet Counter", Licence.read(text, keys[1]).names().get("cafe"));
        assertThrows(IllegalArgumentException.class,
                () -> Licence.read(text.replace("Sweet Counter", "Other"), keys[1]));
    }

    @Test
    void onlyAnUnchangedLicenceFromTheRightKeyIsAccepted() throws Exception {
        String[] keys = Licence.newKeys();
        String text = Licence.write("Sample Sweets", List.of("NEW_ORDER"), LocalDate.of(2026, 1, 1), keys[0]);
        assertEquals(Set.of("NEW_ORDER"), Licence.read(text.replace("\n", "\r\n"), keys[1]).features());
        String edited = text.replace("features=NEW_ORDER", "features=NEW_ORDER,CAFE_TABLES");
        assertThrows(IllegalArgumentException.class, () -> Licence.read(edited, keys[1]));
        assertThrows(IllegalArgumentException.class, () -> Licence.read(text, Licence.newKeys()[1]));
    }

    @Test
    void tribeniIsAShopThatKeepsItsNameAndDataFolder() throws Exception {
        Licence licence = Licence.read(Files.readString(Path.of("licences/tribenibakery.licence")),
                Files.readString(Path.of("src/main/resources/licence/public.key")));
        Brand brand = new Brand(licence);
        assertEquals("Tribeni Bakery", brand.getName());
        assertEquals("TRIBENI BAKERY", brand.header("Factory"));
        assertEquals("TRIBENI SNACKS", brand.header("Café"));
        assertEquals("TribeniBakery", brand.getFolder());
        assertEquals("TRIBENI", brand.getEarlierFolder());
        assertEquals(".tribeni-billing", brand.getMemoryFolder());
        // what is sold with another screen need not be named
        Features tribeni = new Features(licence);
        // Attendance came after its licence was made, so it is not in it
        assertEquals(Arrays.stream(Screen.values()).filter(s -> !s.name().endsWith("_ATTENDANCE")).toList(),
                tribeni.screens());
        assertEquals("Shop Billing", new Brand(null).getName());
    }

    @Test
    void neededFeaturesAreAdded() {
        assertEquals(List.of(Screen.NEW_ORDER, Screen.CUSTOMER_ORDERS, Screen.FACTORY_SETUP, Screen.CUSTOMERS,
                        Screen.PRICE_LIST),
                LicenceTool.withNeeded(List.of(Screen.CUSTOMER_ORDERS)));
    }
}
