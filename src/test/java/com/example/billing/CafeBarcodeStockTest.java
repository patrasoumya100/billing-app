package com.example.billing;

import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.service.CafeBillService;
import com.example.billing.service.CafeService;
import com.example.billing.service.InvalidCafeException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Café barcodes, and variations that take more than one from stock. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "OWNER")
class CafeBarcodeStockTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private CafeService cafeService;
    @Autowired
    private CafeBillService billService;
    @Autowired
    private CafeMenuItemRepository menuRepository;

    private CafeMenuItem item(String name, String barcode, String variations) {
        CafeMenuItem item = new CafeMenuItem();
        item.setName(name);
        item.setBarcode(barcode);
        item.setPrice(new BigDecimal("40"));
        item.setGstRate(BigDecimal.ZERO);
        item.setVariations(variations);
        return item;
    }

    @Test
    void aBarcodeIsOnOneItemAndShowsOnTheOrderScreen() throws Exception {
        assertThrows(InvalidCafeException.class, () -> cafeService.saveMenu(
                List.of(item("Cola", "8901", null), item("Soda", "8901", null)), List.of()));
        cafeService.saveMenu(List.of(item("Cola", " 8901 ", null), item("Tea", "", null)), List.of());
        assertEquals("8901", menuRepository.findAll().stream().filter(one -> one.getName().equals("Cola"))
                .findFirst().orElseThrow().getBarcode());
        mvc.perform(get("/cafe/tables/takeaway")).andExpect(status().isOk())
                .andExpect(content().string(containsString("data-barcode=\"8901\"")));
        mvc.perform(get("/cafe/menu")).andExpect(content().string(containsString("value=\"8901\"")));
    }

    @Test
    void aVariationTakesItsShareOfTheStock() {
        CafeMenuItem cookie = item("Cookie", null, "One:40, Box:200/6");
        cafeService.saveMenu(List.of(cookie), List.of());
        CafeMenuItem saved = menuRepository.findAll().get(menuRepository.findAll().size() - 1);
        assertEquals("One:40, Box:200/6", saved.getVariations());
        saved.setTrackStock(true);
        saved.setStockQuantity(14);
        Long id = saved.getId();

        CafeBill bill = billService.add(null, null, id, "Box", List.of());
        assertEquals(8, saved.getStockQuantity());
        Long line = bill.getItems().get(0).getId();
        billService.change(bill.getId(), line, 1);
        assertEquals(2, saved.getStockQuantity());
        Long billId = bill.getId();
        assertThrows(InvalidCafeException.class, () -> billService.change(billId, line, 1)); // 2 left, a box takes 6
        billService.change(billId, line, -1);
        assertEquals(8, saved.getStockQuantity());

        billService.pay(billId, "Cash");
        billService.correct(billId, Map.of("quantity|" + line, "2", "price|" + line, "200"));
        assertEquals(2, saved.getStockQuantity());
        billService.cancel(billId);
        assertEquals(14, saved.getStockQuantity());

        assertThrows(InvalidCafeException.class,
                () -> cafeService.saveMenu(List.of(item("Bun", null, "Box:200/0")), List.of()));
    }
}
