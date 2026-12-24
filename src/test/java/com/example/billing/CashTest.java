package com.example.billing;

import com.example.billing.model.Counter;
import com.example.billing.model.DayClose;
import com.example.billing.model.SaleUnit;
import com.example.billing.service.DayCloseService;
import com.example.billing.service.ExpenseService;
import com.example.billing.service.InvalidCashException;
import com.example.billing.service.SnackBillService;
import com.example.billing.service.SnackItemService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CashTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ExpenseService expenses;
    @Autowired
    private DayCloseService closings;
    @Autowired
    private SnackItemService items;
    @Autowired
    private SnackBillService bills;

    private final LocalDate today = LocalDate.now();

    private void sell(String payment) {
        var item = items.save(null, "", "Chips " + payment, "100", "0", true, "5", "", "", SaleUnit.PIECE);
        Map<Long, Integer> cart = new LinkedHashMap<>();
        bills.add(cart, item.getId());
        bills.pay(cart, new java.util.HashMap<>(), payment);
    }

    private static void same(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), actual.toPlainString());
    }

    @Test
    void closingTakesCashSalesAndCashExpensesOnly() {
        sell("Cash");
        sell("UPI");
        expenses.add(Counter.SNACKS, today, "Milk", "30", "Cash", "");
        expenses.add(Counter.SNACKS, today, "Rent", "500", "UPI", "");
        expenses.add(Counter.CAFE, today, "Gas", "70", "Cash", ""); // the other drawer

        DayClose closed = closings.close(Counter.SNACKS, today, "200", "260");
        same("270", closed.getExpected());
        same("-10", closed.getDifference());
        same("100", closed.getSales().get("UPI"));
        same("260", closings.suggestedOpening(Counter.SNACKS, today.plusDays(1)));
        same("0", closings.suggestedOpening(Counter.CAFE, today.plusDays(1)));
    }

    @Test
    void aClosedDayKeepsItsFiguresUntilReopened() {
        expenses.add(Counter.SNACKS, today, "Milk", "30", "Cash", "");
        Long id = expenses.between(Counter.SNACKS, today, today).get(0).getId();
        DayClose closed = closings.close(Counter.SNACKS, today, "100", "70");

        assertThrows(InvalidCashException.class, () -> expenses.add(Counter.SNACKS, today, "Gas", "5", "Cash", ""));
        assertThrows(InvalidCashException.class, () -> expenses.cancel(Counter.SNACKS, id));
        assertThrows(InvalidCashException.class, () -> closings.close(Counter.SNACKS, today, "0", "0"));
        assertFalse(closings.salesChanged(Counter.SNACKS, closed));
        sell("Cash");
        assertTrue(closings.salesChanged(Counter.SNACKS, closed));

        closings.reopen(Counter.SNACKS, today);
        expenses.cancel(Counter.SNACKS, id);
        same("0", expenses.cashSpent(Counter.SNACKS, today));
    }

    @Test
    void otherIsSuggestedLast() {
        expenses.add(Counter.CAFE, today, "other", "5", "Cash", "");
        var types = java.util.List.copyOf(expenses.types(Counter.CAFE));
        assertTrue(types.contains("Canteen"));
        assertEquals("Other", types.get(types.size() - 1));
        assertEquals(1, types.stream().filter("Other"::equalsIgnoreCase).count());
    }

    @Test
    void wrongEntriesAreRefused() {
        for (String amount : new String[]{"", "0", "-5", "1.234", "abc", "1e9"}) {
            assertThrows(InvalidCashException.class,
                    () -> expenses.add(Counter.CAFE, today, "Gas", amount, "Cash", ""), amount);
        }
        assertThrows(InvalidCashException.class, () -> expenses.add(Counter.CAFE, today.plusDays(1), "Gas", "5", "Cash", ""));
        assertThrows(InvalidCashException.class, () -> expenses.add(Counter.CAFE, today, " ", "5", "Cash", ""));
        assertThrows(InvalidCashException.class, () -> closings.close(Counter.CAFE, today, "0", "-1"));
        assertThrows(InvalidCashException.class, () -> closings.close(Counter.CAFE, today.plusDays(1), "0", "0"));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void theScreensAskBeforeClosingAndShowTheSlip() throws Exception {
        for (String counter : new String[]{"/cafe", "/snacks"}) {
            mvc.perform(post(counter + "/expenses").param("date", today.toString()).param("type", "Milk")
                    .param("amount", "30").param("payment", "Cash")).andExpect(status().is3xxRedirection());
            mvc.perform(get(counter + "/expenses")).andExpect(content().string(containsString("Total: ₹30.00")));
            mvc.perform(get(counter + "/day-close")).andExpect(content().string(containsString("Close day")));
            mvc.perform(post(counter + "/day-close").param("date", today.toString())
                            .param("opening", "100").param("counted", "70"))
                    .andExpect(content().string(containsString("Close this day?")));
            mvc.perform(post(counter + "/day-close").param("date", today.toString())
                    .param("opening", "100").param("counted", "70").param("confirmed", "true"));
            mvc.perform(get(counter + "/day-close"))
                    .andExpect(content().string(containsString("Cash expected")))
                    .andExpect(content().string(containsString("Reopen day")));
        }
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void theHomePageHasATileForEachNewScreen() throws Exception {
        for (String page : new String[]{"expenses", "day-close", "customers"}) {
            mvc.perform(get("/")).andExpect(content().string(containsString("href=\"/cafe/" + page + "\"")))
                    .andExpect(content().string(containsString("href=\"/snacks/" + page + "\"")));
        }
    }

    @Test
    void onlyTheOwnerReopens() throws Exception {
        closings.close(Counter.CAFE, today, "0", "0");
        var staff = user("staff").authorities(new SimpleGrantedAuthority("SCREEN_CAFE_DAY_CLOSE"));
        mvc.perform(get("/cafe/day-close").with(staff)).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Reopen day"))));
        mvc.perform(post("/cafe/day-close/reopen").with(staff).param("date", today.toString()).param("confirmed", "true"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/snacks/day-close").with(staff)).andExpect(status().isForbidden());
        assertTrue(closings.closing(Counter.CAFE, today).isPresent());
    }
}
