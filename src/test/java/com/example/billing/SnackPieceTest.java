package com.example.billing;

import com.example.billing.model.FoodType;
import com.example.billing.model.SaleUnit;
import com.example.billing.model.SnackBill;
import com.example.billing.model.SnackBillItem;
import com.example.billing.model.SnackItem;
import com.example.billing.service.CafeService;
import com.example.billing.service.InvalidSnackException;
import com.example.billing.service.SnackBillService;
import com.example.billing.service.SnackItemService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** An item sold in more than one way (piece, packet, bag or weight) from one stock. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "OWNER")
class SnackPieceTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SnackItemService itemService;
    @Autowired
    private CafeService cafeService;
    @Autowired
    private SnackBillService billService;

    /** 12 kg of 40 g ladoos, added through the Inventory form. */
    private SnackItem ladoo() throws Exception {
        mvc.perform(post("/snacks/items/save").param("name", "Amool ladu").param("unit", "WEIGHT")
                        .param("price", "480").param("gstRate", "0").param("available", "true")
                        .param("received", "12")
                        .param("holds|PIECE", "40").param("wayprice|PIECE", "20"))
                .andExpect(redirectedUrl("/snacks/items"));
        return itemService.items().stream().filter(item -> item.getName().equals("Amool ladu")).findFirst().orElseThrow();
    }

    private int stock(SnackItem item) {
        return itemService.item(item.getId()).getStockQuantity();
    }

    @Test
    void piecesAndWeightComeFromTheSameStock() throws Exception {
        SnackItem ladoo = ladoo();
        assertEquals(12000, stock(ladoo));
        assertEquals("about 300 pieces", ladoo.getWaysText());

        long pieces = SnackBillService.wayKey(ladoo.getId(), SaleUnit.PIECE);
        Map<Long, Integer> cart = new LinkedHashMap<>();
        billService.add(cart, pieces, 5);
        billService.addMeasured(cart, new java.util.HashMap<>(), ladoo.getId(), "1000", null);
        SnackBill bill = billService.pay(cart, "Cash");
        assertEquals(0, new BigDecimal("580").compareTo(bill.getTotal())); // 5 x 20 and 1 kg at 480
        assertEquals(10800, stock(ladoo));

        // the report never adds pieces to grams
        LocalDate today = LocalDate.now();
        assertEquals(5, billService.sales(today, today).items().stream()
                .filter(item -> item.name().equals("Amool ladu (piece)")).findFirst().orElseThrow().quantity());

        SnackBillItem byPiece = bill.getItems().stream().filter(line -> line.getUnit().getSmall().isEmpty())
                .findFirst().orElseThrow();
        Map<String, String> fields = new LinkedHashMap<>();
        bill.getItems().forEach(line -> {
            fields.put("quantity|" + line.getId(), "" + (line == byPiece ? 2 : line.getQuantity()));
            fields.put("price|" + line.getId(), line.getPrice().toPlainString());
        });
        billService.correct(bill.getId(), fields);
        assertEquals(10920, stock(ladoo)); // three pieces back
        billService.cancel(bill.getId());
        assertEquals(12000, stock(ladoo));
    }

    @Test
    void moreThanTheStockInBothTogetherIsRefused() throws Exception {
        SnackItem ladoo = ladoo();
        Map<Long, Integer> cart = new LinkedHashMap<>();
        billService.addMeasured(cart, new java.util.HashMap<>(), ladoo.getId(), "11900", null);
        billService.add(cart, SnackBillService.wayKey(ladoo.getId(), SaleUnit.PIECE), 2);
        assertThrows(InvalidSnackException.class,
                () -> billService.add(cart, SnackBillService.wayKey(ladoo.getId(), SaleUnit.PIECE), 1));
    }

    @Test
    void aWaitingOnlineOrderCanBeFilledWithPieces() throws Exception {
        SnackItem ladoo = ladoo();
        itemService.savePartners(java.util.List.of("Swiggy"));
        SnackBill order = billService.receiveOnline("Swiggy", "A1", "100");
        mvc.perform(get("/snacks/billing/online/" + order.getId()))
                .andExpect(content().string(containsString("Amool ladu (piece)")));
        billService.fill(order.getId(), Map.of("quantity|" + SnackBillService.wayKey(ladoo.getId(), SaleUnit.PIECE), "4"));
        assertEquals(12000 - 160, stock(ladoo));
    }

    @Test
    void theScreensShowBothWays() throws Exception {
        SnackItem ladoo = ladoo();
        mvc.perform(get("/snacks/items").param("id", "" + ladoo.getId()))
                .andExpect(content().string(containsString("about 300 pieces")));
        mvc.perform(get("/snacks/items")).andExpect(content().string(containsString("per piece")));
        mvc.perform(get("/snacks/items/edit")).andExpect(content().string(containsString("way|PIECE|" + ladoo.getId())));
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/snacks/billing/add").session(session).param("itemId", "" + SnackBillService.wayKey(ladoo.getId(), SaleUnit.PIECE))
                .param("quantity", "3")).andExpect(redirectedUrl("/snacks/billing"));
        mvc.perform(get("/snacks/billing").session(session))
                .andExpect(content().string(containsString("₹20 /piece")))
                .andExpect(content().string(containsString("12 kg (≈300 pcs) left")))
                .andExpect(content().string(containsString("₹60.00")));
        mvc.perform(post("/snacks/billing/pay").session(session).param("payment", "Cash"));
        assertEquals(12000 - 120, stock(ladoo));
    }

    @Test
    void bagsAndPacketsComeFromTheSameKilos() throws Exception {
        mvc.perform(post("/snacks/items/save").param("name", "Rice").param("unit", "WEIGHT").param("price", "60")
                        .param("gstRate", "0").param("available", "true").param("received", "100")
                        .param("holds|BAG", "25000").param("wayprice|BAG", "1400")
                        .param("holds|PACKET", "500").param("wayprice|PACKET", "35"))
                .andExpect(redirectedUrl("/snacks/items"));
        SnackItem rice = itemService.items().get(0);
        assertEquals(100_000, rice.getStockQuantity());

        Map<Long, Integer> cart = new LinkedHashMap<>();
        billService.add(cart, SnackBillService.wayKey(rice.getId(), SaleUnit.BAG), 1);
        billService.add(cart, SnackBillService.wayKey(rice.getId(), SaleUnit.PACKET), 3);
        SnackBill bill = billService.pay(cart, "Cash");
        assertEquals(0, new BigDecimal("1505").compareTo(bill.getTotal()));
        assertEquals(100_000 - 26_500, stock(rice));
    }

    @Test
    void aCountedItemCanBeSoldByThePieceAndByTheBag() throws Exception {
        mvc.perform(post("/snacks/items/save").param("name", "Candy").param("unit", "PIECE").param("price", "2")
                        .param("gstRate", "0").param("available", "true").param("received", "205")
                        .param("holds|BAG", "100").param("wayprice|BAG", "150"))
                .andExpect(redirectedUrl("/snacks/items"));
        SnackItem candy = itemService.items().get(0);
        assertEquals(205, candy.getStockQuantity());

        Map<Long, Integer> cart = new LinkedHashMap<>();
        billService.add(cart, SnackBillService.wayKey(candy.getId(), SaleUnit.BAG), 2);
        billService.add(cart, candy.getId(), 5);
        assertThrows(InvalidSnackException.class, () -> billService.add(cart, candy.getId(), 1));
        billService.pay(cart, "Cash");
        assertEquals(0, stock(candy));
        mvc.perform(get("/snacks/billing")).andExpect(content().string(containsString("₹150 /bag")));
    }

    @Test
    void aFoodTypeIsMarkedOnInventoryAndBilling() throws Exception {
        mvc.perform(post("/snacks/items/save").param("name", "Egg roll").param("unit", "PIECE").param("price", "40")
                .param("gstRate", "0").param("available", "true").param("received", "5").param("foodType", "EGG"));
        mvc.perform(get("/snacks/billing")).andExpect(content().string(containsString("food food-EGG")));
        mvc.perform(get("/snacks/items")).andExpect(content().string(containsString("food food-EGG")));
        Long id = itemService.items().get(0).getId();
        mvc.perform(post("/snacks/items/edit").param("food|" + id, "VEG"));
        assertEquals(FoodType.VEG, itemService.item(id).getFoodType());
    }

    @Test
    void theCafeMenuKeepsTheFoodTypeAndMarksIt() throws Exception {
        mvc.perform(post("/cafe/menu/save").param("items[0].name", "Chicken puff").param("items[0].price", "30")
                        .param("items[0].gstRate", "5").param("items[0].available", "true")
                        .param("items[0].foodType", "NON_VEG"))
                .andExpect(redirectedUrl("/cafe/menu"));
        mvc.perform(get("/cafe/tables/takeaway")).andExpect(content().string(containsString("food food-NON_VEG")));
        mvc.perform(get("/cafe/menu")).andExpect(content().string(containsString("Food type")));
    }

    /** The row that "+ Add item" copies must carry a placeholder, not a broken index, in every name. */
    @Test
    void aNewCafeRowCanBeSavedWithPartnerPrices() throws Exception {
        cafeService.savePartners(java.util.List.of("Swiggy"));
        String page = mvc.perform(get("/cafe/menu")).andReturn().getResponse().getContentAsString();
        assertFalse(page.contains("items[i]"));
        assertTrue(page.contains("name=\"items[ROW].ratePrice[Swiggy]\""));
    }
}
