package com.example.billing;

import com.example.billing.dto.CleanUpArea;
import com.example.billing.model.BatchMaterial;
import com.example.billing.model.BatchOutput;
import com.example.billing.model.ProductionBatch;
import com.example.billing.model.RawMaterial;
import com.example.billing.repository.ProductionBatchRepository;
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
    @Autowired
    private ProductionBatchRepository batches;

    @Test
    @WithMockUser(roles = "OWNER")
    void rawMaterialCanBeDownloadedAndCleanedWithoutChangingStock() throws Exception {
        LocalDate today = LocalDate.now();
        production.addMaterial("Atta", "kg");
        RawMaterial atta = production.materials().get(0);
        production.saveStock(today.toString(), Map.of("received|" + atta.getId(), "50", "price|" + atta.getId(), "40"));
        production.saveStock(today.toString(), Map.of("issued|" + atta.getId(), "8"));
        // production saved by an earlier version is still downloaded and cleaned
        ProductionBatch old = new ProductionBatch();
        old.setBatchDate(today);
        old.getOutputs().add(new BatchOutput("Bread", 20));
        old.getMaterials().add(new BatchMaterial(atta, new BigDecimal("8")));
        batches.save(old);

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
