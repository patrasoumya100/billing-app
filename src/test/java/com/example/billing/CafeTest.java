package com.example.billing;

import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.Screen;
import com.example.billing.service.CafeBillService;
import com.example.billing.service.CafeReportService;
import com.example.billing.service.InvalidCafeException;
import java.time.LocalDate;
import com.example.billing.dto.CleanUpArea;
import com.example.billing.service.CleanUpService;
import java.util.Set;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.repository.CafeTableRepository;
import com.example.billing.service.AccessService;
import com.example.billing.service.CafeService;
import com.example.billing.service.CafeStockService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CafeTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private CafeService cafeService;
    @Autowired
    private CafeMenuItemRepository menuRepository;
    @Autowired
    private CafeTableRepository tableRepository;
    @Autowired
    private AccessService accessService;

    @Autowired
    private CafeBillService billService;

    private void category(Long itemId, String category) {
        CafeMenuItem item = menuRepository.findById(itemId).orElseThrow();
        item.setCategory(category);
        menuRepository.save(item);
    }

    private Long menuItem(String name, String price, String gst) {
        CafeMenuItem item = new CafeMenuItem();
        item.setName(name);
        item.setPrice(new BigDecimal(price));
        item.setGstRate(new BigDecimal(gst));
        return menuRepository.save(item).getId();
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void takesAnOrderPrintsItAndTakesPayment() throws Exception {
        Long latte = menuItem("Latte", "105", "5");
        Long cake = menuItem("Cake", "118", "18");
        Long table = tableRepository.findAll().get(0).getId();

        mvc.perform(get("/cafe/tables/" + table)).andExpect(content().string(containsString("Latte")));
        assertEquals(0, billService.openBills().size()); // opening a table starts nothing
        mvc.perform(post("/cafe/tables/add").param("tableId", "" + table).param("itemId", "" + latte));
        mvc.perform(post("/cafe/tables/add").param("tableId", "" + table).param("itemId", "" + latte));
        mvc.perform(post("/cafe/tables/add").param("tableId", "" + table).param("itemId", "" + cake));
        CafeBill bill = billService.openBillAt(table).orElseThrow();
        assertEquals(2, bill.getItems().size());
        assertEquals(0, new BigDecimal("328").compareTo(bill.getTotal()));
        mvc.perform(get("/cafe/tables")).andExpect(content().string(containsString("seat busy")));
        mvc.perform(post("/cafe/setup/tables/delete").param("id", "" + table).param("confirmed", "true"))
                .andExpect(flash().attribute("error", "That table has an unpaid bill."));

        var taxes = billService.taxes(bill);
        assertEquals(new BigDecimal("200.00"), taxes.get(0).taxable());
        assertEquals(new BigDecimal("5.00"), taxes.get(0).cgst());
        assertEquals(new BigDecimal("9.00"), taxes.get(1).sgst());

        mvc.perform(post("/cafe/bill/" + bill.getId() + "/pay").param("payment", "UPI"))
                .andExpect(redirectedUrl("/cafe/bill/" + bill.getId() + "/receipt?print=true"));
        assertEquals("UPI", bill.getPayment());
        assertEquals(1L, bill.getBillNo());
        mvc.perform(get("/cafe/bill/" + bill.getId() + "/receipt"))
                .andExpect(content().string(containsString("Bill No: 1<")))
                .andExpect(content().string(not(containsString("CGST")))); // no GSTIN yet
        mvc.perform(get("/cafe/bill/" + bill.getId() + "/receipt"))
                .andExpect(content().string(containsString("SHOP BILLING CAFÉ"))); // until a name is given
        cafeService.saveSetting("Campus Brew", "21ABCDE1234F1Z5", "", "", false);
        mvc.perform(get("/cafe/bill/" + bill.getId() + "/receipt"))
                .andExpect(content().string(containsString(">Campus Brew</strong>")));
        mvc.perform(get("/cafe/bill/" + bill.getId() + "/receipt"))
                .andExpect(content().string(containsString("TAX INVOICE")))
                .andExpect(content().string(containsString("CGST")));
        // chosen in Setup: a Bill of Supply shows no GST lines
        mvc.perform(post("/cafe/setup/details").param("companyName", "Campus Brew").param("gstin", "21ABCDE1234F1Z5")
                .param("address", "").param("phone", "").param("billOfSupply", "true"));
        mvc.perform(get("/cafe/bill/" + bill.getId() + "/receipt"))
                .andExpect(content().string(containsString("BILL OF SUPPLY")))
                .andExpect(content().string(containsString("G.TOTAL")))
                .andExpect(content().string(not(containsString("CGST"))));

        assertEquals(0, billService.openBills().size());
        // a paid bill cannot be changed
        mvc.perform(post("/cafe/tables/add").param("billId", "" + bill.getId()).param("itemId", "" + latte))
                .andExpect(flash().attributeExists("error"));
        assertEquals(0, new BigDecimal("328").compareTo(bill.getTotal()));
    }

    @Test
    void billNumbersRunInSequenceAndAnEmptiedOrderFreesTheTable() {
        Long tea = menuItem("Tea", "20", "5");
        CafeBill first = billService.add(null, null, tea);
        CafeBill dropped = billService.add(null, null, tea);
        assertEquals(null, billService.change(dropped.getId(), dropped.getItems().get(0).getId(), -1));
        CafeBill second = billService.add(null, null, tea);
        billService.pay(first.getId(), "Cash");
        billService.pay(second.getId(), "Card");
        assertEquals(List.of(1L, 2L), List.of(first.getBillNo(), second.getBillNo()));
    }

    @Autowired
    private CafeReportService reportService;

    @Test
    @WithMockUser(roles = "OWNER")
    void theKitchenGetsOnlyNewItemsAndRemovingASentOneIsRecorded() throws Exception {
        Long tea = menuItem("Tea", "20", "5");
        CafeBill bill = billService.add(null, null, tea);
        mvc.perform(post("/cafe/bill/" + bill.getId() + "/kitchen"));
        billService.add(bill.getId(), null, tea);
        assertEquals(1, bill.getUnsent());
        billService.sendToKitchen(bill.getId());
        mvc.perform(get("/cafe/bill/" + bill.getId() + "/kitchen")).andExpect(content().string(containsString("<td>1</td>")));
        assertThrows(InvalidCafeException.class, () -> billService.sendToKitchen(bill.getId()));

        Long line = bill.getItems().get(0).getId();
        billService.change(bill.getId(), line, -1);
        assertEquals(1, bill.getItems().get(0).getQuantity());
        assertEquals("Tea",
                reportService.sales(LocalDate.now(), LocalDate.now()).removals().get(0).getItemName());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void cancelledBillsStayOnRecordButAreNotSales() throws Exception {
        Long tea = menuItem("Tea", "21", "5");
        CafeBill kept = billService.add(null, null, tea);
        CafeBill wrong = billService.add(null, null, tea);
        billService.pay(kept.getId(), "Cash");
        billService.pay(wrong.getId(), "UPI");
        String today = LocalDate.now().toString();

        mvc.perform(post("/cafe/bills/" + wrong.getId() + "/cancel").param("from", today).param("to", today))
                .andExpect(content().string(containsString("Cancel this bill?")));
        assertEquals(true, wrong.isPaid());
        mvc.perform(post("/cafe/bills/" + wrong.getId() + "/cancel").param("from", today).param("to", today)
                .param("confirmed", "true"));
        assertEquals(true, wrong.isCancelled());

        var sales = reportService.sales(LocalDate.now(), LocalDate.now());
        assertEquals(1, sales.bills());
        assertEquals(1, sales.cancelled());
        assertEquals(0, new BigDecimal("21").compareTo(sales.total()));
        assertEquals(new BigDecimal("20.00"), sales.taxes().get(0).taxable());
        mvc.perform(get("/cafe/bills")).andExpect(content().string(containsString(">Cancelled</span>")));
        mvc.perform(get("/cafe/sales")).andExpect(content().string(containsString("Cancelled bills: 1")));
        String earlier = LocalDate.now().minusDays(7).toString();
        mvc.perform(get("/cafe/bills").param("from", earlier).param("to", today))
                .andExpect(content().string(containsString(">Cancelled</span>")));
        mvc.perform(get("/cafe/bills").param("from", earlier).param("to", earlier))
                .andExpect(content().string(containsString("No bills on these dates.")));
        mvc.perform(get("/cafe/bills").param("from", today).param("to", earlier))
                .andExpect(content().string(containsString("The end date is before the start date.")));
        for (String url : new String[]{"/cafe/bills/download", "/cafe/sales/download", "/cafe/sales/trends/download"}) {
            mvc.perform(get(url).param("from", earlier).param("to", today)).andExpect(status().isOk())
                    .andExpect(header().string("Content-Disposition", containsString(".xlsx")));
        }
        mvc.perform(get("/cafe/bills/" + wrong.getId() + "/receipt"))
                .andExpect(content().string(containsString("CANCELLED")));
        var billsOnly = user("t").authorities(new SimpleGrantedAuthority(Screen.CAFE_BILLS.authority()));
        mvc.perform(get("/cafe/bills/" + kept.getId() + "/receipt").with(billsOnly)).andExpect(status().isOk());
        mvc.perform(get("/cafe/sales").with(billsOnly)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void trendsRankWhatSellsAndListWhatDoesNot() throws Exception {
        Long tea = menuItem("Tea", "20", "5");
        Long cake = menuItem("Cake", "100", "5");
        menuItem("Soup", "60", "5");
        CafeBill bill = billService.add(null, null, cake);
        billService.add(bill.getId(), null, tea);
        billService.add(bill.getId(), null, tea);
        billService.pay(bill.getId(), "Cash");

        var trends = reportService.trends(LocalDate.now().minusDays(6), LocalDate.now());
        // by number sold, not by money
        assertEquals("Tea", trends.items().get(0).label());
        assertEquals(50, trends.items().get(1).percent());
        assertEquals(List.of("Soup"), trends.notSold());
        assertEquals(7, trends.timeline().size());
        assertEquals(100, trends.timeline().get(6).percent());
        mvc.perform(get("/cafe/sales/trends")).andExpect(content().string(containsString("What sells most")));

        LocalDate today = LocalDate.now();
        var year = reportService.trends(today.minusMonths(11).withDayOfMonth(1), today);
        assertEquals(true, year.byMonth());
        assertEquals(12, year.timeline().size());
        assertEquals(0, new BigDecimal("140").compareTo(year.timeline().get(11).amount()));
        for (String range : List.of("7d", "30d", "6m", "1y")) {
            mvc.perform(get("/cafe/sales/trends").param("range", range))
                    .andExpect(content().string(containsString("What sells most")));
        }
        mvc.perform(get("/cafe/sales/trends").param("from", today.toString()).param("to", today.toString()))
                .andExpect(content().string(containsString("What sells most")))
                .andExpect(content().string(not(containsString("Sales by day"))));
        mvc.perform(get("/cafe/sales/trends").param("from", today.toString()).param("to", today.minusDays(1).toString()))
                .andExpect(content().string(containsString("The end date is before the start date.")));
        mvc.perform(get("/cafe/sales/trends").param("month", "2099-01")).andExpect(status().isOk());
    }

    @Autowired
    private CafeStockService stockService;

    @Test
    @WithMockUser(roles = "OWNER")
    void stockGoesDownWithOrdersAndComesBack() throws Exception {
        Long cake = menuItem("Cake", "20", "5");
        Long coffee = menuItem("Coffee", "50", "5");
        mvc.perform(post("/cafe/stock/save").param("shown", "" + cake, "" + coffee)
                .param("received|" + cake, "3").param("received|" + coffee, ""));
        CafeMenuItem item = menuRepository.findById(cake).orElseThrow();
        assertEquals(3, item.getStockQuantity());
        assertEquals(false, menuRepository.findById(coffee).orElseThrow().isTrackStock());

        CafeBill bill = billService.add(null, null, cake);
        billService.add(bill.getId(), null, cake);
        assertEquals(1, item.getStockQuantity());
        billService.change(bill.getId(), bill.getItems().get(0).getId(), -1);
        assertEquals(2, item.getStockQuantity());
        // none left: cannot be added, neither from the menu nor with the plus button
        billService.add(bill.getId(), null, cake);
        billService.add(bill.getId(), null, cake);
        assertEquals(0, item.getStockQuantity());
        assertThrows(InvalidCafeException.class, () -> billService.add(null, null, cake));
        assertThrows(InvalidCafeException.class,
                () -> billService.change(bill.getId(), bill.getItems().get(0).getId(), 1));
        assertEquals(3, bill.getItems().get(0).getQuantity());
        mvc.perform(get("/cafe/bill/" + bill.getId())).andExpect(content().string(containsString("No stock")));
        billService.cancel(bill.getId());
        assertEquals(3, item.getStockQuantity());

        // saving the Menu keeps the count
        mvc.perform(post("/cafe/menu/save").param("items[0].id", "" + cake).param("items[0].name", "Cake")
                .param("items[0].price", "25").param("items[0].gstRate", "5"));
        assertEquals(3, menuRepository.findById(cake).orElseThrow().getStockQuantity());

        mvc.perform(post("/cafe/stock/save").param("shown", "" + cake).param("tracked", "" + cake)
                .param("wasted|" + cake, "1"));
        LocalDate today = LocalDate.now();
        var row = stockService.report(today, today).items().get(0);
        assertEquals(List.of(0, 3, 0, 1, 2),
                List.of(row.opening(), row.received(), row.sold(), row.wasted(), row.closing()));
        // the next day starts with what was left
        var next = stockService.report(today.plusDays(1), today.plusDays(1));
        assertEquals(2, next.total().opening());
        assertEquals(2, next.total().closing());
        assertEquals(0, next.days().size());
        mvc.perform(get("/cafe/stock/report")).andExpect(content().string(containsString("Day by day")));
        mvc.perform(get("/cafe/menu")).andExpect(content().string(containsString("name=\"items[0].received\"")));
    }

    @Test
    void startsWithTenTables() {
        assertEquals(10, tableRepository.count());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void savesAndRemovesMenuItems() throws Exception {
        mvc.perform(post("/cafe/menu/save")
                        .param("items[0].name", "Latte").param("items[0].price", "90").param("items[0].gstRate", "5")
                        .param("items[0].available", "true")
                        // index 1 left out, as after removing a new row
                        .param("items[2].name", "Brownie").param("items[2].price", "80").param("items[2].gstRate", "5"))
                .andExpect(redirectedUrl("/cafe/menu"));
        assertEquals(2, menuRepository.count());

        // a repeated name saves nothing and keeps what was typed
        mvc.perform(post("/cafe/menu/save")
                        .param("items[0].name", "Mocha").param("items[0].price", "90").param("items[0].gstRate", "5")
                        .param("items[1].name", "mocha").param("items[1].price", "90").param("items[1].gstRate", "5"))
                .andExpect(content().string(containsString("is on the menu twice")))
                .andExpect(content().string(containsString("value=\"Mocha\"")));
        assertEquals(2, menuRepository.count());

        String id = cafeService.menu().get(0).getId().toString();
        mvc.perform(post("/cafe/menu/save").param("removedIds", id))
                .andExpect(content().string(containsString("Remove from the menu?")));
        assertEquals(2, menuRepository.count());
        mvc.perform(post("/cafe/menu/save").param("removedIds", id).param("confirmed", "true"));
        assertEquals(1, menuRepository.count());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void savesBillDetailsAndRejectsAWrongGstin() throws Exception {
        mvc.perform(post("/cafe/setup/details").param("companyName", "").param("gstin", "21abcde1234f1z5").param("address", "Main road")
                .param("phone", ""));
        assertEquals("21ABCDE1234F1Z5", cafeService.setting().getGstin());
        mvc.perform(post("/cafe/setup/details").param("companyName", "").param("gstin", "123").param("address", "x").param("phone", ""))
                .andExpect(flash().attributeExists("error"));
        assertEquals("Main road", cafeService.setting().getAddress());

        mvc.perform(post("/cafe/setup/tables/add").param("name", "t1")).andExpect(flash().attributeExists("error"));
        mvc.perform(get("/cafe/setup")).andExpect(content().string(containsString(">T10<")));
    }

    @Test
    void eachUserSeesOnlyTheirSection() throws Exception {
        var cafe = user("c").authorities(new SimpleGrantedAuthority(Screen.CAFE_MENU.authority()));
        var factory = user("f").authorities(new SimpleGrantedAuthority(Screen.NEW_ORDER.authority()));

        mvc.perform(get("/").with(cafe))
                .andExpect(content().string(containsString("<strong>Inventory</strong>")))
                .andExpect(content().string(not(containsString("<strong>Billing</strong>"))))
                .andExpect(content().string(not(containsString("section-title"))));
        mvc.perform(get("/").with(factory))
                .andExpect(content().string(containsString("<strong>Billing</strong>")))
                .andExpect(content().string(not(containsString("<strong>Inventory</strong>"))))
                .andExpect(content().string(not(containsString("section-title"))));
        mvc.perform(get("/cafe/menu").with(factory)).andExpect(status().isForbidden());
        mvc.perform(get("/order-form").with(cafe)).andExpect(status().isForbidden());
        mvc.perform(get("/cafe/tables").with(cafe)).andExpect(status().isForbidden()); // only Menu was ticked

        var owner = user("o").roles("OWNER");
        mvc.perform(get("/").with(owner))
                .andExpect(content().string(containsString(">Factory</h2>")))
                .andExpect(content().string(containsString(">Café</h2>")));
        mvc.perform(get("/cafe/menu").with(owner)).andExpect(content().string(containsString("class=\"sections\"")));
        mvc.perform(get("/users").with(owner)).andExpect(content().string(containsString("value=\"CAFE_SETUP\"")));
    }

    @Test
    void aRoleCanHoldCafeScreens() {
        accessService.saveRole(null, "Café staff", List.of(Screen.CAFE_MENU));
        assertEquals(true, accessService.roles().stream()
                .anyMatch(role -> role.getScreens().contains(Screen.CAFE_MENU)));
    }

    @Autowired
    private CleanUpService cleanUpService;
    @Autowired
    private CafeStockService cleanUpStock;

    @Test
    @WithMockUser(roles = "OWNER")
    void cleanUpDeletesCafeRecordsButKeepsOpenBillsAndStock() throws Exception {
        Long cake = menuItem("Cake", "118", "18");
        cleanUpStock.save(List.of(cake), Set.of(cake), java.util.Map.of("received|" + cake, "10"));
        Long first = tableRepository.findAll().get(0).getId();
        Long second = tableRepository.findAll().get(1).getId();
        mvc.perform(post("/cafe/tables/add").param("tableId", "" + first).param("itemId", "" + cake));
        CafeBill paid = billService.openBillAt(first).orElseThrow();
        mvc.perform(post("/cafe/bill/" + paid.getId() + "/pay").param("payment", "Cash"));
        mvc.perform(post("/cafe/tables/add").param("tableId", "" + second).param("itemId", "" + cake));

        LocalDate today = LocalDate.now();
        var preview = cleanUpService.preview(today, today);
        assertEquals(1, preview.records().get(CleanUpArea.CAFE_BILLS)); // the open one is not counted
        assertEquals(0, new BigDecimal("118").compareTo(preview.cafeAmount()));
        mvc.perform(get("/clean").param("startDate", today.toString()).param("endDate", today.toString()))
                .andExpect(content().string(containsString("Café stock records")))
                .andExpect(content().string(not(containsString("checked id=\"area-"))))
                .andExpect(content().string(not(containsString("id=\"area-CAFE_BILLS\" checked"))));

        cleanUpService.cleanUp(today, today, Set.of(CleanUpArea.CAFE_BILLS, CleanUpArea.CAFE_STOCK), true);

        assertEquals(1, billService.openBills().size());
        assertEquals(0, cleanUpService.preview(today, today).records().get(CleanUpArea.CAFE_BILLS));
        var total = cleanUpStock.report(today, today).total();
        assertEquals(8, total.closing()); // 10 received, 2 ordered
        assertEquals(0, total.received());
        assertEquals(8, menuRepository.findById(cake).orElseThrow().getStockQuantity());
        // later movements add on to what was carried forward
        cleanUpStock.save(List.of(cake), Set.of(cake), java.util.Map.of("received|" + cake, "5"));
        var after = cleanUpStock.report(today, today).total();
        assertEquals(13, after.closing());
        assertEquals(after.closing(), after.opening() + after.received() - after.sold() - after.wasted());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void anOnlineOrderKeepsThePartnersNumber() throws Exception {
        Long cake = menuItem("Cake", "118", "18");
        CafeBill bill = billService.add(null, null, cake); // takeaway: a table cannot be an online order
        // the channel is chosen first, and then the order is saved as theirs
        mvc.perform(get("/cafe/bill/" + bill.getId())).andExpect(content().string(containsString("value=\"Zomato\"")));
        mvc.perform(post("/cafe/bill/" + bill.getId() + "/channel").param("partner", "Zomato"));
        mvc.perform(get("/cafe/bill/" + bill.getId())).andExpect(content().string(containsString("data-partner=\"Zomato\"")));

        // without the number it stays open
        mvc.perform(post("/cafe/bill/" + bill.getId() + "/pay").param("payment", "Zomato"));
        assertEquals(1, billService.openBills().size());
        mvc.perform(post("/cafe/bill/" + bill.getId() + "/pay").param("payment", "Zomato").param("orderNo", "ZM55"));
        assertEquals("Zomato order ZM55", billService.bill(bill.getId()).getPaymentText());
        for (String page : new String[]{"/cafe/bill/" + bill.getId() + "/receipt", "/cafe/bills"}) {
            mvc.perform(get(page)).andExpect(content().string(containsString("Zomato order ZM55")));
        }
        mvc.perform(get("/cafe/sales")).andExpect(content().string(containsString("to be received")));

        mvc.perform(post("/cafe/setup/partners"));
        Long next = billService.add(null, null, cake).getId();
        mvc.perform(get("/cafe/bill/" + next)).andExpect(content().string(not(containsString("name=\"partner\""))));
        mvc.perform(post("/cafe/setup/partners").param("partner", "Swiggy").param("partner", "Zomato"));

        // the shop's own partner works like the built-in ones
        mvc.perform(post("/cafe/setup/partners/add").param("name", " Magic  pin "));
        mvc.perform(post("/cafe/setup/partners/add").param("name", "cash"))
                .andExpect(flash().attribute("error", "cash is already there."));
        mvc.perform(get("/cafe/setup")).andExpect(content().string(containsString("value=\"Magic pin\"")));
        mvc.perform(get("/cafe/bill/" + next)).andExpect(content().string(containsString("value=\"Magic pin\"")));
        mvc.perform(post("/cafe/bill/" + next + "/pay").param("payment", "Magic pin").param("orderNo", "MP1"));
        mvc.perform(post("/cafe/setup/partners")); // unticked: the old bill keeps its name and number
        assertEquals("Magic pin order MP1", billService.bill(next).getPaymentText());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aBillKeepsTheCustomersNameAndPhone() throws Exception {
        Long tea = menuItem("Tea", "20", "5");
        CafeBill bill = billService.add(null, null, tea);
        String pay = "/cafe/bill/" + bill.getId() + "/pay";
        mvc.perform(post(pay).param("payment", "Cash").param("customerPhone", "12345"))
                .andExpect(redirectedUrl("/cafe/bill/" + bill.getId()));
        assertEquals(1, billService.openBills().size());
        mvc.perform(post(pay).param("payment", "Cash").param("customerName", " Asha ").param("customerPhone", "+91 98765-43210"));
        assertEquals("Asha, 9876543210", billService.bill(bill.getId()).getCustomerText());
        mvc.perform(get("/cafe/bill/" + bill.getId() + "/receipt"))
                .andExpect(content().string(containsString("Customer: Asha<")))
                .andExpect(content().string(containsString("Mobile: 9876543210<")));
        // the number brings the name while billing
        mvc.perform(get("/cafe/bill/customer").param("phone", "98765 43210"))
                .andExpect(content().string("{\"name\":\"Asha\"}"));
        mvc.perform(get("/snacks/billing/customer").param("phone", "9876543210"))
                .andExpect(content().string("{\"name\":\"Asha\"}"));
        mvc.perform(get("/cafe/bill/customer").param("phone", "9000000000"))
                .andExpect(content().string("{\"name\":\"\"}"));

        // a second visit without the name still counts for the same customer
        CafeBill again = billService.add(null, null, tea);
        billService.pay(again.getId(), "Cash", null, new com.example.billing.dto.BillCustomer("", "9876543210"));
        var buyer = reportService.trends(LocalDate.now(), LocalDate.now()).buyers().get(0);
        assertEquals("Asha", buyer.name());
        assertEquals(2, buyer.visits());
        // Trending no longer lists customers; the Customers screen does
        mvc.perform(get("/cafe/sales/trends")).andExpect(content().string(not(containsString("9876543210"))));
        mvc.perform(get("/cafe/bills")).andExpect(content().string(containsString(">Asha</td>")))
                .andExpect(content().string(containsString(">9876543210</td>")));
    }

    @Test
    void trendingSplitsTheMoneyByPaymentOrderTypeAndCategory() {
        Long tea = menuItem("Tea", "40", "5");
        category(tea, "Drinks");
        Long cake = menuItem("Cake", "60", "5");
        category(cake, "Bakes");
        CafeBill bill = billService.add(null, null, tea);
        billService.add(bill.getId(), null, cake);
        billService.pay(bill.getId(), "Cash");

        var overview = reportService.trends(LocalDate.now(), LocalDate.now()).overview();
        assertEquals(0, new BigDecimal("100").compareTo(overview.cards().get(0).value()));
        assertEquals(null, overview.cards().get(0).change()); // nothing was sold the day before
        assertEquals("Cash", overview.charts().get(0).slices().get(0).label());
        assertEquals("Takeaway", overview.charts().get(1).slices().get(0).label());
        var categories = overview.charts().get(2).slices();
        assertEquals("Bakes", categories.get(0).label());
        assertEquals("60%", categories.get(0).share());
        assertEquals("40%", categories.get(1).share());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aDiscountLowersWhatIsPaidAndTheGstInIt() throws Exception {
        Long cake = menuItem("Cake", "100", "5");
        CafeBill bill = billService.add(null, null, cake);
        billService.add(bill.getId(), null, cake);
        String pay = "/cafe/bill/" + bill.getId() + "/pay";
        mvc.perform(post(pay).param("payment", "Cash").param("discountValue", "500").param("discountType", "rupees"))
                .andExpect(flash().attribute("error", "The discount cannot be more than the bill."));
        mvc.perform(post(pay).param("payment", "Cash").param("discountValue", "10").param("discountType", "percent"));
        CafeBill paid = billService.bill(bill.getId());
        assertEquals(0, new BigDecimal("180").compareTo(paid.getTotal()));
        var tax = billService.taxes(paid).get(0);
        assertEquals(0, new BigDecimal("180").compareTo(tax.taxable().add(tax.cgst()).add(tax.sgst())));
        var sales = reportService.sales(LocalDate.now(), LocalDate.now());
        assertEquals(0, new BigDecimal("180").compareTo(sales.total()));
        assertEquals(0, new BigDecimal("20").compareTo(sales.discounts()));
        mvc.perform(get("/cafe/bill/" + bill.getId() + "/receipt")).andExpect(content().string(containsString("Discount (10%):")));
        mvc.perform(get("/cafe/bills")).andExpect(content().string(containsString("20.00 off")));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aTableTurnsRedWhenLateAndGreenWhenServed() throws Exception {
        Long tea = menuItem("Tea", "20", "5");
        Long table = tableRepository.findAll().get(0).getId();
        CafeBill bill = billService.add(null, table, tea);
        mvc.perform(get("/cafe/tables")).andExpect(content().string(containsString("seat busy")));
        bill.setOpenedAt(java.time.LocalDateTime.now().minusMinutes(21));
        mvc.perform(get("/cafe/tables")).andExpect(content().string(containsString("seat late")));
        mvc.perform(post("/cafe/bill/" + bill.getId() + "/served")).andExpect(redirectedUrl("/cafe/tables"));
        mvc.perform(get("/cafe/tables")).andExpect(content().string(containsString("seat served")));
        // ordering more starts a new wait
        billService.add(bill.getId(), null, tea);
        mvc.perform(get("/cafe/tables")).andExpect(content().string(containsString("seat busy")));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void itemsAndStockAreSavedTogether() throws Exception {
        // a new item can be given its opening stock at once
        mvc.perform(post("/cafe/menu/save").param("items[0].name", "Kitkat").param("items[0].price", "50")
                .param("items[0].gstRate", "5").param("items[0].received", "12"));
        CafeMenuItem item = cafeService.menu().get(0);
        assertTrue(item.isTrackStock());
        assertEquals(12, item.getStockQuantity());

        mvc.perform(get("/cafe/stock")).andExpect(redirectedUrl("/cafe/menu"));
    }

    // outside the test's own transaction, so that the rollback really happens
    @Test
    @WithMockUser(roles = "OWNER")
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void aWrongStockFigureSavesNothing() throws Exception {
        Long id = menuItem("Ladoo", "50", "5");
        try {
            mvc.perform(post("/cafe/menu/save").param("items[0].id", "" + id).param("items[0].name", "Ladoo")
                            .param("items[0].price", "60").param("items[0].gstRate", "5").param("items[0].wasted", "99")
                            .param("items[1].name", "Barfi").param("items[1].price", "10").param("items[1].gstRate", "5"))
                    .andExpect(content().string(containsString("There is not that much Ladoo to waste.")));
            assertEquals(1, cafeService.menu().size());
            assertEquals(0, new BigDecimal("50").compareTo(cafeService.menu().get(0).getPrice()));
        } finally {
            cafeService.saveMenu(java.util.List.of(), java.util.List.of(id));
        }
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void theCategoryBoxOffersTheShopsOwnCategories() throws Exception {
        mvc.perform(post("/cafe/menu/save").param("items[0].name", "Kitkat").param("items[0].category", "Chocolate")
                .param("items[0].price", "50").param("items[0].gstRate", "5"));
        mvc.perform(get("/cafe/menu")).andExpect(content().string(containsString("<option value=\"Chocolate\">")))
                .andExpect(content().string(containsString("<option value=\"Coffee\">")));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aPaidBillCanBeCorrected() throws Exception {
        Long cake = menuItem("Cake", "20", "0");
        Long coke = menuItem("Coke", "50", "0");
        cleanUpStock.save(List.of(cake), Set.of(cake), java.util.Map.of("received|" + cake, "5"));
        CafeBill bill = billService.add(null, null, cake);
        billService.add(bill.getId(), null, coke);
        String url = "/cafe/bills/" + bill.getId() + "/edit";
        mvc.perform(get(url)).andExpect(flash().attribute("error", "Only a paid bill can be edited here."));
        billService.pay(bill.getId(), "Cash");
        String cakeLine = "" + bill.getItems().get(0).getId();
        String cokeLine = "" + bill.getItems().get(1).getId();
        mvc.perform(get(url)).andExpect(content().string(containsString("quantity|" + cakeLine)));

        var edit = post(url).param("quantity|" + cakeLine, "3").param("price|" + cakeLine, "25")
                .param("quantity|" + cokeLine, "0").param("price|" + cokeLine, "50");
        mvc.perform(edit).andExpect(content().string(containsString("new total ₹75.00")));
        assertEquals(0, new BigDecimal("70").compareTo(bill.getTotal())); // not saved before confirming

        mvc.perform(edit.param("confirmed", "true"));
        assertEquals(1, bill.getItems().size());
        assertEquals(0, new BigDecimal("75").compareTo(bill.getTotal()));
        assertEquals(1L, bill.getBillNo());
        assertEquals(2, menuRepository.findById(cake).orElseThrow().getStockQuantity());

        var tooMany = java.util.Map.of("quantity|" + cakeLine, "9", "price|" + cakeLine, "25");
        assertThrows(InvalidCafeException.class, () -> billService.correct(bill.getId(), tooMany));
    }

    @Test
    void menuAndStockShareOneLinkWithoutWideningAccess() throws Exception {
        var both = user("b").authorities(new SimpleGrantedAuthority(Screen.CAFE_MENU.authority()),
                new SimpleGrantedAuthority(Screen.CAFE_STOCK.authority()));
        mvc.perform(get("/cafe/menu").with(both))
                .andExpect(content().string(menuLink("/cafe/menu", "Inventory")))
                .andExpect(content().string(not(menuLink("/cafe/stock", "Inventory"))));
        var stockOnly = user("s").authorities(new SimpleGrantedAuthority(Screen.CAFE_STOCK.authority()));
        mvc.perform(get("/cafe/stock").with(stockOnly))
                .andExpect(content().string(menuLink("/cafe/stock", "Inventory")))
                .andExpect(content().string(not(containsString("href=\"/cafe/menu\""))));
        mvc.perform(get("/cafe/menu").with(stockOnly)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void stockDownloadFollowsTheStatusPicked() throws Exception {
        Long cake = menuItem("Cake", "20", "0");
        menuItem("Pizza", "90", "5");
        cleanUpStock.save(List.of(cake), Set.of(cake), java.util.Map.of("received|" + cake, "3"));
        mvc.perform(get("/cafe/menu")).andExpect(content().string(containsString("data-status=\"Low\"")));

        for (String status : new String[]{"", "Low"}) {
            byte[] file = mvc.perform(get("/cafe/stock/download").param("status", status))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(file))) {
                var sheet = book.getSheetAt(0);
                assertEquals(status.isEmpty() ? 2 : 1, sheet.getLastRowNum());
                assertEquals("Cake", sheet.getRow(1).getCell(0).getStringCellValue());
                assertEquals(3.0, sheet.getRow(1).getCell(2).getNumericCellValue());
            }
        }
    }

    /** A link in the top menu: its address and name, ignoring the icon and highlight. */
    private static org.hamcrest.Matcher<String> menuLink(String path, String label) {
        return new org.hamcrest.FeatureMatcher<>(org.hamcrest.Matchers.containsString("href=\"" + path + "\">" + label + "</a>"),
                "menu link", "page") {
            @Override
            protected String featureValueOf(String page) {
                return page.replace(" class=\"active\"", "").replaceAll("<svg[^>]*><use[^>]*></use></svg><span>([^<]*)</span>", "$1");
            }
        };
    }
}
