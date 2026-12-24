package com.example.billing;

import com.example.billing.dto.BatchForm;
import com.example.billing.dto.CleanUpArea;
import com.example.billing.dto.RecipeForm;
import com.example.billing.model.RawMaterial;
import com.example.billing.service.CleanUpService;
import com.example.billing.service.ProductionService;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CleanUpDownloadTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ProductionService production;
    @Autowired
    private CleanUpService cleanUp;

    @Test
    @WithMockUser(roles = "OWNER")
    void rawMaterialCanBeDownloadedAndCleanedWithoutChangingStock() throws Exception {
        LocalDate today = LocalDate.now();
        production.addMaterial("Atta", "kg");
        RawMaterial atta = production.materials().get(0);
        production.saveStock(today.toString(), Map.of("received|" + atta.getId(), "50", "price|" + atta.getId(), "40"));
        production.saveRecipe(new RecipeForm("Bread", "10", List.of(new RecipeForm.Line("" + atta.getId(), "4"))));
        production.save(new BatchForm(null, today.toString(), List.of(new BatchForm.Line("Bread", "20"))));

        byte[] file = mvc.perform(post("/clean/download").with(csrf()).param("startDate", today.toString())
                        .param("endDate", today.toString()).param("areas", "RAW_MATERIAL"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            assertEquals("Raw Material Stock", book.getSheetName(0));
            assertEquals("8 kg Atta", book.getSheetAt(1).getRow(1).getCell(3).getStringCellValue());
        }
        // every area can be written, records or not
        var everything = post("/clean/download").with(csrf()).param("startDate", today.toString())
                .param("endDate", today.toString());
        for (CleanUpArea area : CleanUpArea.values()) {
            everything.param("areas", area.name());
        }
        mvc.perform(everything).andExpect(status().isOk());

        cleanUp.cleanUp(today, today, EnumSet.of(CleanUpArea.RAW_MATERIAL), true);
        assertEquals(0, new BigDecimal("42").compareTo(atta.getStock()));
        assertEquals(0, production.batches(today, today).size());
        assertEquals(0, production.days(today, today).size());
        var material = production.report(today, today).materials().get(0);
        assertEquals(0, new BigDecimal("42").compareTo(material.left()));
        assertEquals(0, new BigDecimal("1680").compareTo(material.leftValue()));
        assertEquals(0, production.recordsBetween(today, today));
    }
}
