package com.example.billing;

import com.example.billing.dto.BillCustomer;
import com.example.billing.dto.CafeSales;
import com.example.billing.dto.Discount;
import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.Counter;
import com.example.billing.model.DayClose;
import com.example.billing.service.*;
import org.junit.jupiter.api.BeforeEach;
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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Pay later, reward points, the customer list and the WhatsApp link. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerAccountTest {

    private static final String PHONE = "9876543210";
    private static final BillCustomer ASHA = new BillCustomer("Asha", PHONE);

    @Autowired
    private CafeReportService reportService;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private CafeService cafeService;
    @Autowired
    private CafeBillService billService;
    @Autowired
    private CafeCleanUpService cleanUp;
    @Autowired
    private CustomerAccountService accounts;
    @Autowired
    private DayCloseService closings;

    private final LocalDate today = LocalDate.now();
    private Long cake;

    @BeforeEach
    void menu() {
        CafeMenuItem item = new CafeMenuItem();
        item.setName("Cake");
        item.setPrice(new BigDecimal("100"));
        item.setGstRate(BigDecimal.ZERO);
        item.setAvailable(true);
        cafeService.saveMenu(List.of(item), List.of());
        cake = cafeService.menu().stream().filter(i -> i.getName().equals("Cake")).findFirst().orElseThrow().getId();
    }

    private CafeBill buy(String payment, boolean usePoints) {
        CafeBill bill = billService.add(null, null, cake);
        return billService.pay(bill.getId(), payment, null, ASHA, Discount.NONE, usePoints);
    }

    private static void same(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), actual.toPlainString());
    }

    @Test
    void payLaterIsOwedUntilReceivedAndCashGoesInTheDrawer() {
        assertThrows(InvalidCafeException.class, () -> buy("Pay later", false)); // not switched on
        accounts.saveSetting(Counter.CAFE, true, "", "", true);
        CafeBill bill = buy("Pay later", false);
        assertEquals("Pay later", bill.getPaymentText());
        same("100", accounts.owes(Counter.CAFE, PHONE));
        assertThrows(InvalidCashException.class, () -> accounts.collect(Counter.CAFE, PHONE, "101", "Cash"));
        accounts.collect(Counter.CAFE, PHONE, "60", "Cash");
        same("40", accounts.owes(Counter.CAFE, PHONE));

        DayClose closed = closings.close(Counter.CAFE, today, "0", "60");
        same("60", closed.getExpected());
        same("100", closed.getSales().get("Pay later"));
        assertThrows(InvalidCashException.class, () -> accounts.collect(Counter.CAFE, PHONE, "10", "UPI"));
        // what is owed comes from these bills, so clean up leaves them
        assertTrue(cleanUp.closedBills(today, today).isEmpty());
    }

    @Test
    void pointsAreEarnedUsedReturnedOnCancelAndKeptThroughCleanUp() {
        accounts.saveSetting(Counter.CAFE, false, "10", "1", true);
        buy("Cash", false);
        assertEquals(10, accounts.points(Counter.CAFE, PHONE));
        CafeBill second = buy("Cash", true);
        same("90", second.getTotal());
        assertEquals(9, accounts.points(Counter.CAFE, PHONE)); // 10 used, 9 earned
        billService.cancel(second.getId());
        assertEquals(10, accounts.points(Counter.CAFE, PHONE));

        cleanUp.deleteBills(today, today);
        assertEquals(10, accounts.points(Counter.CAFE, PHONE));
    }

    @Test
    void cafeAndSnacksKeepTheirOwnCustomersPointsAndSettings() {
        accounts.saveSetting(Counter.CAFE, true, "10", "1", true);
        accounts.saveSetting(Counter.SNACKS, false, "50", "2", false);
        buy("Pay later", false);

        assertEquals(10, accounts.setting(Counter.CAFE).getRupeesPerPoint());
        assertEquals(50, accounts.setting(Counter.SNACKS).getRupeesPerPoint());
        assertEquals(1, accounts.customers(Counter.CAFE).size());
        assertTrue(accounts.customers(Counter.SNACKS).isEmpty());
        assertEquals(0, accounts.points(Counter.SNACKS, PHONE));
        same("0", accounts.owes(Counter.SNACKS, PHONE));
        same("100", accounts.owes(Counter.CAFE, PHONE));
    }

    @Test
    void theParcelChargeIsAddedAfterTheDiscountOnlyWhenTicked() {
        cafeService.saveParcelCharge("10");
        CafeBill packed = billService.add(null, null, cake);
        billService.pay(packed.getId(), "Cash", null, ASHA, Discount.of("50", "percent"), false, true);
        same("10", packed.getParcel());
        same("60", packed.getTotal()); // half of 100, and the parcel charge in full

        same("100", buy("Cash", false).getTotal());

        CafeSales sales = reportService.sales(LocalDate.now(), LocalDate.now());
        same("160", sales.total());
        same("10", sales.parcels());
        same("200", sales.items().get(0).amount()); // the parcel charge is no item
        assertThrows(InvalidCashException.class, () -> cafeService.saveParcelCharge("5000"));
    }

    @Test
    void theWhatsappLinkCarriesTheBillAndCanBeSwitchedOff() {
        CafeBill bill = buy("Cash", false);
        var shop = new CustomerAccountService.Shop("My Cafe", "Main Road", "", null, false);
        String link = accounts.whatsappLink(shop, bill, List.of());
        assertTrue(link.startsWith("https://wa.me/919876543210?text=*My%20Cafe*%0A%60%60%60%0AMain%20Road%0A"), link);
        String message = java.net.URLDecoder.decode(link.substring(link.indexOf('=') + 1), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(message.contains("Item         Qty  Rate   Amt"), message);
        assertTrue(message.contains("Cake           1 100.00 100.00"), message);
        assertTrue(message.contains("G.TOTAL               100.00\n"), message);
        assertTrue(message.contains("Paid by: Cash"), message);
        assertFalse(message.contains("GST"), message);
        assertTrue(message.endsWith("Goods once sold will not be\ntaken back or exchanged.\nThanks! Visit again.\n```"), message);
        String far = java.net.URLDecoder.decode(accounts.whatsappLink(new CustomerAccountService.Shop("My Cafe",
                "Acharya Vihar, near Regional Science Centre Bhubaneswar, Odisha 751022", "", "", false), bill,
                List.of()), java.nio.charset.StandardCharsets.UTF_8);
        String block = far.substring(far.indexOf("```") + 3, far.lastIndexOf("```"));
        assertTrue(block.contains("Acharya Vihar, near Regional\n"), far);
        assertTrue(block.substring(0, block.indexOf("BILL")).lines().allMatch(line -> line.length() <= 28), far);
        if (Boolean.getBoolean("show")) System.out.println(message);
        accounts.saveSetting(Counter.CAFE, false, "", "", false);
        assertNull(accounts.whatsappLink(shop, bill, List.of()));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void theScreensListTheCustomer() throws Exception {
        accounts.saveSetting(Counter.CAFE, true, "10", "1", true);
        CafeBill bill = buy("Pay later", false);
        mvc.perform(get("/cafe/customers")).andExpect(content().string(containsString(PHONE)))
                .andExpect(content().string(not(containsString("Save rewards settings"))));
        mvc.perform(get("/cafe/setup")).andExpect(content().string(containsString("Save rewards settings")));
        mvc.perform(get("/snacks/setup")).andExpect(content().string(containsString("Save rewards settings")));
        mvc.perform(get("/cafe/customers").param("phone", PHONE))
                .andExpect(content().string(containsString("Receive a payment")));
        mvc.perform(get("/cafe/bill/" + bill.getId() + "/receipt"))
                .andExpect(content().string(containsString("Send on WhatsApp")))
                .andExpect(content().string(containsString("To be paid later")));
        mvc.perform(get("/cafe/bill/customer").param("phone", PHONE))
                .andExpect(content().string(containsString("owes")));
        CafeBill open = billService.add(null, null, cake);
        mvc.perform(get("/cafe/bill/" + open.getId()))
                .andExpect(content().string(containsString("Pay later")))
                .andExpect(content().string(containsString("Use reward points")));
        mvc.perform(get("/cafe/day-close")).andExpect(status().isOk());

        var staff = user("staff").authorities(new SimpleGrantedAuthority("SCREEN_CAFE_CUSTOMERS"));
        mvc.perform(get("/cafe/setup").with(user("cook").authorities(new SimpleGrantedAuthority("SCREEN_CAFE_SETUP"))))
                .andExpect(content().string(not(containsString("Save rewards settings"))));
        mvc.perform(post("/cafe/customers/settings").with(staff)).andExpect(status().isForbidden());
    }
}
