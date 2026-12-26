package com.example.billing;

import com.example.billing.model.CafeMenuItem;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.service.CafeStockService;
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
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

/** A wrong count is put right without calling it wastage. */
@SpringBootTest
@Transactional // the items added here are not left for other tests
@AutoConfigureMockMvc
@WithMockUser(username = "ravi", roles = "OWNER")
class StockCorrectionTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private CafeStockService cafe;
    @Autowired
    private SnackItemService snacks;
    @Autowired
    private CafeMenuItemRepository menu;

    @Test
    void aCafeCountIsCorrectedAndShownInTheReport() throws Exception {
        CafeMenuItem cake = new CafeMenuItem();
        cake.setName("Correction Cake");
        cake.setPrice(BigDecimal.TEN);
        cake.setGstRate(BigDecimal.ZERO);
        cake.setAvailable(true);
        Long id = menu.save(cake).getId();
        cafe.save(List.of(id), Set.of(id), Map.of("received|" + id, "20"));
        cafe.save(List.of(id), Set.of(id), Map.of("actual|" + id, "18", "note", "not counted"));
        cafe.save(List.of(id), Set.of(id), Map.of("actual|" + id, "18")); // the same again is no correction

        assertEquals(18, menu.findById(id).orElseThrow().getStockQuantity());
        var report = cafe.report(LocalDate.now(), LocalDate.now());
        var row = report.items().stream().filter(one -> one.item().equals("Correction Cake")).findFirst().orElseThrow();
        assertEquals(List.of(20, 0, -2, 18), List.of(row.received(), row.wasted(), row.corrected(), row.closing()));
        var made = report.corrections().stream().filter(one -> one.item().equals("Correction Cake")).toList();
        assertEquals(1, made.size());
        assertEquals("ravi", made.get(0).by());
        assertEquals(20, made.get(0).before());
        mvc.perform(get("/cafe/stock/report")).andExpect(content().string(containsString("Corrections and notes")))
                .andExpect(content().string(containsString("not counted")));
        // users without the Menu screen have the Stock screen instead
        mvc.perform(get("/cafe/stock").with(user("kiran").authorities(new SimpleGrantedAuthority(com.example.billing.model.Screen.CAFE_STOCK.authority()))))
                .andExpect(content().string(containsString("actual|" + id)));
        mvc.perform(get("/cafe/menu")).andExpect(content().string(containsString("Actual count")));
    }

    @Test
    void aNoteStaysWithWhatWasWasted() {
        var item = snacks.save(null, "", "Correction Sweet", "10", "0", true, "10", "", "");
        snacks.saveCounted(item.getId(), "", "Correction Sweet", "10", "0", true, "", "3", "", null, null, "", "expired");

        var listed = snacks.report(LocalDate.now(), LocalDate.now()).corrections().stream()
                .filter(one -> one.item().equals("Correction Sweet")).toList();
        assertEquals(1, listed.size()); // the opening stock had no note, so it is not listed
        assertEquals(List.of("Wasted", "expired"), List.of(listed.get(0).kind(), listed.get(0).note()));
        assertEquals(List.of(10, 7), List.of(listed.get(0).before(), listed.get(0).after()));
    }

    @Test
    void aSnacksCountCanBeCorrectedUpwards() throws Exception {
        var item = snacks.save(null, "", "Correction Chips", "10", "0", true, "18", "", "");
        snacks.correct(item.getId(), "20", "");

        assertEquals(20, snacks.item(item.getId()).getStockQuantity());
        var row = snacks.report(LocalDate.now(), LocalDate.now()).items().stream()
                .filter(one -> one.item().equals("Correction Chips")).findFirst().orElseThrow();
        assertEquals(List.of(18, 2, 20), List.of(row.received(), row.corrected(), row.closing()));
        mvc.perform(get("/snacks/items/report")).andExpect(content().string(containsString("+2")));
        mvc.perform(get("/snacks/items").param("id", item.getId().toString()))
                .andExpect(content().string(containsString("Correct count")));
    }
}
