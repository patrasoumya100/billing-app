package com.example.billing;

import com.example.billing.dto.BatchForm;
import com.example.billing.dto.RecipeForm;
import com.example.billing.model.ProductionBatch;
import com.example.billing.model.RawMaterial;
import com.example.billing.model.Screen;
import com.example.billing.service.InvalidProductionException;
import com.example.billing.service.ProductionService;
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

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProductionTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ProductionService production;

    private final String today = LocalDate.now().toString();

    private RawMaterial maida() {
        production.addMaterial("Maida", "kg");
        RawMaterial maida = production.materials().get(0);
        production.saveStock(today, Map.of("received|" + maida.getId(), "200"));
        return maida;
    }

    /** 100 pieces need 30 kg of maida. */
    private void recipe(RawMaterial material) {
        production.saveRecipe(new RecipeForm("Bread, large", "100",
                List.of(new RecipeForm.Line("" + material.getId(), "30"))));
    }

    private BatchForm form(Long id, String pieces) {
        return new BatchForm(id, today, List.of(new BatchForm.Line("Bread, large", pieces)));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void unitsMadeTakeTheirRecipeFromStockDayByDay() throws Exception {
        RawMaterial maida = maida();
        assertThrows(InvalidProductionException.class, () -> production.save(form(null, "10"))); // no recipe yet
        recipe(maida);
        assertThrows(InvalidProductionException.class, () -> production.save(form(null, "1000"))); // needs 300 kg
        assertEquals(0, new BigDecimal("200").compareTo(maida.getStock()));

        mvc.perform(post("/production/save").param("date", today).param("product", "Bread, large").param("pieces", "200"))
                .andExpect(redirectedUrl("/production"))
                .andExpect(flash().attribute("message", containsString("60 kg Maida")));
        ProductionBatch batch = production.batches(LocalDate.now(), LocalDate.now()).get(0);
        production.save(form(batch.getId(), "150")); // corrected figure
        assertEquals(0, new BigDecimal("155").compareTo(maida.getStock()));
        production.save(form(null, "50")); // a second entry the same day
        var day = production.productionDays(LocalDate.now(), LocalDate.now()).get(0);
        assertEquals(2, day.entries().size());
        assertEquals(0, new BigDecimal("60").compareTo(day.totals().get(maida.getId())));
        assertThrows(InvalidProductionException.class, () -> production.removeMaterial(maida.getId()));

        for (String url : new String[]{"/production", "/production?edit=" + batch.getId(), "/production/recipes",
                "/production/materials", "/"}) {
            mvc.perform(get(url)).andExpect(status().isOk());
        }
        byte[] file = mvc.perform(get("/production/download").param("from", today).param("to", today))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(file))) {
            assertEquals(2, book.getNumberOfSheets());
        }

        String old = LocalDate.now().minusDays(30).toString();
        production.save(new BatchForm(null, old, List.of(new BatchForm.Line("Bread, large", "10"))));
        String shown = LocalDate.parse(old).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        mvc.perform(get("/production")).andExpect(content().string(org.hamcrest.Matchers.not(containsString(shown))));
        mvc.perform(get("/production").param("from", old).param("to", old))
                .andExpect(content().string(containsString("Total for " + shown)));

        production.delete(batch.getId());
        assertEquals(0, new BigDecimal("182").compareTo(maida.getStock()));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void whatIsUsedAndLeftIsValuedAtTheAveragePrice() throws Exception {
        production.addMaterial("Atta", "kg");
        Long atta = production.materials().get(0).getId();
        mvc.perform(post("/production/materials/stock").param("date", today).param("materialId", "" + atta)
                .param("received", "50").param("price", "40")).andExpect(redirectedUrl("/production/materials"));
        production.saveStock(today, Map.of("received|" + atta, "30", "price|" + atta, "44", "wasted|" + atta, "2"));

        var report = production.report(LocalDate.now(), LocalDate.now());
        assertEquals(0, new BigDecimal("3320").compareTo(report.bought()));
        assertEquals(0, new BigDecimal("83").compareTo(report.loss())); // 2 at the average of 41.50
        assertEquals(0, new BigDecimal("3237").compareTo(report.stockValue())); // 78 left
        var day = production.days(LocalDate.now(), LocalDate.now()).get(0);
        assertEquals(0, new BigDecimal("80").compareTo(day.came()));
        assertEquals(new BigDecimal("41.50"), day.price());
        mvc.perform(get("/production/materials")).andExpect(content().string(containsString("₹3237.00")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("At start"))));
        String tomorrowless = LocalDate.now().minusDays(1).toString();
        mvc.perform(get("/production/materials").param("from", today).param("to", tomorrowless))
                .andExpect(content().string(containsString("The end date is before the start date.")));
        assertThrows(InvalidProductionException.class,
                () -> production.saveStock(today, Map.of("price|" + atta, "-1")));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aDaysEntryCanBeDeletedUnlessTheMaterialIsUsed() throws Exception {
        RawMaterial maida = maida(); // 200 came today
        production.saveStock(today, Map.of("wasted|" + maida.getId(), "5"));
        recipe(maida);
        ProductionBatch batch = production.save(form(null, "170")).get(0); // takes 51 kg
        var refused = assertThrows(InvalidProductionException.class,
                () -> production.deleteDay(maida.getId(), LocalDate.now()));
        assertEquals(true, refused.getMessage().contains("First delete this entry on the Daily production tab"));
        assertEquals(true, refused.getMessage().contains("(Bread, large)"));
        assertEquals(0, new BigDecimal("144").compareTo(maida.getStock()));
        production.delete(batch.getId());

        mvc.perform(post("/production/materials/day/delete").param("materialId", "" + maida.getId()).param("date", today))
                .andExpect(content().string(containsString("Delete this entry?")));
        assertEquals(0, new BigDecimal("195").compareTo(maida.getStock())); // only asked so far
        mvc.perform(post("/production/materials/day/delete").param("materialId", "" + maida.getId()).param("date", today)
                .param("confirmed", "true")).andExpect(redirectedUrl("/production/materials"));
        assertEquals(0, maida.getStock().signum());
        assertEquals(true, production.days(LocalDate.now(), LocalDate.now()).isEmpty());
    }

    @Test
    void onlyThoseAllowedOpenProduction() throws Exception {
        var staff = user("s").authorities(new SimpleGrantedAuthority(Screen.PRODUCTION.authority()));
        mvc.perform(get("/production").with(staff)).andExpect(status().isOk());
        mvc.perform(get("/production").with(user("n").authorities(new SimpleGrantedAuthority(Screen.NEW_ORDER.authority()))))
                .andExpect(status().isForbidden());
    }
}
