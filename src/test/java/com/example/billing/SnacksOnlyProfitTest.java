package com.example.billing;

import com.example.billing.licence.Features;
import com.example.billing.licence.Licence;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

/** A shop that bought only the snacks counter, with Clean Up and Profit &amp; Loss. */
@SpringBootTest
@AutoConfigureMockMvc
class SnacksOnlyProfitTest {

    @TestConfiguration
    static class OnlySnacks {
        @Bean
        @Primary
        Features bought() {
            return new Features(new Licence("Sample Snacks",
                    Set.of("SNACK_BILLING", "SNACK_ITEMS", "SNACK_SETUP", "SNACK_EXPENSES", "CLEAN_UP",
                            "PROFIT_LOSS"),
                    LocalDate.of(2026, 1, 1), Map.of()));
        }
    }

    @Autowired
    private MockMvc mvc;

    @Test
    @WithMockUser(roles = "OWNER")
    void profitShowsSnacksAlone() throws Exception {
        mvc.perform(get("/profit-loss"))
                .andExpect(content().string(containsString("Snacks Profit &amp; Loss")))
                .andExpect(content().string(not(containsString("module=factory"))))
                .andExpect(content().string(not(containsString(">Total</th>"))))
                .andExpect(content().string(not(containsString("Factory cost of goods"))));
    }
}
